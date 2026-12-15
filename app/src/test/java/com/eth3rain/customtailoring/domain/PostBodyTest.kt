package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.markdown.mediaMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 动态的正文：新版存 Markdown，老版只有一段文字加一排配图，打开时现算成一样的样子。 */
class PostBodyTest {

    private val old = Post(
        id = "p1",
        authorId = CommunityUser.ME,
        createdAt = 1,
        text = "做了一件浴衣 #浴衣",
        imagePaths = listOf("/img/a.jpg", "/img/b.jpg", "/img/c.jpg"),
    )

    @Test
    fun `a post from before Markdown bodies puts its first picture on top and the rest after the text`() {
        assertEquals("/img/a.jpg", old.coverPath)
        assertEquals("做了一件浴衣 #浴衣\n\n" + mediaMarkdown("/img/b.jpg") + "\n\n" + mediaMarkdown("/img/c.jpg"), old.body)
        assertEquals(listOf("/img/a.jpg", "/img/b.jpg", "/img/c.jpg"), old.mediaPaths)

        // 只有文字的：没有置顶，正文就是那段文字
        val words = old.copy(imagePaths = emptyList())
        assertNull(words.coverPath)
        assertEquals(words.text, words.body)

        // 老动态没有存过置顶：第一张配图就是置顶图，详情页按它画置顶区
        assertEquals(listOf("/img/a.jpg"), old.coverPictures)
        assertTrue(old.hasPinned)
        assertEquals(listOf("/img/a.jpg", "/img/b.jpg", "/img/c.jpg"), old.picturePaths)
        assertFalse(words.hasPinned)
        assertEquals(emptyList<String>(), words.coverPictures)
    }

    @Test
    fun `a new post with nothing pinned has its pictures in the body only`() {
        // 新版的动态故意不置顶、图都放在正文里：详情页没有置顶区；卡片照样拿第一张图当封面
        val draft = PostDraft.of("正文\n\n" + mediaMarkdown("/img/body.jpg"))
        val post = old.copy(content = draft.content, text = draft.text, covers = draft.covers, imagePaths = draft.imagePaths)

        assertFalse(post.hasPinned)
        assertEquals(emptyList<String>(), post.coverPictures)
        assertEquals("/img/body.jpg", post.coverPath)
        assertEquals(listOf("/img/body.jpg"), post.picturePaths)

        // 置顶了视频的：有置顶
        assertTrue(old.copy(content = "正文", cover = "/v/top.mp4").hasPinned)
    }

    @Test
    fun `a post with a Markdown body uses it as it is with its cover on top`() {
        val post = old.copy(
            content = "## 标题\n\n正文",
            cover = "/img/top.jpg",
            imagePaths = listOf("/img/top.jpg", "/img/b.jpg"),
            videoPaths = listOf("/v/a.mp4"),
        )

        assertEquals("## 标题\n\n正文", post.body)
        assertEquals("/img/top.jpg", post.coverPath)
        assertEquals(listOf("/img/top.jpg", "/img/b.jpg", "/v/a.mp4"), post.mediaPaths)
        // 置顶是视频
        assertEquals("/v/top.mp4", post.copy(cover = "/v/top.mp4").coverPath)
    }

