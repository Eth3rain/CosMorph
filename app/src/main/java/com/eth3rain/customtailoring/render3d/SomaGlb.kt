package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.Fabric
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.pow
import kotlin.math.sqrt

internal data class SomaPart(
    val mesh: SurfaceMesh,
    val color: Long,
    val doubleSided: Boolean,
    val name: String,
    val normals: FloatArray = mesh.normals(),
    val roughness: Float = .80f,
    val woven: Boolean = false,
)

/** 包装已经拟合的网格，供 SceneView/Filament 使用。 */
internal fun somaGlb(parts: List<SomaPart>): ByteArray {
    val meshes = parts.filter { it.mesh.triangles.isNotEmpty() }
    val views = mutableListOf<String>()
    val accessors = mutableListOf<String>()
    val jsonMeshes = mutableListOf<String>()
    val materials = mutableListOf<String>()
    var offset = 0
    for ((index, part) in meshes.withIndex()) {
        val mesh = part.mesh
        fun view(length: Int, target: Int): Int {
            val id = views.size
            views += """{"buffer":0,"byteOffset":$offset,"byteLength":$length,"target":$target}"""
            offset += aligned(length)
            return id
        }
        val vertices = mesh.points.size / 3
        val positionView = view(mesh.points.size * 4, 34962)
        val normalView = view(mesh.points.size * 4, 34962)
        val indexView = view(mesh.triangles.size * 2, 34963)
        val mins = List(3) { axis -> (axis until mesh.points.size step 3).minOf { mesh.points[it] } * .01f }
        val maxs = List(3) { axis -> (axis until mesh.points.size step 3).maxOf { mesh.points[it] } * .01f }
        val p = accessors.size
        accessors += """{"bufferView":$positionView,"componentType":5126,"count":$vertices,"type":"VEC3","min":$mins,"max":$maxs}"""
        accessors += """{"bufferView":$normalView,"componentType":5126,"count":$vertices,"type":"VEC3"}"""
        accessors += """{"bufferView":$indexView,"componentType":5123,"count":${mesh.triangles.size},"type":"SCALAR"}"""
        val uv = if (part.woven) {
            val texCoordView = view(vertices * 8, 34962)
            accessors += """{"bufferView":$texCoordView,"componentType":5126,"count":$vertices,"type":"VEC2"}"""
            ""","TEXCOORD_0":${p + 3}"""
        } else ""
        jsonMeshes += """{"primitives":[{"attributes":{"POSITION":$p,"NORMAL":${p + 1}$uv},"indices":${p + 2},"material":$index}]}"""
        val rgb = listOf(16, 8, 0).map { shift -> srgbToLinear(((part.color shr shift) and 255L).toFloat() / 255f) }
        val texture = if (part.woven) ""","baseColorTexture":{"index":0}""" else ""
        materials += """{"name":"${part.name}","doubleSided":${part.doubleSided},"pbrMetallicRoughness":{"baseColorFactor":[${rgb.joinToString(",")},1],"metallicFactor":0,"roughnessFactor":${part.roughness}$texture}}"""
    }
    val textile = meshes.any { it.woven }
    val image = if (textile) {
        val id = views.size
        views += """{"buffer":0,"byteOffset":$offset,"byteLength":${weaveTile.size}}"""
        offset += aligned(weaveTile.size)
        ""","images":[{"bufferView":$id,"mimeType":"image/png"}],"textures":[{"source":0}]"""
    } else ""
    val nodes = meshes.indices.joinToString(",") { """{"mesh":$it}""" }
    val text = """{"asset":{"version":"2.0","copyright":"NVIDIA SOMA-X, Apache-2.0; Zhixing geometry adaptation"},"scene":0,
        "scenes":[{"nodes":${meshes.indices.toList()}}],"nodes":[$nodes],"meshes":[${jsonMeshes.joinToString(",")}],
        "materials":[${materials.joinToString(",")}],"buffers":[{"byteLength":$offset}],
        "bufferViews":[${views.joinToString(",")}],"accessors":[${accessors.joinToString(",")}]$image}
    """.toByteArray(Charsets.UTF_8)
    val jsonLen = aligned(text.size)
    val data = ByteBuffer.allocate(28 + jsonLen + offset).order(ByteOrder.LITTLE_ENDIAN)
    data.putInt(0x46546C67).putInt(2).putInt(data.capacity())
    data.putInt(jsonLen).putInt(0x4E4F534A).put(text)
    repeat(jsonLen - text.size) { data.put(0x20) }
    data.putInt(offset).putInt(0x004E4942)
    for (part in meshes) {
        part.mesh.points.forEach { data.putFloat(it * .01f) }
        part.normals.forEach { data.putFloat(it) }
        part.mesh.triangles.forEach { data.putShort(it.toShort()) }
        repeat(aligned(part.mesh.triangles.size * 2) - part.mesh.triangles.size * 2) { data.put(0) }
        if (part.woven) {
            val xyz = part.mesh.points
            for (i in xyz.indices step 3) {
                data.putFloat((xyz[i] + xyz[i + 2] * .23f) / 1.85f)
                data.putFloat(-xyz[i + 1] / 1.85f)
            }
        }
    }
    if (textile) {
        data.put(weaveTile)
        repeat(aligned(weaveTile.size) - weaveTile.size) { data.put(0) }
    }
    return data.array()
}

