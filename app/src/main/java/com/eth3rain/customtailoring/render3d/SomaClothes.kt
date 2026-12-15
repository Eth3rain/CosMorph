package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fabric
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.GarmentMeasures
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal data class SomaStyle(
    val category: GarmentCategory,
    val sleeve: SleeveType,
    val collar: CollarType,
    val length: Float,
    val sleeveLength: Float,
    val collarGirth: Float?,
    val hemGirth: Float?,
    val ease: Float,
    val color: Long,
    val chestGirth: Float?,
    val waistGirth: Float?,
    val shoulderWidth: Float?,
    val cuffGirth: Float?,
    val upperArm: Float,
    val armhole: Float,
    val fabric: Fabric,
    val lower: Lower? = null, val tux:Boolean=false, val beige:Boolean=false,
) {
    companion object {
        fun from(m: GarmentMeasures): SomaStyle {
            val sleeve = m.sleeveType
            val sleeveLength = if (m.category.lowerBody) 0f else m.effectiveSleeveLengthCm.toFloat()
            fun row(name: String, range: ClosedFloatingPointRange<Float>): Float? =
                if (m.has(name)) m.finishedCm(name).toFloat().takeIf { it in range } else null
            return SomaStyle(
                category = m.category,
                sleeve = sleeve,
                collar = m.collarType,
                length = m.lengthCm.toFloat().takeIf { it in 20f..170f } ?: 65f,
                sleeveLength = sleeveLength.takeIf { it in 0f..85f } ?: 52f,
                collarGirth = row("领围", 22f..90f),
                hemGirth = row("下摆", 30f..260f),
                ease = m.easeCm.toFloat().takeIf { it in 0f..40f } ?: 8f,
                color = m.spec.colorArgb.takeIf { it in 0xFF000000L..0xFFFFFFFFL } ?: 0xFF2F5D8A,
                chestGirth = row("胸围", 48f..220f),
                waistGirth = row("中腰", 48f..220f),
                shoulderWidth = row("肩宽", 24f..72f),
                cuffGirth = if (m.has("袖口")) m.effectiveCuffCm.toFloat().takeIf { it in 12f..78f } else null,
                upperArm = m.upperArmCm.toFloat(),
                armhole = if (m.has("胸围")) m.armholeY.toFloat() else m.heightCm.toFloat() * .13f,
                fabric = m.spec.fabric,
            )
        }
    }
}

internal data class SomaOutfit(
    val pieces: List<SurfaceMesh>,
    val sleeveReach: Float?,
    val hemY: Float,
    val details: List<SomaPart> = emptyList(),
)

