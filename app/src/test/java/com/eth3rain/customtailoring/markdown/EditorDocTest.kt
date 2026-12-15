package com.eth3rain.customtailoring.markdown

import com.eth3rain.customtailoring.markdown.EditBlock.Formula
import com.eth3rain.customtailoring.markdown.EditBlock.Media
import com.eth3rain.customtailoring.markdown.EditBlock.Text
import org.junit.Assert.assertEquals
import org.junit.Test

/** 发布页的正文：按空行分成的块怎么从 Markdown 来、怎么变、怎么回到 Markdown；工具栏的几种编辑。 */
class EditorDocTest {

    private fun media(id: Long, path: String) = Media(id, path)

    @Test
    fun `markdown comes back as blocks split at blank lines with pictures videos and formulas on their own`() {
        val doc = EditorDoc.fromMarkdown(
            "第一段\n第二行\n\n" + mediaMarkdown("/img/a.jpg") + "\n\n\$\$\nx^2\n\$\$\n\n" +
                "```kotlin\nval a = 1\n\nval b = 2\n```\n\n" + mediaMarkdown("/v/b.mp4") + "\n\n最后",
        )

        assertEquals(
            listOf(
                Text(0, "第一段\n第二行"),
                Media(1, "/img/a.jpg"),
                Formula(2, "x^2"),
                Text(3, "```kotlin\nval a = 1\n\nval b = 2\n```"),
                Media(4, "/v/b.mp4"),
                Text(5, "最后"),
            ),
            doc.blocks,
        )
        assertEquals(6, doc.nextId)
        // 回到 Markdown 再读一遍，还是这些块
        assertEquals(doc, EditorDoc.fromMarkdown(doc.markdown))
    }

    @Test
    fun `an empty or media-only document ends with an empty text block`() {
        assertEquals(EditorDoc.empty(), EditorDoc.fromMarkdown(""))
        assertEquals(EditorDoc.empty(), EditorDoc.fromMarkdown("  \n\n"))

        val doc = EditorDoc.fromMarkdown(mediaMarkdown("/img/a.jpg") + "\n\n" + formulaMarkdown("y = 1"))

        assertEquals(listOf(Media(0, "/img/a.jpg"), Formula(1, "y = 1"), Text(2, "")), doc.blocks)
        assertEquals(mediaMarkdown("/img/a.jpg") + "\n\n" + formulaMarkdown("y = 1"), doc.markdown)
        // 删掉最后的空文字块，会再补一个
        assertEquals(listOf(Media(0, "/img/a.jpg"), Formula(1, "y = 1"), Text(3, "")), doc.remove(2).blocks)
    }

    @Test
    fun `a formula on one line and an unterminated one`() {
        assertEquals(listOf(Formula(0, "a+b"), Text(1, "\$\$没写完")), EditorDoc.fromMarkdown("\$\$a+b\$\$\n\n\$\$没写完").blocks)
    }

    @Test
    fun `something inserted at the caret splits the text block around it`() {
        val doc = EditorDoc(listOf(Text(7, "甲乙丙")), 10)

        // 光标在中间：前后各留一块，接着编辑后面的那一块
        val (middle, next) = doc.insertAtCaret(7, 1) { media(it, "/img/a.jpg") }
        assertEquals(listOf(Text(7, "甲"), Media(10, "/img/a.jpg"), Text(11, "乙丙")), middle.blocks)
        assertEquals(11, next)
        assertEquals(12, middle.nextId)

        // 光标在开头：不劈，新块排在前面
        val (start, afterStart) = doc.insertAtCaret(7, 0) { Formula(it, "x") }
        assertEquals(listOf(Formula(10, "x"), Text(11, "甲乙丙")), start.blocks)
        assertEquals(11, afterStart)

        // 光标在末尾：后面留一个空的文字块
        val (end, afterEnd) = doc.insertAtCaret(7, 3) { media(it, "/img/b.jpg") }
        assertEquals(listOf(Text(7, "甲乙丙"), Media(10, "/img/b.jpg"), Text(11, "")), end.blocks)
        assertEquals(11, afterEnd)

        // 空的文字块里插图：只剩图片和一个空的文字块
        val (empty, afterEmpty) = EditorDoc.empty().insertAtCaret(0, 0) { media(it, "/img/c.jpg") }
        assertEquals(listOf(Media(1, "/img/c.jpg"), Text(2, "")), empty.blocks)
        assertEquals(2, afterEmpty)
    }