private fun aligned(value: Int) = (value + 3) and 3.inv()
private fun srgbToLinear(v: Float) = if (v <= .04045f) v / 12.92f else ((v + .055f) / 1.055f).pow(2.4f)

internal fun SurfaceMesh.normals(): FloatArray {
    val normals = FloatArray(points.size)
    for (i in triangles.indices step 3) {
        val a = triangles[i] * 3
        val b = triangles[i + 1] * 3
        val c = triangles[i + 2] * 3
        val ux = points[b] - points[a]
        val uy = points[b + 1] - points[a + 1]
        val uz = points[b + 2] - points[a + 2]
        val vx = points[c] - points[a]
        val vy = points[c + 1] - points[a + 1]
        val vz = points[c + 2] - points[a + 2]
        val x = uy * vz - uz * vy
        val y = uz * vx - ux * vz
        val z = ux * vy - uy * vx
        for (v in 0..2) {
            val j = triangles[i + v] * 3
            normals[j] += x
            normals[j + 1] += y
            normals[j + 2] += z
        }
    }
    for (i in normals.indices step 3) {
        val x = normals[i]
        val y = normals[i + 1]
        val z = normals[i + 2]
        val length = sqrt(x * x + y * y + z * z)
        if (length > 1e-9f) {
            normals[i] /= length
            normals[i + 1] /= length
            normals[i + 2] /= length
        } else {
            normals[i + 1] = 1f
        }
    }
    return normals
}

