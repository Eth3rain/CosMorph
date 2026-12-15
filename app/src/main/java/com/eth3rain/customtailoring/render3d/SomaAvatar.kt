package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** 所有拟合和服装参数使用厘米，输出 GLB 时统一转成米。 */
internal data class SomaSize(
    val height: Float,
    val chest: Float,
    val waist: Float,
    val hip: Float,
    val sex: Sex = Sex.UNSPECIFIED,
    val shoulder: Float = height * .236f,
) {
    companion object {
        fun from(body: BodyMeasurements, sex: Sex): SomaSize {
            val height = Anthropometry.height(body.heightCm)
            fun girth(id: MeasureId) = (body[id]?.takeIf { it in 45.0..150.0 }
                ?: Anthropometry.reference(id, height, sex)).toFloat()
            val shoulder = body.resolved(MeasureId.SHOULDER, sex).toFloat().coerceIn(25f, 65f)
            return SomaSize(height.toFloat(), girth(MeasureId.CHEST), girth(MeasureId.WAIST), girth(MeasureId.HIP), sex, shoulder)
        }
    }
}

internal data class SurfaceMesh(val points: FloatArray, val triangles: IntArray)
internal data class FittedSoma(
    val size: SomaSize,
    val surface: SurfaceMesh,
    val arms: List<List<Vec3>>,
    val armInfluence: FloatArray,
    val measurements: FloatArray, val ab:Boolean=false,
)

/**
 * 基底和三个围度形变方向由同一套 SOMA-X 网格和站姿离线拟合。
 * 实时微调作用在完整的网格上，肩、颈和四肢使用同一拓扑。
 */
