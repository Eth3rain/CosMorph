package com.eth3rain.customtailoring.export

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowArtifacts
import com.eth3rain.customtailoring.domain.FlowPanel
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 固定流程给出的数据导出时：标明是后端样例（不是演示数据），列后端的裁片和款式参数，不放 App 推算的规格表。 */
class FlowExporterSampleTest {

    private val pattern = FlowPattern(
        spec = PatternSpec(category = GarmentCategory.JACKET),
        notes = listOf("来自后端样例"),
        artifacts = FlowArtifacts(
            title = "男西装 · 后端版型",
            designSummary = listOf("平驳领", "两粒扣"),
            backendDesign = linkedMapOf("button_count" to JsonPrimitive(2), "lapel_style" to JsonPrimitive("notched")),
            panels = listOf(
                FlowPanel("back", "后片", listOf(listOf(0.0, 0.0), listOf(24.0, 0.0), listOf(24.0, 67.0), listOf(0.0, 67.0))),
                FlowPanel("collar", "领片", listOf(listOf(0.0, 0.0), listOf(29.0, 0.0), listOf(29.0, 12.0), listOf(0.0, 12.0))),
            ),
            tryOnFront = "file:///android_asset/backend/try_on_front.png",
            note = "来自后端样例",
        ),
    )

    private val measurements = BodyMeasurements(
        values = mapOf(MeasureId.HEIGHT to 175.0, MeasureId.WEIGHT to 70.0, MeasureId.CHEST to 100.0),
    )

    private fun data(demo: Boolean = false) = ExportData(
        recordName = "固定流程",
        createdAt = 1_700_000_000_000L,
        exportedAt = 1_700_000_000_000L,
        profile = FlowProfile(sex = Sex.MALE, heightCm = 175.0, weightKg = 70.0, confirmed = true),
        measurements = measurements,
        pattern = pattern,
        demo = demo,
    )

    @Test
    fun `backend data is marked as a sample and not as demo data`() {
        assertTrue(data().sample)
        assertFalse(data().demo)
        assertEquals("（后端样例数据）", FlowExporter.dataMarker(data()))
        assertEquals(
            "版型裁片来自后端样例，不是按这次对话里的量体数据画的 · 后端样例数据",
            FlowExporter.imageNote(demo = false, sample = true),
        )
        // 不是固定流程的数据不受影响
        assertFalse(data().copy(pattern = pattern.copy(artifacts = null)).sample)
    }

    @Test
    fun `the report lists the backend panels and design instead of estimated sizes`() {
        val sections = FlowExporter.reportSections(data())

        assertEquals(listOf("个人资料", "量体数据", "制版数据", "版型裁片", "后端款式参数", "制版说明", "说明"), sections.map { it.title })
        val titles = sections.map { it.title }
        assertFalse(titles.contains("成品规格"))
        assertFalse(titles.contains("设计参数"))

        val garment = sections[2].rows
        assertTrue(garment.contains(listOf("品类", "西装外套")))
        assertTrue(garment.contains(listOf("款式", "平驳领 · 两粒扣")))
        assertTrue(garment.contains(listOf("版型来源", "男西装 · 后端版型")))
        // 风格、面料、推荐尺码是 App 的默认值或推算值，不放
        assertFalse(garment.any { it.first() == "风格" || it.first() == "面料" || it.first() == "推荐尺码" })

        assertEquals(
            listOf(listOf("后片", "宽 24 × 高 67 cm"), listOf("领片", "宽 29 × 高 12 cm")),
            sections[3].rows,
        )
        val design = sections[4].rows
        assertTrue(design.contains(listOf("button_count", "2")))
        assertTrue(design.contains(listOf("lapel_style", "notched")))

        val notes = sections[6].rows.flatten()
        assertTrue(notes.any { it.contains("后端的一次真实任务样例") })
        assertFalse(notes.any { it.contains("演示实现") })
        assertTrue(notes.any { it.contains("裁剪片数和缝份后端没有给出") })
    }

    @Test
    fun `json keeps the panels and the backend design and leaves estimated fields out`() {
        val root = Json.parseToJsonElement(FlowExporter.json(data())).jsonObject

        assertEquals("false", root["demo"]!!.jsonPrimitive.content)
        assertEquals("true", root["backendSample"]!!.jsonPrimitive.content)

        val garment = root["pattern"]!!.jsonObject
        assertEquals("JACKET", garment["category"]!!.jsonPrimitive.content)
        assertEquals("backend_sample", garment["source"]!!.jsonPrimitive.content)
        assertFalse(garment.containsKey("sizeSpec"))
        assertFalse(garment.containsKey("style"))
        assertFalse(garment.containsKey("suggestedSize"))

        assertEquals("平驳领", garment["designSummary"]!!.jsonArray.first().jsonPrimitive.content)
        assertEquals("2", garment["backendDesign"]!!.jsonObject["button_count"]!!.jsonPrimitive.content)

        val panels = garment["panels"]!!.jsonArray
        assertEquals(2, panels.size)
        val back = panels.first().jsonObject
        assertEquals("后片", back["label"]!!.jsonPrimitive.content)
        val points = back["points"]!!.jsonArray
        assertEquals(4, points.size)
        assertEquals("24.0", points[1].jsonArray[0].jsonPrimitive.content)
        assertEquals("67.0", points[2].jsonArray[1].jsonPrimitive.content)
    }

    @Test
    fun `csv opens with the sample marker`() {
        val csv = FlowExporter.csv(data())

        assertTrue(csv.startsWith("\uFEFFAI 量体成衣 导出（后端样例数据）\r\n"))
        assertTrue(csv.contains("版型裁片\r\n后片,宽 24 × 高 67 cm\r\n领片,宽 29 × 高 12 cm\r\n"))
        assertTrue(csv.contains("后端款式参数\r\nbutton_count,2\r\nlapel_style,notched\r\n"))
        assertFalse(csv.contains("成品规格"))
    }
}