/** 用实际网格裁出连续的肩袖，再按成衣数据摆放领口、袖口和下摆。 */
internal object SomaClothes {
    fun fit(body: FittedSoma, style: SomaStyle?, normals: FloatArray, layers: List<SurfaceMesh> = emptyList(), run: ClothRun = ClothRun()): SomaOutfit {
        if (style?.category == GarmentCategory.SHIRT) return SomaShirt.fit(body, style, layers, run)
        if (style != null && (style.category == GarmentCategory.JACKET || style.category == GarmentCategory.DRESS ||
            style.category == GarmentCategory.BLOUSE && style.collar in listOf(CollarType.ROUND,CollarType.VNECK)))
            return collection(body,style,layers,run)
        if (style?.category == GarmentCategory.BLOUSE) return SomaShirt.fit(body,style,layers,run)
        val h = body.size.height
        val base = body.surface
        val waist = h * .603f
        val pad = if (style == null) .43f else (1.02f + style.ease / (2f * PI.toFloat())).coerceIn(1.02f, 6.5f)
        val padded = paddedSurface(base, normals, pad)
        val field = FloatArray(body.armInfluence.size)
        if (style == null || style.category.lowerBody) {
            val hem = (waist - (style?.length ?: (h * .245f))).coerceAtLeast(h * .054f)
            if (style?.category == GarmentCategory.SKIRT) {
                return SomaOutfit(listOf(hemPanel(body, waist, hem, pad, style.hemGirth)), null, hem)
            }
            for (i in field.indices) {
                val y = padded[i * 3 + 1]
                field[i] = min(min(y - hem, waist - y), (.30f - body.armInfluence[i]) * h)
            }
            return SomaOutfit(listOf(trim(padded, base.triangles, field)), null, hem)
        }

        val shoulderY = body.arms.map { it.first().y }.average().toFloat()
        val hem = (shoulderY - style.length).coerceIn(h * .18f, h * .69f)
        val joinY = max(hem, h * .508f)
        val sleeves = body.arms.map { (shoulder, _, wrist) ->
            SleeveCut(shoulder, (wrist - shoulder).unit(), style.sleeveLength, style.sleeveLength)
        }
        val top = when (style.collar) {
            CollarType.STAND -> .868f
            CollarType.TURNDOWN -> .858f
            CollarType.ROUND -> .847f
            CollarType.VNECK -> .848f
            CollarType.NONE -> .836f
        }
        val collarDelta = ((style.collarGirth ?: 39f) - 39f).coerceIn(-9f, 18f) * .19f
        for (i in field.indices) {
            val offset = i * 3
            val x = padded[offset]
            val y = padded[offset + 1]
            val z = padded[offset + 2]
            val fromCenter = ((abs(x) / h - .032f) / .045f).coerceIn(0f, 1f)
            val sideRise = fromCenter * fromCenter * (3f - 2f * fromCenter) * .077f
            val front = ((z - h * .036f) / (h * .068f)).coerceIn(0f, 1f)
            val frontDepth = if (style.collar == CollarType.VNECK) .066f else .025f
            val neckline = min(h * (top + sideRise - front * frontDepth) - collarDelta, h * .889f) - y
            val arm = body.armInfluence[i]
            if (style.sleeve == SleeveType.SLEEVELESS) {
                field[i] = min(min(neckline, y - joinY), (.58f - arm) * h)
            } else if (arm > .55f) {
                val sleeve = sleeves[if (x >= 0f) 0 else 1]
                field[i] = min(neckline, sleeve.join - sleeve.distance(x, y, z))
            } else {
                field[i] = min(neckline, y - joinY)
            }
        }
        val fittedTop = trim(padded, base.triangles, field)
        val pieces = if (hem >= joinY - .6f) listOf(fittedTop)
        else listOf(fittedTop, hemPanel(body, joinY, hem, pad, style.hemGirth, fittedTop))
        return SomaOutfit(pieces, sleeves.first().end.takeIf { style.sleeve != SleeveType.SLEEVELESS }, hem)
    }

