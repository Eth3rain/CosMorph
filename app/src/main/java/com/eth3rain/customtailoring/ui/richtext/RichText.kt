package com.eth3rain.customtailoring.ui.richtext

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.markdown.Align
import com.eth3rain.customtailoring.markdown.Block
import com.eth3rain.customtailoring.markdown.Inline
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.components.rememberImageRatio

/** 图文正文的字号和行距：照 bilibili 图文量的（正文 17sp，行距 26dp，段落之间空 20dp）。 */
internal val BODY_SIZE = 17.sp
internal val BODY_LINE = 26.sp
internal val BODY_GAP = 20.dp
/** 表格格子里的字号：比正文小一号。 */
internal val CELL_SIZE = 16.sp

/** 图文正文用的颜色。正文是深灰（bilibili 量的是 #333），链接用主题色，话题沿用全应用的做法。 */
@Immutable
internal data class RichColours(
    val text: Color,
    val faint: Color,
    val link: Color,
    val topic: Color,
    val quoteBar: Color,
    val quoteText: Color,
    val codeText: Color,
    val codeBackground: Color,
    val line: Color,
)

/** 发布页里单独画一个公式（比如公式对话框里的预览）时也从这里取颜色。 */
internal val LocalRichColours = staticCompositionLocalOf {
    RichColours(
        text = Color(0xFF333333),
        faint = Color(0xFF999999),
        link = Color(0xFF7152BC),
        topic = Color(0xFFB04878),
        quoteBar = Color(0xFFE3E3E3),
        quoteText = Color(0xFF666666),
        codeText = Color(0xFFB03A2E),
        codeBackground = Color(0xFFF5F5F7),
        line = Color(0xFFE8E8E8),
    )
}

/** 排好的正文：一段文字和一个行内公式的对应关系。 */
private class RichText(val text: AnnotatedString, val inline: Map<String, InlineTextContent>)

/**
 * 一串块画出来：段落、标题、列表、引用、代码、表格、图片、视频、公式。
 * [onImage] 是点图片时的回调（放大看）；别的块没有可以点的。
 */
@Composable
fun RichBlocks(blocks: List<Block>, modifier: Modifier = Modifier, gap: Dp = BODY_GAP, onImage: (String) -> Unit = {}) {
    // 链接和话题用主题色，其余照 bilibili 图文的颜色
    val scheme = MaterialTheme.colorScheme
    val colours = LocalRichColours.current.copy(link = scheme.primary, topic = scheme.secondary)
    CompositionLocalProvider(LocalRichColours provides colours) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
            blocks.forEach { block -> RichBlock(block, onImage) }
        }
    }
}

@Composable
private fun RichBlock(block: Block, onImage: (String) -> Unit) {
    val colours = LocalRichColours.current
    when (block) {
        is Block.Paragraph -> InlineText(block.runs, BODY_SIZE, Modifier.fillMaxWidth())

        is Block.Heading -> {
            // 越深的标题字越小、往里缩得越多（bilibili 的图文就是这样）
            val (size, indent) = when {
                block.level <= 1 -> 19.sp to 0.dp
                block.level == 2 -> 17.sp to 12.dp
                block.level == 3 -> 16.sp to 24.dp
                else -> 15.sp to 36.dp
            }
            InlineText(block.runs, size, Modifier.fillMaxWidth().padding(start = indent), bold = true)
        }

        is Block.Quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colours.quoteBar))
            RichBlocks(block.blocks, Modifier.padding(start = 12.dp), gap = 8.dp, onImage = onImage)
        }

        is Block.ListBlock -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            block.items.forEachIndexed { index, item ->
                Row(Modifier.fillMaxWidth()) {
                    ListMarker(block, index, item.checked, Modifier.padding(top = 3.dp))
                    // 号码和内容之间留一点空
                    RichBlocks(item.blocks, Modifier.weight(1f).padding(start = 6.dp), gap = 8.dp, onImage = onImage)
                }
            }
        }

        is Block.Code -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colours.codeBackground).padding(12.dp),
        ) {
            if (block.info.isNotBlank()) {
                Text(block.info, color = colours.faint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(
                block.text,
                color = colours.codeText,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            )
        }

        is Block.Table -> TableView(block)

        is Block.Image -> LocalImage(
            path = block.path,
            contentDescription = block.alt.ifBlank { null },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .clickable { onImage(block.path) },
            ratio = rememberImageRatio(block.path),
            contentScale = ContentScale.FillWidth,
        )

        is Block.Video -> InlineVideo(block.path, Modifier.fillMaxWidth())

        is Block.Formula -> FormulaBlock(block.tex, fontSize = BODY_SIZE, color = colours.text, modifier = Modifier.fillMaxWidth())

        Block.Rule -> HorizontalDivider(Modifier.fillMaxWidth().padding(vertical = 4.dp), thickness = 1.dp, color = colours.line)
    }
}

