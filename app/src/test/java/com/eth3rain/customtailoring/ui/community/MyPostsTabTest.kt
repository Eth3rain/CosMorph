package com.eth3rain.customtailoring.ui.community

import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 「我的动态」的分类标签：每一档收哪些动态，计数行和空状态怎么写。 */
class MyPostsTabTest {

    private fun post(id: String, images: Int = 0, allowAsExample: Boolean = false) = Post(
        id = id,
        authorId = CommunityUser.ME,
        createdAt = 1,
        text = "文字",
        imagePaths = List(images) { "/$id-$it.jpg" },
        allowAsExample = allowAsExample,
    )

    @Test
    fun `pictures, words and examples are told apart`() {
        val posts = listOf(
            post("pics", images = 3),
            post("words"),
            post("example", images = 1, allowAsExample = true),
            post("consent-only", allowAsExample = true),
        )
        // 顺序不变（新的在前）
        assertEquals(listOf("pics", "words", "example", "consent-only"), posts.inTab(MyPostsTab.ALL).map { it.id })
        assertEquals(listOf("pics", "example"), posts.inTab(MyPostsTab.PICTURES).map { it.id })
        assertEquals(listOf("words", "consent-only"), posts.inTab(MyPostsTab.WORDS).map { it.id })
        // 同意了、但没有照片的不算拍摄示例
        assertEquals(listOf("example"), posts.inTab(MyPostsTab.EXAMPLES).map { it.id })
    }

    @Test
    fun `the count line says what each tab holds`() {
        assertEquals("4 条动态", postCountLabel(MyPostsTab.ALL, 4))
        assertEquals("2 条图文", postCountLabel(MyPostsTab.PICTURES, 2))
        assertEquals("2 条文字", postCountLabel(MyPostsTab.WORDS, 2))
        assertEquals("0 条拍摄示例", postCountLabel(MyPostsTab.EXAMPLES, 0))
    }

    @Test
    fun `the tabs read 全部 图文 文字 拍摄示例 in that order`() {
        assertEquals(listOf("全部", "图文", "文字", "拍摄示例"), MyPostsTab.entries.map { it.label })
    }

    @Test
    fun `an empty page tells a local account to sign in first`() {
        // 本地账户：一页都没有动态时先说明为什么要注册或登录；哪一档空着，说明都是那一句
        assertEquals("云端账户才能发布动态", MyPostsTab.ALL.emptyTitle(canInteract = false))
        assertEquals("还没有发布过动态", MyPostsTab.ALL.emptyTitle(canInteract = true))
        val hint = MyPostsTab.ALL.emptySubtitle(canInteract = false)
        MyPostsTab.entries.forEach { assertEquals(hint, it.emptySubtitle(canInteract = false)) }
        // 云端账户：各档说什么样的动态会出现在这一档
        val subtitles = MyPostsTab.entries.map { it.emptySubtitle(canInteract = true) }
        assertEquals(MyPostsTab.entries.size, subtitles.distinct().size)
        assertEquals("还没有发布过动态", MyPostsTab.ALL.emptyTitle(canInteract = true))
        assertNotEquals(MyPostsTab.ALL.emptyTitle(canInteract = true), MyPostsTab.EXAMPLES.emptyTitle(canInteract = true))
    }
}
