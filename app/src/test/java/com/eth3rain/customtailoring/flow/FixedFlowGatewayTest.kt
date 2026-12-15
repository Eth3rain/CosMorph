package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.BackendGarment
import com.eth3rain.customtailoring.domain.BackendJob
import com.eth3rain.customtailoring.domain.BackendMeasurement
import com.eth3rain.customtailoring.domain.BackendPattern
import com.eth3rain.customtailoring.domain.BackendSample
import com.eth3rain.customtailoring.domain.BackendStage
import com.eth3rain.customtailoring.domain.BackendTryOn
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPanel
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 固定流程：资料阶段沿用演示剧本，说「下一步」时把后端的处理过程演出来，结果永远是样例那一份。 */
class FixedFlowGatewayTest {

    private val sample = BackendSample(
        source = "后端一次真实任务的结果",
        job = BackendJob(
            durationSeconds = 324,
            stages = listOf(BackendStage("生成人体", "按预设体型"), BackendStage("量体换算", "26 项尺寸")),
        ),
        measurements = listOf(
            BackendMeasurement("height", 180.0, source = "user_input"),
            BackendMeasurement("bust", 100.0, source = "user_input"),
            BackendMeasurement("waist", 84.0, source = "user_input"),
            BackendMeasurement("hips", 98.0, source = "user_input"),
            BackendMeasurement("neck_w", 17.633, source = "base_inherited"),
            BackendMeasurement("shoulder_w", 39.593, source = "derived"),
            BackendMeasurement("arm_length", 58.032, source = "derived"),
            BackendMeasurement("leg_circ", 52.7245, source = "base_inherited"),
        ),
        garment = BackendGarment(
            design = mapOf("button_count" to JsonPrimitive(2)),
            summary = listOf("两粒扣"),
        ),
        pattern = BackendPattern(
            panels = listOf(
                FlowPanel("back", "后片", listOf(listOf(0.0, 0.0), listOf(24.0, 0.0), listOf(24.0, 67.0), listOf(0.0, 67.0))),
            ),
        ),
        tryOn = BackendTryOn(front = "try_on_front.png", back = "try_on_back.png", width = 720, height = 720),
    )

    private val confirmed = FlowProfile(sex = Sex.MALE, heightCm = 175.0, weightKg = 70.0, confirmed = true)

    private suspend fun events(
        state: FlowState,
        text: String,
        blocked: String? = null,
        images: List<String> = emptyList(),
        module: FlowModule? = null,
        history: List<FlowMessage> = emptyList(),
    ): Pair<String, FlowBlock> {
        val gateway = FixedFlowGateway(sample = { sample })
        val collected = gateway
            .chat(
                FlowRequest(
                    state,
                    photos = emptyList(),
                    history = history,
                    message = FlowMessage(0, FlowRole.USER, text, imagePaths = images),
                    blocked = blocked,
                    module = module,
                ),
            )
            .toList()
        assertEquals(FlowEvent.Done, collected.last())
        return collected.filterIsInstance<FlowEvent.Token>().joinToString("") { it.text } to
            collected.filterIsInstance<FlowEvent.Block>().single().block
    }

    /** 已经走完提交任务那一步之后的状态：在量体这一步，带着量体数据。 */
    private fun atMeasure(profile: FlowProfile = confirmed) = FlowState(
        stage = FlowStage.MEASURE,
        profile = profile,
        measurements = fixedMeasurements(profile, sample),
    )

    @Test
    fun `the gateway says its results come from the backend sample`() {
        assertEquals(EngineKind.SAMPLE, FixedFlowGateway(sample = { sample }).kind)
    }

    @Test
    fun `at the info stage the demo script asks for the profile`() = runTest {
        val (text, block) = events(FlowState(), FlowRequest.OPENING)

        assertTrue(text, text.startsWith("量体之前要先知道"))
        assertNull(block.stage)
        assertNull(block.measurements)
    }

    @Test
    fun `next without a confirmed profile does not submit anything`() = runTest {
        val unconfirmed = FlowProfile(sex = Sex.MALE, heightCm = 175.0, weightKg = 70.0)

        val (text, block) = events(FlowState(profile = unconfirmed), "下一步")

        assertNull(block.stage)
        assertNull(block.measurements)
        assertFalse(text, "任务已提交" in text)
    }

    @Test
    fun `confirming the profile says the next step hands the data to the backend`() = runTest {
        val (text, block) = events(FlowState(profile = confirmed.copy(confirmed = false)), "采用这组数据")

        assertEquals(true, block.profile?.confirmed)
        assertTrue(text, text.contains("我把它作为任务交给后端处理"))
        // 固定流程不看照片
        assertFalse(text, text.contains("分析照片"))
    }

