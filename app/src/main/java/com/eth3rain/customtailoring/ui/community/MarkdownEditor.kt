package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import java.io.File
import com.eth3rain.customtailoring.domain.MAX_POST_CONTENT
import com.eth3rain.customtailoring.markdown.EditBlock
import com.eth3rain.customtailoring.markdown.EditorDoc
import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.markdown.MarkdownEdits
import com.eth3rain.customtailoring.markdown.MediaKind
import com.eth3rain.customtailoring.markdown.Edited
import com.eth3rain.customtailoring.ui.components.rememberImageRatio
import com.eth3rain.customtailoring.ui.richtext.BODY_LINE
import com.eth3rain.customtailoring.ui.richtext.BODY_SIZE
import com.eth3rain.customtailoring.ui.richtext.FormulaBlock
import com.eth3rain.customtailoring.ui.richtext.FormulaHost
import com.eth3rain.customtailoring.ui.richtext.LocalRichColours
import com.eth3rain.customtailoring.ui.richtext.PREVIEW_TALLEST
import com.eth3rain.customtailoring.ui.richtext.PlayBadge
import com.eth3rain.customtailoring.ui.richtext.PinnedMedia
import com.eth3rain.customtailoring.ui.richtext.RichBlocks
import com.eth3rain.customtailoring.ui.richtext.VideoPoster
import kotlinx.coroutines.delay

/** 一条新动态的正文是空的时候，第一段里那句提示。 */
internal const val FIRST_HINT = "分享你的 cos 服上身效果，或聊聊量体、打版的心得…"

/**
 * 正在写的那一块文字：编号；光标落在源码第几个字上（空是末尾）；
 * [stamp] 每换一次加一——同一块里再挪一次光标也算换了一次，界面靠它知道又该把输入框对齐一次。
 */
data class BlockCaret(val id: Long, val position: Int? = null, val stamp: Int = 0)

/** 往正文里插东西的地方：正在编辑的文字块和光标。[textId] 是空表示当时没有在写文字，接在最后一块的前面。 */
data class InsertPoint(val textId: Long?, val caret: Int)

/**
 * 整篇正文只有这一个输入框，它挪到正在写的那一段的位置上（见 [BodyBlocks]）。
 * 工具栏加样式也是改它，改完由 [BodyBlocks] 同步给 viewModel。
 */
@Stable
internal class BodyField {
    val state = TextFieldState()
    val focus = FocusRequester()
    val bring = BringIntoViewRequester()

    /** 上一次同步出去的源码：回车就是「比它多了一个换行」。 */
    var synced by mutableStateOf("")

    /** 光标在源码第几个字上（选了字时取靠前的那个头）。 */
    val caret: Int get() = minOf(state.selection.start, state.selection.end)

    /** 换成 [source]，光标落在 [position]（空是末尾）。 */
    fun replace(source: String, position: Int?) {
        state.edit {
            replace(0, length, source)
            val at = (position ?: length).coerceIn(0, length)
            selection = TextRange(at)
        }
        synced = source
    }

    /** 源码不动，只挪光标。 */
    fun moveCaret(position: Int?) {
        state.edit {
            val at = (position ?: length).coerceIn(0, length)
            selection = TextRange(at)
        }
    }

    /** 工具栏的样式：源码加选区进去，新的源码加选区出来。 */
    fun restyle(edit: (String, Int, Int) -> Edited) {
        val result = edit(state.text.toString(), caret, maxOf(state.selection.start, state.selection.end))
        state.edit {
            replace(0, length, result.text)
            selection = TextRange(result.start, result.end)
        }
    }
}

/**
 * 正文的一串块。文字块平时显示排版后的样子，点了才在那一块的位置上出现输入框，写的是 Markdown 源码；
 * 图、视频、公式各占一块，下面一行是上移、下移、删除。回车不在这一段里换行，而是从光标处另起一段。
 *
 * 输入框只有 [field] 里那一个，用 [movableContentOf] 挪到正在写的那一块的位置上，所以从一段点到另一段时
 * 焦点和键盘都不放手。[caret] 是 viewModel 记着的「现在写哪一块、光标在哪」，每次换都会让下面的对齐再跑一遍。
 */
