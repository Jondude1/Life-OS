package com.jondude.lifeos.make

import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One part of a model as triangles: 9 floats of position and 9 of normal per triangle, already placed. */
class MeshPart(val name: String, val color: Int, val pos: FloatArray, val nor: FloatArray) {
    val triCount get() = pos.size / 9
}

class Mesh(val parts: List<MeshPart>) {
    val min = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
    val max = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    init {
        parts.forEach { p ->
            var i = 0
            while (i < p.pos.size) {
                for (k in 0..2) { val v = p.pos[i + k]; if (v < min[k]) min[k] = v; if (v > max[k]) max[k] = v }
                i += 3
            }
        }
        if (parts.all { it.pos.isEmpty() }) for (k in 0..2) { min[k] = 0f; max[k] = 0f }
    }
    val triCount get() = parts.sumOf { it.triCount }
    fun size(axis: Int) = max[axis] - min[axis]
    val center get() = floatArrayOf((min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2)
    val radius: Float get() {
        val dx = size(0); val dy = size(1); val dz = size(2)
        return max(sqrt(dx * dx + dy * dy + dz * dz) / 2, 1e-3f)
    }
}

/** A cutting plane: the part of the model where dot(n, p) + d > 0 is cut away. */
data class Clip(val nx: Float, val ny: Float, val nz: Float, val d: Float) {
    fun cuts(x: Float, y: Float, z: Float) = nx * x + ny * y + nz * z + d > 0f
}

data class Hit(val x: Float, val y: Float, val z: Float, val part: Int, val tri: Int, val t: Float)

/** Builds triangles for each shape, reads and writes STL and OBJ, and picks the point under a finger. */
object Geo {
    private class Tris {
        val p = ArrayList<Float>(1024)
        val n = ArrayList<Float>(1024)
        fun v(a: DoubleArray, na: DoubleArray) {
            p += a[0].toFloat(); p += a[1].toFloat(); p += a[2].toFloat()
            n += na[0].toFloat(); n += na[1].toFloat(); n += na[2].toFloat()
        }
        fun tri(a: DoubleArray, b: DoubleArray, c: DoubleArray, na: DoubleArray, nb: DoubleArray, nc: DoubleArray) { v(a, na); v(b, nb); v(c, nc) }
        fun flat(a: DoubleArray, b: DoubleArray, c: DoubleArray) { val nn = normal(a, b, c); tri(a, b, c, nn, nn, nn) }
        /** A flat face of a convex solid, turned to face away from [centre] whichever way the points were listed. */
        fun face(centre: DoubleArray, vararg pts: DoubleArray) {
            var nn = normal(pts[0], pts[1], pts[2])
            val fc = DoubleArray(3) { k -> pts.sumOf { it[k] } / pts.size }
            val list = if (dot(nn, sub(fc, centre)) < 0) { nn = neg(nn); pts.reversed() } else pts.toList()
            for (i in 1 until list.size - 1) tri(list[0], list[i], list[i + 1], nn, nn, nn)
        }
    }

    fun build(spec: ModelSpec, meshDir: File? = null): Mesh {
        val parts = mutableListOf<MeshPart>()
        if (spec.meshFile.isNotBlank() && meshDir != null) {
            val f = File(meshDir, spec.meshFile)
            if (f.exists()) parts += f.inputStream().use { readMesh(it, f.name, spec.meshFile.substringBeforeLast('.')) }
        }
        spec.parts.forEach { parts += part(it) }
        return Mesh(parts)
    }

