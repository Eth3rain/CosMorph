package com.eth3rain.customtailoring.markdown

import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/** 从正文里摘出来的一个公式：[tex] 是 LaTeX 原文，[display] 为真时独占一行。 */
data class MathSpan(val tex: String, val display: Boolean)

/** 摘掉公式之后的正文 [text]（每个公式换成「序号占位符」），和摘出来的公式 [spans]。 */
class MathSource(val text: String, val spans: List<MathSpan>)

/** 占位符的两头：私用区里的两个字符，正文里不会出现。 */
private const val MARK_START = '\uE000'
private const val MARK_END = '\uE001'
private val mark = Regex("$MARK_START(\\d+)$MARK_END")

/** 正文里的视频写成一行 `<video src="路径"/>`。 */
private val videoTag = Regex("""<video\s+src="([^"]+)"\s*/?>""", RegexOption.IGNORE_CASE)

/**
 * 把正文里的公式摘出来（`$…$`、`$$…$$`、`\(…\)`、`\[…\]`），换成占位符，剩下的交给 Markdown 解析。
 * 必须先摘再解析：公式里的 `*`、`_` 会被 Markdown 当成加粗斜体的记号，拆坏公式。
 * 代码围栏和行内代码里的不摘；`\$` 是普通的美元符号。
 */
