package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.data.local.BackendSampleStore
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.flow.FixedDemo
import com.eth3rain.customtailoring.flow.HumanetMeasurement
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FixedDemoTest {
    private val assets = File("src/main/assets")
    private fun sample(name: String) = assets.resolve("backend/$name").readText()
    private val payload = sample("humanet-measurements.json")
    private val lab = BackendSampleStore.parse(sample("sample.json"))
    private val suit = AppJson.decodeFromString<FlowPattern>(sample("soma-fixed-suit.json"))
    private val demo = FixedDemo(HumanetMeasurement.decode(payload), lab, suit)

    @Test
    fun humanetMatchesHandoffWithoutMixingLabMeasurements() {
        val expected = requireNotNull(javaClass.getResource("/soma-body.json")).readText()
        assertEquals(AppJson.decodeFromString<BodyMeasurements>(expected), demo.measurement.body)
        assertEquals(Sex.MALE, demo.measurement.sex)
        assertEquals(178f, demo.size.height, 0f)
        assertEquals(98.82f, demo.size.chest, 0f)
        assertEquals(6, demo.draft.artifacts?.panels?.size)
        assertEquals(lab.pattern.panels, demo.draft.artifacts?.panels)
        assertTrue(demo.draft.artifacts?.tryOnFront.orEmpty().endsWith("try_on_front.png"))
        assertTrue(demo.draft.artifacts?.tryOnBack.orEmpty().endsWith("try_on_back.png"))
        assertEquals(109f, demo.style.chestGirth)
        assertEquals(78.5f, demo.style.length, 0f)
        assertEquals(49.5f, demo.style.sleeveLength, 0f)
    }

    @Test
    fun changingBodyKeepsFixedGarmentAndReference() {
        val changed = demo.measurement.body.set(MeasureId.CHEST, 93.0).set(MeasureId.WAIST, 78.0)
        val other = FixedDemo(demo.measurement.copy(body = changed), lab, suit)
        assertNotEquals(demo.size, other.size)
        assertEquals(demo.draft, other.draft)
        assertEquals(demo.style, other.style)
        assertEquals(demo.suit.sizeSpec, other.suit.sizeSpec)
        val mesh = SomaTemplate.decode(assets.resolve(SomaTemplate.ASSET).readBytes())
        assertFalse(mesh.fit(demo.size).surface.points.contentEquals(mesh.fit(other.size).surface.points))
    }

    @Test
    fun dressingAddsJacketWithoutReplacingOrDeformingBody() {
        val mesh = SomaTemplate.decode(assets.resolve(SomaTemplate.ASSET).readBytes())
        val model = mesh.fit(demo.size)
        val normals = model.surface.normals()
        val bare = somaParts(model, null, normals)
        val before = model.surface.points.copyOf()
        val dressed = somaParts(model, demo.style, normals)
        assertSame(bare.first().mesh, dressed.first().mesh)
        assertArrayEquals(before, model.surface.points, 0f)
        assertTrue(dressed.any { it.name == "Notched lapel" })
        assertTrue(dressed.any { it.name == "Garment" && it.color == suit.spec.colorArgb })
        for (parts in listOf(bare, dressed)) {
            for (part in parts) {
                assertTrue(part.mesh.points.all { it.isFinite() })
                assertTrue(part.normals.all { it.isFinite() })
                assertTrue(part.mesh.triangles.all { it in 0 until part.mesh.points.size / 3 })
            }
            val data = ByteBuffer.wrap(somaGlb(parts)).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x46546C67, data.int)
            assertEquals(2, data.int)
            assertEquals(data.capacity(), data.int)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingDimensionIsNotSilentlyInvented() {
        HumanetMeasurement.decode(payload.replace("leg_length", "missing"))
    }
}
