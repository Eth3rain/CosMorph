package com.eth3rain.customtailoring.ui.community

import com.eth3rain.customtailoring.domain.Comment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 动态详情页什么时候滚到评论：只有本人刚发出一条评论才滚，打开页面时不滚。 */
class PostDetailScrollTest {

    private fun comment(id: String) = Comment(id = id, postId = "p1", authorId = "u_ling", createdAt = 10, text = "评论")

    // 这条动态本来就有的三条评论
    private val existing = listOf(comment("c1"), comment("c2"), comment("c3"))

    @Test
    fun `opening a post that already has comments does not scroll`() {
        // 2026-12-11 用户报的：带评论的帖子一点开就滚到最底部。原因是把「评论从没有读到有」当成了刚发的评论
        assertNull(scrollTarget(added = null, comments = existing))
    }

    @Test
    fun `a comment I just sent is scrolled to once the list has it`() {
        // 评论先写进仓库、页面上的列表随后才更新：列表里还没有它的时候不滚
        assertNull(scrollTarget(added = comment("mine"), comments = existing))

        // 列表前两项是「标题和作者」和「评论」标题，所以第四条评论在第 5 项
        assertEquals(5, scrollTarget(added = comment("mine"), comments = existing + comment("mine")))
        // 有置顶图的动态前面多一项
        assertEquals(6, scrollTarget(added = comment("mine"), comments = existing + comment("mine"), hasCover = true))
    }

    @Test
    fun `the first comment on a post lands on the first comment slot`() {
        assertEquals(2, scrollTarget(added = comment("mine"), comments = listOf(comment("mine"))))
        assertEquals(3, scrollTarget(added = comment("mine"), comments = listOf(comment("mine")), hasCover = true))
    }
}

/** 详情页顶上那一层：什么时候状态栏是黑的、什么时候吸作者条和评论标题。位置都是像素：状态栏 0 到 100，那条栏的底边在 250。 */
class PostDetailTopTest {

    private fun marks(
        hasCover: Boolean = false,
        coverBottom: Int? = null,
        headVisible: Boolean = true,
        authorRowTop: Int? = 400,
        firstVisible: Int = 0,
        titleTop: Int? = 1800,
    ) = topMarks(
        hasCover = hasCover,
        coverBottom = coverBottom,
        headVisible = headVisible,
        authorRowTop = authorRowTop,
        titleIndex = if (hasCover) 2 else 1,
        firstVisible = firstVisible,
        titleTop = titleTop,
        statusBar = 100,
        edge = 250,
    )

    @Test
    fun `at the top nothing is pinned`() {
        val top = marks(hasCover = true, coverBottom = 700)

        // 封面还在状态栏底下：状态栏那一条画黑的
        assertTrue(top.onCover)
        assertFalse(top.pinned)
        assertFalse(top.tabs)
    }

    @Test
    fun `the status bar is black only while the cover is still under it`() {
        // 封面往上滚，底边到了 300：还在状态栏（0 到 100）下面
        assertTrue(marks(hasCover = true, coverBottom = 300).onCover)
        // 底边到了 100：正好离开状态栏
        assertFalse(marks(hasCover = true, coverBottom = 100).onCover)
        // 封面滚出去了
        assertFalse(marks(hasCover = true, coverBottom = null).onCover)
        // 没有封面的动态从来不是黑的
        assertFalse(marks(hasCover = false, coverBottom = 500).onCover)
    }

    @Test
    fun `the author bar appears once the author row has passed under the top bar`() {
        // 作者行的顶边在 251：还没过
        assertFalse(marks(authorRowTop = 251).pinned)
        // 到了底边 250
        assertTrue(marks(authorRowTop = 250).pinned)
        assertTrue(marks(authorRowTop = 80).pinned)
        // 「标题和作者」那一项整个滚出去了
        assertTrue(marks(headVisible = false, authorRowTop = null).pinned)
    }

    @Test
    fun `the comments tab sticks once its title has passed under the top bar`() {
        // 标题还在下面
        assertFalse(marks(titleTop = 900).tabs)
        // 标题的顶边到了那条栏的底边
        assertTrue(marks(titleTop = 250).tabs)
        // 标题滚到上面去了（屏幕上第一项已经在它后面）
        assertTrue(marks(firstVisible = 2, titleTop = null).tabs)
        // 有置顶图时「评论」标题是第 2 项
        assertTrue(marks(hasCover = true, coverBottom = null, headVisible = false, firstVisible = 3, titleTop = null).tabs)
    }
}