@Composable
internal fun BodyBlocks(
    doc: EditorDoc,
    caret: BlockCaret?,
    field: BodyField,
    modifier: Modifier = Modifier,
    onEdit: (Long) -> Unit,
    onText: (Long, String) -> Unit,
    /**
     * 按了回车：在这一块的 [at] 处另起一段（[dropLine] 是收掉一个只有列表记号的行，[at] 在行首）。
     * 返回接着写的那一段的源码。
     */
    onSplit: (id: Long, at: Int, dropLine: Boolean) -> String,
    onMove: (Long, Boolean) -> Unit,
    onRemove: (Long) -> Unit,
    onEditFormula: (id: Long, tex: String) -> Unit,
) {
    val latestCaret by rememberUpdatedState(caret)
    val latestText by rememberUpdatedState(onText)
    val latestSplit by rememberUpdatedState(onSplit)
    val keyboard = LocalSoftwareKeyboardController.current

    // 输入框里的字同步给 viewModel。回车不留在这一段里：从回车处另起一段，接着写新的一段；列表项里则是接着写下一项
    LaunchedEffect(field) {
        snapshotFlow { field.state.text.toString() }.collect { text ->
            val target = latestCaret ?: return@collect
            val at = field.caret
            val previous = field.synced
            val enter = at > 0 && text[at - 1] == '\n' &&
                text.length == previous.length + 1 && text.removeRange(at - 1, at) == previous
            if (enter) {
                // 回车所在的这一行
                val cut = at - 1
                val lineStart = if (cut == 0) 0 else text.lastIndexOf('\n', cut - 1) + 1
                val line = text.substring(lineStart, cut)
                val mark = MarkdownEdits.listMarker(line)?.second
                when {
                    // 列表项写了字：这一块里换一行，带上一样的记号接着写下一项
                    mark != null && line.length > mark -> {
                        val prefix = line.substring(0, mark)
                        field.state.edit {
                            replace(at, at, prefix)
                            selection = TextRange(at + prefix.length)
                        }
                        val next = text + prefix
                        field.synced = next
                        latestText(target.id, next)
                    }
                    // 这一行只有列表记号：收掉它，另起一段
                    mark != null -> field.synced = latestSplit(target.id, lineStart, true)
                    else -> field.synced = latestSplit(target.id, cut, false)
                }
            } else {
                field.synced = text
                latestText(target.id, text)
            }
        }
    }

    // 正在写的那一块换了（点了别的段、回了车、插了东西）：输入框跟着挪过去，换成那一块的源码，光标落到该落的地方
    LaunchedEffect(caret) {
        val target = caret ?: return@LaunchedEffect
        val source = (doc.block(target.id) as? EditBlock.Text)?.source ?: return@LaunchedEffect
        if (field.state.text.toString() != source) field.replace(source, target.position) else field.moveCaret(target.position)
        field.synced = source
        field.focus.requestFocus()
        keyboard?.show()
    }

    // 键盘升上来、页面变矮之后，正在写的那一块要还在看得见的地方
    val keyboardUp = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) > 0
    LaunchedEffect(keyboardUp, caret?.id) {
        if (keyboardUp && caret != null) {
            // 键盘还在动的时候多对几次，最后一次落在它停下的位置上
            repeat(6) {
                delay(60)
                field.bring.bringIntoView()
            }
        }
    }

    // 整篇正文合起来不超过上限
    val total = doc.markdown.length
    val own = ((doc.block(caret?.id ?: -1L)) as? EditBlock.Text)?.source?.length ?: 0
    val limit = remember(total, own) {
        InputTransformation {
            if (total - own + length > MAX_POST_CONTENT) revertAllChanges()
        }
    }

    val editor = remember {
        movableContentOf<String, InputTransformation> { placeholder, transformation ->
            BareField(
                state = field.state,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(field.focus)
                    .bringIntoViewRequester(field.bring)
                    .heightIn(min = 44.dp),
                placeholder = placeholder,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = BODY_SIZE, lineHeight = BODY_LINE),
                colour = LocalRichColours.current.text,
                inputTransformation = transformation,
            )
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        doc.blocks.forEachIndexed { index, block ->
            key(block.id) {
                when (block) {
                    is EditBlock.Text -> if (caret?.id == block.id) {
                        val hint = if (block.source.isEmpty() && doc.blocks.size == 1) FIRST_HINT else "写点什么…"
                        editor(hint, limit)
                    } else {
                        TextPreview(block, onEdit = { onEdit(block.id) })
                    }

                    is EditBlock.Media -> MediaPiece(
                        block = block,
                        canUp = index > 0,
                        canDown = index < doc.blocks.lastIndex,
                        onMove = { onMove(block.id, it) },
                        onRemove = { onRemove(block.id) },
                    )

                    is EditBlock.Formula -> FormulaPiece(
                        block = block,
                        canUp = index > 0,
                        canDown = index < doc.blocks.lastIndex,
                        onMove = { onMove(block.id, it) },
                        onRemove = { onRemove(block.id) },
                        onEdit = { onEditFormula(block.id, block.tex) },
                    )
                }
            }
        }
    }
}

