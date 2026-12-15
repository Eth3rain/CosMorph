package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 滚轮一眼看到几行。 */
internal const val WHEEL_ROWS = 5

/** 每一行的高度。时钟里量的约 61dp。 */
internal val WHEEL_ROW_HEIGHT: Dp = 60.dp

/** 停在中间的数字的字号（按 dp 算）：数字本身高 45dp 左右。 */
internal val WHEEL_BIG_SIZE: Dp = 62.dp

/** 紧邻两行的字号：选中的八成。最外两行再缩到它的七成二，合起来是选中的六成。 */
internal val WHEEL_NEAR_SIZE: Dp = 50.dp
internal const val WHEEL_NEAR_SCALE = 0.81f
internal const val WHEEL_FAR_SCALE = 0.58f / WHEEL_NEAR_SCALE

/** 离中间一行、两行时的深浅（文字色的比例）。时钟里量的是 22% 和 8%。 */
internal const val WHEEL_NEAR_ALPHA = 0.22f
internal const val WHEEL_FAR_ALPHA = 0.08f

/** 最外那行再往外淡到看不见的距离。 */
private const val WHEEL_FADE_OUT = 0.5f

/** 两份字交接占了多少滑动距离（按行算，0.08 行约 5dp）。 */
private const val WHEEL_HANDOVER = 0.08f

/** 离中间 d 行远时的深浅：中间是文字色本身，紧邻 [WHEEL_NEAR_ALPHA]，最外 [WHEEL_FAR_ALPHA]，再往外淡到看不见。d 在滑动中是小数。 */
internal fun wheelInk(d: Float): Float = when {
    d <= 1f -> lerp(1f, WHEEL_NEAR_ALPHA, d.coerceAtLeast(0f))
    d <= 2f -> lerp(WHEEL_NEAR_ALPHA, WHEEL_FAR_ALPHA, d - 1f)
    else -> lerp(WHEEL_FAR_ALPHA, 0f, ((d - 2f) / WHEEL_FADE_OUT).coerceIn(0f, 1f))
}

/**
 * 粗体那一份占多少：中间到紧邻一行之间全是粗体，到了紧邻一行的位置才交给普通字重的那一份。
 * 交接放在紧邻一行，是因为两份字在那里一样大（粗体缩到 [WHEEL_NEAR_SCALE]）；放在中间的话，两份大小不同的字会叠成重影。
 */
internal fun wheelBoldShare(d: Float): Float = ((1f - d) / WHEEL_HANDOVER).coerceIn(0f, 1f)

internal fun wheelBoldAlpha(d: Float): Float = wheelInk(d) * wheelBoldShare(d)

internal fun wheelRestAlpha(d: Float): Float = wheelInk(d) * (1f - wheelBoldShare(d))

/** 粗体那一份的大小：从中间到紧邻一行，缩到 [WHEEL_NEAR_SCALE]。 */
internal fun wheelBoldScale(d: Float): Float = lerp(1f, WHEEL_NEAR_SCALE, d.coerceIn(0f, 1f))

/** 普通字重那一份的大小：到紧邻一行都和粗体交棒时一样大，再往外缩到 [WHEEL_FAR_SCALE]。 */
internal fun wheelRestScale(d: Float): Float = if (d <= 1f) 1f else lerp(1f, WHEEL_FAR_SCALE, (d - 1f).coerceIn(0f, 1f))

/** 现在停在中间的是第几格：离视口正中最近的那一行。还没排好版时是 -1。 */
private fun centredIndex(list: LazyListState): Int {
    val info = list.layoutInfo
    val visible = info.visibleItemsInfo
    if (visible.isEmpty()) return -1
    val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return visible.minBy { abs(it.offset + it.size / 2f - middle) }.index
}

/**
 * 数字滚轮，照着系统时钟「计时」页的滚轮做（2026-12-14 对着手机量的）：
 * 没有选中框、没有分隔线，就是一列数字。停在中间的那个最大、最粗、颜色最深；上下各看得到两行，越远越小、越淡，
 * 最外面那两行淡得快看不见。松手后停在最近的一格上，每滑过一格轻轻震一下，点哪一行就滚到哪一行。
 *
 * 量的结果（时钟里 5 行、行高约 61dp）：中间的数字高 45dp，紧邻两行是它的八成，最外两行是它的六成；
 * 颜色是文字色的 100%、22%、8%。时钟里相邻的数之间用两个方点隔开，这里不用。
 * 数字的大小按 dp 定、不跟系统字体放大：系统字体调到最大时，滚轮也不会挤成一团。
 * 数字按自己的可视中心对在格子的正中（见 [wheelCentering]），字不受格子高度的限制（见 [wheelText]）：换一种行高不同的字体，大小和位置都不变。
 *
 * 滑动时的样子是照着停下时的样子推的，没量到（当时手机已经回到别的软件上，没有再打开时钟）：大小和深浅随离中间的远近连续变，
 * 字重在紧邻一行的位置从粗体换成普通字重（见 [wheelBoldShare]）。
 *
 * [count] 是一共几格，[text] 说第几格写什么，打开时停在第 [selected] 格。
 * 停在中间的那一格一变（滑动中每滑过一格、停下来时）就调用 [onSelect]。
 * [label] 给读屏软件用：整列是一个控件，读作「肩宽」，带「调大」「调小」两个操作。
 */
