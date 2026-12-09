package com.jondude.lifeos.make

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Column-major 4x4 matrices, the way OpenGL reads them. Plain Kotlin so the tests can check the maths. */
object Mat4 {
    fun identity() = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    fun perspective(fovyDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = (1.0 / tan(fovyDeg * PI / 360.0)).toFloat()
        val m = FloatArray(16)
        m[0] = f / aspect; m[5] = f
        m[10] = (far + near) / (near - far); m[11] = -1f
        m[14] = 2f * far * near / (near - far)
        return m
    }

    fun lookAt(ex: Float, ey: Float, ez: Float, cx: Float, cy: Float, cz: Float, ux: Float, uy: Float, uz: Float): FloatArray {
        var fx = cx - ex; var fy = cy - ey; var fz = cz - ez
        var l = sqrt(fx * fx + fy * fy + fz * fz); fx /= l; fy /= l; fz /= l
        var sx = fy * uz - fz * uy; var sy = fz * ux - fx * uz; var sz = fx * uy - fy * ux
        l = sqrt(sx * sx + sy * sy + sz * sz); sx /= l; sy /= l; sz /= l
        val upx = sy * fz - sz * fy; val upy = sz * fx - sx * fz; val upz = sx * fy - sy * fx
        val m = identity()
        m[0] = sx; m[4] = sy; m[8] = sz
        m[1] = upx; m[5] = upy; m[9] = upz
        m[2] = -fx; m[6] = -fy; m[10] = -fz
        m[12] = -(sx * ex + sy * ey + sz * ez)
        m[13] = -(upx * ex + upy * ey + upz * ez)
        m[14] = fx * ex + fy * ey + fz * ez
        return m
    }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0..3) for (rr in 0..3) {
            var s = 0f
            for (k in 0..3) s += a[k * 4 + rr] * b[c * 4 + k]
            r[c * 4 + rr] = s
        }
        return r
    }

    fun transform(m: FloatArray, x: Float, y: Float, z: Float, w: Float = 1f) = floatArrayOf(
        m[0] * x + m[4] * y + m[8] * z + m[12] * w,
        m[1] * x + m[5] * y + m[9] * z + m[13] * w,
        m[2] * x + m[6] * y + m[10] * z + m[14] * w,
        m[3] * x + m[7] * y + m[11] * z + m[15] * w,
    )

    fun invert(m: FloatArray): FloatArray {
        val inv = FloatArray(16)
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]
        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]
        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]
        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]
        var det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (det == 0f) return identity()
        det = 1f / det
        for (i in 0..15) inv[i] *= det
        return inv
    }
}

/**
 * An orbit camera for model space, Z up. Both the GL renderer and the Compose overlay (labels, measurements,
 * picking) read the same matrices from here, so what you tap is what you see.
 */
class OrbitCamera {
    var tx = 0f; var ty = 0f; var tz = 0f
    /** Degrees around Z, and up from the ground. */
    var yaw = -55f; var pitch = 24f
    var dist = 100f
    var fov = 38f
    var width = 1f; var height = 1f
    var radius = 50f

    fun fit(mesh: Mesh) {
        val c = mesh.center
        tx = c[0]; ty = c[1]; tz = c[2]
        radius = mesh.radius
        // Fit the narrower of the two directions, so a tall phone screen still shows the whole width.
        val halfV = (fov / 2) * PI.toFloat() / 180f
        val aspect = if (height > 1f) width / height else 1f
        val halfH = kotlin.math.atan(kotlin.math.tan(halfV) * aspect)
        dist = radius / sin(minOf(halfV, halfH)) * 1.12f
        yaw = -55f; pitch = 24f
    }

    fun eye(): FloatArray {
        val y = yaw * PI.toFloat() / 180f; val p = pitch * PI.toFloat() / 180f
        return floatArrayOf(tx + dist * cos(p) * cos(y), ty + dist * cos(p) * sin(y), tz + dist * sin(p))
    }