internal class SomaTemplate private constructor(
    private val rest: FloatArray,
    private val axes: Array<FloatArray>,
    private val armInfluence: FloatArray,
    private val indices: IntArray,
) {
    private val torsoTriangles = indices.asList().chunked(3)
        .filter { (armInfluence[it[0]] + armInfluence[it[1]] + armInfluence[it[2]]) / 3f < .34f }
        .flatten().toIntArray()
    private val pointValues = armInfluence.size * 3

    fun fit(size: SomaSize): FittedSoma {
        val scale = size.height / 170f
        val requested = floatArrayOf(size.chest, size.waist, size.hip)
        val coefficient = FloatArray(3) { requested[it] / scale - REFERENCE[it] }
        for (i in coefficient.indices) coefficient[i] = coefficient[i].coerceIn(LOWER[i], UPPER[i])
        val model = FloatArray(rest.size)
        val contours = FloatArray(3)

        for (pass in 0..4) {
            for (i in rest.indices) {
                model[i] = scale * (rest[i] + coefficient[0] * axes[0][i] + coefficient[1] * axes[1][i] + coefficient[2] * axes[2][i])
            }
            val heights = (1 until pointValues step 3)
            val floor = heights.minOf { model[it] }
            val actualHeight = heights.maxOf { model[it] } - floor
            for (i in model.indices) {
                model[i] = (model[i] - if (i % 3 == 1) floor else 0f) * (size.height / actualHeight)
            }
            fitShoulders(model, size)
            if (size.sex == Sex.FEMALE) femaleForm(model, size.height)
            relaxChest(model, size)
            for (i in contours.indices) {
                contours[i] = sectionLength(model, torsoTriangles, size.height * SECTIONS[i])
            }
            if (contours.indices.all { abs(requested[it] - contours[it]) < .15f }) break
            if (pass == 4) break
            for (i in coefficient.indices) {
                coefficient[i] = (coefficient[i] + (.84f / scale) * (requested[i] - contours[i])).coerceIn(LOWER[i], UPPER[i])
            }
        }
        val arms = List(2) { side ->
            List(3) { joint ->
                val i = pointValues + (side * 3 + joint) * 3
                Vec3(model[i], model[i + 1], model[i + 2])
            }
        }
        return FittedSoma(size, SurfaceMesh(model.copyOf(pointValues), indices), arms, armInfluence, contours)
    }

    // 在每次围长求解前重新分配截面宽深，手臂和骨架中心保持对齐。
    private fun femaleForm(p: FloatArray, h: Float) {
        for (i in armInfluence.indices) {
            val k = i * 3
            val y = p[k + 1] / h
            val trunk = 1f - ramp(armInfluence[i], .14f, .65f)
            fun zone(mid: Float, half: Float) = 1f - ramp(abs(y - mid), 0f, half)
            val pelvis = zone(.521f, .099f) * trunk
            val ribs = zone(.726f, .115f) * trunk
            val waist = zone(.614f, .071f) * trunk
            val jaw = zone(.909f, .046f) * ramp(p[k+2] / h, -.015f, .046f)
            p[k] *= 1f + .052f * pelvis - .046f * ribs - .037f * waist - .085f * jaw
            p[k+2] *= 1f - .024f * pelvis + .034f * waist + .023f * ribs
        }
    }

    /** 校正中性底模偏鼓的前胸，再用横截面围长校准净体尺寸。 */
    private fun relaxChest(points: FloatArray, size: SomaSize) {
        val h = size.height
        val flatten = if (size.sex == Sex.FEMALE) .004f else .023f
        for (i in armInfluence.indices) {
            val p = i * 3
            val y = points[p + 1] / h
            if (y !in .675f.. .806f || armInfluence[i] >= .45f) continue
            val height = ramp(y, .675f, .726f) * (1f - ramp(y, .753f, .806f))
            val weight = height * (1f - ramp(armInfluence[i], .18f, .45f))
            val x = abs(points[p]) / h
            val front = ramp(points[p + 2] / h, .016f, .070f)
            val lateral = 1f - ramp(x, .069f, .11f)
            points[p + 2] -= flatten * h * weight * front * lateral
            points[p] *= 1f + 2.05f * flatten * weight
        }
    }

    private fun fitShoulders(points: FloatArray, size: SomaSize) {
        val h = size.height
        val jointSpan = abs(points[pointValues] - points[pointValues + 9])
        val offset = ((size.shoulder - jointSpan - h * .033f) / 2f).coerceIn(-h * .036f, h * .036f)
        for (i in armInfluence.indices) {
            val p = 3 * i
            val x = points[p]
            val y = points[p + 1] / h
            val upper = ramp(y, .728f, .811f) * (1f - ramp(y, .831f, .888f))
            val side = ramp(abs(x), h * .036f, h * .103f)
            val influence = maxOf(upper * side, ramp(armInfluence[i], .14f, .77f))
            points[p] += (if (x > 0f) offset else -offset) * influence
        }
        for (side in 0..1) for (joint in 0..2) {
            points[pointValues + 9 * side + 3 * joint] += if (side == 0) offset else -offset
        }
    }

    companion object {
        const val ASSET = "soma-body.bin"
        private val REFERENCE = floatArrayOf(92f, 78f, 95f)
        private val LOWER = floatArrayOf(-30f, -29f, -25f)
        private val UPPER = floatArrayOf(39f, 43f, 36f)
        private val SECTIONS = floatArrayOf(.735f, .602f, .525f)

        fun decode(bytes: ByteArray): SomaTemplate {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(b.int == 0x31304D53)
            val vertices = b.int
            val indexCount = b.int
            require(vertices in 1..60000 && indexCount in 3..500000 && indexCount % 3 == 0)
            val coords = vertices * 3 + 18
            require(b.remaining() == coords * 8 + vertices + indexCount * 2)
            val rest = FloatArray(coords) { b.short / 100f }
            val axes = Array(3) { FloatArray(coords) { b.short / 10000f } }
            val arm = FloatArray(vertices) { (b.get().toInt() and 255) / 255f }
            val indices = IntArray(indexCount) { b.short.toInt() and 65535 }
            require(indices.all { it < vertices })
            return SomaTemplate(rest, axes, arm, indices)
        }
    }
}

internal fun sectionLength(points: FloatArray, indices: IntArray, height: Float): Float {
    var length = 0f
    val h = height + .00003f
    for (i in indices.indices step 3) {
        val a = indices[i] * 3
        val b = indices[i + 1] * 3
        val c = indices[i + 2] * 3
        val aboveA = points[a + 1] > h
        val aboveB = points[b + 1] > h
        val aboveC = points[c + 1] > h
        if (aboveA == aboveB && aboveB == aboveC) continue
        // Find the one vertex on one side of the plane. Its two edges give the segment.
        val from: Int
        val left: Int
        val right: Int
        when {
            aboveB == aboveC -> { from = a; left = b; right = c }
            aboveA == aboveC -> { from = b; left = c; right = a }
            else -> { from = c; left = a; right = b }
        }
        val y1 = points[from + 1]
        val t = (h - y1) / (points[left + 1] - y1)
        val u = (h - y1) / (points[right + 1] - y1)
        val x = (points[left] - points[from]) * t - (points[right] - points[from]) * u
        val z = (points[left + 2] - points[from + 2]) * t - (points[right + 2] - points[from + 2]) * u
        length += sqrt(x * x + z * z)
    }
    return length
}
