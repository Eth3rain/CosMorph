package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.CollarType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val turn = 2f * PI.toFloat()

internal fun ramp(value: Float, low: Float, high: Float): Float {
    val t = ((value - low) / (high - low)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal operator fun Vec3.plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
internal operator fun Vec3.minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
internal operator fun Vec3.times(scale: Float) = Vec3(x * scale, y * scale, z * scale)
internal fun Vec3.dot(other: Vec3) = x * other.x + y * other.y + z * other.z
internal fun Vec3.cross(other: Vec3) = Vec3(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
internal fun Vec3.unit() = this * (1f / sqrt(dot(this)))

internal data class SleeveCut(val shoulder: Vec3, val axis: Vec3, val join: Float, val end: Float) {
    fun distance(x: Float, y: Float, z: Float) =
        (x - shoulder.x) * axis.x + (y - shoulder.y) * axis.y + (z - shoulder.z) * axis.z
}

/** 各细节以衣身实际裁口或表面定位，随量体与版型共同重建。 */
internal object SomaShirtTrim {
    fun fit(
        shell: List<SurfaceMesh>,
        style: SomaStyle,
        height: Float,
        hem: Float,
    ): List<SomaPart> = buildList {
        val fabricEdge = tone(style.color, 1.10f, 2f)
        val stitching = tone(style.color, .77f, 2f)
        val front = SurfaceDepth(shell)
        val top = front.top(0f) - .52f
        val bottom = hem + .48f
        if (top <= bottom + 4f) return@buildList
        val placket = grid(36, 5) { v, u ->
            front.point((u - .5f) * 2.85f, bottom + v * (top - bottom), .21f)
        }
        add(SomaPart(placket, fabricEdge, true, "Placket"))
        for (side in listOf(-1f, 1f)) {
            val edge = grid(36, 2) { v, u ->
                front.point(side * 1.16f + .085f * u, bottom + v * (top - bottom), .285f)
            }
            add(SomaPart(edge, stitching, true, "Placket topstitch"))
            if (style.collar == CollarType.TURNDOWN) {
                val fold = grid(32, 26) { v, u ->
                    // 弧形领折线和外侧尖角独立放样，前片支撑下的翻领。
                    val x = side * height * ((.003f+.038f*u)*(1f-v)+(.023f+.043f*u)*v)
                    val y = top + height*((-.002f+.021f*u)*(1f-v) - (.053f-.044f*u)*v)
                    val support = front.at(x,y,1f)
                    val roll = .35f + .72f*sin(v*PI.toFloat())
                    val z = if (support.isFinite()) support else front.at(x,top-1f,1f)
                    Vec3(x,y,z + roll)
                }
                add(SomaPart(fold, fabricEdge, true, "Collar leaf"))
            }
        }

        fun pocketPoint(v: Float, u: Float, lift: Float): Vec3? {
            val taper = 1f - .18f * (1f - ramp(v, 0f, .24f))
            val x = height * (.062f + (u - .5f) * .057f * taper)
            val y = height * (.667f + v * .063f + .012f * (1f - v) * abs(2f * u - 1f))
            return front.point(x, y, lift)
        }
        val pocket = grid(20, 18) { v, u -> pocketPoint(v, u, .28f) }
        add(SomaPart(pocket, tone(style.color, 1.03f, 2f), true, "Chest pocket", roughness = .93f, woven = style.fabric.woven))
        val edges = listOf(
            grid(20, 2) { v, w -> pocketPoint(v * .97f + .02f, .033f + .012f * w, .40f) },
            grid(20, 2) { v, w -> pocketPoint(v * .97f + .02f, .954f + .012f * w, .40f) },
            grid(2, 20) { v, u -> pocketPoint(.028f + .014f * v, .035f + .929f * u, .40f) },
            grid(2, 20) { v, u -> pocketPoint(.926f + .021f * v, .035f + .929f * u, .42f) },
        )
        add(SomaPart(combine(edges), stitching, true, "Pocket topstitch", roughness = .93f))
        val darts = listOf(-1f,1f).map { side ->
            grid(44,2) { t,u ->
                val y = height*(.535f+.154f*t)
                val x = side*height*(.045f+.007f*(2*t-1)*(2*t-1)) + .12f*u*sin(3.14159f*t)
                if (y <= bottom || y >= top) null else front.point(x,y,.115f)
            }
        }
        add(SomaPart(combine(darts),tone(style.color,.88f,0f),true,"Waist darts"))
        val count = ((top - bottom) / 8f).toInt().coerceIn(3, 9)
        val buttons = (0 until count).mapNotNull { i ->
            val y = top - 4.7f - i * (top - bottom - 7.2f) / (count - 1)
            front.point(0f, y, .27f)
        }
        val body = buttons.map { button(it, .50f, .23f) }
        val holes = buttons.flatMap { center ->
            listOf(-.135f, .135f).map { dx -> button(center + Vec3(dx, 0f, .231f), .060f, .011f) }
        }
        add(SomaPart(combine(body), 0xFFE8E1CF, true, "Buttons"))
        add(SomaPart(combine(holes), 0xFF766753, true, "Button holes"))
    }

    private fun button(center: Vec3, radius: Float, height: Float): SurfaceMesh =
        grid(4, 16, wrap = true) { t, angle ->
            val r = when {
                t < .22f -> radius * .86f
                t < .55f -> radius
                t < .88f -> radius * .72f
                else -> radius * .025f
            }
            val a = angle * turn
            center + Vec3(r * cos(a), r * sin(a), minOf(1f, t * 2.1f) * height)
        }

    fun tone(color: Long, factor: Float, light: Float): Long {
        var result = 0xFF000000L
        for (shift in listOf(16, 8, 0)) {
            val channel = (((color shr shift) and 255L).toFloat() * factor + light).toLong().coerceIn(0L, 255L)
            result = result or (channel shl shift)
        }
        return result
    }
}

/** 直接在衣片三角形上取前表面，细节可随胸围、腰围和衣长移动。 */
internal class SurfaceDepth(private val pieces: List<SurfaceMesh>) {
    private data class Triangle(val p: FloatArray, val a: Int, val b: Int, val c: Int)
    private val byHeight = HashMap<Int, MutableList<Triangle>>()

    init {
        for ((p, faces) in pieces) {
            for (i in faces.indices step 3) {
                val a = 3 * faces[i]
                val b = 3 * faces[i + 1]
                val c = 3 * faces[i + 2]
                val low = minOf(p[a + 1], p[b + 1], p[c + 1])
                val high = maxOf(p[a + 1], p[b + 1], p[c + 1])
                val triangle = Triangle(p, a, b, c)
                for (row in (low / 3f).toInt()..(high / 3f).toInt()) {
                    byHeight.getOrPut(row) { ArrayList() }.add(triangle)
                }
            }
        }
    }

    fun top(x: Float): Float {
        var best = Float.NEGATIVE_INFINITY
        for ((points, faces) in pieces) {
            for (i in faces.indices step 3) {
                for (edge in 0..2) {
                    val a = faces[i + edge] * 3
                    val b = faces[i + (edge + 1) % 3] * 3
                    if ((points[a] > x) == (points[b] > x)) continue
                    val t = (x - points[a]) / (points[b] - points[a])
                    if (points[a + 2] + t * (points[b + 2] - points[a + 2]) < 2.4f) continue
                    best = maxOf(best, points[a + 1] + t * (points[b + 1] - points[a + 1]))
                }
            }
        }
        return best
    }

    /** 沿 Z 方向取外表面的深度。正面用 +Z，背面用 -Z。 */
    fun at(x: Float, y: Float, side: Float): Float {
        var best = Float.NEGATIVE_INFINITY
        for ((points, a, b, c) in byHeight[(y / 3f).toInt()].orEmpty()) {
                if (x < minOf(points[a], points[b], points[c]) || x > maxOf(points[a], points[b], points[c])) continue
                if (y < minOf(points[a + 1], points[b + 1], points[c + 1]) ||
                    y > maxOf(points[a + 1], points[b + 1], points[c + 1])) continue
                val bx = points[b] - points[a]
                val by = points[b + 1] - points[a + 1]
                val cx = points[c] - points[a]
                val cy = points[c + 1] - points[a + 1]
                val determinant = bx * cy - by * cx
                if (abs(determinant) < 1e-6f) continue
                val u = ((x - points[a]) * cy - (y - points[a + 1]) * cx) / determinant
                val v = (bx * (y - points[a + 1]) - by * (x - points[a])) / determinant
                if (u < -.0001f || v < -.0001f || u + v > 1.0001f) continue
                val z = points[a + 2] + u * (points[b + 2] - points[a + 2]) + v * (points[c + 2] - points[a + 2])
                best = maxOf(best, side * z)
        }
        return best
    }

    fun point(x: Float, y: Float, lift: Float): Vec3? {
        val best = at(x, y, 1f)
        return if (best.isFinite()) Vec3(x, y, best + lift) else null
    }
}

internal fun grid(rows: Int, columns: Int, wrap: Boolean = false, at: (Float, Float) -> Vec3?): SurfaceMesh {
    val points = ArrayList<Float>(rows * columns * 3)
    val indices = IntArray(rows * columns) { -1 }
    val faces = ArrayList<Int>((rows - 1) * columns * 6)
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            val p = at(row.toFloat() / (rows - 1), column.toFloat() / if (wrap) columns else columns - 1) ?: continue
            indices[row * columns + column] = points.size / 3
            points.add(p.x)
            points.add(p.y)
            points.add(p.z)
        }
    }
    for (row in 0 until rows - 1) {
        for (column in 0 until if (wrap) columns else columns - 1) {
            val next = (column + 1) % columns
            val a = indices[row * columns + column]
            val b = indices[row * columns + next]
            val c = indices[(row + 1) * columns + column]
            val d = indices[(row + 1) * columns + next]
            if (a >= 0 && b >= 0 && c >= 0) faces.addAll(listOf(a, b, c))
            if (b >= 0 && c >= 0 && d >= 0) faces.addAll(listOf(b, d, c))
        }
    }
    return SurfaceMesh(points.toFloatArray(), faces.toIntArray())
}

internal fun combine(meshes: List<SurfaceMesh>): SurfaceMesh {
    val points = FloatArray(meshes.sumOf { it.points.size })
    val faces = IntArray(meshes.sumOf { it.triangles.size })
    var p = 0
    var f = 0
    for (mesh in meshes) {
        mesh.points.copyInto(points, p)
        for (index in mesh.triangles) faces[f++] = index + p / 3
        p += mesh.points.size
    }
    return SurfaceMesh(points, faces)
}
