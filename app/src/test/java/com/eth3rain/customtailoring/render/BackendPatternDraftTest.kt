package com.eth3rain.customtailoring.render

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.FlowArtifacts
import com.eth3rain.customtailoring.domain.FlowPanel
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 版型是后端直接给的裁片时，展开图画那几片裁片，不按量体数据推算，也不画缝份、不标片数。 */
class BackendPatternDraftTest {

    private val panels = listOf(
        FlowPanel("back", "后片", listOf(listOf(0.0, 0.0), listOf(24.0, 0.0), listOf(24.0, 67.0), listOf(0.0, 67.0))),
        FlowPanel("collar", "领片", listOf(listOf(0.0, 0.0), listOf(29.0, 0.0), listOf(29.0, 12.0), listOf(0.0, 12.0))),
        FlowPanel("sleeve", "大袖", listOf(listOf(-12.0, 0.0), listOf(12.0, 0.0), listOf(12.0, 60.0), listOf(-12.0, 60.0))),
    )

    private fun backendPattern(panels: List<FlowPanel> = this.panels) = FlowPattern(
        artifacts = FlowArtifacts(title = "男西装 · 后端版型", panels = panels),
    )

    @Test
    fun `backend panels are drawn as they are whatever the measurements say`() {
        val body = Anthropometry.referenceSet(heightCm = 150.0, weightKg = 40.0, sex = Sex.FEMALE)

        val draft = PatternDrafts.build(backendPattern(), body, Sex.FEMALE)

        assertEquals("男西装 · 后端版型", draft.title)
        assertEquals(listOf("后片", "领片", "大袖"), draft.pieces.map { it.name })
        assertEquals(24.0, draft.pieces[0].width, 1e-9)
        assertEquals(67.0, draft.pieces[0].height, 1e-9)
        // 负坐标也照搬：裁片在纸上的位置由排版决定
        assertEquals(listOf(DraftPoint(-12.0, 0.0), DraftPoint(12.0, 0.0), DraftPoint(12.0, 60.0), DraftPoint(-12.0, 60.0)), draft.pieces[2].outline)
    }

    @Test
    fun `nothing is claimed that the backend did not give`() {
        val draft = PatternDrafts.build(backendPattern(), Anthropometry.referenceSet(175.0, 70.0, Sex.MALE), Sex.MALE)

        // 缝份、裁剪片数、辅助线、布纹方向后端都没有给
        assertNull(draft.seamCm)
        draft.pieces.forEach { piece ->
            assertNull(piece.count)
            assertEquals(piece.name, piece.label)
            assertTrue(piece.marks.isEmpty())
            assertTrue(piece.grain.isEmpty())
            assertTrue(piece.dots.isEmpty())
        }
    }

    @Test
    fun `a pattern without backend panels still gets the app's own block`() {
        val body = Anthropometry.referenceSet(175.0, 70.0, Sex.MALE)
        val plain = FlowPattern(spec = com.eth3rain.customtailoring.domain.PatternSpec(category = com.eth3rain.customtailoring.domain.GarmentCategory.JACKET))

        val draft = PatternDrafts.build(plain, body, Sex.MALE)

        assertTrue(draft.title, draft.title.endsWith("· 基础版型"))
        assertEquals(PatternDrafts.SEAM_CM, draft.seamCm)
        assertTrue(draft.pieces.all { it.count == 2 })
        assertFalse(draft.pieces.any { it.name == "前侧片" || it.name == "大袖" })
    }

    @Test
    fun `backend panels can be laid out on a sheet without running off it`() {
        val draft = PatternDrafts.build(backendPattern(), Anthropometry.referenceSet(175.0, 70.0, Sex.MALE), Sex.MALE)

        val sheet = PatternDrafts.layout(draft)

        assertEquals(draft.pieces.size, sheet.origins.size)
        draft.pieces.forEachIndexed { index, piece ->
            val origin = sheet.origins[index]
            val left = origin.x + piece.origin.x
            val top = origin.y + piece.origin.y
            val right = left + piece.width
            val bottom = top + piece.height
            assertTrue("第 $index 片伸出了左边", left >= sheet.marginCm - 1e-6)
            assertTrue("第 $index 片伸出了上边", top >= sheet.marginCm + sheet.titleCm - 1e-6)
            assertTrue("第 $index 片伸出了右边", right <= sheet.widthCm - sheet.marginCm + 1e-6)
            assertTrue("第 $index 片伸出了下边", bottom <= sheet.heightCm - sheet.marginCm + 1e-6)
        }
        // 没有缝份线时裁片之间照旧留出空隙
        val first = draft.pieces[0]
        val second = draft.pieces[1]
        val firstRight = sheet.origins[0].x + first.origin.x + first.width
        val secondLeft = sheet.origins[1].x + second.origin.x
        assertTrue(firstRight < secondLeft || sheet.origins[0].y + first.origin.y + first.height <= sheet.origins[1].y + second.origin.y)
    }
}