    @Test
    fun `a draft worked out from the body finds the plain text the pictures and the videos`() {
        val body = "## 净胸围怎么量\n\n公式 \$B = B_0 + e\$\n\n" + mediaMarkdown("/img/body.jpg") + "\n\n" +
            mediaMarkdown("/v/clip.mp4") + "\n\n又一张 " + mediaMarkdown("/img/body.jpg")

        val draft = PostDraft.of(body, covers = listOf("/img/cover.jpg"), title = "量体", zone = PostZone.GUIDE, allowAsExample = true)

        assertEquals(body, draft.content)
        assertEquals("净胸围怎么量\n公式 B = B_0 + e\n又一张", draft.text)
        assertEquals(listOf("/img/body.jpg"), draft.imagePaths)
        assertEquals(listOf("/v/clip.mp4"), draft.videoPaths)
        assertEquals(listOf("/img/cover.jpg"), draft.covers)
        assertEquals("量体", draft.title)
        assertEquals(PostZone.GUIDE, draft.zone)
        assertTrue(draft.allowAsExample)

        // 置顶是视频：算进视频，不算配图，也没有置顶图
        val videoTop = PostDraft.of("正文", coverVideo = "/v/top.mp4")
        assertEquals(emptyList<String>(), videoTop.imagePaths)
        assertEquals(listOf("/v/top.mp4"), videoTop.videoPaths)
        assertEquals(emptyList<String>(), videoTop.covers)
        assertEquals("/v/top.mp4", videoTop.coverVideo)

        // 置顶的图有好几张：按先后排，重复的只留一个；和视频一起给了只认视频
        val several = PostDraft.of("正文", covers = listOf("/img/1.jpg", "/img/2.jpg", "/img/1.jpg"))
        assertEquals(listOf("/img/1.jpg", "/img/2.jpg"), several.covers)
        assertNull(several.coverVideo)
        val both = PostDraft.of("正文", covers = listOf("/img/1.jpg"), coverVideo = "/v/top.mp4")
        assertEquals(emptyList<String>(), both.covers)
        assertEquals("/v/top.mp4", both.coverVideo)

        // 没有置顶；正文两头的空白去掉
        assertNull(PostDraft.of("正文").coverVideo)
        assertEquals(emptyList<String>(), PostDraft.of("正文").covers)
        assertEquals("正文", PostDraft.of("  正文  ").content)
        assertEquals("正文", PostDraft.of("  正文  ").text)
    }

    @Test
    fun `pinned pictures are listed in order and a pinned video means there are no pinned pictures`() {
        val post = old.copy(
            content = "正文",
            covers = listOf("/img/1.jpg", "/img/2.jpg"),
            imagePaths = listOf("/img/1.jpg", "/img/2.jpg", "/img/body.jpg"),
            videoPaths = listOf("/v/a.mp4"),
        )
        assertEquals(listOf("/img/1.jpg", "/img/2.jpg"), post.coverPictures)
        assertNull(post.coverVideo)
        assertEquals("/img/1.jpg", post.coverPath)
        assertEquals(listOf("/img/1.jpg", "/img/2.jpg", "/img/body.jpg"), post.picturePaths)
        assertEquals(listOf("/img/1.jpg", "/img/2.jpg", "/img/body.jpg", "/v/a.mp4"), post.mediaPaths)

        // 置顶的是视频：没有置顶图，封面是视频
        val video = post.copy(covers = emptyList(), cover = "/v/top.mp4")
        assertEquals("/v/top.mp4", video.coverVideo)
        assertEquals(emptyList<String>(), video.coverPictures)
        assertEquals("/v/top.mp4", video.coverPath)
        assertEquals(listOf("/v/top.mp4", "/img/1.jpg", "/img/2.jpg", "/img/body.jpg", "/v/a.mp4"), video.mediaPaths)
        // 万一存档里两个都有：只认视频，置顶图不算（它们的文件还记在 mediaPaths 里，不会被当成没人用删掉）
        val both = post.copy(cover = "/v/top.mp4")
        assertEquals(emptyList<String>(), both.coverPictures)
        assertEquals("/v/top.mp4", both.coverPath)
        assertTrue("/img/1.jpg" in both.mediaPaths)

        // 加多张置顶图之前存的：唯一的那张置顶图存在 cover 里
        val single = post.copy(covers = emptyList(), cover = "/img/1.jpg")
        assertEquals(listOf("/img/1.jpg"), single.coverPictures)
        assertEquals("/img/1.jpg", single.coverPath)
    }

    @Test
    fun `a save without the new fields still opens and counts as a plain post`() {
        // 加正文字段之前的存档里一条动态只有这些
        val post = Post(id = "p9", authorId = "me", createdAt = 5, text = "以前的动态", imagePaths = listOf("/img/old.jpg"))

        assertEquals("", post.content)
        assertNull(post.cover)
        assertEquals(listOf<String>(), post.videoPaths)
        assertEquals("以前的动态", post.body)
        assertFalse(post.isExample)
    }
}