@Composable
fun NumberWheel(
    count: Int,
    text: (Int) -> String,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = selected.coerceIn(0, count - 1))
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val ink = MaterialTheme.colorScheme.onSurface
    val current by rememberUpdatedState(selected)

    fun goTo(index: Int) {
        scope.launch { list.animateScrollToItem(index.coerceIn(0, count - 1)) }
    }

    // 居中的那一格一变就告诉外面；从一格滑到下一格时震一下
    LaunchedEffect(list) {
        var last = -1
        snapshotFlow { centredIndex(list) }.collect { index ->
            if (index < 0) return@collect
            if (last >= 0 && index != last) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            last = index
            onSelect(index)
        }
    }

    LazyColumn(
        modifier
            .fillMaxWidth()
            .height(WHEEL_ROW_HEIGHT * WHEEL_ROWS)
            .semantics(mergeDescendants = true) {
                if (label.isNotEmpty()) contentDescription = label
                stateDescription = text(current)
                customActions = listOf(
                    CustomAccessibilityAction("调大") {
                        goTo(current + 1)
                        true
                    },
                    CustomAccessibilityAction("调小") {
                        goTo(current - 1)
                        true
                    },
                )
            },
        state = list,
        // 两头各垫两行，第一格和最后一格也能停在中间
        contentPadding = PaddingValues(vertical = WHEEL_ROW_HEIGHT * (WHEEL_ROWS / 2)),
        flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Center),
        userScrollEnabled = count > 1,
    ) {
        items(count) { index ->
            WheelRow(index, list, text(index), ink, onClick = { if (index != current) goTo(index) })
        }
    }
}

/** 数字的可视中心（字高的一半）离基线多远，按字号算。常见的无衬线字体数字高约 0.72 到 0.75 个字号。 */
internal const val WHEEL_DIGIT_HALF = 0.37f

/**
 * 这一行字要往上（负数）或往下挪多少像素，数字的可视中心才落在格子的正中。[textHeight]、[baseline] 是排版结果（行高、第一条基线），
 * [fontSizePx] 是字号的像素数。还没排版时是 0。
 * 默认排版是按字体自己的行高居中的，行高里上升的部分比下降的多，数字会偏下：行高的字体上能偏 3–5dp，选中的数就离下面一行近、离上面一行远。
 */
internal fun wheelCentering(textHeight: Float, baseline: Float, fontSizePx: Float): Float {
    if (baseline.isNaN()) return 0f
    // 行顶在格子里居中，所以行高的中点就是格子的中点；数字的中心离行顶是「基线减半个字高」
    return textHeight / 2f - (baseline - WHEEL_DIGIT_HALF * fontSizePx)
}

/**
 * 滚轮里的字这样量：不管格子多高，先按字体自己的行高量出这一行字，再在格子里竖直居中，超出的部分照常画出来。
 * 不这样写的话字会被格子的高度（[WHEEL_ROW_HEIGHT]）卡住：行很高的字体上（小米的 MiSans），中间那个大号的字会被切掉底下一截；
 * 电脑模拟器上的字体行矮，看不出来（2026-12-14 用户在手机上发现的）。
 * 要写在 `graphicsLayer` 的外面：半透明的图层按自己的边界离屏画，图层只有格子高的话，超出格子的字还是会被切掉。
 */
private val wheelText = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)

/** 滚轮的一行：同一个数画两遍，一遍是中间用的粗体大字，一遍是旁边用的普通字重，各自按离中间的远近决定深浅和大小。 */
@Composable
private fun WheelRow(
    index: Int,
    list: LazyListState,
    text: String,
    ink: Color,
    onClick: () -> Unit,
) {
    // 这一行离中间有几行远：0 是停在中间，1 是紧邻，2 是最外。它读的是列表的排版结果，滑动中每帧都在变，
    // 所以只在画的时候读（graphicsLayer 里），不会因为滑动重新排版
    val distance = remember(index) {
        derivedStateOf {
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return@derivedStateOf 3f
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            abs(item.offset + item.size / 2f - middle) / item.size
        }
    }
    // 字号按 dp 定：换成 sp 时把系统的字体缩放除掉
    val density = LocalDensity.current
    val bigPx = with(density) { WHEEL_BIG_SIZE.toPx() }
    val nearPx = with(density) { WHEEL_NEAR_SIZE.toPx() }
    val bigSize = with(density) { WHEEL_BIG_SIZE.toSp() }
    val nearSize = with(density) { WHEEL_NEAR_SIZE.toSp() }
    // 两份字各自的排版结果：行高和基线，用来把数字的可视中心对到格子的正中
    var bigMetrics by remember(index) { mutableStateOf(TextMetrics.NONE) }
    var nearMetrics by remember(index) { mutableStateOf(TextMetrics.NONE) }

    Box(
        Modifier
            .fillMaxWidth()
            .height(WHEEL_ROW_HEIGHT)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = ink,
            fontSize = bigSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            onTextLayout = { bigMetrics = TextMetrics(it.size.height.toFloat(), it.firstBaseline) },
            modifier = wheelText.graphicsLayer {
                val d = distance.value
                val scale = wheelBoldScale(d)
                alpha = wheelBoldAlpha(d)
                scaleX = scale
                scaleY = scale
                // 字缩放时挪的距离跟着缩，交接的时候两份才对得齐
                translationY = bigMetrics.centering(bigPx) * scale
            },
        )
        Text(
            text = text,
            color = ink,
            fontSize = nearSize,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            onTextLayout = { nearMetrics = TextMetrics(it.size.height.toFloat(), it.firstBaseline) },
            modifier = wheelText.graphicsLayer {
                val d = distance.value
                val scale = wheelRestScale(d)
                alpha = wheelRestAlpha(d)
                scaleX = scale
                scaleY = scale
                translationY = nearMetrics.centering(nearPx) * scale
            },
        )
    }
}

/** 一行字排版后的行高和第一条基线（像素）。 */
private class TextMetrics(private val height: Float, private val baseline: Float) {
    fun centering(fontSizePx: Float): Float = wheelCentering(height, baseline, fontSizePx)

    companion object {
        val NONE = TextMetrics(0f, Float.NaN)
    }
}