/** 一段文字平时显示的样子：直接是排版后的结果；点了才开始写这一段。空的一段是一句提示。 */
@Composable
private fun TextPreview(block: EditBlock.Text, onEdit: () -> Unit) {
    val faint = LocalRichColours.current.faint
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onEdit)
            .heightIn(min = 36.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (block.source.isBlank()) {
            Text(
                text = "写点什么…",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = BODY_SIZE, lineHeight = BODY_LINE),
                color = faint,
            )
        } else {
            val blocks = remember(block.source) { Markdown.parse(block.source) }
            // 预览里的链接不打开：点了是开始写这一段
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) {}
            }) {
                RichBlocks(blocks, gap = 8.dp)
            }
        }
    }
}

/** 正文里的一张图或一个视频，下面一行是上移、下移、删除。 */
@Composable
private fun MediaPiece(
    block: EditBlock.Media,
    canUp: Boolean,
    canDown: Boolean,
    onMove: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth()) {
        if (MediaKind.of(block.path) == MediaKind.VIDEO) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)) {
                VideoPoster(block.path, "正文里的视频", Modifier.fillMaxSize())
                PlayBadge(Modifier.align(Alignment.Center))
            }
        } else {
            EditorImage(path = block.path, shape = shape)
        }
        BlockTools(canUp = canUp, canDown = canDown, onMove = onMove, onRemove = onRemove)
    }
}

/**
 * 发布页里的一张图：宽度铺满，高度按图片自己的比例；太高的图最高到 [MAX_PICTURE_HEIGHT]，多出来的裁掉，
 * 不让一张长图占满一屏。比例读出来之前先按 4:3 占位。
 */
@Composable
private fun EditorImage(path: String, shape: RoundedCornerShape) {
    val ratio = rememberImageRatio(path, fallback = 4f / 3f)
    // 宽度写在 BoxWithConstraints 自己身上，高度要在它的作用域里按宽度算
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                // 不能直接给 aspectRatio 套一个高度上限：量出来的内容比格子高，会画到下面一行上去
                .height((maxWidth / ratio).coerceAtMost(MAX_PICTURE_HEIGHT))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                contentDescription = "正文里的图片",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** 发布页里一张图最高多高。 */
private val MAX_PICTURE_HEIGHT = 420.dp

/** 正文里一个独占一行的公式，点了可以改；下面一行是编辑、上移、下移、删除。 */
@Composable
private fun FormulaPiece(
    block: EditBlock.Formula,
    canUp: Boolean,
    canDown: Boolean,
    onMove: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
) {
    val colours = LocalRichColours.current
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onEdit)
                .heightIn(min = 44.dp)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            FormulaBlock(block.tex, fontSize = BODY_SIZE, color = colours.text, modifier = Modifier.fillMaxWidth())
        }
        BlockTools(canUp = canUp, canDown = canDown, onMove = onMove, onRemove = onRemove, onEdit = onEdit)
    }
}

/** 一块东西下面那一行小按钮：左边是「编辑」（只有公式有），右边是上移、下移、删除。 */
@Composable
private fun BlockTools(
    canUp: Boolean,
    canDown: Boolean,
    onMove: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onEdit?.let { ToolText("编辑", it) }
        Spacer(Modifier.weight(1f))
        ToolText("上移", { onMove(true) }, enabled = canUp)
        ToolText("下移", { onMove(false) }, enabled = canDown)
        ToolText("删除", onRemove)
    }
}

