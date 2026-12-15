package com.eth3rain.customtailoring.ui.components

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.TailoringRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「我的记录」里每条记录怎么写：进度、没起名字时叫什么、一句话摘要，以及按类筛选。 */
class RecordLabelTest {

    private val measured = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 92.0))

    private val jacket = FlowPattern(spec = PatternSpec(category = GarmentCategory.JACKET))

    private val profile = FlowProfile(sex = Sex.FEMALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private fun record(
        id: String,
        module: FlowModule?,
        stage: FlowStage,
        measurements: BodyMeasurements? = null,
        pattern: FlowPattern? = null,
    ) = TailoringRecord(
        id = id,
        createdAt = 10,
        module = module,
        measurements = measurements,
        flow = FlowState(stage = stage, profile = profile, measurements = measurements, pattern = pattern),
    )

    private val body = record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured)

    private val garment = record("garment", FlowModule.PATTERN, FlowStage.PATTERN, measurements = measured, pattern = jacket)

    private val worn = record("worn", FlowModule.TRYON, FlowStage.DONE, measurements = measured, pattern = jacket)

    private val old = record("old", null, FlowStage.PATTERN, measurements = measured)

    @Test
    fun `a record is labelled by its module and whether it is finished`() {
        assertEquals("体型 · 已完成", body.statusLabel())
        assertEquals("量体 · 还没量完", record("start", FlowModule.MEASURE, FlowStage.INFO).statusLabel())
        // 只拍了照片、还没进对话的量体记录
        assertEquals("量体 · 待开始", TailoringRecord(id = "photos", createdAt = 1, module = FlowModule.MEASURE).statusLabel())

        assertEquals("版型 · 已完成", garment.statusLabel())
        assertEquals("制版 · 还没出版型", record("draft", FlowModule.PATTERN, FlowStage.PATTERN).statusLabel())

        assertEquals("试穿 · 已完成", worn.statusLabel())
        assertEquals("试穿 · 进行中", record("fitting", FlowModule.TRYON, FlowStage.TRYON, measurements = measured, pattern = jacket).statusLabel())

        assertTrue(body.isFinished())
        assertFalse(old.isFinished())
    }

    @Test
    fun `records from before the split keep their old labels`() {
        assertEquals("对话到「制版」", old.statusLabel())
        assertEquals("已完成", record("done", null, FlowStage.DONE, measurements = measured, pattern = jacket).statusLabel())
        // 旧版本（0.1.x）只量体的记录没有对话
        assertEquals("已量体", TailoringRecord(id = "v01", createdAt = 1, measurements = measured).statusLabel())
        assertEquals("待量体", TailoringRecord(id = "v01", createdAt = 1).statusLabel())
        assertEquals("未命名记录", old.displayName())
    }

    @Test
    fun `an unnamed record is called after its kind`() {
        assertEquals("未命名体型", body.displayName())
        // 还没量完的不算体型
        assertEquals("未命名的量体", record("start", FlowModule.MEASURE, FlowStage.INFO).displayName())
        assertEquals("未命名版型", garment.displayName())
        // 还没出版型的不叫版型
        assertEquals("未命名的制版", record("draft", FlowModule.PATTERN, FlowStage.PATTERN).displayName())
        assertEquals("未命名试穿", worn.displayName())
        assertEquals("爸爸", body.copy(name = "爸爸").displayName())
    }

    @Test
    fun `the summary says what is in the record`() {
        assertEquals("女 · 170 cm · 65 kg", body.sourceSummary())
        assertEquals(GarmentCategory.JACKET.label, garment.sourceSummary())
        // 没有资料的旧记录只说有几项数据；什么都没有的是空串
        assertEquals("2 项量体数据", TailoringRecord(id = "v01", createdAt = 1, measurements = measured).sourceSummary())
        assertEquals("", TailoringRecord(id = "photos", createdAt = 1).sourceSummary())
    }

    @Test
    fun `the list is filtered by module and old conversations only show under everything`() {
        val records = listOf(worn, garment, old, body)

        assertEquals(records, records.inModule(null))
        assertEquals(listOf("body"), records.inModule(FlowModule.MEASURE).map { it.id })
        assertEquals(listOf("garment"), records.inModule(FlowModule.PATTERN).map { it.id })
        assertEquals(listOf("worn"), records.inModule(FlowModule.TRYON).map { it.id })
    }

    @Test
    fun `results saved by the old version are listed with their kind`() {
        // 旧版本（0.1.x）只存了结果、没有对话：和选择页里能选到的一致
        val oldBody = TailoringRecord(id = "v01-body", createdAt = 1, measurements = measured)
        val oldGarment = TailoringRecord(id = "v01-garment", createdAt = 1, pattern = jacket.toPatternResult())
        val records = listOf(oldBody, oldGarment)

        assertEquals(listOf("v01-body"), records.inModule(FlowModule.MEASURE).map { it.id })
        assertEquals(listOf("v01-garment"), records.inModule(FlowModule.PATTERN).map { it.id })
        assertTrue(records.inModule(FlowModule.TRYON).isEmpty())
        assertEquals(listOf("v01-body", "v01-garment"), records.inModule(null).map { it.id })
    }
}