    fun part(s: PartSpec): MeshPart {
        val t = Tris()
        val z = s.size.map { abs(it) }
        fun sz(i: Int, def: Double) = z.getOrNull(i)?.takeIf { it > 0 } ?: def
        when (s.shape) {
            "cylinder" -> { val d = sz(0, 10.0); lathe(t, d / 2, d / 2, sz(1, d), 48) }
            "cone" -> { val d = sz(0, 10.0); lathe(t, d / 2, (z.getOrNull(1) ?: 0.0) / 2, sz(2, d), 48) }
            "tube" -> { val d = sz(0, 10.0); tube(t, d / 2, min(sz(1, d * 0.8), d * 0.999) / 2, sz(2, d), 48) }
            "sphere" -> sphere(t, sz(0, 10.0) / 2, 24, 48)
            "torus" -> { val d = sz(0, 40.0); torus(t, d / 2, sz(1, d / 4) / 2, 48, 24) }
            "wedge" -> wedge(t, sz(0, 10.0) / 2, sz(1, z.getOrNull(0) ?: 10.0) / 2, sz(2, z.getOrNull(0) ?: 10.0) / 2)
            "extrude" -> extrude(t, s.points, sz(0, 10.0))
            "mesh" -> mesh(t, s.vertices, s.faces)
            else -> box(t, sz(0, 10.0) / 2, sz(1, z.getOrNull(0) ?: 10.0) / 2, sz(2, z.getOrNull(0) ?: 10.0) / 2)
        }
        val r = rotation(s.rot.getOrElse(0) { 0.0 }, s.rot.getOrElse(1) { 0.0 }, s.rot.getOrElse(2) { 0.0 })
        val pos = FloatArray(t.p.size)
        val nor = FloatArray(t.n.size)
        val ox = s.pos.getOrElse(0) { 0.0 }; val oy = s.pos.getOrElse(1) { 0.0 }; val oz = s.pos.getOrElse(2) { 0.0 }
        var i = 0
        while (i < t.p.size) {
            val x = t.p[i].toDouble(); val y = t.p[i + 1].toDouble(); val zz = t.p[i + 2].toDouble()
            pos[i] = (r[0] * x + r[1] * y + r[2] * zz + ox).toFloat()
            pos[i + 1] = (r[3] * x + r[4] * y + r[5] * zz + oy).toFloat()
            pos[i + 2] = (r[6] * x + r[7] * y + r[8] * zz + oz).toFloat()
            val nx = t.n[i].toDouble(); val ny = t.n[i + 1].toDouble(); val nz = t.n[i + 2].toDouble()
            nor[i] = (r[0] * nx + r[1] * ny + r[2] * nz).toFloat()
            nor[i + 1] = (r[3] * nx + r[4] * ny + r[5] * nz).toFloat()
            nor[i + 2] = (r[6] * nx + r[7] * ny + r[8] * nz).toFloat()
            i += 3
        }
        return MeshPart(s.name, s.color ?: 0xB8C4CE, pos, nor)
    }

    /** Row-major 3x3 for rotating about X, then Y, then Z (degrees). */
    fun rotation(rx: Double, ry: Double, rz: Double): DoubleArray {
        val a = rx * PI / 180; val b = ry * PI / 180; val c = rz * PI / 180
        val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b); val cc = cos(c); val sc = sin(c)
        // Rz * Ry * Rx
        return doubleArrayOf(
            cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa,
            sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa,
            -sb, cb * sa, cb * ca,
        )
    }

    private fun box(t: Tris, hx: Double, hy: Double, hz: Double) {
        val o = doubleArrayOf(0.0, 0.0, 0.0)
        fun p(x: Int, y: Int, z: Int) = doubleArrayOf(hx * x, hy * y, hz * z)
        t.face(o, p(1, -1, -1), p(1, 1, -1), p(1, 1, 1), p(1, -1, 1))
        t.face(o, p(-1, -1, -1), p(-1, 1, -1), p(-1, 1, 1), p(-1, -1, 1))
        t.face(o, p(-1, 1, -1), p(1, 1, -1), p(1, 1, 1), p(-1, 1, 1))
        t.face(o, p(-1, -1, -1), p(1, -1, -1), p(1, -1, 1), p(-1, -1, 1))
        t.face(o, p(-1, -1, 1), p(1, -1, 1), p(1, 1, 1), p(-1, 1, 1))
        t.face(o, p(-1, -1, -1), p(1, -1, -1), p(1, 1, -1), p(-1, 1, -1))
    }