/** 列表项开头的东西：圆点、「1.」、任务列表的勾选框。占一列，宽 22dp。 */
@Composable
private fun ListMarker(block: com.eth3rain.customtailoring.markdown.Block.ListBlock, index: Int, checked: Boolean?, modifier: Modifier = Modifier) {
    val colours = LocalRichColours.current
    Box(modifier.width(22.dp), contentAlignment = Alignment.TopCenter) {
        when {
            checked != null -> Icon(
                if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = if (checked) "已勾选" else "没勾选",
                tint = if (checked) colours.link else colours.faint,
                modifier = Modifier.size(18.dp),
            )
            block.ordered -> Text(
                "${block.start + index}.",
                color = colours.text,
                fontSize = BODY_SIZE,
                lineHeight = BODY_LINE,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
            else -> Box(Modifier.padding(top = 11.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(colours.text))
        }
    }
}

/** 表格：表头粗体、下面一条粗线，正文行之间细线；比正文宽的时候可以左右滑。 */
@Composable
private fun TableView(table: com.eth3rain.customtailoring.markdown.Block.Table) {
    val colours = LocalRichColours.current
    val rows = listOf(table.head) + table.rows
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            rows.forEachIndexed { index, row ->
                val head = index == 0
                Row(Modifier.width(IntrinsicSize.Max).drawBehind {
                    if (index < rows.size - 1) {
                        drawLine(colours.line, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = if (head) 1.5.dp.toPx() else 0.5.dp.toPx())
                    }
                }) {
                    row.forEachIndexed { column, cell ->
                        InlineText(
                            cell,
                            CELL_SIZE,
                            Modifier.weight(1f).widthIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 10.dp),
                            bold = head,
                            align = when (table.align.getOrNull(column)) {
                                Align.CENTRE -> TextAlign.Center
                                Align.RIGHT -> TextAlign.End
                                else -> TextAlign.Start
                            },
                            line = 22.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 段落里的行内内容：加粗、斜体、删除线、行内代码、链接、`#话题` 和行内公式。
 * 公式要排才知道占多宽，所以这段里有几个公式就先各要一份排版结果，再拼文字。
 */
@Composable
private fun InlineText(
    runs: List<Inline>,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    align: TextAlign = TextAlign.Unspecified,
    line: TextUnit = if (fontSize == BODY_SIZE) BODY_LINE else TextUnit.Unspecified,
) {
    val colours = LocalRichColours.current
    val uriHandler = LocalUriHandler.current
    val formulas = remember(runs) { formulasIn(runs) }
    val states = formulas.map { tex -> rememberFormula(tex, display = false) }
    val rich = remember(runs, states, colours, fontSize, bold) {
        // 没有应用能打开这个链接时不 crash，当普通文字看
        val builder = RichBuilder(colours, fontSize, formulas.zip(states).toMap()) { url -> runCatching { uriHandler.openUri(url) } }
        // write 是给文字构建器用的扩展，要带着 builder 当外层接收者
        RichText(builder.run { buildAnnotatedString { write(runs, SpanStyle()) } }, builder.inline)
    }
    Text(
        text = rich.text,
        inlineContent = rich.inline,
        modifier = modifier,
        color = colours.text,
        fontSize = fontSize,
        lineHeight = line,
        textAlign = align,
        fontWeight = if (bold) FontWeight.Bold else null,
    )
}

/** 段落里全部的行内公式（套在加粗、链接里的也算），去重。 */
private fun formulasIn(runs: List<Inline>, out: MutableList<String> = mutableListOf()): List<String> {
    runs.forEach { run ->
        when (run) {
            is Inline.Formula -> if (run.tex !in out) out += run.tex
            is Inline.Styled -> formulasIn(run.runs, out)
            is Inline.Link -> formulasIn(run.label, out)
            else -> Unit
        }
    }
    return out
}

/** 把一串行内内容写进带样式的文字里，行内公式记到 [inline] 里等着画。 */
private class RichBuilder(
    private val colours: RichColours,
    private val fontSize: TextUnit,
    private val stateOf: Map<String, FormulaState>,
    private val open: (String) -> Unit,
) {
    val inline = LinkedHashMap<String, InlineTextContent>()

    fun AnnotatedString.Builder.write(runs: List<Inline>, style: SpanStyle) {
        runs.forEach { run ->
            when (run) {
                is Inline.Text -> {
                    // 话题和信息流卡片里一个样子：主题色、半粗，# 后面加「禁止断行」符
                    var from = 0
                    PostTopics.SPAN.findAll(run.text).forEach { match ->
                        pushStyle(style)
                        append(run.text.substring(from, match.range.first))
                        pop()
                        pushStyle(style.merge(SpanStyle(color = colours.topic, fontWeight = FontWeight.SemiBold)))
                        append(match.value.replaceFirst("#", "#\u2060", ignoreCase = false).replaceFirst("＃", "＃\u2060"))
                        pop()
                        from = match.range.last + 1
                    }
                    pushStyle(style)
                    append(run.text.substring(from))
                    pop()
                }

                is Inline.Styled -> write(
                    run.runs,
                    style.merge(
                        SpanStyle(
                            fontWeight = if (run.bold) FontWeight.Bold else null,
                            fontStyle = if (run.italic) FontStyle.Italic else null,
                            textDecoration = if (run.strike) TextDecoration.LineThrough else null,
                        ),
                    ),
                )

                is Inline.Code -> withStyle(
                    style.merge(SpanStyle(fontFamily = FontFamily.Monospace, background = colours.codeBackground, color = colours.codeText)),
                ) {
                    append(run.text)
                }

                is Inline.Link -> withLink(
                    LinkAnnotation.Clickable(
                        tag = run.url,
                        styles = TextLinkStyles(SpanStyle(color = colours.link)),
                        linkInteractionListener = LinkInteractionListener { open(run.url) },
                    ),
                ) {
                    write(run.label, style)
                }

                is Inline.Formula -> {
                    val id = "f${inline.size}"
                    appendInlineContent(id, alternateText = run.tex)
                    val state = stateOf[run.tex] ?: FormulaState.Loading
                    inline[id] = InlineTextContent(inlinePlaceholder(state, run.tex)) {
                        InlineFormula(state, run.tex, fontSize, colours.text)
                    }
                }
            }
        }
    }
}
