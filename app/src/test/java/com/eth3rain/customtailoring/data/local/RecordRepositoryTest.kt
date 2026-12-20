package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.UserProfile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 删除记录时，它用到的图片要一起清掉，别的记录还在用的要留下。 */
class RecordRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun repository(): Pair<RecordRepository, File> {
        val files = folder.newFolder("files")
        return RecordRepository(File(files, "records"), AppJson) to files
    }

    private fun File.image(name: String): String = File(this, name).apply { writeText("image") }.path

    @Test
    fun `deleting a record removes the images only it used, including those sent in the conversation`() = runTest {
        val (repository, files) = repository()
        val measured = files.image("measure.jpg")
        val shared = files.image("shared.jpg")
        val sketch = files.image("sketch.png")
        val reference = files.image("reference.jpg")
        val mine = TailoringRecord(
            id = "a",
            createdAt = 1,
            photoPaths = listOf(measured, shared),
            // 勾勒图记在制版结果里，参考图只出现在对话里
            pattern = FlowPattern(spec = PatternSpec(source = PatternSource.SKETCH, referencePhotoPaths = listOf(sketch)))
                .toPatternResult(),
            flow = FlowState(
                pattern = FlowPattern(spec = PatternSpec(source = PatternSource.SKETCH, referencePhotoPaths = listOf(sketch))),
                messages = listOf(
                    FlowMessage(1, FlowRole.USER, "这是我勾勒的款式", imagePaths = listOf(sketch)),
                    FlowMessage(2, FlowRole.USER, "就按照图片上的效果来", imagePaths = listOf(reference)),
                ),
            ),
        )
        val other = TailoringRecord(id = "b", createdAt = 2, photoPaths = listOf(shared))
        repository.save(mine)
        repository.save(other)

        repository.delete("a")

        assertFalse(File(measured).exists())
        assertFalse(File(sketch).exists())
        assertFalse(File(reference).exists())
        // 另一条记录还在用这张照片
        assertTrue(File(shared).exists())
        assertNull(repository.get("a"))
        assertNotNull(repository.get("b"))
    }

    @Test
    fun `deleting a record leaves files outside the app alone`() = runTest {
        val (repository, files) = repository()
        val outside = folder.newFile("outside.jpg").apply { writeText("keep") }
        val mine = TailoringRecord(
            id = "a",
            createdAt = 1,
            flow = FlowState(messages = listOf(FlowMessage(1, FlowRole.USER, "看看这张", imagePaths = listOf(outside.path)))),
        )
        repository.save(mine)

        repository.delete("a")

        assertTrue(outside.exists())
    }

    @Test
    fun `new records belong to measuring and another module starts from an existing record`() = runTest {
        val (repository, _) = repository()
        val measured = BodyMeasurements(mapOf(MeasureId.HEIGHT to 170.0, MeasureId.CHEST to 92.0))
        val profile = FlowProfile(sex = Sex.FEMALE, heightCm = 170.0, weightKg = 65.0, confirmed = true)

        val body = repository.create()
        assertEquals(FlowModule.MEASURE, body.module)

        val saved = repository.save(body.copy(flow = FlowState(stage = FlowStage.MEASURE, profile = profile, measurements = measured)))
        assertNull(repository.startModule(FlowModule.PATTERN, saved.id, UserProfile()))
        assertNull(repository.startModule(FlowModule.TRYON, saved.id, UserProfile()))
        val started = repository.startModule(FlowModule.PATTERN, saved.id, UserProfile(), garmentPhotos = listOf("coat.jpg"))!!
        assertEquals(listOf("coat.jpg"), started.garmentPhotoPaths)
        assertNull(repository.startModule(FlowModule.TRYON, started.id, UserProfile(), keepGarment = true))
        val fitting = repository.startModule(FlowModule.TRYON, started.id, UserProfile(),
            keepGarment = true, garmentPhotos = listOf("new.jpg"))!!
        assertEquals(listOf("new.jpg"), fitting.garmentPhotoPaths)

        assertEquals(FlowModule.PATTERN, started.module)
        assertEquals(saved.id, started.sourceId)
        assertEquals(FlowStage.PATTERN, started.flow?.stage)
        assertEquals(measured, started.flow?.measurements)
        assertNull(started.flow?.pattern)
        // 存下来了，重新读出来还在
        assertEquals(FlowModule.PATTERN, repository.get(started.id)?.module)
        assertEquals(saved.id, repository.get(started.id)?.sourceId)
        // 原来那条没被改动
        assertEquals(FlowModule.MEASURE, repository.get(saved.id)?.module)
    }

    @Test
    fun `a module cannot start from a record that is gone or lacks the data`() = runTest {
        val (repository, _) = repository()
        val photosOnly = repository.save(TailoringRecord(id = "photos", createdAt = 1, module = FlowModule.MEASURE))

        assertNull(repository.startModule(FlowModule.PATTERN, "photos", UserProfile(), garmentPhotos = listOf("coat.jpg")))
        // 体型没有版型，拿去试穿不了
        assertNull(repository.startModule(FlowModule.TRYON, photosOnly.id, UserProfile(), garmentPhotos = listOf("coat.jpg")))
        assertNull(repository.startModule(FlowModule.PATTERN, "deleted", UserProfile(), garmentPhotos = listOf("coat.jpg")))
    }

    @Test
    fun `records saved before the split have no module`() = runTest {
        val (repository, files) = repository()
        // 拆开之前存下的文件：没有 module，也没有 sourceId
        File(files, "records/old.json").writeText("""{"id":"old","createdAt":1,"updatedAt":1,"name":"old"}""")

        repository.ensureLoaded()

        val old = repository.get("old")!!
        assertNull(old.module)
        assertNull(old.sourceId)
    }
}