@Composable
private fun ToolText(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = tint,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/**
 * 最上面放图或视频的格子，放了就是置顶。没有置顶时是虚线框。
 * 置顶的图可以有多张：左右滑着看（比例按图自己的来，最高到正方形），右下角是「添加」「删除」，删的是停着的这一张。
 * 置顶的视频最多一个，和置顶的图只能选一个：有视频时不能再加图，有图时不能选视频，要换先「去掉置顶」。
 * 点格子弹出菜单。导入的时候中间转圈。
 */
@Composable
internal fun CoverSlot(
    covers: List<String>,
    coverVideo: String?,
    importing: Boolean,
    onAddPictures: () -> Unit,
    onShoot: () -> Unit,
    onPickVideo: () -> Unit,
    onRemove: (String) -> Unit,
    onRemoveVideo: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    // 停在第几张：删的就是这一张
    val pager = rememberPagerState { covers.size }
    val empty = covers.isEmpty() && coverVideo == null
    Box(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceContainerHigh)
                .let { if (empty && !importing) it.dashedOutline(scheme.outlineVariant) else it }
                .clickable { menu = true },
        ) {
            when {
                importing -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                coverVideo != null -> PinnedMedia(
                    pictures = emptyList(),
                    video = coverVideo,
                    modifier = Modifier.fillMaxWidth(),
                    tallest = PREVIEW_TALLEST,
                    play = false,
                )

                covers.isNotEmpty() -> PinnedMedia(
                    pictures = covers,
                    video = null,
                    modifier = Modifier.fillMaxWidth(),
                    tallest = PREVIEW_TALLEST,
                    play = false,
                    indicatorAt = Alignment.BottomStart,
                    pager = pager,
                )

                else -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.AddPhotoAlternate,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("添加置顶图或视频", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        Text(
                            "不添加的话，这条动态从标题开始",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                        )
                    }
                }
            }
            if (!importing && !empty) {
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (coverVideo != null) {
                        CoverPill("更换", onPickVideo)
                        CoverPill("删除", onRemoveVideo)
                    } else {
                        CoverPill("添加", onAddPictures)
                        CoverPill("删除") { covers.getOrNull(pager.currentPage)?.let(onRemove) }
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            // 有置顶视频就不给加图，有置顶图就不给选视频
            if (coverVideo == null) {
                DropdownMenuItem(
                    text = { Text(if (covers.isEmpty()) "从相册选图片" else "继续添加图片") },
                    leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                    onClick = {
                        menu = false
                        onAddPictures()
                    },
                )
                DropdownMenuItem(
                    text = { Text("拍照") },
                    leadingIcon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null) },
                    onClick = {
                        menu = false
                        onShoot()
                    },
                )
            }
            if (covers.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(if (coverVideo == null) "从相册选视频" else "换一个视频") },
                    leadingIcon = { Icon(Icons.Outlined.VideoFile, contentDescription = null) },
                    onClick = {
                        menu = false
                        onPickVideo()
                    },
                )
            }
            if (!empty) {
                DropdownMenuItem(
                    text = { Text("去掉置顶") },
                    onClick = {
                        menu = false
                        onClear()
                    },
                )
            }
        }
    }
}

/** 封面上右下角的小按钮：半透明的黑底白字。 */
@Composable
private fun CoverPill(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** 虚线框：没有置顶时画在格子边上。 */
private fun Modifier.dashedOutline(colour: Color) = drawBehind {
    drawRoundRect(
        color = colour,
        cornerRadius = CornerRadius(12.dp.toPx()),
        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))),
    )
}

/** 工具栏里给正在写的那一段加样式的按钮。 */
private class StyleTool(val icon: ImageVector, val label: String, val edit: (String, Int, Int) -> Edited)

private val styleTools = listOf(
    StyleTool(Icons.Outlined.Title, "标题", MarkdownEdits::heading),
    StyleTool(Icons.Outlined.FormatBold, "粗体") { text, start, end -> MarkdownEdits.wrap(text, start, end, "**", "粗体") },
    StyleTool(Icons.Outlined.FormatItalic, "斜体") { text, start, end -> MarkdownEdits.wrap(text, start, end, "*", "斜体") },
    StyleTool(Icons.Outlined.StrikethroughS, "删除线") { text, start, end -> MarkdownEdits.wrap(text, start, end, "~~", "删除线") },
    StyleTool(Icons.AutoMirrored.Outlined.FormatListBulleted, "列表", MarkdownEdits::bullet),
    StyleTool(Icons.Outlined.FormatListNumbered, "序号", MarkdownEdits::ordered),
    StyleTool(Icons.Outlined.FormatQuote, "引用", MarkdownEdits::quote),
)

/**
 * 发布页底下的工具栏，键盘升上来时贴在键盘上面。前七个给正在写的那一段加样式（没在写文字时是灰的）；
 * 「图片」弹出「从相册选择 / 拍照」，「视频」从相册里选，「公式」打开公式对话框。
 * [picturesLeft] 和 [videosLeft] 是还放得下几张图、几个视频，到上限了按钮变灰。
 */
