package com.eth3rain.customtailoring.ui.community

import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.EditBlock
import com.eth3rain.customtailoring.markdown.EditorDoc
import com.eth3rain.customtailoring.markdown.mediaMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 发布页什么时候能点「发布」，图和视频的名额怎么数。 */
class ComposeStateTest {

    private fun body(vararg blocks: EditBlock) = EditorDoc(blocks.toList(), nextId = blocks.size.toLong())

    @Test
    fun `a title or zone alone is not enough, the body or a cover is needed`() {
        val loaded = ComposeUiState(loaded = true, title = "只有标题", zone = PostZone.SHOWCASE)

        assertFalse(loaded.canSubmit)
        assertTrue(loaded.copy(doc = loaded.doc.setText(0, "有正文")).canSubmit)
        assertTrue(loaded.copy(doc = loaded.doc.setText(0, "不选分区也能发"), zone = null).canSubmit)
        // 只有置顶也能发
        assertTrue(loaded.copy(covers = listOf("/img/a.jpg")).canSubmit)
        assertTrue(loaded.copy(coverVideo = "/v/a.mp4").canSubmit)
        // 正文里只有图或视频也能发
        assertTrue(loaded.copy(doc = body(EditBlock.Media(0, "/img/a.jpg"), EditBlock.Text(1, ""))).canSubmit)
        assertTrue(loaded.copy(doc = body(EditBlock.Formula(0, "x^2"), EditBlock.Text(1, ""))).canSubmit)
    }

    @Test
    fun `nothing can be published before loading, by a local account, while importing or while saving`() {
        val ready = ComposeUiState(loaded = true, doc = EditorDoc.empty().setText(0, "正文"))

        assertTrue(ready.canSubmit)
        assertFalse(ready.copy(loaded = false).canSubmit)
        assertFalse(ready.copy(canPublish = false).canSubmit)
        assertFalse(ready.copy(importing = true).canSubmit)
        assertFalse(ready.copy(busy = true).canSubmit)
    }

    @Test
    fun `pictures and videos are counted with the cover`() {
        val state = ComposeUiState(
            loaded = true,
            covers = listOf("/img/cover.jpg"),
            doc = body(EditBlock.Text(0, "先量体"), EditBlock.Media(1, "/img/a.jpg"), EditBlock.Media(2, "/v/b.mp4"), EditBlock.Text(3, "")),
        )

        assertEquals(2, state.pictureCount)
        assertEquals(1, state.videoCount)
        assertEquals(1, state.bodyPictureCount)
        assertEquals(1, state.bodyVideoCount)
        assertTrue(state.hasPhotos)

        // 置顶换成视频：算视频的名额，不算图片的
        val videoCover = state.copy(covers = emptyList(), coverVideo = "/v/cover.mp4")
        assertEquals(1, videoCover.pictureCount)
        assertEquals(2, videoCover.videoCount)

        // 置顶的图有好几张：都算
        val several = state.copy(covers = listOf("/img/1.jpg", "/img/2.jpg", "/img/3.jpg"))
        assertEquals(4, several.pictureCount)
        assertEquals(1, several.videoCount)
        assertTrue(several.hasCover)
        assertFalse(state.copy(covers = emptyList()).hasCover)
        assertTrue(videoCover.hasCover)

        // 只有视频：谈不上授权用作拍摄示例
        val onlyVideos = state.copy(covers = emptyList(), coverVideo = "/v/cover.mp4", doc = body(EditBlock.Media(0, "/v/c.mp4"), EditBlock.Text(1, "")))
        assertEquals(0, onlyVideos.pictureCount)
        assertFalse(onlyVideos.hasPhotos)

        // 老写法的动态没有置顶、只有文字时也发得出去，但不算有照片
        val plain = ComposeUiState(loaded = true, doc = EditorDoc.fromMarkdown("浴衣做好了"))
        assertEquals(0, plain.pictureCount)
        assertFalse(plain.hasPhotos)
    }

    @Test
    fun `what gets stored is the markdown of the blocks with the cover on top`() {
        val state = ComposeUiState(
            loaded = true,
            covers = listOf("/img/cover.jpg"),
            doc = EditorDoc.fromMarkdown("先量体\n\n" + mediaMarkdown("/img/a.jpg") + "\n\n" + mediaMarkdown("/v/b.mp4")),
        )

        assertEquals("先量体\n\n" + mediaMarkdown("/img/a.jpg") + "\n\n" + mediaMarkdown("/v/b.mp4"), state.markdown)
        // 最后一块永远是文字，空的那块不占地方
        assertEquals("", state.doc.blocks.last().let { (it as EditBlock.Text).source })
    }

    @Test
    fun `leaving is asked about only when something changed since the page opened`() {
        // 新发的动态：刚打开什么都没有，不算有改动；只有空白的也不算
        val fresh = ComposeUiState(loaded = true)
        assertFalse(fresh.dirty)
        assertFalse(fresh.copy(doc = EditorDoc.empty().setText(0, "   ")).dirty)
        assertFalse(fresh.copy(title = "  ").dirty)
        // 写了标题、正文、加了置顶、选了分区都算
        assertTrue(fresh.copy(title = "置顶比例测试").dirty)
        assertTrue(fresh.copy(doc = EditorDoc.empty().setText(0, "正文")).dirty)
        assertTrue(fresh.copy(covers = listOf("/img/a.jpg")).dirty)
        assertTrue(fresh.copy(coverVideo = "/v/a.mp4").dirty)
        assertTrue(fresh.copy(zone = PostZone.GUIDE).dirty)
        // 正在导入不算内容
        assertFalse(fresh.copy(importing = true).dirty)

        // 修改：和打开时一样就不算有改动，标题两头的空白也不算
        val opened = ComposeContent("浴衣", "正文", listOf("/img/a.jpg"), null, PostZone.GUIDE, true)
        val editing = ComposeUiState(
            loaded = true,
            editingId = "p1",
            title = "浴衣",
            covers = listOf("/img/a.jpg"),
            doc = EditorDoc.fromMarkdown("正文"),
            zone = PostZone.GUIDE,
            allowAsExample = true,
            opened = opened,
        )
        assertFalse(editing.dirty)
        assertFalse(editing.copy(title = " 浴衣 ").dirty)
        assertTrue(editing.copy(covers = emptyList()).dirty)
        assertTrue(editing.copy(allowAsExample = false).dirty)
        assertTrue(editing.copy(zone = null).dirty)

        // 要编辑的动态已经不在了：谈不上改动
        assertFalse(ComposeUiState(loaded = true, missing = true, title = "x").dirty)
    }
}
