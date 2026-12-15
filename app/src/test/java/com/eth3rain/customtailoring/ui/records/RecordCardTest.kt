package com.eth3rain.customtailoring.ui.records

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.TailoringRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「我的记录」的卡片：封面按什么分成 体型 / 版型 / 试穿，状态什么时候算做完，计数行怎么写。 */
class RecordCardTest {

    private val measured = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 92.0))

    private val jacket = FlowPattern(spec = PatternSpec(category = GarmentCategory.JACKET))

    private val profile = FlowProfile(sex = Sex.FEMALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

    private fun record(
        id: String,
        module: FlowModule?,
        stage: FlowStage,
        measurements: BodyMeasurements? = null,
        pattern: FlowPattern? = null,
        photos: List<String> = emptyList(),
        sent: List<String> = emptyList(),
    ) = TailoringRecord(
        id = id,
        createdAt = 10,
        module = module,
        photoPaths = photos,
        measurements = measurements,
        flow = FlowState(
            stage = stage,
            profile = profile,
            measurements = measurements,
            pattern = pattern,
            messages = if (sent.isEmpty()) emptyList() else listOf(FlowMessage(id = 1, role = FlowRole.USER, text = "照这个做", imagePaths = sent)),
        ),
    )

    @Test
    fun `a record's cover follows its module`() {
        assertEquals(RecordKind.BODY, record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured).coverKind())
        // 还没出版型的制版记录也是版型的样子
        assertEquals(RecordKind.PATTERN, record("draft", FlowModule.PATTERN, FlowStage.PATTERN).coverKind())
        assertEquals(RecordKind.TRYON, record("worn", FlowModule.TRYON, FlowStage.DONE, measurements = measured, pattern = jacket).coverKind())
        // 只选了照片、还没进对话的量体记录
        assertEquals(RecordKind.BODY, TailoringRecord(id = "photos", createdAt = 1, module = FlowModule.MEASURE).coverKind())
    }

    @Test
    fun `old records without a module get the cover of what they hold`() {
        // 拆开之前的整段对话和 v0.1.x 的记录：有版型的是版型，只有量体数据的是体型，什么都没有的是「记录」
        assertEquals(RecordKind.PATTERN, record("done", null, FlowStage.DONE, measurements = measured, pattern = jacket).coverKind())
        assertEquals(RecordKind.PATTERN, TailoringRecord(id = "v01-garment", createdAt = 1, pattern = jacket.toPatternResult()).coverKind())
        assertEquals(RecordKind.BODY, record("measuring", null, FlowStage.PATTERN, measurements = measured).coverKind())
        assertEquals(RecordKind.BODY, TailoringRecord(id = "v01-body", createdAt = 1, measurements = measured).coverKind())
        assertEquals(RecordKind.PLAIN, TailoringRecord(id = "empty", createdAt = 1).coverKind())
    }

    @Test
    fun `a record is done when its module is finished, or when an old one says so`() {
        assertTrue(record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured).isDone())
        assertFalse(record("start", FlowModule.MEASURE, FlowStage.INFO).isDone())
        assertFalse(record("fitting", FlowModule.TRYON, FlowStage.TRYON, measurements = measured, pattern = jacket).isDone())
        assertTrue(record("worn", FlowModule.TRYON, FlowStage.DONE, measurements = measured, pattern = jacket).isDone())

        assertTrue(record("done", null, FlowStage.DONE, measurements = measured, pattern = jacket).isDone())
        assertTrue(TailoringRecord(id = "v01-body", createdAt = 1, measurements = measured).isDone())
        assertFalse(record("half", null, FlowStage.PATTERN, measurements = measured).isDone())
        assertFalse(TailoringRecord(id = "empty", createdAt = 1).isDone())
    }

    private val sketched = jacket.copy(spec = jacket.spec.copy(source = PatternSource.SKETCH, referencePhotoPaths = listOf("/sketch.png")))
    private val referenced = jacket.copy(spec = jacket.spec.copy(source = PatternSource.REFERENCE, referencePhotoPaths = listOf("/ref.jpg")))

    private fun TailoringRecord.coverPath(): String? = coverPicture()?.path

    @Test
    fun `a body record is covered by the photo taken for measuring, then by anything sent in the chat`() {
        val photo = record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured, photos = listOf("/front.jpg", "/side.jpg"))
        assertEquals("/front.jpg", photo.coverPath())
        assertEquals(CoverFit.PHOTO, photo.coverPicture()?.fit)
        // v0.1.x 只存了结果的记录也是体型
        assertEquals("/front.jpg", TailoringRecord(id = "v01", createdAt = 1, photoPaths = listOf("/front.jpg"), measurements = measured).coverPath())
        // 对话里发的图排在量体照片后面；只有它时就用它
        assertEquals("/front.jpg", record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured, photos = listOf("/front.jpg"), sent = listOf("/chat.jpg")).coverPath())
        assertEquals("/chat.jpg", record("body", FlowModule.MEASURE, FlowStage.MEASURE, measurements = measured, sent = listOf("/chat.jpg")).coverPath())
        assertNull(record("bare", FlowModule.MEASURE, FlowStage.INFO).coverPicture())
    }

    @Test
    fun `a pattern or try-on record is covered by the garment picture first`() {
        // 版型上记下的参考图 / 勾勒图最优先，哪怕记录里还有量体照片
        val garment = record("garment", FlowModule.PATTERN, FlowStage.PATTERN, measurements = measured, pattern = referenced, photos = listOf("/front.jpg"))
        assertEquals("/ref.jpg", garment.coverPath())
        assertEquals(CoverFit.PICTURE, garment.coverPicture()?.fit)
        // 勾勒图整张放进来
        assertEquals(CoverFit.SKETCH, record("worn", FlowModule.TRYON, FlowStage.DONE, measurements = measured, pattern = sketched).coverPicture()?.fit)
        // 还没出版型：对话里发的那张图。参考图居中裁；应用存下来的勾勒图（文件名带 sketch_）不用等版型记下来源，也整张放
        val draft = record("draft", FlowModule.PATTERN, FlowStage.PATTERN, sent = listOf("/sent.jpg"))
        assertEquals("/sent.jpg", draft.coverPath())
        assertEquals(CoverFit.PICTURE, draft.coverPicture()?.fit)
        val drawn = record("drawn", FlowModule.TRYON, FlowStage.TRYON, sent = listOf("/data/photos/sketch_1.png", "/ref.jpg"))
        assertEquals("/data/photos/sketch_1.png", drawn.coverPath())
        assertEquals(CoverFit.SKETCH, drawn.coverPicture()?.fit)
        assertEquals(CoverFit.PICTURE, record("draft", FlowModule.PATTERN, FlowStage.PATTERN, sent = listOf("/data/photos/sketchbook.png")).coverPicture()?.fit)
        // 版型上记的来源不是勾勒，但其中一张的文件名是勾勒图：也整张放
        val mixed = referenced.copy(spec = referenced.spec.copy(referencePhotoPaths = listOf("/data/photos/sketch_2.png")))
        assertEquals(CoverFit.SKETCH, record("mixed", FlowModule.PATTERN, FlowStage.PATTERN, pattern = mixed).coverPicture()?.fit)
        // 没有衣服的图才轮到量体照片；什么都没有就空
        assertEquals("/front.jpg", record("draft", FlowModule.PATTERN, FlowStage.PATTERN, photos = listOf("/front.jpg")).coverPath())
        assertNull(record("draft", FlowModule.PATTERN, FlowStage.PATTERN).coverPicture())
        // 只发过文字、没带图的那些消息不算
        assertNull(record("measuring", null, FlowStage.PATTERN, measurements = measured, pattern = jacket).coverPicture())
    }

    @Test
    fun `the count line counts records, bodies, patterns or try-ons`() {
        assertEquals("3 条记录", recordCountLabel(null, 3))
        assertEquals("1 个体型", recordCountLabel(FlowModule.MEASURE, 1))
        assertEquals("0 个版型", recordCountLabel(FlowModule.PATTERN, 0))
        assertEquals("2 条试穿", recordCountLabel(FlowModule.TRYON, 2))
    }

    @Test
    fun `every kind of cover has its own label and icon`() {
        assertEquals(listOf("体型", "版型", "试穿", "记录"), RecordKind.entries.map { it.label })
        // Material 的图标各自是同一个对象，按引用比就行：四种各不相同
        val icons = RecordKind.entries.map { it.icon() }
        assertEquals(icons.size, icons.distinct().size)
    }
}