    private fun wedge(t: Tris, hx: Double, hy: Double, hz: Double) {
        val c = doubleArrayOf(-hx / 3, 0.0, -hz / 3)
        val a0 = doubleArrayOf(-hx, -hy, -hz); val b0 = doubleArrayOf(hx, -hy, -hz); val c0 = doubleArrayOf(-hx, -hy, hz)
        val a1 = doubleArrayOf(-hx, hy, -hz); val b1 = doubleArrayOf(hx, hy, -hz); val c1 = doubleArrayOf(-hx, hy, hz)
        t.face(c, a0, b0, c0); t.face(c, a1, b1, c1)
        t.face(c, a0, b0, b1, a1); t.face(c, a0, c0, c1, a1); t.face(c, b0, c0, c1, b1)
    }

    /** Cylinders and cones: a ring at the bottom and one at the top, joined, with caps. */
    private fun lathe(t: Tris, r0: Double, r1: Double, h: Double, seg: Int) {
        val hz = h / 2
        val slope = r0 - r1
        for (i in 0 until seg) {
            val a0 = 2 * PI * i / seg; val a1 = 2 * PI * (i + 1) / seg
            val b0 = doubleArrayOf(r0 * cos(a0), r0 * sin(a0), -hz); val b1 = doubleArrayOf(r0 * cos(a1), r0 * sin(a1), -hz)
            val t0 = doubleArrayOf(r1 * cos(a0), r1 * sin(a0), hz); val t1 = doubleArrayOf(r1 * cos(a1), r1 * sin(a1), hz)
            val n0 = norm(doubleArrayOf(cos(a0) * h, sin(a0) * h, slope)); val n1 = norm(doubleArrayOf(cos(a1) * h, sin(a1) * h, slope))
            if (r0 > 0) t.tri(b0, b1, t1, n0, n1, n1)
            if (r1 > 0) t.tri(b0, t1, t0, n0, n1, n0)
            val up = doubleArrayOf(0.0, 0.0, 1.0); val down = doubleArrayOf(0.0, 0.0, -1.0)
            if (r1 > 0) t.tri(doubleArrayOf(0.0, 0.0, hz), t0, t1, up, up, up)
            if (r0 > 0) t.tri(doubleArrayOf(0.0, 0.0, -hz), b1, b0, down, down, down)
        }
    }

    private fun tube(t: Tris, ro: Double, ri: Double, h: Double, seg: Int) {
        val hz = h / 2
        val up = doubleArrayOf(0.0, 0.0, 1.0); val down = doubleArrayOf(0.0, 0.0, -1.0)
        for (i in 0 until seg) {
            val a0 = 2 * PI * i / seg; val a1 = 2 * PI * (i + 1) / seg
            fun p(r: Double, a: Double, z: Double) = doubleArrayOf(r * cos(a), r * sin(a), z)
            val n0 = doubleArrayOf(cos(a0), sin(a0), 0.0); val n1 = doubleArrayOf(cos(a1), sin(a1), 0.0)
            // outside
            t.tri(p(ro, a0, -hz), p(ro, a1, -hz), p(ro, a1, hz), n0, n1, n1)
            t.tri(p(ro, a0, -hz), p(ro, a1, hz), p(ro, a0, hz), n0, n1, n0)
            // inside, facing the hole
            val m0 = neg(n0); val m1 = neg(n1)
            t.tri(p(ri, a0, -hz), p(ri, a1, hz), p(ri, a1, -hz), m0, m1, m1)
            t.tri(p(ri, a0, -hz), p(ri, a0, hz), p(ri, a1, hz), m0, m0, m1)
            // top and bottom rings
            t.tri(p(ro, a0, hz), p(ro, a1, hz), p(ri, a1, hz), up, up, up)
            t.tri(p(ro, a0, hz), p(ri, a1, hz), p(ri, a0, hz), up, up, up)
            t.tri(p(ro, a0, -hz), p(ri, a1, -hz), p(ro, a1, -hz), down, down, down)
            t.tri(p(ro, a0, -hz), p(ri, a0, -hz), p(ri, a1, -hz), down, down, down)
        }
    }

