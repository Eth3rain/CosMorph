package com.eth3rain.customtailoring.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 三个模块各自的对话：做没做完、哪段没聊完、哪些记录能当体型和版型、怎么开出下一段对话。 */
class FlowModuleTest {

    private val measured = BodyMeasurements(
        mapOf(MeasureId.HEIGHT to 170.0, MeasureId.WEIGHT to 65.0, MeasureId.CHEST to 92.0),
    )

    private val jacket = FlowPattern(spec = PatternSpec(category = GarmentCategory.JACKET))

    private val profile = FlowProfile(sex = Sex.FEMALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private fun conversation(stage: FlowStage, measurements: BodyMeasurements? = null, pattern: FlowPattern? = null) =
        FlowState(stage = stage, profile = profile, measurements = measurements, pattern = pattern)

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
        flow = stage?.let { conversation(it, measurements, pattern) },
    )

    private val body = record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured)

    private val garment = record("garment", FlowModule.PATTERN, FlowStage.PATTERN, measurements = measured, pattern = jacket)

    @Test
    fun `each module is finished by its own result`() {
        assertTrue(FlowModule.MEASURE.isFinished(conversation(FlowStage.MEASURE, measurements = measured)))
        // 模型进了量体这一步、还没给出数据，不算做完
        assertFalse(FlowModule.MEASURE.isFinished(conversation(FlowStage.MEASURE)))
        assertFalse(FlowModule.MEASURE.isFinished(conversation(FlowStage.MEASURE, measurements = BodyMeasurements())))

        assertTrue(FlowModule.PATTERN.isFinished(conversation(FlowStage.PATTERN, pattern = jacket)))
        assertFalse(FlowModule.PATTERN.isFinished(conversation(FlowStage.PATTERN)))

        assertTrue(FlowModule.TRYON.isFinished(conversation(FlowStage.DONE, pattern = jacket)))
        assertFalse(FlowModule.TRYON.isFinished(conversation(FlowStage.TRYON, pattern = jacket)))
    }

    @Test
    fun `the stages of a module run from its start to its end and on to the next module`() {
        assertEquals(listOf(FlowStage.INFO, FlowStage.MEASURE), FlowModule.MEASURE.stages)
        assertEquals(listOf(FlowStage.PATTERN), FlowModule.PATTERN.stages)
        assertEquals(listOf(FlowStage.TRYON, FlowStage.DONE), FlowModule.TRYON.stages)

        // 量体做完直接去试穿，制版做完也是；试穿不依赖制版
        assertEquals(FlowModule.TRYON, FlowModule.MEASURE.next)
        assertEquals(FlowModule.TRYON, FlowModule.PATTERN.next)
        assertNull(FlowModule.TRYON.next)
    }

    @Test
    fun `saying next after a module is finished points to the next module`() {
        // 量体和制版做完就停：再问模型也没用，页面直接告诉用户去哪
        assertTrue(FlowModule.MEASURE.finishedNotice().contains("去试穿"))
        assertFalse(FlowModule.MEASURE.finishedNotice().contains("去制版"))
        assertTrue(FlowModule.PATTERN.finishedNotice().contains("去试穿"))
        assertFalse(FlowModule.MEASURE.finishedNotice().contains("「下一步」"))
        // 试穿里说「下一步」是真的去保存
        assertEquals("", FlowModule.TRYON.finishedNotice())
    }

    @Test
    fun `an unfinished conversation is described by the result it is missing`() {
        // 询问框里不说停在「制版」这一步：制版只有一个环节，这样说没有意义
        assertEquals("还没量完", FlowModule.MEASURE.unfinishedText)
        assertEquals("还没出版型", FlowModule.PATTERN.unfinishedText)
        assertEquals("还没保存", FlowModule.TRYON.unfinishedText)
    }

    @Test
    fun `saying next in a finished module is answered by the page instead of the model`() {
        val done = conversation(FlowStage.MEASURE, measurements = measured)

        assertEquals(FlowModule.MEASURE.finishedNotice(), FlowModule.MEASURE.noticeWhenDone("下一步", done))
        assertEquals(FlowModule.MEASURE.finishedNotice(), FlowModule.MEASURE.noticeWhenDone(" 去试穿 ", done))
        // 不是要前进的话照常聊：量完还能在对话里改数据
        assertNull(FlowModule.MEASURE.noticeWhenDone("肩宽再宽一点", done))
        // 还没量完时不拦，交给模型
        assertNull(FlowModule.MEASURE.noticeWhenDone("下一步", conversation(FlowStage.INFO)))

        assertEquals(FlowModule.PATTERN.finishedNotice(), FlowModule.PATTERN.noticeWhenDone("下一步", conversation(FlowStage.PATTERN, pattern = jacket)))
        assertNull(FlowModule.PATTERN.noticeWhenDone("下一步", conversation(FlowStage.PATTERN)))
        // 试穿里的「下一步」是真的去保存，页面不拦
        assertNull(FlowModule.TRYON.noticeWhenDone("下一步", conversation(FlowStage.DONE, pattern = jacket)))
    }

    @Test
    fun `the first message of a module is not a request to advance`() {
        // 第一句话里带了「下一步」这类词，前端就会当成要前进
        FlowModule.entries.forEach { module ->
            assertFalse(module.name, FlowRules.isAdvanceRequest(module.opening()))
            assertTrue(module.opening().isNotBlank())
        }
        assertEquals(FlowRequest.OPENING, FlowModule.MEASURE.opening())
        // 试穿带着版型进来时是试这件衣服；只拿着体型进来时还没有衣服
        assertEquals("帮我试试这件衣服", FlowModule.TRYON.opening(withGarment = true))
        assertEquals("我想试穿一件衣服", FlowModule.TRYON.opening(withGarment = false))
        assertFalse(FlowRules.isAdvanceRequest(FlowModule.TRYON.opening(withGarment = false)))
    }

    @Test
    fun `a conversation from before the split belongs to the module where it stopped`() {
        assertEquals(FlowModule.MEASURE, FlowModule.ofStage(FlowStage.INFO))
        assertEquals(FlowModule.MEASURE, FlowModule.ofStage(FlowStage.MEASURE))
        assertEquals(FlowModule.PATTERN, FlowModule.ofStage(FlowStage.PATTERN))
        assertEquals(FlowModule.TRYON, FlowModule.ofStage(FlowStage.TRYON))
        // 已经走到保存的，没有哪个模块欠着它
        assertNull(FlowModule.ofStage(FlowStage.DONE))
    }

    @Test
    fun `the unfinished conversation is the newest one of that module`() {
        // 记录按从新到旧排
        val records = listOf(
            body,
            garment,
            record("old-tryon", null, FlowStage.TRYON, measurements = measured, pattern = jacket),
            record("measure", FlowModule.MEASURE, FlowStage.INFO),
        )

        assertEquals("measure", unfinishedConversation(records, FlowModule.MEASURE)?.id)
        // 版型出来了就算做完，不再问要不要接着聊
        assertNull(unfinishedConversation(records, FlowModule.PATTERN))
        // 拆开之前的那段停在试穿，点「试穿」时问
        assertEquals("old-tryon", unfinishedConversation(records, FlowModule.TRYON)?.id)
    }

    @Test
    fun `finished conversations and other modules are not offered`() {
        val records = listOf(
            body,
            record("old-pattern", null, FlowStage.PATTERN, measurements = measured),
            record("old-done", null, FlowStage.DONE, measurements = measured, pattern = jacket),
            record("photos", FlowModule.MEASURE),
        )

        assertNull(unfinishedConversation(records, FlowModule.MEASURE))
        // 旧的那段停在制版，只算制版的
        assertEquals("old-pattern", unfinishedConversation(records, FlowModule.PATTERN)?.id)
        assertNull(unfinishedConversation(records, FlowModule.TRYON))
        assertNull(unfinishedConversation(emptyList(), FlowModule.MEASURE))
    }

    @Test
    fun `bodies are measured records and old ones, not the copies inside other modules`() {
        val old = record("old", null, measurements = measured)
        val records = listOf(garment, record("tryon", FlowModule.TRYON, FlowStage.TRYON, measurements = measured, pattern = jacket), old, body, record("empty", FlowModule.MEASURE))

        assertEquals(listOf("old", "body"), records.bodies().map { it.id })
    }

    @Test
    fun `only pattern records and old ones with a pattern count as garments`() {
        // 旧版本（0.1.x）的制版结果只存在记录上，没有对话
        val old = record("old", null, pattern = null).copy(pattern = jacket.toPatternResult())

        assertTrue(garment.holdsGarment())
        assertTrue(old.holdsGarment())
        // 量体记录是体型；还没出版型的制版记录算不上版型
        assertFalse(body.holdsGarment())
        assertFalse(record("draft", FlowModule.PATTERN, FlowStage.PATTERN).holdsGarment())
        assertEquals(jacket.spec.category, old.flowPattern()?.spec?.category)
    }

    @Test
    fun `a module lists the bodies it can start from and measuring lists none`() {
        // 试穿不依赖制版：和制版一样，从体型开始
        val old = record("old", null, measurements = measured).copy(pattern = jacket.toPatternResult())
        val records = listOf(garment, body, old, record("tryon", FlowModule.TRYON, FlowStage.TRYON, measurements = measured, pattern = jacket))

        // 按列表原来的顺序（从新到旧）
        assertEquals(listOf("body", "old"), records.sourcesFor(FlowModule.PATTERN).map { it.id })
        assertEquals(listOf("body", "old"), records.sourcesFor(FlowModule.TRYON).map { it.id })
        assertTrue(records.sourcesFor(FlowModule.MEASURE).isEmpty())
    }

    @Test
    fun `a pattern conversation starts from a body and brings its data along`() {
        val started = body.startModule(FlowModule.PATTERN, "new", now = 20, userProfile = UserProfile())!!

        assertEquals("new", started.id)
        assertEquals(FlowModule.PATTERN, started.module)
        assertEquals("body", started.sourceId)
        assertNull(started.pattern)
        assertTrue(started.photoPaths.isEmpty())
        assertEquals(measured, started.measurements)

        val conversation = started.flow!!
        assertEquals(FlowStage.PATTERN, conversation.stage)
        assertEquals(measured, conversation.measurements)
        assertNull(conversation.pattern)
        assertEquals(profile, conversation.profile)
        // 页面打开时才说第一句话
        assertTrue(conversation.messages.isEmpty())
        // 体型里的资料跟着带过来，详情页和导出要用
        assertEquals(profile.toHints(), started.hints)
    }

    @Test
    fun `a try-on conversation starts from a body without a garment`() {
        // 试穿不依赖制版：选一个体型就能开始，衣服在对话里定
        val started = body.startModule(FlowModule.TRYON, "new", now = 20, userProfile = UserProfile())!!

        assertEquals(FlowModule.TRYON, started.module)
        assertEquals("body", started.sourceId)
        assertNull(started.flow?.pattern)
        assertNull(started.pattern)
        assertEquals(FlowStage.TRYON, started.flow?.stage)
        assertEquals(measured, started.flow?.measurements)
        assertEquals(profile, started.flow?.profile)
        assertTrue(started.photoPaths.isEmpty())
    }

    @Test
    fun `a try-on conversation started from a pattern record brings the garment along`() {
        // 从制版接着去试穿：带着做好的版型，一进来就穿着这件衣服
        val started = garment.startModule(FlowModule.TRYON, "new", now = 20, userProfile = UserProfile(), keepGarment = true)!!

        assertEquals(FlowModule.TRYON, started.module)
        assertEquals("garment", started.sourceId)
        assertEquals(jacket, started.flow?.pattern)
        assertEquals(FlowStage.TRYON, started.flow?.stage)
        assertEquals(measured, started.flow?.measurements)
        // 记录上的制版结果也写一份，详情页照常能看
        assertEquals(jacket.toPatternResult(), started.pattern)
    }

    @Test
    fun `a body picked for try-on does not bring an old pattern along`() {
        // 旧版本（0.1.x）的记录既有量体数据也有制版结果：当成体型选进试穿时，还是先问想试穿什么
        val old = TailoringRecord(id = "old", createdAt = 10, measurements = measured, pattern = jacket.toPatternResult())

        assertNull(old.startModule(FlowModule.TRYON, "new", now = 20, userProfile = UserProfile())!!.pattern)
        assertEquals(jacket, old.startModule(FlowModule.TRYON, "new", now = 20, userProfile = UserProfile(), keepGarment = true)!!.flow?.pattern)
    }

    @Test
    fun `starting from a record saved before the split uses its hints and saved results`() {
        // 旧版本量体时填的性别、身高、体重存在辅助信息里；量体数据里也有身高体重
        val old = TailoringRecord(
            id = "old",
            createdAt = 10,
            hints = MeasurementHints(sex = Sex.MALE, heightCm = 175.0, weightKg = 70.0),
            measurements = measured,
            demoData = true,
        )

        val started = old.startModule(FlowModule.PATTERN, "new", now = 20, userProfile = UserProfile(heightCm = 180.0))!!
        val profile = started.flow!!.profile

        assertEquals(Sex.MALE, profile.sex)
        assertEquals(175.0, profile.heightCm!!, 0.0)
        assertEquals(70.0, profile.weightKg!!, 0.0)
        assertTrue(profile.confirmed)
        // 演示数据的标记跟着走：从这里做出的版型，导出时也要标明
        assertTrue(started.demoData)
    }

    @Test
    fun `nothing starts from a record without the needed data`() {
        val photosOnly = record("photos", FlowModule.MEASURE)

        assertNull(photosOnly.startModule(FlowModule.PATTERN, "new", now = 20, userProfile = UserProfile()))
        // 没有量体数据的记录不能拿去试穿（衣服可以进去再定，体型不行）
        assertNull(photosOnly.startModule(FlowModule.TRYON, "new", now = 20, userProfile = UserProfile()))
        // 量体总是从选照片开始
        assertThrows(IllegalArgumentException::class.java) {
            body.startModule(FlowModule.MEASURE, "new", now = 20, userProfile = UserProfile())
        }
    }
}
