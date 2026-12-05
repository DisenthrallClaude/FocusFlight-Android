package com.focusflight.feature.flight.city

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Builds the real-time city as an in-memory GLB from the same layout JSON the Cycles plates were
 * rendered from (assets/cities/<name>.json): land slabs with sea-walls, street blocks, buildings,
 * runway + markings, terminal, piers, containers, bridge decks and the sea. Flat-shaded, one mesh
 * per material, metallic-roughness PBR — loaded by gltfio's ubershaders, so no precompiled
 * Filament materials are needed. Coordinates are converted to glTF's Y-up frame.
 */
object CityGlb {
    private const val TOP = 9.0

    private class Part(val name: String, val color: FloatArray, val rough: Float, val metal: Float) {
        val pos = FloatList(); val nrm = FloatList(); val idx = IntList()
        fun vert(x: Double, y: Double, z: Double, n: DoubleArray): Int {
            val i = pos.size / 3
            pos.add(x.toFloat()); pos.add(z.toFloat()); pos.add((-y).toFloat())
            nrm.add(n[0].toFloat()); nrm.add(n[2].toFloat()); nrm.add((-n[1]).toFloat())
            return i
        }
        fun quad(a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray) {
            val u = doubleArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2]); val v = doubleArrayOf(d[0] - a[0], d[1] - a[1], d[2] - a[2])
            var n = doubleArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
            val l = kotlin.math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).coerceAtLeast(1e-9); n = doubleArrayOf(n[0] / l, n[1] / l, n[2] / l)
            val i0 = vert(a[0], a[1], a[2], n); vert(b[0], b[1], b[2], n); vert(c[0], c[1], c[2], n); vert(d[0], d[1], d[2], n)
            idx.add(i0); idx.add(i0 + 1); idx.add(i0 + 2); idx.add(i0); idx.add(i0 + 2); idx.add(i0 + 3)
        }
        fun box(cx: Double, cy: Double, w: Double, d: Double, h: Double, rotDeg: Double, z0: Double) {
            val a = Math.toRadians(rotDeg); val ca = cos(a); val sa = sin(a)
            val c = Array(4) { k ->
                val lx = if (k == 1 || k == 2) w / 2 else -w / 2; val ly = if (k >= 2) d / 2 else -d / 2
                doubleArrayOf(cx + lx * ca - ly * sa, cy + lx * sa + ly * ca)
            }
            fun p(k: Int, z: Double) = doubleArrayOf(c[k][0], c[k][1], z)
            val z1 = z0 + h
            quad(p(0, z1), p(1, z1), p(2, z1), p(3, z1))
            for (k in 0 until 4) { val k2 = (k + 1) % 4; quad(p(k, z0), p(k2, z0), p(k2, z1), p(k, z1)) }
        }
    }

    class FloatList { var a = FloatArray(4096); var size = 0
        fun add(v: Float) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = v } }
    class IntList { var a = IntArray(4096); var size = 0
        fun add(v: Int) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = v } }

    fun build(layoutJson: String, maxBuildings: Int = 40_000): ByteBuffer {
        val d = JSONObject(layoutJson)
        val land = Part("land", floatArrayOf(0.075f, 0.075f, 0.08f, 1f), 0.9f, 0f)
        val block = Part("blocks", floatArrayOf(0.2f, 0.2f, 0.21f, 1f), 0.85f, 0f)
        val bldg = Part("buildings", floatArrayOf(0.6f, 0.6f, 0.62f, 1f), 0.68f, 0f)
        val glass = Part("glass", floatArrayOf(0.32f, 0.33f, 0.36f, 1f), 0.3f, 0.55f)
        val runway = Part("runway", floatArrayOf(0.05f, 0.05f, 0.055f, 1f), 0.9f, 0f)
        val white = Part("white", floatArrayOf(0.8f, 0.8f, 0.82f, 1f), 0.5f, 0f)
        val pier = Part("piers", floatArrayOf(0.24f, 0.24f, 0.25f, 1f), 0.85f, 0f)
        val sea = Part("sea", floatArrayOf(0.012f, 0.013f, 0.016f, 1f), 0.14f, 0f)
        val parts = listOf(sea, land, block, bldg, glass, runway, white, pier)

        // land: earcut triangles on top + vertical sea-walls
        val lands = d.getJSONArray("lands")
        for (i in 0 until lands.length()) {
            val L = lands.getJSONObject(i)
            val pts = L.getJSONArray("pts"); val tri = L.getJSONArray("tri")
            val n = pts.length()
            val xs = DoubleArray(n) { pts.getJSONArray(it).getDouble(0) }; val ys = DoubleArray(n) { pts.getJSONArray(it).getDouble(1) }
            val up = doubleArrayOf(0.0, 0.0, 1.0)
            val base = land.pos.size / 3
            for (k in 0 until n) land.vert(xs[k], ys[k], TOP, up)
            var t = 0
            while (t + 2 < tri.length()) {
                val a = tri.getInt(t); var b = tri.getInt(t + 1); var c = tri.getInt(t + 2)
                val cr = (xs[b] - xs[a]) * (ys[c] - ys[a]) - (ys[b] - ys[a]) * (xs[c] - xs[a])
                if (cr < 0) { val s = b; b = c; c = s }
                // glTF is CCW-front in its own (Y-up) frame: (x, y) CCW from above stays CCW after the rotation
                land.idx.add(base + a); land.idx.add(base + b); land.idx.add(base + c)
                t += 3
            }
            var area = 0.0
            for (k in 0 until n) { val k2 = (k + 1) % n; area += xs[k] * ys[k2] - xs[k2] * ys[k] }
            for (k in 0 until n) {
                val k2 = (k + 1) % n
                val a0 = doubleArrayOf(xs[k], ys[k], TOP); val b0 = doubleArrayOf(xs[k2], ys[k2], TOP)
                val a1 = doubleArrayOf(xs[k], ys[k], -6.0); val b1 = doubleArrayOf(xs[k2], ys[k2], -6.0)
                if (area > 0) land.quad(a1, b1, b0, a0) else land.quad(b1, a1, a0, b0)
            }
        }
        fun arr(a: JSONArray, i: Int) = a.getJSONArray(i)
        val blocks = d.getJSONArray("blocks")
        for (i in 0 until blocks.length()) { val b = arr(blocks, i); block.box(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), 0.9, b.getDouble(4), TOP) }
        val bl = d.getJSONArray("buildings")
        for (i in 0 until minOf(bl.length(), maxBuildings)) {
            val b = arr(bl, i)
            (if (b.getInt(7) == 1) glass else bldg).box(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), b.getDouble(4), b.getDouble(5), TOP + b.getDouble(6))
        }
        d.optJSONObject("runway")?.let { rw ->
            val cx = rw.getDouble("cx"); val cy = rw.getDouble("cy"); val len = rw.getDouble("len"); val wid = rw.getDouble("wid"); val rot = rw.getDouble("rot")
            val a = Math.toRadians(rot); val dx = cos(a); val dy = sin(a); val nx = -dy; val ny = dx; val side = rw.optInt("side", 1)
            runway.box(cx, cy, len, wid, 0.6, rot, TOP)
            var t = -len / 2 + 400
            while (t < len / 2 - 400) { white.box(cx + dx * t, cy + dy * t, 30.0, 1.0, 0.12, rot, TOP + 0.6); t += 55 }
            runway.box(cx + nx * side * 150, cy + ny * side * 150, len - 200, 24.0, 0.5, rot, TOP)
            runway.box(cx + dx * len * 0.12 + nx * side * 255, cy + dy * len * 0.12 + ny * side * 255, 1000.0, 150.0, 0.5, rot, TOP)
            white.box(cx + dx * len * 0.12 + nx * side * 360, cy + dy * len * 0.12 + ny * side * 360, 760.0, 46.0, 18.0, rot, TOP)
        }
        val piers = d.optJSONArray("piers") ?: JSONArray()
        for (i in 0 until piers.length()) { val p = arr(piers, i); pier.box(p.getDouble(0), p.getDouble(1), p.getDouble(2), p.getDouble(3), TOP + 3.5, p.getDouble(4), -5.5) }
        val cont = d.optJSONArray("containers") ?: JSONArray()
        for (i in 0 until cont.length()) { val c = arr(cont, i); pier.box(c.getDouble(0), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5), TOP - 2.0) }
        val bridges = d.optJSONArray("bridges") ?: JSONArray()
        for (i in 0 until bridges.length()) {
            val br = bridges.getJSONObject(i)
            val a = br.getJSONArray("a"); val b = br.getJSONArray("b")
            val ax = a.getDouble(0); val ay = a.getDouble(1); val bx = b.getDouble(0); val by = b.getDouble(1)
            val n = 24; val clear = br.getDouble("clear"); val w = br.getDouble("width")
            val rot = Math.toDegrees(kotlin.math.atan2(by - ay, bx - ax)); val seg = kotlin.math.hypot(bx - ax, by - ay) / n
            for (k in 0 until n) {
                val tt = (k + 0.5) / n
                val z = TOP + 1 + clear * Math.pow(1 - (2 * tt - 1) * (2 * tt - 1), 0.7)
                white.box(ax + (bx - ax) * tt, ay + (by - ay) * tt, seg * 1.04, w, 3.0, rot, z - 3)
            }
        }
        // signature buildings, approximated with boxes for the real-time path
        val lms = d.optJSONArray("landmarks") ?: JSONArray()
        for (i in 0 until lms.length()) {
            val L = lms.getJSONObject(i)
            val x = L.getDouble("x"); val y = L.getDouble("y"); val h = L.getDouble("h"); val sz = L.getDouble("s"); val r = L.optDouble("rot", 0.0)
            when (L.getString("type")) {
                "spire" -> { var z = TOP; for (k in 0 until 6) { val w = sz * (1 - 0.13 * k); glass.box(x, y, w, w, h * 0.15, r + k * 4, z); z += h * 0.15 }; white.box(x, y, 3.0, 3.0, h * 0.16, 0.0, z) }
                "twist" -> for (k in 0 until 36) glass.box(x, y, sz, sz * 0.82, h / 36 + 0.2, r + k * 2.6, TOP + k * h / 36)
                "blade" -> for (k in 0 until 24) { val f = k / 24.0; glass.box(x + cos(Math.toRadians(r)) * sz * 0.35 * f, y + sin(Math.toRadians(r)) * sz * 0.35 * f, sz * (1 - 0.75 * f), sz * 0.42, h / 24 + 0.2, r, TOP + f * h) }
                "tvtower" -> {
                    white.box(x, y, sz * 2, sz * 2, h * 0.95, 0.0, TOP)
                    for ((zz, rr) in listOf(0.32 to 34.0, 0.68 to 26.0, 0.83 to 12.0)) { glass.box(x, y, rr * 2, rr * 2, rr * 1.4, 45.0, TOP + h * zz - rr * 0.7); glass.box(x, y, rr * 1.4, rr * 1.4, rr * 2, 0.0, TOP + h * zz - rr) }
                }
                "stadium" -> for (k in 0 until 28) {
                    val a = k * 2 * Math.PI / 28
                    val px = sz * cos(a); val py = sz * 0.74 * sin(a); val ra = Math.toRadians(r)
                    white.box(x + px * cos(ra) - py * sin(ra), y + px * sin(ra) + py * cos(ra), sz * 0.26, 46.0, 30.0, Math.toDegrees(a + ra) + 90, TOP)
                }
                "dome" -> for (k in 0 until 5) { val f = k / 5.0; val w = sz * 2 * kotlin.math.sqrt(1 - f * f); glass.box(x, y, w, w, sz * 0.62 / 5, 22.5 * k, TOP + f * sz * 0.62) }
            }
        }
        sea.quad(doubleArrayOf(-60000.0, -60000.0, 0.0), doubleArrayOf(60000.0, -60000.0, 0.0), doubleArrayOf(60000.0, 60000.0, 0.0), doubleArrayOf(-60000.0, 60000.0, 0.0))
        return write(parts.filter { it.idx.size > 0 })
    }

    private fun write(parts: List<Part>): ByteBuffer {
        val bin = ByteArrayOutputStream()
        fun pad4() { while (bin.size() % 4 != 0) bin.write(0) }
        val views = JSONArray(); val accessors = JSONArray(); val meshes = JSONArray(); val nodes = JSONArray(); val mats = JSONArray()
        val tmp = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
        fun putFloats(f: FloatArray, n: Int) { var i = 0; while (i < n) { tmp.clear(); val m = minOf(n - i, tmp.capacity() / 4); for (k in 0 until m) tmp.putFloat(f[i + k]); bin.write(tmp.array(), 0, m * 4); i += m } }
        fun putInts(f: IntArray, n: Int) { var i = 0; while (i < n) { tmp.clear(); val m = minOf(n - i, tmp.capacity() / 4); for (k in 0 until m) tmp.putInt(f[i + k]); bin.write(tmp.array(), 0, m * 4); i += m } }
        for ((pi, p) in parts.withIndex()) {
            val nv = p.pos.size / 3
            val mn = FloatArray(3) { Float.MAX_VALUE }; val mx = FloatArray(3) { -Float.MAX_VALUE }
            for (i in 0 until nv) for (k in 0 until 3) { val v = p.pos.a[i * 3 + k]; if (v < mn[k]) mn[k] = v; if (v > mx[k]) mx[k] = v }
            pad4(); val oPos = bin.size(); putFloats(p.pos.a, p.pos.size)
            pad4(); val oNrm = bin.size(); putFloats(p.nrm.a, p.nrm.size)
            pad4(); val oIdx = bin.size(); putInts(p.idx.a, p.idx.size)
            val v0 = views.length()
            views.put(JSONObject().put("buffer", 0).put("byteOffset", oPos).put("byteLength", p.pos.size * 4).put("target", 34962))
            views.put(JSONObject().put("buffer", 0).put("byteOffset", oNrm).put("byteLength", p.nrm.size * 4).put("target", 34962))
            views.put(JSONObject().put("buffer", 0).put("byteOffset", oIdx).put("byteLength", p.idx.size * 4).put("target", 34963))
            val a0 = accessors.length()
            accessors.put(JSONObject().put("bufferView", v0).put("componentType", 5126).put("count", nv).put("type", "VEC3")
                .put("min", JSONArray(mn.map { it.toDouble() })).put("max", JSONArray(mx.map { it.toDouble() })))
            accessors.put(JSONObject().put("bufferView", v0 + 1).put("componentType", 5126).put("count", nv).put("type", "VEC3"))
            accessors.put(JSONObject().put("bufferView", v0 + 2).put("componentType", 5125).put("count", p.idx.size).put("type", "SCALAR"))
            mats.put(JSONObject().put("name", p.name).put("pbrMetallicRoughness", JSONObject()
                .put("baseColorFactor", JSONArray(p.color.map { it.toDouble() })).put("metallicFactor", p.metal.toDouble()).put("roughnessFactor", p.rough.toDouble())))
            meshes.put(JSONObject().put("name", p.name).put("primitives", JSONArray().put(JSONObject()
                .put("attributes", JSONObject().put("POSITION", a0).put("NORMAL", a0 + 1)).put("indices", a0 + 2).put("material", pi))))
            nodes.put(JSONObject().put("name", p.name).put("mesh", pi))
        }
        pad4()
        val binBytes = bin.toByteArray()
        val gltf = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "FocusFlight CityGlb"))
            .put("scene", 0).put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray((0 until parts.size).toList()))))
            .put("nodes", nodes).put("meshes", meshes).put("materials", mats).put("accessors", accessors).put("bufferViews", views)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binBytes.size)))
        var json = gltf.toString().toByteArray(Charsets.UTF_8)
        val jsonPad = (4 - json.size % 4) % 4
        json = json + ByteArray(jsonPad) { ' '.code.toByte() }
        val total = 12 + 8 + json.size + 8 + binBytes.size
        val out = ByteBuffer.allocateDirect(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67); out.putInt(2); out.putInt(total)
        out.putInt(json.size); out.putInt(0x4E4F534A); out.put(json)
        out.putInt(binBytes.size); out.putInt(0x004E4942); out.put(binBytes)
        out.flip()
        return out
    }
}
