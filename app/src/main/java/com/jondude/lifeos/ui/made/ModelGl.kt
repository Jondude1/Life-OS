package com.jondude.lifeos.ui.made

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.jondude.lifeos.make.Clip
import com.jondude.lifeos.make.Mesh
import com.jondude.lifeos.make.OrbitCamera
import com.jondude.lifeos.ui.made.niceStep
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.ceil
import kotlin.math.floor

/** What's on screen in model space. The UI thread changes it; the GL thread reads it each frame. */
class ModelScene(val mesh: Mesh, val units: String) {
    val cam = OrbitCamera().apply { fit(mesh) }
    @Volatile var vp: FloatArray = FloatArray(16)
    @Volatile var eye: FloatArray = FloatArray(3)
    @Volatile var clip: Clip? = null
    @Volatile var hidden: Set<Int> = emptySet()
    @Volatile var highlight: Int = -1
    var view: GLSurfaceView? = null

    /** Call after changing the camera or the cut: refreshes the shared matrices and asks for a frame. */
    fun commit() {
        vp = cam.viewProj(); eye = cam.eye()
        view?.requestRender()
    }
}

/** A 4x-antialiased surface when the phone offers one, plain otherwise. */
private class MsaaChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        fun pick(samples: Int): EGLConfig? {
            val attrs = if (samples > 0) intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE)
            else intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE)
            val n = IntArray(1)
            if (!egl.eglChooseConfig(display, attrs, null, 0, n) || n[0] <= 0) return null
            val configs = arrayOfNulls<EGLConfig>(n[0])
            egl.eglChooseConfig(display, attrs, configs, n[0], n)
            return configs.firstOrNull()
        }
        return pick(4) ?: pick(0) ?: throw IllegalStateException("no GL config")
    }
}

fun modelSurface(ctx: Context, scene: ModelScene): GLSurfaceView = GLSurfaceView(ctx).apply {
    setEGLContextClientVersion(2)
    setEGLConfigChooser(MsaaChooser())
    setRenderer(ModelRenderer(scene))
    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
    scene.view = this
}

class ModelRenderer(private val scene: ModelScene) : GLSurfaceView.Renderer {
    private var prog = 0
    private var lineProg = 0
    private var vbo = 0
    private var gridVbo = 0
    private var gridCount = 0
    private var majorStart = 0
    private val ranges = mutableListOf<Pair<Int, Int>>()