    /** 翻过裆点的衣摆以独立的连续环面覆盖双腿。 */
    private fun hemPanel(
        body: FittedSoma,
        topY: Float,
        hemY: Float,
        pad: Float,
        hemGirth: Float?,
        topMesh: SurfaceMesh? = null,
    ): SurfaceMesh {
        val rings = 16
        val radial = 48
        val radii = Array(rings + 1) { FloatArray(3) }
        val points = body.surface.points
        val dy = (topY - hemY) / rings
        for (ring in 0..rings) {
            val y = hemY + ring * dy
            var half = 5f
            var lowZ = Float.POSITIVE_INFINITY
            var highZ = Float.NEGATIVE_INFINITY
            for (i in body.armInfluence.indices) {
                if (body.armInfluence[i] >= .42f || abs(points[3 * i + 1] - y) > dy + 1.5f) continue
                half = max(half, abs(points[3 * i]))
                lowZ = min(lowZ, points[3 * i + 2])
                highZ = max(highZ, points[3 * i + 2])
            }
            val centerZ = if (lowZ.isFinite()) (highZ + lowZ) * .5f else 0f
            val depth = if (lowZ.isFinite()) max(5f, (highZ - lowZ) * .5f) else half * .72f
            var reach = 1f
            for (i in body.armInfluence.indices) {
                if (body.armInfluence[i] >= .42f || abs(points[3 * i + 1] - y) > dy + 1.5f) continue
                val x = points[i * 3] / half
                val z = (points[i * 3 + 2] - centerZ) / depth
                reach = max(reach, sqrt(x * x + z * z))
            }
            val flare = (1f - ring.toFloat() / rings) * pad * .55f
            val wanted = (hemGirth ?: 0f) / 5.64f * (1f - ring.toFloat() / rings)
            radii[ring] = floatArrayOf(max(wanted, half * reach + pad + flare), depth * reach + pad + flare, centerZ)
        }
        val vertices = FloatArray((rings + 1) * radial * 3)
        val facets = IntArray(rings * radial * 6)
        val seam = topMesh?.let { seamRing(it, topY, body.size.height * .18f, radial) }
        val seamHalf = seam?.maxOf { abs(it.x) } ?: 1f
        val seamZ = seam?.map { it.z }?.average()?.toFloat() ?: 0f
        val seamDepth = seam?.maxOf { abs(it.z - seamZ) } ?: 1f
        val bottom = radii.first()
        var fi = 0
        for (i in 0..rings) {
            val lo = radii[max(0, i - 1)]
            val hi = radii[min(rings, i + 1)]
            val cur = radii[i]
            val xR = max(cur[0], .56f * cur[0] + .22f * (lo[0] + hi[0]))
            val zR = max(cur[1], .56f * cur[1] + .22f * (lo[1] + hi[1]))
            for (j in 0 until radial) {
                val angle = j * 2 * PI / radial
                val v = i * radial + j
                if (seam != null) {
                    val t = 1f - i.toFloat() / rings
                    val blend = t * t * (3f - 2f * t)
                    val xScale = 1.008f + (max(seamHalf, bottom[0]) / seamHalf - 1f) * blend
                    val zScale = 1.008f + (max(seamDepth, bottom[1]) / seamDepth - 1f) * blend
                    vertices[v * 3] = seam[j].x * xScale
                    vertices[v * 3 + 1] = hemY + i * dy + (.16f * (1f - t))
                    vertices[v * 3 + 2] = seamZ + (seam[j].z - seamZ) * zScale + (bottom[2] - seamZ) * blend
                } else {
                    vertices[v * 3] = xR * cos(angle).toFloat()
                    vertices[v * 3 + 1] = hemY + i * dy
                    vertices[v * 3 + 2] = cur[2] + zR * sin(angle).toFloat()
                }
                if (i == rings) continue
                val next = i * radial + (j + 1) % radial
                facets[fi++] = v
                facets[fi++] = v + radial
                facets[fi++] = next
                facets[fi++] = next
                facets[fi++] = v + radial
                facets[fi++] = next + radial
            }
        }
        return SurfaceMesh(vertices, facets)
    }