fun extractMath(source: String): MathSource {
    val out = StringBuilder(source.length)
    val spans = mutableListOf<MathSpan>()
    var i = 0
    // 现在在哪个代码围栏里（记开头的记号，比如 "```"）；不在围栏里是 null
    var fence: String? = null
    var lineStart = true

    fun take(tex: String, display: Boolean) {
        out.append(MARK_START).append(spans.size).append(MARK_END)
        spans += MathSpan(tex.trim(), display)
    }

    while (i < source.length) {
        if (lineStart) {
            lineStart = false
            val marker = fenceMarkerAt(source, i)
            if (marker != null) {
                val open = fence
                if (open == null) {
                    fence = marker
                } else if (marker[0] == open[0] && marker.length >= open.length) {
                    fence = null
                }
                out.append(marker)
                i += marker.length
                continue
            }
        }
        val c = source[i]
        if (c == '\n') {
            lineStart = true
            out.append(c)
            i++
        } else if (fence != null) {
            out.append(c)
            i++
        } else {
            when (c) {
                '\\' -> {
                    val next = source.getOrNull(i + 1)
                    val close = when (next) {
                        '[' -> source.indexOf("\\]", i + 2)
                        '(' -> source.indexOf("\\)", i + 2)
                        else -> -1
                    }
                    if (next == null) {
                        out.append(c)
                        i++
                    } else if (close > i + 2 && source.substring(i + 2, close).isNotBlank()) {
                        take(source.substring(i + 2, close), next == '[')
                        i = close + 2
                    } else {
                        out.append(c).append(next)
                        i += 2
                    }
                }
                '`' -> {
                    var run = 0
                    while (i + run < source.length && source[i + run] == '`') run++
                    val end = backtickRunEnd(source, i + run, run)
                    val stop = if (end >= 0) end + run else i + run
                    out.append(source, i, stop)
                    i = stop
                }
                '$' -> {
                    if (source.getOrNull(i + 1) == '$') {
                        val close = source.indexOf("$$", i + 2)
                        if (close > i + 2 && source.substring(i + 2, close).isNotBlank()) {
                            take(source.substring(i + 2, close), true)
                            i = close + 2
                        } else {
                            out.append("$$")
                            i += 2
                        }
                    } else {
                        val close = inlineDollarEnd(source, i)
                        if (close > i) {
                            take(source.substring(i + 1, close), false)
                            i = close + 1
                        } else {
                            out.append(c)
                            i++
                        }
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
    }
    return MathSource(out.toString(), spans)
}

/** [i] 是一行的开头：这一行是不是代码围栏（最多缩进三个空格，后面是三个以上的反引号或波浪线）？是就返回那段记号。 */
internal fun fenceMarkerAt(s: String, i: Int): String? {
    var j = i
    var spaces = 0
    while (j < s.length && s[j] == ' ' && spaces < 4) {
        j++
        spaces++
    }
    if (spaces >= 4 || j >= s.length) return null
    val c = s[j]
    if (c != '`' && c != '~') return null
    val start = j
    while (j < s.length && s[j] == c) j++
    return if (j - start >= 3) s.substring(start, j) else null
}

/** 从 [from] 起在同一行里找一段正好 [run] 个反引号；找不到返回 -1。 */
private fun backtickRunEnd(s: String, from: Int, run: Int): Int {
    var j = from
    while (j < s.length && s[j] != '\n') {
        if (s[j] == '`') {
            val start = j
            while (j < s.length && s[j] == '`') j++
            if (j - start == run) return start
        } else {
            j++
        }
    }
    return -1
}

/**
 * 从开头的 `$` 找行内公式的结尾。规则照 Pandoc：开头后面不能是空白，结尾前面不能是空白，
 * 结尾后面不能紧跟数字（「$100 和 $200」不是公式）。找不到返回 -1。
 */
private fun inlineDollarEnd(s: String, open: Int): Int {
    val first = s.getOrNull(open + 1) ?: return -1
    if (first.isWhitespace()) return -1
    var j = open + 1
    while (j < s.length) {
        val c = s[j]
        if (c == '\n') return -1
        if (c == '\\') {
            j += 2
            continue
        }
        if (c == '$') {
            if (s[j - 1].isWhitespace()) return -1
            return if (s.getOrNull(j + 1)?.isDigit() == true) -1 else j
        }
        j++
    }
    return -1
}

/** 一段 Markdown 正文：解析成块，取出纯文字、图片和视频。 */
object Markdown {

    private val parser: Parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create(), TaskListItemsExtension.create()))
        .build()

    /** 正文里有没有公式。没有的页面不用准备画公式的那个 WebView。 */
    fun hasMath(source: String): Boolean = extractMath(source).spans.isNotEmpty()

    fun parse(source: String): List<Block> {
        val math = extractMath(source)
        val document = parser.parse(math.text)
        return containerBlocks(document, math.spans)
    }

    /** 去掉 Markdown 记号的纯文字：给信息流卡片、搜索和话题识别用。段落之间换行，图片和视频不占行。 */
    fun plainText(source: String): String = plainText(parse(source))

    fun plainText(blocks: List<Block>): String =
        blocks.map(::textOf).filter { it.isNotBlank() }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()

    /** 正文里的图片路径，按出现的先后。 */
    fun imagesIn(source: String): List<String> = media(parse(source)).filter { MediaKind.of(it) == MediaKind.IMAGE }

    /** 正文里的视频路径，按出现的先后。 */
    fun videosIn(source: String): List<String> = media(parse(source)).filter { MediaKind.of(it) == MediaKind.VIDEO }

    private fun media(blocks: List<Block>): List<String> = buildList {
        blocks.forEach { block ->
            when (block) {
                is Block.Image -> add(block.path)
                is Block.Video -> add(block.path)
                is Block.Quote -> addAll(media(block.blocks))
                is Block.ListBlock -> block.items.forEach { addAll(media(it.blocks)) }
                else -> Unit
            }
        }
    }

    private fun textOf(block: Block): String = when (block) {
        is Block.Paragraph -> textOf(block.runs)
        is Block.Heading -> textOf(block.runs)
        is Block.Quote -> plainText(block.blocks)
        is Block.ListBlock -> block.items.joinToString("\n") { plainText(it.blocks) }
        is Block.Code -> block.text
        is Block.Table -> (listOf(block.head) + block.rows).joinToString("\n") { row -> row.joinToString("\t") { textOf(it) } }
        is Block.Formula -> block.tex
        is Block.Image, is Block.Video, Block.Rule -> ""
    }

    private fun textOf(runs: List<Inline>): String = runs.joinToString("") {
        when (it) {
            is Inline.Text -> it.text
            is Inline.Code -> it.text
            is Inline.Formula -> it.tex
            is Inline.Link -> textOf(it.label)
            is Inline.Styled -> textOf(it.runs)
        }
    }

    /** 一个容器（整篇、引用、列表项）里的各个块。 */
    private fun containerBlocks(node: Node, spans: List<MathSpan>): List<Block> {
        val out = mutableListOf<Block>()
        var child = node.firstChild
        while (child != null) {
            addBlock(child, spans, out)
            child = child.next
        }
        return out
    }

    /** 把一个节点变成块，加进 [out]。单独成段的图片、视频、独占一行的公式各自成一个块。 */
    private fun addBlock(node: Node, spans: List<MathSpan>, out: MutableList<Block>) {
        when (node) {
            is Paragraph -> when (val alone = loneChild(node)) {
                is Image -> out += Block.Image(alone.destination, altOf(alone))
                is HtmlInline -> {
                    val video = videoTag.find(alone.literal)?.groupValues?.get(1)
                    if (video != null) out += Block.Video(video) else paragraph(node, spans, out)
                }
                is Text -> {
                    val index = mark.matchEntire(alone.literal)?.groupValues?.get(1)?.toIntOrNull()
                    val span = spans.getOrNull(index ?: -1)
                    if (span?.display == true) out += Block.Formula(span.tex) else paragraph(node, spans, out)
                }
                else -> paragraph(node, spans, out)
            }

            is Heading -> out += Block.Heading(node.level.coerceAtLeast(1), inlines(node, spans))
            is BlockQuote -> out += Block.Quote(containerBlocks(node, spans))
            is BulletList -> out += Block.ListBlock(ordered = false, start = 1, items = items(node, spans))
            is OrderedList -> out += Block.ListBlock(ordered = true, start = node.markerStartNumber ?: 1, items = items(node, spans))
            is FencedCodeBlock -> out += Block.Code(node.info.trim(), node.literal.trimEnd('\n'))
            is IndentedCodeBlock -> out += Block.Code("", node.literal.trimEnd('\n'))
            is ThematicBreak -> out += Block.Rule
            is TableBlock -> table(node, spans)?.let(out::add)
            // 单独一行的视频标签 CommonMark 当成 HTML 块；其余的 HTML 原样当文字显示，内容不丢
            is HtmlBlock -> {
                val video = videoTag.find(node.literal)?.groupValues?.get(1)
                if (video != null) out += Block.Video(video) else out += Block.Paragraph(listOf(Inline.Text(node.literal.trim())))
            }
            else -> Unit
        }
    }

    /** 段落变成块，加进 [out]。夹在文字中间的图片、视频跟在段落后面单独成块，不丢。 */
    private fun paragraph(node: Paragraph, spans: List<MathSpan>, out: MutableList<Block>) {
        out += Block.Paragraph(inlines(node, spans))
        strayMedia(node, out)
    }

    private fun strayMedia(node: Node, out: MutableList<Block>) {
        var child = node.firstChild
        while (child != null) {
            when (child) {
                is Image -> out += Block.Image(child.destination, altOf(child))
                is HtmlInline -> videoTag.find(child.literal)?.groupValues?.get(1)?.let { out += Block.Video(it) }
                else -> strayMedia(child, out)
            }
            child = child.next
        }
    }

    private fun items(node: Node, spans: List<MathSpan>): List<Block.ListBlock.Item> {
        val out = mutableListOf<Block.ListBlock.Item>()
        var child = node.firstChild
        while (child != null) {
            if (child is ListItem) {
                // 任务列表项的内容前面有一个勾选标记
                val marker = child.firstChild as? TaskListItemMarker
                out += Block.ListBlock.Item(containerBlocks(child, spans), marker?.isChecked)
            }
            child = child.next
        }
        return out
    }

    private fun table(node: TableBlock, spans: List<MathSpan>): Block.Table? {
        var head: TableRow? = null
        val body = mutableListOf<TableRow>()
        var section = node.firstChild
        while (section != null) {
            var row = section.firstChild
            while (row != null) {
                if (row is TableRow) {
                    if (section is TableHead) head = row else body += row
                }
                row = row.next
            }
            section = section.next
        }
        val header = head?.cells().orEmpty()
        if (header.isEmpty()) return null
        // 表头有几列就是几列：正文行多出来的格子不要，少的补空。格子里直接就是行内的内容
        val columns = header.size
        return Block.Table(
            align = header.map {
                when (it.alignment) {
                    TableCell.Alignment.CENTER -> Align.CENTRE
                    TableCell.Alignment.RIGHT -> Align.RIGHT
                    // 没写对齐方式的靠左
                    else -> Align.LEFT
                }
            },
            head = header.map { inlines(it, spans) },
            rows = body.map { row ->
                val cells = row.cells().map { inlines(it, spans) }
                List(columns) { cells.getOrNull(it) ?: emptyList() }
            },
        )
    }

    private fun TableRow.cells(): List<TableCell> {
        val out = mutableListOf<TableCell>()
        var child = firstChild
        while (child != null) {
            if (child is TableCell) out += child
            child = child.next
        }
        return out
    }

    /** 段落里除了空白之外只有一个节点时返回它。 */
    private fun loneChild(node: Node): Node? {
        var found: Node? = null
        var child = node.firstChild
        while (child != null) {
            if (child !is Text || !child.literal.isBlank()) {
                if (found != null) return null
                found = child
            }
            child = child.next
        }
        return found
    }

    private fun altOf(image: Image): String {
        val out = StringBuilder()
        var child = image.firstChild
        while (child != null) {
            if (child is Text) out.append(child.literal)
            child = child.next
        }
        return out.toString()
    }

    private data class Emph(val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false)

    private fun inlines(node: Node, spans: List<MathSpan>, emph: Emph = Emph()): List<Inline> {
        val out = mutableListOf<Inline>()
        var child = node.firstChild
        while (child != null) {
            when (child) {
                is Text -> splitMarks(child.literal, spans, out)
                is SoftLineBreak, is HardLineBreak -> out += Inline.Text("\n")
                is Code -> out += Inline.Code(child.literal)
                is Emphasis -> out += Inline.Styled(emph.bold, true, emph.strike, inlines(child, spans, emph.copy(italic = true)))
                is StrongEmphasis -> out += Inline.Styled(true, emph.italic, emph.strike, inlines(child, spans, emph.copy(bold = true)))
                is Strikethrough -> out += Inline.Styled(emph.bold, emph.italic, true, inlines(child, spans, emph.copy(strike = true)))
                is Link -> out += Inline.Link(inlines(child, spans, emph), child.destination)
                // 夹在文字中间的图片、视频由 strayMedia 接在段落后面，这里不画
                is Image, is HtmlInline -> Unit
                else -> Unit
            }
            child = child.next
        }
        return mergeText(out)
    }

    private fun splitMarks(literal: String, spans: List<MathSpan>, out: MutableList<Inline>) {
        var copied = 0
        for (match in mark.findAll(literal)) {
            val index = match.groupValues[1].toIntOrNull()
            val span = spans.getOrNull(index ?: -1) ?: continue
            if (match.range.first > copied) out += Inline.Text(literal.substring(copied, match.range.first))
            out += Inline.Formula(span.tex)
            copied = match.range.last + 1
        }
        if (copied < literal.length) out += Inline.Text(literal.substring(copied))
    }

    /** 相邻的两段文字合成一段。 */
    private fun mergeText(runs: List<Inline>): List<Inline> {
        val out = mutableListOf<Inline>()
        for (run in runs) {
            val last = out.lastOrNull()
            if (run is Inline.Text && last is Inline.Text) out[out.lastIndex] = last.copy(text = last.text + run.text) else out += run
        }
        return out
    }
}

/** 路径指的是图片还是视频，按扩展名认。 */
enum class MediaKind {
    IMAGE, VIDEO;

    companion object {
        private val videoExtensions = setOf("mp4", "mov", "m4v", "3gp", "mkv", "webm", "avi", "ts")

        /** 认不出来的扩展名当图片。 */
        fun of(path: String): MediaKind {
            val dot = path.lastIndexOf('.')
            if (dot < 0) return IMAGE
            val extension = path.substring(dot + 1).lowercase()
            return if (extension in videoExtensions) VIDEO else IMAGE
        }
    }
}