    fun view(): FloatArray { val e = eye(); return Mat4.lookAt(e[0], e[1], e[2], tx, ty, tz, 0f, 0f, 1f) }
    fun proj(): FloatArray = Mat4.perspective(fov, width / height, maxOf(dist - radius * 3f, dist * 0.01f), dist + radius * 6f)
    fun viewProj(): FloatArray = Mat4.mul(proj(), view())

    fun orbit(dxPx: Float, dyPx: Float) {
        yaw -= dxPx * 0.35f
        pitch = (pitch + dyPx * 0.35f).coerceIn(-89f, 89f)
    }

    fun pan(dxPx: Float, dyPx: Float) {
        val v = view()
        val perPx = 2f * dist * tan(fov / 2f * PI.toFloat() / 180f) / height
        // Camera right is the first row of the view matrix, camera up the second.
        tx += (-v[0] * dxPx + v[1] * dyPx) * perPx
        ty += (-v[4] * dxPx + v[5] * dyPx) * perPx
        tz += (-v[8] * dxPx + v[9] * dyPx) * perPx
    }

    fun zoom(factor: Float) { dist = (dist / factor).coerceIn(radius * 0.05f, radius * 40f) }

    /** Snaps to a standard view: front, side, top, or the 3/4 view. */
    fun preset(name: String) {
        when (name) {
            "front" -> { yaw = -90f; pitch = 0f }
            "side" -> { yaw = 0f; pitch = 0f }
            "top" -> { yaw = -90f; pitch = 89f }
            else -> { yaw = -55f; pitch = 24f }
        }
    }

    /** Where a model point lands on screen, in pixels, or null if it's behind the camera. */
    fun project(x: Float, y: Float, z: Float, vp: FloatArray = viewProj()): FloatArray? {
        val c = Mat4.transform(vp, x, y, z)
        if (c[3] <= 1e-6f) return null
        return floatArrayOf((c[0] / c[3] * 0.5f + 0.5f) * width, (1f - (c[1] / c[3] * 0.5f + 0.5f)) * height, c[2] / c[3])
    }

    /** The ray from the eye through a screen pixel: origin xyz then direction xyz. */
    fun ray(px: Float, py: Float): FloatArray {
        val inv = Mat4.invert(viewProj())
        val nx = px / width * 2f - 1f; val ny = 1f - py / height * 2f
        val a = Mat4.transform(inv, nx, ny, -1f); val b = Mat4.transform(inv, nx, ny, 1f)
        val ax = a[0] / a[3]; val ay = a[1] / a[3]; val az = a[2] / a[3]
        var dx = b[0] / b[3] - ax; var dy = b[1] / b[3] - ay; var dz = b[2] / b[3] - az
        val l = sqrt(dx * dx + dy * dy + dz * dz); dx /= l; dy /= l; dz /= l
        return floatArrayOf(ax, ay, az, dx, dy, dz)
    }
}

/** Lengths in the model's own unit, with the other system alongside. */
object Units {
    private fun toMm(u: String) = when (u) { "cm" -> 10.0; "m" -> 1000.0; "in" -> 25.4; "ft" -> 304.8; else -> 1.0 }

    fun fmt(v: Double, digits: Int = 1): String {
        val s = "%,.${digits}f".format(java.util.Locale.US, v)
        return if (digits > 0) s.trimEnd('0').trimEnd('.') else s
    }

    /** "123.4 mm · 4.86 in" */
    fun length(value: Double, units: String): String {
        val mm = value * toMm(units)
        val metric = units in setOf("mm", "cm", "m")
        val main = "${fmt(value, if (units == "m") 3 else if (units == "mm") 1 else 2)} $units"
        val other = if (metric) {
            val inches = mm / 25.4
            if (inches >= 36) "${fmt(inches / 12, 2)} ft" else "${fmt(inches, 2)} in"
        } else {
            if (mm >= 1000) "${fmt(mm / 1000, 3)} m" else "${fmt(mm, 1)} mm"
        }
        return "$main · $other"
    }

    fun short(value: Double, units: String) = "${fmt(value, if (units == "m") 3 else if (units == "mm") 0 else 1)}"
}