    private fun sphere(t: Tris, r: Double, lat: Int, lon: Int) {
        fun n(j: Int, i: Int): DoubleArray {
            val th = PI * j / lat; val ph = 2 * PI * i / lon
            return doubleArrayOf(sin(th) * cos(ph), sin(th) * sin(ph), cos(th))
        }
        fun p(v: DoubleArray) = doubleArrayOf(v[0] * r, v[1] * r, v[2] * r)
        for (j in 0 until lat) for (i in 0 until lon) {
            val a = n(j, i); val b = n(j + 1, i); val c = n(j + 1, i + 1); val d = n(j, i + 1)
            if (j != lat - 1) t.tri(p(a), p(b), p(c), a, b, c)
            if (j != 0) t.tri(p(a), p(c), p(d), a, c, d)
        }
    }

    private fun torus(t: Tris, big: Double, small: Double, su: Int, sv: Int) {
        fun n(u: Int, v: Int): DoubleArray {
            val a = 2 * PI * u / su; val b = 2 * PI * v / sv
            return doubleArrayOf(cos(b) * cos(a), cos(b) * sin(a), sin(b))
        }
        fun p(u: Int, v: Int): DoubleArray {
            val a = 2 * PI * u / su; val b = 2 * PI * v / sv
            return doubleArrayOf((big + small * cos(b)) * cos(a), (big + small * cos(b)) * sin(a), small * sin(b))
        }
        for (u in 0 until su) for (v in 0 until sv) {
            t.tri(p(u, v), p(u + 1, v), p(u + 1, v + 1), n(u, v), n(u + 1, v), n(u + 1, v + 1))
            t.tri(p(u, v), p(u + 1, v + 1), p(u, v + 1), n(u, v), n(u + 1, v + 1), n(u, v + 1))
        }
    }

    private fun extrude(t: Tris, pts0: List<Pair<Double, Double>>, h: Double) {
        var pts = pts0.distinct()
        if (pts.size > 3 && pts.first() == pts.last()) pts = pts.dropLast(1)
        if (area(pts) < 0) pts = pts.reversed()
        val hz = h / 2
        val up = doubleArrayOf(0.0, 0.0, 1.0); val down = doubleArrayOf(0.0, 0.0, -1.0)
        for ((a, b, c) in earClip(pts)) {
            fun top(i: Int) = doubleArrayOf(pts[i].first, pts[i].second, hz)
            fun bot(i: Int) = doubleArrayOf(pts[i].first, pts[i].second, -hz)
            t.tri(top(a), top(b), top(c), up, up, up)
            t.tri(bot(a), bot(c), bot(b), down, down, down)
        }
        for (i in pts.indices) {
            val (x0, y0) = pts[i]; val (x1, y1) = pts[(i + 1) % pts.size]
            val nn = norm(doubleArrayOf(y1 - y0, -(x1 - x0), 0.0))
            val b0 = doubleArrayOf(x0, y0, -hz); val b1 = doubleArrayOf(x1, y1, -hz)
            val t0 = doubleArrayOf(x0, y0, hz); val t1 = doubleArrayOf(x1, y1, hz)
            t.tri(b0, b1, t1, nn, nn, nn); t.tri(b0, t1, t0, nn, nn, nn)
        }
    }

    private fun mesh(t: Tris, v: List<DoubleArray>, faces: List<IntArray>) {
        for (f in faces) {
            if (f.size < 3 || f.any { it !in v.indices }) continue
            for (i in 1 until f.size - 1) t.flat(v[f[0]], v[f[i]], v[f[i + 1]])
        }
    }

    fun area(p: List<Pair<Double, Double>>): Double {
        var a = 0.0
        for (i in p.indices) { val (x0, y0) = p[i]; val (x1, y1) = p[(i + 1) % p.size]; a += x0 * y1 - x1 * y0 }
        return a / 2
    }