    @Test
    fun `next with a confirmed profile submits the job walks the stages and gives measurements`() = runTest {
        val (text, block) = events(FlowState(profile = confirmed), "下一步")

        assertTrue(text, text.contains("任务已提交给后端：男 · 175 cm · 70 kg"))
        assertTrue(text, text.contains("5 分 24 秒"))
        assertTrue(text, text.contains("① 生成人体（按预设体型）… 完成\n"))
        assertTrue(text, text.contains("② 量体换算（26 项尺寸）… 完成\n"))

        assertEquals(FlowStage.MEASURE, block.stage)
        val measurements = block.measurements!!
        // 身高、体重来自确认的资料，其余来自样例并保留一位小数
        assertEquals(175.0, measurements[MeasureId.HEIGHT]!!, 0.0)
        assertEquals(70.0, measurements[MeasureId.WEIGHT]!!, 0.0)
        assertEquals(100.0, measurements[MeasureId.CHEST]!!, 0.0)
        assertEquals(84.0, measurements[MeasureId.WAIST]!!, 0.0)
        assertEquals(98.0, measurements[MeasureId.HIP]!!, 0.0)
        assertEquals(39.6, measurements[MeasureId.SHOULDER]!!, 0.0)
        assertEquals(58.0, measurements[MeasureId.ARM_LENGTH]!!, 0.0)
        assertEquals(52.7, measurements[MeasureId.THIGH]!!, 0.0)
        // 后端给的是颈宽，口径不同，不列
        assertNull(measurements[MeasureId.NECK])
        assertEquals(8, measurements.values.size)
        assertTrue(block.suggestions.contains("下一步"))
    }

    @Test
    fun `the report says where each number comes from`() {
        val report = measureReport(confirmed, sample)

        assertTrue(report, report.contains("身高 175 cm"))
        assertTrue(report, report.contains("体重 70 kg"))
        assertTrue(report, report.contains("胸围 100 cm"))
        assertTrue(report, report.contains("肩宽 39.6 cm"))
        assertTrue(report, report.contains("样例里的默认值"))
        assertFalse(report, report.contains("样例只有男西装"))
    }

    @Test
    fun `a female profile is told the sample is a men's suit`() {
        val female = confirmed.copy(sex = Sex.FEMALE)

        assertTrue(measureReport(female, sample).contains("样例只有男西装"))
    }

    @Test
    fun `each later stage moves on only when the user says next`() = runTest {
        val (patternText, patternBlock) = events(atMeasure(), "下一步")
        assertEquals(FlowStage.PATTERN, patternBlock.stage)
        assertTrue(patternText, patternText.contains("6 片裁片"))
        val pattern = patternBlock.pattern!!
        assertTrue(pattern.fromBackend)
        assertEquals("男西装 · 后端版型", pattern.artifacts?.title)
        assertEquals(listOf("后片"), pattern.artifacts?.panels?.map { it.label })
        assertEquals("file:///android_asset/backend/try_on_front.png", pattern.artifacts?.tryOnFront)
        assertEquals("file:///android_asset/backend/try_on_back.png", pattern.artifacts?.tryOnBack)
        // 成品规格表是 App 按量体数据推算的，和后端的版型对不上，不给
        assertTrue(pattern.sizeSpec.isEmpty())
        assertEquals(GarmentCategory.JACKET, pattern.spec.category)

        val patternState = atMeasure().copy(stage = FlowStage.PATTERN, pattern = pattern)

        val (tryOnText, tryOnBlock) = events(patternState, "下一步")
        assertEquals(FlowStage.TRYON, tryOnBlock.stage)
        assertTrue(tryOnText, tryOnText.contains("正面和背面各一张"))
        assertNull(tryOnBlock.pattern)

        val (doneText, doneBlock) = events(patternState.copy(stage = FlowStage.TRYON), "下一步")
        assertEquals(FlowStage.DONE, doneBlock.stage)
        assertEquals(DemoFlow.EXPORTS, doneBlock.exports)
        assertTrue(doneText, doneText.contains("保存"))

        val (_, again) = events(patternState.copy(stage = FlowStage.DONE), "下一步")
        assertNull(again.stage)
    }

    @Test
    fun `a record whose pattern came from somewhere else is not told it will see renders`() = runTest {
        val own = FlowPattern(sizeSpec = listOf(SizeSpecItem("衣长", 72.0)))
        val state = atMeasure().copy(stage = FlowStage.PATTERN, pattern = own)

        val (text, block) = events(state, "下一步")

        assertEquals(FlowStage.TRYON, block.stage)
        assertNull(block.pattern)
        assertTrue(text, text.contains("不是固定流程给的"))
        assertFalse(text, text.contains("正面和背面各一张"))
    }

    @Test
    fun `anything else is answered without moving on`() = runTest {
        val (text, block) = events(atMeasure(), "胸围 90，换成大衣")

        assertNull(block.stage)
        assertTrue(text, text.contains("固定流程不支持在对话里改数据"))
        assertEquals(listOf("下一步"), block.suggestions)
    }

    @Test
    fun `images are acknowledged but change nothing`() = runTest {
        val (text, block) = events(atMeasure().copy(stage = FlowStage.PATTERN), "就照这张图", images = listOf("/photos/ref.jpg"))

        assertNull(block.pattern)
        assertTrue(text, text.startsWith("收到你的图片。固定流程不会按图片改结果。"))
    }