    /** 用上衣实际裁口的轮廓接续长衣摆。 */
    private fun seamRing(mesh: SurfaceMesh, y: Float, maxX: Float, count: Int): List<Vec3>? {
        val points = mesh.points
        val border = (points.indices step 3)
            .filter { abs(points[it + 1] - y) < .04f && abs(points[it]) < maxX }
            .map { Vec3(points[it], points[it + 1], points[it + 2]) }
        if (border.size < 8) return null
        val z = (border.minOf { it.z } + border.maxOf { it.z }) / 2f
        val angles = border.map { p ->
            val angle = atan2((p.z - z).toDouble(), p.x.toDouble())
            (if (angle < 0) angle + 2 * PI else angle) to p
        }.sortedBy { it.first }
        return List(count) { i ->
            val angle = i * 2 * PI / count
            val end = angles.indexOfFirst { it.first > angle }.let { if (it < 0) 0 else it }
            val start = (end + angles.size - 1) % angles.size
            val a = angles[start]
            val b = angles[end]
            val lo = if (a.first > angle) a.first - 2 * PI else a.first
            val hi = if (b.first < angle) b.first + 2 * PI else b.first
            val t = ((angle - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
            Vec3(a.second.x + (b.second.x - a.second.x) * t, y, a.second.z + (b.second.z - a.second.z) * t)
        }
    }

    private fun paddedSurface(mesh: SurfaceMesh, normals: FloatArray, pad: Float): FloatArray {
        val source = mesh.points
        val padded = FloatArray(source.size) { source[it] + normals[it] * pad }
        repeat(2) {
            val sums = FloatArray(source.size)
            val counts = IntArray(source.size / 3)
            for (i in mesh.triangles.indices step 3) {
                for (corner in 0..2) {
                    val index = mesh.triangles[i + corner]
                    val a = mesh.triangles[i + (corner + 1) % 3] * 3
                    val b = mesh.triangles[i + (corner + 2) % 3] * 3
                    counts[index] += 2
                    for (axis in 0..2) sums[3 * index + axis] += padded[a + axis] + padded[b + axis]
                }
            }
            for (i in counts.indices) {
                if (counts[i] == 0) continue
                val j = i * 3
                var clearance = 0f
                for (axis in 0..2) {
                    padded[j + axis] = .58f * padded[j + axis] + .42f * sums[j + axis] / counts[i]
                    clearance += (padded[j + axis] - source[j + axis]) * normals[j + axis]
                }
                val extra = max(0f, pad * .83f - clearance)
                for (axis in 0..2) padded[j + axis] += extra * normals[j + axis]
            }
        }
        return padded
    }

    private fun trim(points: FloatArray, indices: IntArray, field: FloatArray): SurfaceMesh {
        val vertices = points.toMutableList()
        val triangles = mutableListOf<Int>()
        val edges = HashMap<Int, Int>()
        fun intersection(a: Int, b: Int): Int = edges.getOrPut(min(a, b) * field.size + max(a, b)) {
            val t = field[a] / (field[a] - field[b])
            val index = vertices.size / 3
            for (axis in 0..2) {
                val start = points[a * 3 + axis]
                vertices.add(start + (points[b * 3 + axis] - start) * t)
            }
            index
        }
        val polygon = IntArray(4)
        for (i in indices.indices step 3) {
            val a = indices[i]
            val b = indices[i + 1]
            val c = indices[i + 2]
            val fa = field[a] >= 0f
            val fb = field[b] >= 0f
            val fc = field[c] >= 0f
            if (!fa && !fb && !fc) continue
            var count = 0
            if (fa) polygon[count++] = a
            if (fa != fb) polygon[count++] = intersection(a, b)
            if (fb) polygon[count++] = b
            if (fb != fc) polygon[count++] = intersection(b, c)
            if (fc) polygon[count++] = c
            if (fc != fa) polygon[count++] = intersection(c, a)
            for (j in 1 until count - 1) {
                triangles.add(polygon[0])
                triangles.add(polygon[j])
                triangles.add(polygon[j + 1])
            }
        }
        val parent = IntArray(vertices.size / 3) { it }
        fun root(v: Int): Int {
            var r = v
            while (parent[r] != r) r = parent[r]
            return r
        }
        for (i in triangles.indices step 3) {
            val r = root(triangles[i])
            parent[root(triangles[i + 1])] = r
            parent[root(triangles[i + 2])] = r
        }
        val sizes = IntArray(parent.size)
        for (i in triangles.indices step 3) sizes[root(triangles[i])]++
        val main = sizes.indices.maxBy { sizes[it] }
        val mainFaces = triangles.filter { root(it) == main }
        val remap = IntArray(parent.size) { -1 }
        val compact = ArrayList<Float>()
        val faces = IntArray(mainFaces.size) { i ->
            val old = mainFaces[i]
            if (remap[old] < 0) {
                remap[old] = compact.size / 3
                for (axis in 0..2) compact.add(vertices[old * 3 + axis])
            }
            remap[old]
        }
        return SurfaceMesh(compact.toFloatArray(), faces)
    }
}