    private val VS = """
uniform mat4 uMVP;
attribute vec3 aPos; attribute vec3 aNor; attribute vec3 aCol;
varying vec3 vPos; varying vec3 vNor; varying vec3 vCol;
void main(){ vPos=aPos; vNor=aNor; vCol=aCol; gl_Position=uMVP*vec4(aPos,1.0); }
"""
    private val FS = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec4 uClip; uniform float uClipOn; uniform vec3 uEye; uniform vec3 uCut; uniform float uGlow;
varying vec3 vPos; varying vec3 vNor; varying vec3 vCol;
void main(){
  if(uClipOn>0.5 && dot(uClip.xyz,vPos)+uClip.w>0.0) discard;
  vec3 v=normalize(uEye-vPos);
  vec3 n=normalize(vNor);
  if(!gl_FrontFacing){
    if(uClipOn>0.5){ gl_FragColor=vec4(uCut,1.0); return; }
    n=-n;
  }
  if(dot(n,v)<0.0) n=-n;
  vec3 l1=normalize(vec3(0.45,-0.55,0.85)); vec3 l2=normalize(vec3(-0.7,0.45,0.25));
  float d=max(dot(n,l1),0.0)*0.72+max(dot(n,l2),0.0)*0.28+0.24;
  vec3 h=normalize(l1+v); float s=pow(max(dot(n,h),0.0),48.0)*0.28;
  float rim=pow(1.0-max(dot(n,v),0.0),3.0);
  vec3 c=vCol*d+vec3(s)+vec3(0.24,0.86,1.0)*rim*(0.22+uGlow);
  gl_FragColor=vec4(c,1.0);
}
"""
    private val LVS = "uniform mat4 uMVP; attribute vec3 aPos; void main(){ gl_Position=uMVP*vec4(aPos,1.0); }"
    private val LFS = "precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor=uColor; }"

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.012f, 0.016f, 0.02f, 1f)
        prog = program(VS, FS)
        lineProg = program(LVS, LFS)
        upload()
    }

    private fun upload() {
        val mesh = scene.mesh
        val total = mesh.parts.sumOf { it.pos.size / 3 }
        val buf = ByteBuffer.allocateDirect(maxOf(total, 1) * 9 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        ranges.clear()
        var first = 0
        mesh.parts.forEach { p ->
            val r = ((p.color shr 16) and 0xFF) / 255f; val g = ((p.color shr 8) and 0xFF) / 255f; val b = (p.color and 0xFF) / 255f
            val n = p.pos.size / 3
            for (i in 0 until n) {
                buf.put(p.pos[i * 3]); buf.put(p.pos[i * 3 + 1]); buf.put(p.pos[i * 3 + 2])
                buf.put(p.nor[i * 3]); buf.put(p.nor[i * 3 + 1]); buf.put(p.nor[i * 3 + 2])
                buf.put(r); buf.put(g); buf.put(b)
            }
            ranges += first to n
            first += n
        }
        buf.position(0)
        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        vbo = ids[0]; gridVbo = ids[1]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, maxOf(total, 1) * 9 * 4, buf, GLES20.GL_STATIC_DRAW)
        // Floor grid under the model, minor lines then major lines every fifth.
        val g = grid(mesh)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, g.capacity() * 4, g, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun grid(mesh: Mesh): FloatBuffer {
        val step = niceStep(mesh.radius * 2 / 8)
        val c = mesh.center
        val ext = mesh.radius * 1.8f
        val x0 = floor((c[0] - ext) / step) * step; val x1 = ceil((c[0] + ext) / step) * step
        val y0 = floor((c[1] - ext) / step) * step; val y1 = ceil((c[1] + ext) / step) * step
        val z = mesh.min[2]
        val minor = ArrayList<Float>(); val major = ArrayList<Float>()
        var x = x0
        while (x <= x1 + step / 2) { val list = if (Math.round(x / step) % 5 == 0L) major else minor; list += listOf(x, y0, z, x, y1, z); x += step }
        var y = y0
        while (y <= y1 + step / 2) { val list = if (Math.round(y / step) % 5 == 0L) major else minor; list += listOf(x0, y, z, x1, y, z); y += step }
        majorStart = minor.size / 3
        gridCount = (minor.size + major.size) / 3
        val b = ByteBuffer.allocateDirect(maxOf(gridCount, 1) * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        minor.forEach { b.put(it) }; major.forEach { b.put(it) }
        b.position(0)
        return b
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val vp = scene.vp
        val clip = scene.clip
        val hidden = scene.hidden
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        // Grid first, faint, without writing depth so it never hides the model.
        GLES20.glUseProgram(lineProg)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProg, "uMVP"), 1, false, vp, 0)
        val la = GLES20.glGetAttribLocation(lineProg, "aPos")
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, gridVbo)
        GLES20.glEnableVertexAttribArray(la)
        GLES20.glVertexAttribPointer(la, 3, GLES20.GL_FLOAT, false, 12, 0)
        val uc = GLES20.glGetUniformLocation(lineProg, "uColor")
        GLES20.glUniform4f(uc, 0.24f, 0.86f, 1f, 0.07f)
        if (majorStart > 0) GLES20.glDrawArrays(GLES20.GL_LINES, 0, majorStart)
        GLES20.glUniform4f(uc, 0.24f, 0.86f, 1f, 0.16f)
        if (gridCount > majorStart) GLES20.glDrawArrays(GLES20.GL_LINES, majorStart, gridCount - majorStart)
        GLES20.glDisableVertexAttribArray(la)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(prog)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uMVP"), 1, false, vp, 0)
        val e = scene.eye
        GLES20.glUniform3f(GLES20.glGetUniformLocation(prog, "uEye"), e[0], e[1], e[2])
        GLES20.glUniform3f(GLES20.glGetUniformLocation(prog, "uCut"), 1f, 0.62f, 0.04f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uClipOn"), if (clip != null) 1f else 0f)
        if (clip != null) GLES20.glUniform4f(GLES20.glGetUniformLocation(prog, "uClip"), clip.nx, clip.ny, clip.nz, clip.d)
        val glow = GLES20.glGetUniformLocation(prog, "uGlow")
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        val ap = GLES20.glGetAttribLocation(prog, "aPos"); val an = GLES20.glGetAttribLocation(prog, "aNor"); val ac = GLES20.glGetAttribLocation(prog, "aCol")
        GLES20.glEnableVertexAttribArray(ap); GLES20.glEnableVertexAttribArray(an); GLES20.glEnableVertexAttribArray(ac)
        GLES20.glVertexAttribPointer(ap, 3, GLES20.GL_FLOAT, false, 36, 0)
        GLES20.glVertexAttribPointer(an, 3, GLES20.GL_FLOAT, false, 36, 12)
        GLES20.glVertexAttribPointer(ac, 3, GLES20.GL_FLOAT, false, 36, 24)
        ranges.forEachIndexed { i, (first, count) ->
            if (i in hidden || count == 0) return@forEachIndexed
            GLES20.glUniform1f(glow, if (i == scene.highlight) 1.2f else 0f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, first, count)
        }
        GLES20.glDisableVertexAttribArray(ap); GLES20.glDisableVertexAttribArray(an); GLES20.glDisableVertexAttribArray(ac)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
            val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw IllegalStateException("shader: " + GLES20.glGetShaderInfoLog(s))
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        return p
    }
}