    @Test
    fun `without a block being edited the new block goes before the last one`() {
        val doc = EditorDoc(listOf(Text(0, "甲"), Media(1, "/img/a.jpg"), Text(2, "")), 3)

        val (next, focus) = doc.insertAtCaret(null, 0) { Media(it, "/v/b.mp4") }

        assertEquals(listOf(Text(0, "甲"), Media(1, "/img/a.jpg"), Media(3, "/v/b.mp4"), Text(2, "")), next.blocks)
        assertEquals(2, focus)
        assertEquals(4, next.nextId)
    }

    @Test
    fun `blocks can be changed moved and removed`() {
        val doc = EditorDoc(listOf(Text(0, "甲"), Media(1, "/img/a.jpg"), Formula(2, "x"), Text(3, "")), 4)

        assertEquals("甲\n\n" + mediaMarkdown("/img/a.jpg") + "\n\n" + formulaMarkdown("y"), doc.setTex(2, " y ").markdown)
        assertEquals(listOf(Media(1, "/img/a.jpg"), Text(0, "甲"), Formula(2, "x"), Text(3, "")), doc.move(1, up = true).blocks)
        // 已经在最上面 / 最下面：不动
        assertEquals(doc, doc.move(0, up = true))
        assertEquals(doc, doc.move(3, up = false))
        assertEquals(listOf(Media(1, "/img/a.jpg"), Formula(2, "x"), Text(3, "")), doc.remove(0).blocks)
        assertEquals(listOf(Text(0, "新"), Media(1, "/img/a.jpg"), Formula(2, "x"), Text(3, "")), doc.setText(0, "新").blocks)
    }

    @Test
    fun `wrapping puts marks around the selection and takes them off again`() {
        assertEquals(Edited("**abc**", 2, 5), MarkdownEdits.wrap("abc", 0, 3, "**", "粗体"))
        assertEquals(Edited("x abc y", 2, 5), MarkdownEdits.wrap("x **abc** y", 4, 7, "**", "粗体"))
        // 选区把记号一起选进去了
        assertEquals(Edited("abc", 0, 3), MarkdownEdits.wrap("**abc**", 0, 7, "**", "粗体"))
    }

    @Test
    fun `wrapping with nothing selected takes the word at the caret or puts a sample there`() {
        // 英文：光标所在的那个词
        assertEquals(Edited("**hello** world", 2, 7), MarkdownEdits.wrap("hello world", 3, 3, "**", "粗体"))
        // 中文：连在一起的一串汉字（到标点为止）
        assertEquals(Edited("**我是裁缝**。", 2, 6), MarkdownEdits.wrap("我是裁缝。", 3, 3, "**", "粗体"))
        // 已经加粗的词再去掉
        assertEquals(Edited("我是裁缝。", 0, 4), MarkdownEdits.wrap("**我是裁缝**。", 3, 3, "**", "粗体"))
        // 光标旁边没有字：放一段示例并选中
        assertEquals(Edited("**粗体**", 2, 4), MarkdownEdits.wrap("", 0, 0, "**", "粗体"))
        // 光标右边挨着一个词：给那个词加
        assertEquals(Edited("甲，*乙*", 3, 4), MarkdownEdits.wrap("甲，乙", 2, 2, "*", "斜体"))
        assertEquals(Edited("甲，*斜体*。", 3, 5), MarkdownEdits.wrap("甲，。", 2, 2, "*", "斜体"))
    }