internal fun somaParts(body: FittedSoma, style: SomaStyle?, normals: FloatArray, run: ClothRun = ClothRun()): List<SomaPart> = buildList {
    if (body.size.sex == com.eth3rain.customtailoring.domain.Sex.FEMALE && style != null) addAll(studioBody(body))
    else {
        add(SomaPart(body.surface, 0xFFE1D1C0, false, "SOMA-X body", normals))
        if (body.size.sex == com.eth3rain.customtailoring.domain.Sex.FEMALE) addAll(updo(body))
    }
    val base = if (style == null || !style.category.lowerBody) SomaClothes.fit(body, null, normals).pieces else emptyList()
    base.forEach { add(SomaPart(it, 0xFF393844, true, "Base shorts")) }
    if (style != null) {
        val outfit = SomaClothes.fit(body, style, normals, base, run)
        val roughness = when (style.fabric) {
            Fabric.SILK -> .58f
            Fabric.POLYESTER -> .78f
            Fabric.LINEN, Fabric.DENIM -> .98f
            else -> .93f
        }
        outfit.pieces.forEach { add(SomaPart(it, style.color, true, "Garment", roughness = roughness, woven = style.fabric.woven)) }
        addAll(outfit.details)
        if(style.lower!=null && !style.category.lowerBody && style.category!=com.eth3rain.customtailoring.domain.GarmentCategory.DRESS){
            removeAll{it.name=="Base shorts"}
            val edge=outfit.pieces.take(2).minOf{panel->
                (0 until panel.points.size/3).minOf{panel.points[it*3+1]}
            }
            add(style.lower.part(body,style,normals,edge))
        } else if(body.size.sex == com.eth3rain.customtailoring.domain.Sex.FEMALE &&
           style.category in listOf(com.eth3rain.customtailoring.domain.GarmentCategory.SHIRT,
               com.eth3rain.customtailoring.domain.GarmentCategory.JACKET)) {
            val skirt=companionSkirt(body, style, outfit.hemY)
            val top=skirt.mesh.points[1]
            for (i in indices) {
                val part=this[i]
                if (part.name!="Base shorts") continue
                val (p,t)=part.mesh
                val keep=IntArray(t.size)
                var n=0
                for(a in t.indices step 3){
                    if ((0..2).all{p[t[a+it]*3+1] < top-.4f}) continue
                    for(b in 0..2)keep[n++]=t[a+b]
                }
                this[i]=part.copy(mesh=SurfaceMesh(p,keep.copyOf(n)))
            }
            add(skirt)
        }
    }
}

internal val Fabric.woven
    get() = this == Fabric.COTTON || this == Fabric.LINEN || this == Fabric.DENIM || this == Fabric.BLEND

/** 小型无缝织纹，用同一张图给每个有织纹的衣片着色。 */
private val weaveTile by lazy {
    Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAAAAABWESUoAAACd0lEQVR42iVT2XbsIAzj/7/ydtqZh4bFLMYLBK5J86JDkoNk" +
        "SXZ7T7Fn7b2ESAwGUee9980ivN2uV5LaaecEvdBYJV7Y7M8cA+cmbqZPUEx0Xz9p9oATXkFbwZHfYTF0p5DKVkFJsW1pyCGW" +
        "zdjYX3ULFddwGJ90pgeZeRoubINN1yQnGWn3cGGWufMFdte4MZqeNjbG5LSFxumdbwxd/TsNAjq6uEFf8QNuE5X+C31TbQSx" +
        "3Z2b+li3chYPxe17IKsefu14G6qSHJwdWbZbBZIi8q4AlGXslkIvhj16BeluXq9r9Nxv+ISFSYb/DjcVWv7b23tyHAC3IHRv" +
        "opgy+WR6WuWYcDNXJ2L8SxX70TG1Kz95/OkZbE5W2e2ysZrumnzPrLtBpL98olM8/JYDJZr+Dcv4Of4EPX7Et3c318MLezak" +
        "39g3U0Pvm+loagY7q4ENefxnaU8ejP30wvhV+XYLUuBqX1oEKd0wRyqmJ0MUs8pJfAfByDN+wpAoy7/gJi+3//KrZ3H0e+Fi" +
        "8y7EfHJhK5QhYgrV2NAhn3lvbQ/vzU8ua5HQk4c4zEwbryDl9DBfXFDMjwurndEHNzCI+o/pKKjhX5xc6A6np9BneFsfBDMm" +
        "m5sJrEjNbq3D57wGV4yX9WFNm+bshTD148Nk7eM5m57lNgSr+eljSg+ij+aYPjqaqDP/r9ViH/AVJgJxeIdZM8vpAwM7jMH2" +
        "gpomsD0w20MybLmfPASra3yMEGpPDxfbhqzjR6fTD+3uSQggdFuqlZPp4bGzj1h43u2K7kYvGr4iI/CA12X7ISt9R9tL0vj4" +
        "wFmvjDZdk9+QbQuNP4DdjupT/g+OGdc+noTvYgAAAABJRU5ErkJggg==",
    )
}