@Composable
internal fun EditorToolbar(
    field: BodyField,
    styling: Boolean,
    picturesLeft: Int,
    videosLeft: Int,
    onPickImages: () -> Unit,
    onShoot: () -> Unit,
    onPickVideos: () -> Unit,
    onFormula: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var imageMenu by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            styleTools.forEach { tool ->
                Tool(tool.icon, tool.label, enabled = styling, modifier = Modifier.weight(1f)) { field.restyle(tool.edit) }
            }
            Box(Modifier.weight(1f)) {
                Tool(Icons.Outlined.Image, "图片", enabled = picturesLeft > 0, modifier = Modifier.fillMaxWidth()) { imageMenu = true }
                DropdownMenu(expanded = imageMenu, onDismissRequest = { imageMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("从相册选择") },
                        leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                        onClick = {
                            imageMenu = false
                            onPickImages()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("拍照") },
                        leadingIcon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null) },
                        onClick = {
                            imageMenu = false
                            onShoot()
                        },
                    )
                }
            }
            Tool(Icons.Outlined.VideoFile, "视频", enabled = videosLeft > 0, modifier = Modifier.weight(1f), onClick = onPickVideos)
            Tool(Icons.Outlined.Functions, "公式", enabled = true, modifier = Modifier.weight(1f), onClick = onFormula)
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant.let { if (enabled) it else it.copy(alpha = 0.38f) }
    Column(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * 公式对话框：上面写 LaTeX，下面是排出来的样子。改原来就有的公式时 [FormulaRequest.blockId] 不是空；
 * 新插的公式自己选「独占一行」还是「行内」，插在 [FormulaRequest.at]。
 */
internal class FormulaRequest(val initial: String, val blockId: Long? = null, val at: InsertPoint? = null)

@Composable
internal fun FormulaDialog(request: FormulaRequest, onDismiss: () -> Unit, onConfirm: (tex: String, display: Boolean) -> Unit) {
    val tex = rememberTextFieldState(initialText = request.initial)
    val source = tex.text.toString()
    var display by remember { mutableStateOf(true) }
    val colours = LocalRichColours.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (request.blockId != null) "修改公式" else "插入公式") },
        text = {
            Column {
                // 排公式要用到 WebView，对话框里也挂一个地方
                FormulaHost()
                BareField(
                    state = tex,
                    placeholder = "写 LaTeX，比如 \\frac{W}{n}",
                    textStyle = MaterialTheme.typography.bodyLarge,
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 64.dp, max = 220.dp), contentAlignment = Alignment.Center) {
                    if (source.isBlank()) {
                        Text(
                            text = "公式排出来的样子显示在这里",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FormulaBlock(source, fontSize = BODY_SIZE, color = colours.text)
                    }
                }
                if (request.blockId == null) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeedPill("独占一行", selected = display, onClick = { display = true }, outlined = true)
                        FeedPill("行内", selected = !display, onClick = { display = false }, outlined = true)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(source, display) }, enabled = source.isNotBlank()) {
                Text(if (request.blockId != null) "保存" else "插入")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 直接写在页面底色上的一栏文字（标题、正文的一段、公式）：没有边框和底色，内边距去掉了。
 * 用的是 Material3 的输入框，光标、选字和键盘行为照旧。
 */
@Composable
internal fun BareField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    colour: Color = Color.Unspecified,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    imeAction: ImeAction = ImeAction.Default,
    /** 键盘上的动作键按了之后做的事；不写就是输入框自己的默认动作。 */
    onKeyboardAction: (() -> Unit)? = null,
    inputTransformation: InputTransformation? = null,
    /** 最多写几个字，到了就打不进去；不限制是不写。 */
    limit: Int = Int.MAX_VALUE,
) {
    TextField(
        state = state,
        modifier = modifier,
        placeholder = {
            Text(
                text = placeholder,
                style = textStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                maxLines = if (singleLine) 1 else 3,
                overflow = TextOverflow.Ellipsis,
            )
        },
        textStyle = textStyle.copy(color = if (colour == Color.Unspecified) MaterialTheme.colorScheme.onSurface else colour),
        inputTransformation = if (limit == Int.MAX_VALUE) inputTransformation else InputTransformation.maxLengthTrim(limit),
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        onKeyboardAction = onKeyboardAction?.let { action -> KeyboardActionHandler { action() } },
        lineLimits = if (singleLine) {
            TextFieldLineLimits.SingleLine
        } else {
            TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines)
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        contentPadding = PaddingValues(0.dp),
    )
}

/** 一栏文字右下角的字数。 */
@Composable
internal fun Counter(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth(),
    )
}