    @Test
    fun `line marks turn on and off for every line the selection touches`() {
        // 标题在 无、一级、二级 之间轮换
        assertEquals(Edited("# 甲\n乙", 2, 2), MarkdownEdits.heading("甲\n乙", 0, 0))
        // 光标在行首：跟到新记号的后面
        assertEquals(Edited("## 甲\n## 乙", 3, 9), MarkdownEdits.heading("# 甲\n乙", 0, 5))
        assertEquals(Edited("甲\n## 乙", 0, 0), MarkdownEdits.heading("## 甲\n## 乙", 0, 0))

        // 无序、有序、引用
        assertEquals(Edited("- 甲\n- 乙", 2, 7), MarkdownEdits.bullet("甲\n乙", 0, 3))
        assertEquals(Edited("甲\n乙", 0, 3), MarkdownEdits.bullet("- 甲\n- 乙", 2, 9))
        assertEquals(Edited("1. 甲\n- 乙", 3, 3), MarkdownEdits.ordered("- 甲\n- 乙", 0, 0))
        assertEquals(Edited("1. 甲\n1. 乙", 3, 9), MarkdownEdits.ordered("- 甲\n- 乙", 0, 7))
        assertEquals(Edited("- 甲", 2, 2), MarkdownEdits.bullet("1. 甲", 0, 0))
        assertEquals(Edited("> 甲\n> 乙", 2, 7), MarkdownEdits.quote("甲\n乙", 0, 3))
        assertEquals(Edited("甲", 0, 1), MarkdownEdits.quote("> 甲", 0, 4))
    }

    @Test
    fun `a selection that ends at the start of the next line leaves that line alone`() {
        assertEquals(Edited("- 甲\n乙", 2, 4), MarkdownEdits.bullet("甲\n乙", 0, 2))
    }

    @Test
    fun `replace swaps the selection for a snippet and selects it`() {
        val link = "[链接](https://example.com)"
        assertEquals(Edited("甲" + link + "乙", 1, 1 + link.length), MarkdownEdits.replace("甲乙", 1, 1, link))
        assertEquals(Edited("xc", 0, 1), MarkdownEdits.replace("abc", 2, 0, "x"))
    }

    @Test
    fun `enter starts a new paragraph after the caret and writing goes on in the new one`() {
        val doc = EditorDoc.fromMarkdown("甲乙丙\n\n丁")

        // 光标在中间：前面的留在这块，后面的挪进新的一块，接着写新的一块
        val (split, next) = doc.split(0, 2)
        assertEquals(listOf(Text(0, "甲乙"), Text(2, "丙"), Text(1, "丁")), split.blocks)
        assertEquals(2L, next)
        assertEquals("甲乙\n\n丙\n\n丁", split.markdown)

        // 光标在开头：不必拆，这一块直接从后面的字开始
        val (head, same) = doc.split(0, 0)
        assertEquals(doc.blocks, head.blocks)
        assertEquals(0L, same)

        // 光标在末尾：后面是一块空的，接着往里写
        val (tail, empty) = doc.split(0, 3)
        assertEquals(listOf(Text(0, "甲乙丙"), Text(2, ""), Text(1, "丁")), tail.blocks)
        assertEquals(2L, empty)

        // 不是文字块就不动
        val media = EditorDoc.fromMarkdown(mediaMarkdown("/v/a.mp4"))
        assertEquals(media, media.split(0, 1).first)
    }

    @Test
    fun `enter on a list item that holds nothing but its mark drops the mark and starts a normal paragraph`() {
        val doc = EditorDoc.fromMarkdown("甲").setText(0, "- 乙\n- ")

        // 第二行（只有记号）从第 4 个字开始
        val (dropped, next) = doc.split(0, 4, dropLine = true)
        assertEquals(listOf(Text(0, "- 乙"), Text(1, "")), dropped.blocks)
        assertEquals(1L, next)

        // 列表就在第一行：这一块直接空了
        val (bare, same) = doc.copy(blocks = listOf(Text(0, "1. ")), nextId = 5).split(0, 0, dropLine = true)
        assertEquals(listOf(Text(0, "")), bare.blocks)
        assertEquals(0L, same)
    }

    @Test
    fun `a block that has blank lines inside is split into paragraphs when the user leaves it`() {
        val doc = EditorDoc.fromMarkdown("甲").setText(0, "乙\n\n丙\n\n" + mediaMarkdown("/img/a.jpg"))

        val settled = doc.settle(0)

        assertEquals(listOf(Text(1, "乙"), Text(2, "丙"), Media(3, "/img/a.jpg")), settled.blocks)
        // 最后那个空文字块没有留下，它的编号已经用过了
        assertEquals(5L, settled.nextId)

        // 没有空行的不动，编号也不换
        val plain = EditorDoc.fromMarkdown("甲\n乙")
        assertEquals(plain, plain.settle(0))
    }
}