    @Test
    fun `a request that was blocked gets the same reminder as the demo`() = runTest {
        val (text, block) = events(FlowState(), "下一步", blocked = "只有用户明确说「下一步」时才能进入下一阶段")

        assertTrue(text, text.startsWith("好的，我们还在「资料」这一步"))
        assertNull(block.stage)
    }

    @Test
    fun `measuring alone hands in the job and stops at the measurements`() = runTest {
        val (text, block) = events(FlowState(profile = confirmed), "下一步", module = FlowModule.MEASURE)

        assertEquals(FlowStage.MEASURE, block.stage)
        assertNotNull(block.measurements)
        assertTrue(text, text.contains("任务已提交给后端"))
        assertTrue(text, text.contains("存为你的体型"))
        // 量体模块到量体为止：不提醒说「下一步」
        assertFalse(text, text.contains("确认没问题就说「下一步」"))
        assertFalse(block.suggestions.contains("下一步"))

        val (later, still) = events(atMeasure(), "下一步", module = FlowModule.MEASURE)

        assertNull(still.stage)
        assertNull(still.pattern)
        assertTrue(later, later.contains("去试穿"))
        assertFalse(later, later.contains("「下一步」"))
    }

    @Test
    fun `patterning alone gives the sample pattern at once and goes no further`() = runTest {
        val start = FlowState(stage = FlowStage.PATTERN, profile = confirmed, measurements = fixedMeasurements(confirmed, sample))

        val (text, block) = events(start, FlowModule.PATTERN.opening(), module = FlowModule.PATTERN)

        assertEquals(FlowStage.PATTERN, block.stage)
        assertTrue(block.pattern?.fromBackend == true)
        assertTrue(text, text.contains("6 片裁片"))
        assertTrue(text, text.contains("版型已经保存了"))
        assertTrue(text, text.contains("去试穿"))

        val (again, still) = events(start.copy(pattern = block.pattern!!), "下一步", module = FlowModule.PATTERN)

        assertNull(still.stage)
        assertNull(still.pattern)
        assertTrue(again, again.contains("版型已经保存了"))
        assertFalse(again, again.contains("「下一步」"))

        val (withImage, unchanged) = events(start.copy(pattern = block.pattern!!), "就照这张图", images = listOf("/photos/ref.jpg"), module = FlowModule.PATTERN)

        assertNull(unchanged.pattern)
        assertTrue(withImage, withImage.startsWith("收到你的图片。"))
    }

    @Test
    fun `trying on alone shows the renders at once and next saves`() = runTest {
        val start = FlowState(
            stage = FlowStage.TRYON,
            profile = confirmed,
            measurements = fixedMeasurements(confirmed, sample),
            pattern = fixedPattern(sample),
        )

        val (text, block) = events(start, FlowModule.TRYON.opening(), module = FlowModule.TRYON)

        assertNull(block.stage)
        assertNull(block.pattern)
        assertTrue(text, text.contains("正面和背面各一张"))
        assertEquals(listOf("下一步"), block.suggestions)

        // 已经说过话了：不再重复介绍，也不会改衣服
        val talked = listOf(FlowMessage(1, FlowRole.USER, FlowModule.TRYON.opening()), FlowMessage(2, FlowRole.ASSISTANT, "好的"))
        val (later, still) = events(start, "袖子剪短一点", module = FlowModule.TRYON, history = talked)

        assertNull(still.stage)
        assertTrue(later, later.contains("固定流程不支持在对话里改衣服"))
        assertFalse(later, later.contains("正面和背面各一张"))

        val (done, saved) = events(start, "下一步", module = FlowModule.TRYON)

        assertEquals(FlowStage.DONE, saved.stage)
        assertEquals(DemoFlow.EXPORTS, saved.exports)
        assertTrue(done, done.contains("保存"))
    }

    @Test
    fun `trying on from a body puts on the sample suit at once`() = runTest {
        // 试穿不依赖制版：只拿着体型进来时，固定流程直接给样例那一份
        val bare = FlowState(stage = FlowStage.TRYON, profile = confirmed, measurements = fixedMeasurements(confirmed, sample))

        val (text, block) = events(bare, FlowModule.TRYON.opening(withGarment = false), module = FlowModule.TRYON)

        assertNull(block.stage)
        assertTrue(block.pattern?.fromBackend == true)
        assertTrue(text, text.contains("正面和背面各一张"))
        assertEquals(listOf("下一步"), block.suggestions)

        val (done, saved) = events(bare.copy(pattern = block.pattern!!), "下一步", module = FlowModule.TRYON)

        assertEquals(FlowStage.DONE, saved.stage)
        assertTrue(done, done.contains("保存"))
    }

    @Test
    fun `the panel outline is handed to the draft as it is`() {
        val pattern = fixedPattern(sample)

        val panel = pattern.artifacts?.panels?.single()
        assertEquals(listOf(listOf(0.0, 0.0), listOf(24.0, 0.0), listOf(24.0, 67.0), listOf(0.0, 67.0)), panel?.points)
        assertEquals(mapOf("button_count" to JsonPrimitive(2)), pattern.artifacts?.backendDesign)
        assertEquals(listOf(BACKEND_NOTE), pattern.notes)
    }
}
