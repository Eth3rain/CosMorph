package com.eth3rain.customtailoring.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 动态正文的解析：公式先摘出来，其余交给 CommonMark，再变成自己的块。 */
class MarkdownParseTest {

    private fun text(value: String) = Inline.Text(value)

    private fun item(value: String) = Block.ListBlock.Item(listOf(Block.Paragraph(listOf(text(value)))))

    @Test
    fun `dollar maths are taken out before Markdown sees them`() {
        val math = extractMath("面积是 \$a*b*c\$，代码里的 `\$x\$` 不算")

        assertEquals("面积是 \uE0000\uE001，代码里的 `\$x\$` 不算", math.text)
        assertEquals(listOf(MathSpan("a*b*c", false)), math.spans)
    }

    @Test
    fun `display maths in dollars brackets and parentheses are found too`() {
        val math = extractMath("\$\$ x^2 \$\$ 和 \\[y^2\\] 和 \\(z^2\\)，围栏里：\n```\n\$w\$\n```\n以后面的 \$v\$ 为准")

        assertEquals(
            listOf(MathSpan("x^2", true), MathSpan("y^2", true), MathSpan("z^2", false), MathSpan("v", false)),
            math.spans,
        )
        assertEquals(
            "\uE0000\uE001 和 \uE0001\uE001 和 \uE0002\uE001，围栏里：\n```\n\$w\$\n```\n以后面的 \uE0003\uE001 为准",
            math.text,
        )
    }

    @Test
    fun `plain dollars are left alone`() {
        val source = "一共 \$100 和 \$200，转义的 \$5，没写完的 \$x，空的 \$\$ \$\$"

        val math = extractMath(source)

        assertEquals(source, math.text)
        assertTrue(math.spans.isEmpty())
        assertFalse(Markdown.hasMath(source))
        assertFalse(Markdown.hasMath("价格是 `\$x\$`"))
        assertTrue(Markdown.hasMath("见 \$x\$"))
    }

    @Test
    fun `text with the usual marks becomes styled runs`() {
        val blocks = Markdown.parse(
            "# 一级标题\n\n正文有**加粗**、*斜体*、~~删除线~~、`代码` 和 [链接](https://example.com)。\n第二行。\n\n最后一段",
        )

        assertEquals(
            listOf(
                Block.Heading(1, listOf(text("一级标题"))),
                Block.Paragraph(
                    listOf(
                        text("正文有"),
                        Inline.Styled(bold = true, italic = false, strike = false, runs = listOf(text("加粗"))),
                        text("、"),
                        Inline.Styled(bold = false, italic = true, strike = false, runs = listOf(text("斜体"))),
                        text("、"),
                        Inline.Styled(bold = false, italic = false, strike = true, runs = listOf(text("删除线"))),
                        text("、"),
                        Inline.Code("代码"),
                        text(" 和 "),
                        Inline.Link(listOf(text("链接")), "https://example.com"),
                        text("。\n第二行。"),
                    ),
                ),
                Block.Paragraph(listOf(text("最后一段"))),
            ),
            blocks,
        )
    }

    @Test
    fun `headings quotes lists code rules and tables become blocks`() {
        val blocks = Markdown.parse(
            "    缩进的代码\n\n## 二级标题\n\n> 引用第一行\n> 引用第二行\n\n- 甲\n- 乙\n\n3. 三\n4. 四\n\n- [x] 做了\n- [ ] 没做\n\n" +
                "---\n\n| 部位 | 厘米 |\n| :--- | ---: |\n| 肩宽 | 43 |",
        )

        assertEquals(Block.Code("", "缩进的代码"), blocks[0])
        assertEquals(Block.Heading(2, listOf(text("二级标题"))), blocks[1])
        assertEquals(Block.Quote(listOf(Block.Paragraph(listOf(text("引用第一行\n引用第二行"))))), blocks[2])
        assertEquals(Block.ListBlock(ordered = false, start = 1, items = listOf(item("甲"), item("乙"))), blocks[3])
        assertEquals(Block.ListBlock(ordered = true, start = 3, items = listOf(item("三"), item("四"))), blocks[4])
        assertEquals(
            Block.ListBlock(
                ordered = false,
                start = 1,
                items = listOf(Block.ListBlock.Item(listOf(Block.Paragraph(listOf(text("做了")))), checked = true), item("没做").copy(checked = false)),
            ),
            blocks[5],
        )
        assertEquals(Block.Rule, blocks[6])
        assertEquals(
            Block.Table(
                align = listOf(Align.LEFT, Align.RIGHT),
                head = listOf(listOf(text("部位")), listOf(text("厘米"))),
                rows = listOf(listOf(listOf(text("肩宽")), listOf(text("43")))),
            ),
            blocks[7],
        )
        assertEquals(8, blocks.size)
    }