    /** Triangulates a simple counter-clockwise polygon, concave ones included. */
    fun earClip(p: List<Pair<Double, Double>>): List<Triple<Int, Int, Int>> {
        val out = mutableListOf<Triple<Int, Int, Int>>()
        val idx = p.indices.toMutableList()
        fun cross(o: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>) =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
        fun inside(pt: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>, c: Pair<Double, Double>) =
            cross(a, b, pt) >= 0 && cross(b, c, pt) >= 0 && cross(c, a, pt) >= 0
        var guard = 0
        while (idx.size > 3 && guard++ < 10_000) {
            var clipped = false
            for (k in idx.indices) {
                val i0 = idx[(k + idx.size - 1) % idx.size]; val i1 = idx[k]; val i2 = idx[(k + 1) % idx.size]
                if (cross(p[i0], p[i1], p[i2]) <= 0) continue
                if (idx.any { it != i0 && it != i1 && it != i2 && inside(p[it], p[i0], p[i1], p[i2]) }) continue
                out += Triple(i0, i1, i2); idx.removeAt(k); clipped = true; break
            }
            if (!clipped) break
        }
        // Whatever is left (degenerate or self-touching outlines) goes in as a fan, so nothing is silently dropped.
        for (k in 1 until idx.size - 1) out += Triple(idx[0], idx[k], idx[k + 1])
        return out
    }

    // ---------- Picking ----------

    /** The nearest point where the ray from (ox,oy,oz) along (dx,dy,dz) meets a visible, uncut triangle. */
    fun pick(mesh: Mesh, hidden: Set<Int>, ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, clip: Clip? = null): Hit? {
        var best: Hit? = null
        mesh.parts.forEachIndexed { pi, part ->
            if (pi in hidden) return@forEachIndexed
            val p = part.pos
            var i = 0
            while (i < p.size) {
                val t = rayTri(ox, oy, oz, dx, dy, dz, p, i)
                if (t > 1e-6f && (best == null || t < best!!.t)) {
                    val hx = ox + dx * t; val hy = oy + dy * t; val hz = oz + dz * t
                    if (clip == null || !clip.cuts(hx, hy, hz)) best = Hit(hx, hy, hz, pi, i / 9, t)
                }
                i += 9
            }
        }
        return best
    }

    /** Möller–Trumbore. Returns the distance along the ray, or -1 for a miss. Both sides count. */
    fun rayTri(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float, p: FloatArray, i: Int): Float {
        val e1x = p[i + 3] - p[i]; val e1y = p[i + 4] - p[i + 1]; val e1z = p[i + 5] - p[i + 2]
        val e2x = p[i + 6] - p[i]; val e2y = p[i + 7] - p[i + 1]; val e2z = p[i + 8] - p[i + 2]
        val hx = dy * e2z - dz * e2y; val hy = dz * e2x - dx * e2z; val hz = dx * e2y - dy * e2x
        val a = e1x * hx + e1y * hy + e1z * hz
        if (abs(a) < 1e-12f) return -1f
        val f = 1f / a
        val sx = ox - p[i]; val sy = oy - p[i + 1]; val sz = oz - p[i + 2]
        val u = f * (sx * hx + sy * hy + sz * hz)
        if (u < 0f || u > 1f) return -1f
        val qx = sy * e1z - sz * e1y; val qy = sz * e1x - sx * e1z; val qz = sx * e1y - sy * e1x
        val v = f * (dx * qx + dy * qy + dz * qz)
        if (v < 0f || u + v > 1f) return -1f
        return f * (e2x * qx + e2y * qy + e2z * qz)
    }

    // ---------- STL and OBJ ----------

    fun writeStl(mesh: Mesh, hidden: Set<Int> = emptySet()): ByteArray {
        val parts = mesh.parts.filterIndexed { i, _ -> i !in hidden }
        val n = parts.sumOf { it.triCount }
        val buf = ByteBuffer.allocate(84 + 50 * n).order(ByteOrder.LITTLE_ENDIAN)
        val header = "Life OS model".toByteArray()
        buf.put(header); buf.put(ByteArray(80 - header.size)); buf.putInt(n)
        parts.forEach { part ->
            val p = part.pos
            var i = 0
            while (i < p.size) {
                val nn = normal(doubleArrayOf(p[i].toDouble(), p[i + 1].toDouble(), p[i + 2].toDouble()),
                    doubleArrayOf(p[i + 3].toDouble(), p[i + 4].toDouble(), p[i + 5].toDouble()),
                    doubleArrayOf(p[i + 6].toDouble(), p[i + 7].toDouble(), p[i + 8].toDouble()))
                buf.putFloat(nn[0].toFloat()); buf.putFloat(nn[1].toFloat()); buf.putFloat(nn[2].toFloat())
                for (k in 0 until 9) buf.putFloat(p[i + k])
                buf.putShort(0)
                i += 9
            }
        }
        return buf.array()
    }

