package com.eth3rain.customtailoring.ui.plus

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.unfinishedConversation
import com.eth3rain.customtailoring.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 加号菜单点了入口之后先做什么：这个模块有没聊完的对话就先问；从头开始时量体从拍照开始，
 * 制版、试穿能用的体型恰好一个时直接拿它开对话，否则先进选择页（试穿不依赖制版，选的也是体型）。
 */
class PlusMenuTest {

    private val measured = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 92.0))

    private val jacket = FlowPattern(spec = PatternSpec(category = GarmentCategory.JACKET))

    private fun record(
        id: String,
        module: FlowModule?,
        stage: FlowStage? = null,
        measurements: BodyMeasurements? = null,
        pattern: FlowPattern? = null,
    ) = TailoringRecord(
        id = id,
        createdAt = 10,
        name = id,
        module = module,
        measurements = measurements,
        flow = stage?.let { FlowState(stage = it, measurements = measurements, pattern = pattern) },
    )

    @Test
    fun `each entry leads to its own module`() {
        assertEquals(FlowModule.MEASURE, PlusModule.MEASURE.flow)
        assertEquals(FlowModule.PATTERN, PlusModule.PATTERN.flow)
        assertEquals(FlowModule.TRYON, PlusModule.TRYON.flow)
    }

    @Test
    fun `only that module's unfinished conversation is asked about`() {
        val records = listOf(
            // 量体结果出来了，这段对话就算聊完了
            record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured),
            record("pattern", FlowModule.PATTERN, FlowStage.PATTERN),
            // 拆开之前的那段停在试穿
            record("old-tryon", null, FlowStage.TRYON, measurements = measured, pattern = jacket),
        )

        assertNull(unfinishedConversation(records, FlowModule.MEASURE))
        assertEquals("pattern", unfinishedConversation(records, FlowModule.PATTERN)?.id)
        assertEquals("old-tryon", unfinishedConversation(records, FlowModule.TRYON)?.id)
    }

    @Test
    fun `measuring starts from the camera and the others upload garment photos first`() {
        assertEquals(Routes.measure(), routeToStart(FlowModule.MEASURE))
        assertEquals("garment/PATTERN", routeToStart(FlowModule.PATTERN))
        assertEquals("garment/TRYON", routeToStart(FlowModule.TRYON))
    }

    @Test
    fun `a single usable record is taken without asking`() {
        val body = record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured)
        val garment = record("garment", FlowModule.PATTERN, FlowStage.PATTERN, measurements = measured, pattern = jacket)

        assertEquals("body", onlyCandidate(listOf(body, garment), FlowModule.PATTERN)?.id)
        // 试穿不依赖制版：做的版型不是候选，拿的还是体型
        assertEquals("body", onlyCandidate(listOf(body, garment), FlowModule.TRYON)?.id)
    }

    @Test
    fun `with none or several to choose from the picker comes first`() {
        assertNull(onlyCandidate(emptyList(), FlowModule.PATTERN))
        assertNull(onlyCandidate(emptyList(), FlowModule.TRYON))

        val bodies = listOf(
            record("a", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured),
            // 拆开之前量过体的旧记录也能当体型
            record("b", null, measurements = measured),
        )
        assertNull(onlyCandidate(bodies, FlowModule.PATTERN))
        // 量体从拍照开始，不用挑
        assertNull(onlyCandidate(bodies, FlowModule.MEASURE))
    }
}