    @Test
    fun `table cells hold inline content and short rows are padded`() {
        assertEquals(
            listOf(
                Block.Table(
                    align = listOf(Align.CENTRE, Align.LEFT, Align.LEFT),
                    head = listOf(listOf(Inline.Styled(true, false, false, listOf(text("名")))), listOf(text("b")), emptyList()),
                    rows = listOf(listOf(listOf(Inline.Formula("x"), text(" 后")), emptyList(), emptyList())),
                ),
            ),
            Markdown.parse("| **名** | b |  |\n| :---: | --- | --- |\n| \$x\$ 后 |"),
        )
    }

    @Test
    fun `fenced code keeps its language and everything inside`() {
        val blocks = Markdown.parse("说明\n\n```kotlin\nval price = \$5  // *不是* 记号\n```\n\n<video src=\"/v/代码.mp4\"/>")

        assertEquals(
            listOf(
                Block.Paragraph(listOf(text("说明"))),
                Block.Code("kotlin", "val price = \$5  // *不是* 记号"),
                Block.Video("/v/代码.mp4"),
            ),
            blocks,
        )
    }

    @Test
    fun `formulas keep their stars and stand alone when they are alone on a line`() {
        assertEquals(
            listOf(
                Block.Paragraph(listOf(text("行内 "), Inline.Formula("x^2"), text(" 公式。"))),
                Block.Formula("\\frac{a}{b}"),
                Block.Paragraph(listOf(text("不拆 "), Inline.Formula("a*b*c"))),
            ),
            Markdown.parse("行内 \$x^2\$ 公式。\n\n\$\$\n\\frac{a}{b}\n\$\$\n\n不拆 \$a*b*c\$"),
        )
        // 独占一行的记号后面还跟着字：当行内公式
        assertEquals(
            listOf(Block.Paragraph(listOf(Inline.Formula("a+b"), text(" 后面有字")))),
            Markdown.parse("\$\$a+b\$\$ 后面有字"),
        )
    }

    @Test
    fun `pictures and videos on their own line are blocks and the others follow their paragraph`() {
        val source = mediaMarkdown("/img/a.jpg") + "\n\n" + mediaMarkdown("/v/b.mp4") + "\n\n![图](/img/c.png) 配文字"

        assertEquals(
            listOf(
                Block.Image("/img/a.jpg", ""),
                Block.Video("/v/b.mp4"),
                Block.Paragraph(listOf(text(" 配文字"))),
                Block.Image("/img/c.png", "图"),
            ),
            Markdown.parse(source),
        )
        assertEquals(listOf("/img/a.jpg", "/img/c.png"), Markdown.imagesIn(source))
        assertEquals(listOf("/v/b.mp4"), Markdown.videosIn(source))
    }

    @Test
    fun `plain text drops the marks and keeps the words in order`() {
        assertEquals(
            "标题\n甲 乙\n部位\t厘米\n肩宽\t43\nx^2",
            Markdown.plainText("# 标题\n\n- **甲** 乙\n\n| 部位 | 厘米 |\n| --- | --- |\n| 肩宽 | 43 |\n\n![图](/img/a.jpg)\n\n\$\$x^2\$\$"),
        )
        assertEquals("看这里", Markdown.plainText("看[这里](https://example.com)"))
        assertEquals("做了", Markdown.plainText("- [x] 做了"))
    }

    @Test
    fun `a path is a video or a picture by its extension`() {
        assertEquals(MediaKind.VIDEO, MediaKind.of("/v/片段.MP4"))
        assertEquals(MediaKind.VIDEO, MediaKind.of("/v/a.mov"))
        assertEquals(MediaKind.VIDEO, MediaKind.of("/v/a.webm"))
        assertEquals(MediaKind.IMAGE, MediaKind.of("/img/a.jpg"))
        assertEquals(MediaKind.IMAGE, MediaKind.of("/img/noextension"))
        assertEquals("<video src=\"/v/a.mp4\"/>", mediaMarkdown("/v/a.mp4"))
        assertEquals("![](<" + "/img/a.jpg" + ">)", mediaMarkdown("/img/a.jpg"))
        // 视频标签夹在文字中间时 CommonMark 当成行内标签：文字照旧连着，视频接在段落后面
        assertEquals(
            listOf(Block.Paragraph(listOf(text("前后"))), Block.Video("/v/a.mp4")),
            Markdown.parse("前<video src=\"/v/a.mp4\"/>后"),
        )
    }
}