    /** Reads STL (binary or ASCII) or OBJ, by looking at the bytes, into one part. */
    fun readMesh(input: InputStream, fileName: String, partName: String): MeshPart {
        val bytes = input.readBytes()
        val lower = fileName.lowercase()
        val tris = when {
            lower.endsWith(".obj") -> readObj(String(bytes))
            isBinaryStl(bytes) -> readBinaryStl(bytes)
            else -> readAsciiStl(String(bytes))
        }
        if (tris.isEmpty()) throw SpecError("no triangles found in $fileName")
        val nor = FloatArray(tris.size)
        var i = 0
        while (i < tris.size) {
            val nn = normal(doubleArrayOf(tris[i].toDouble(), tris[i + 1].toDouble(), tris[i + 2].toDouble()),
                doubleArrayOf(tris[i + 3].toDouble(), tris[i + 4].toDouble(), tris[i + 5].toDouble()),
                doubleArrayOf(tris[i + 6].toDouble(), tris[i + 7].toDouble(), tris[i + 8].toDouble()))
            for (k in 0..2) { nor[i + k * 3] = nn[0].toFloat(); nor[i + k * 3 + 1] = nn[1].toFloat(); nor[i + k * 3 + 2] = nn[2].toFloat() }
            i += 9
        }
        return MeshPart(partName, 0xB8C4CE, tris, nor)
    }

    private fun isBinaryStl(b: ByteArray): Boolean {
        if (b.size < 84) return false
        val n = ByteBuffer.wrap(b, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        return 84 + 50 * n == b.size.toLong()
    }

    private fun readBinaryStl(b: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val n = buf.getInt(80)
        val out = FloatArray(n * 9)
        var off = 84
        for (t in 0 until n) {
            off += 12
            for (k in 0 until 9) { out[t * 9 + k] = buf.getFloat(off); off += 4 }
            off += 2
        }
        return out
    }

    private fun readAsciiStl(s: String): FloatArray {
        val out = ArrayList<Float>()
        Regex("vertex\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)").findAll(s).forEach { m ->
            m.groupValues.drop(1).forEach { out += (it.toFloatOrNull() ?: 0f) }
        }
        val whole = out.size / 9 * 9
        return FloatArray(whole) { out[it] }
    }

    private fun readObj(s: String): FloatArray {
        val v = ArrayList<FloatArray>()
        val out = ArrayList<Float>()
        for (line in s.lineSequence()) {
            val t = line.trim().split(Regex("\\s+"))
            when (t.firstOrNull()) {
                "v" -> if (t.size >= 4) v += floatArrayOf(t[1].toFloatOrNull() ?: 0f, t[2].toFloatOrNull() ?: 0f, t[3].toFloatOrNull() ?: 0f)
                "f" -> {
                    val idx = t.drop(1).mapNotNull { tok ->
                        tok.substringBefore('/').toIntOrNull()?.let { i -> if (i < 0) v.size + i else i - 1 }
                    }.filter { it in v.indices }
                    for (k in 1 until idx.size - 1) for (j in intArrayOf(idx[0], idx[k], idx[k + 1])) v[j].forEach { out += it }
                }
            }
        }
        return out.toFloatArray()
    }

    // ---------- Vector bits ----------

    fun sub(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
    fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    fun neg(a: DoubleArray) = doubleArrayOf(-a[0], -a[1], -a[2])
    fun norm(a: DoubleArray): DoubleArray {
        val l = sqrt(dot(a, a))
        return if (l < 1e-12) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(a[0] / l, a[1] / l, a[2] / l)
    }
    fun normal(a: DoubleArray, b: DoubleArray, c: DoubleArray): DoubleArray {
        val u = sub(b, a); val w = sub(c, a)
        return norm(doubleArrayOf(u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]))
    }
}
