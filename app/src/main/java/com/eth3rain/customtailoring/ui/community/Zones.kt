package com.eth3rain.customtailoring.ui.community

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.FeedCategory
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.pressScale
import com.eth3rain.customtailoring.ui.theme.softBrandSurface

/** 「分区」面板一行最多放几个板块；五个板块正好排满一行。 */
const val ZONE_COLUMNS = 5

/** 面板里每个板块的名字两边各留的空隙。 */
private val ZONE_NAME_GAP = 4.dp

/** 第三档标签的名字；在里面选了板块之后，标签改显示那个板块的名字。 */
const val ZONES_LABEL = "分区"

/** 三档文字标签一共几档；最后一档带下拉箭头。 */
internal const val TIERS = 3
private const val ZONE_TIER = TIERS - 1

/** 一档标签里文字四周的留白，和两档之间的间隔。 */
private val TIER_PADDING = 10.dp
private val TIER_GAP = 4.dp

/** 「分区」文字后面的下拉箭头。 */
private val TIER_ARROW = 20.dp

/** 文字下面那条横线：长度、粗细、离文字的距离。 */
private val MARK_WIDTH = 18.dp
private val MARK_HEIGHT = 3.dp
private val MARK_GAP = 4.dp

/**
 * 每一档文字的正中间离整排标签左边的距离（像素）。一档标签是「左右各留 [padding]，中间是文字」，
 * 最后一档「分区」的文字后面还有 [arrow] 宽的下拉箭头。
 * [rtl] 时整排从右往左排，算出来的仍然是从左边量的距离。
 */
/**
 * 「分区」面板一行放几个板块：从 [most] 个往下找，名字（宽 [name] 像素）加两边各 [gap] 的空隙放得下几个就是几个。
 * 字体放大时五个放不下一行，就少放几个、多排一行。至少放一个：名字再宽也只是显示省略号。
 */
internal fun zoneColumns(name: Int, gap: Int, width: Int, most: Int = ZONE_COLUMNS): Int =
    (most downTo 1).firstOrNull { it * (name + gap * 2) <= width } ?: 1

internal fun tierLabelCentres(widths: IntArray, gap: Int, padding: Int, arrow: Int, rtl: Boolean = false): IntArray {
    val total = widths.sum() + gap * (widths.size - 1)
    val centres = IntArray(widths.size)
    // 这一档左边已经排掉的宽度
    var before = 0
    widths.forEachIndexed { index, width ->
        val text = width - padding * 2 - if (index == widths.lastIndex) arrow else 0
        val fromLeft = before + padding + text / 2
        centres[index] = if (rtl) total - fromLeft else fromLeft
        before += width + gap
    }
    return centres
}

/**
 * 顶栏中间的三档文字标签（参考 LOFTER）：探索、关注、分区。选中的加粗、颜色更深。
 * 下面只有一条渐变横线，换档时它从这一档的文字下面滑到那一档（参考 iOS 的分段控件）。
 * 第三档带下拉箭头，点它展开「分区」的面板（[onToggleZones]）；在「分区」里选了板块之后，它显示那个板块的名字。
 */
@Composable
fun TierTabs(
    selected: FeedCategory,
    zonesOpen: Boolean,
    onPick: (FeedCategory) -> Unit,
    onToggleZones: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 面板开着的时候只有「分区」是选中状态；没选板块就收起来的话，选中状态回到原来那一档
    val chosen = when {
        selected.isZone || zonesOpen -> ZONE_TIER
        selected == FeedCategory.FOLLOWING -> 1
        else -> 0
    }
    // 每一档文字正中间的横坐标（像素）。排完版才知道，在那之前是空的
    var centres by remember { mutableStateOf<IntArray?>(null) }
    // 横线第一次放到量出来的位置上时直接放好，不从这个位置「滑」过去；之后换档才滑动
    var placed by remember { mutableStateOf(false) }
    val markX by animateIntAsState(
        targetValue = centres?.getOrNull(chosen) ?: 0,
        animationSpec = if (placed) Motion.slide else snap(),
        label = "underline",
    )
    val measured = centres
    if (!placed && measured != null && markX == measured[chosen]) SideEffect { placed = true }

    Layout(
        modifier = modifier,
        content = {
            TierTab(label = FeedCategory.RECOMMEND.label, chosen = chosen == 0, onClick = { onPick(FeedCategory.RECOMMEND) })
            TierTab(label = FeedCategory.FOLLOWING.label, chosen = chosen == 1, onClick = { onPick(FeedCategory.FOLLOWING) })
            TierTab(
                label = if (selected.isZone) selected.label else ZONES_LABEL,
                chosen = chosen == ZONE_TIER,
                onClick = onToggleZones,
                dropdown = true,
                expanded = zonesOpen,
            )
            // 滑动的横线
            Box(
                Modifier
                    .size(MARK_WIDTH, MARK_HEIGHT)
                    .clip(CircleShape)
                    .brandSurface(),
            )
        },
    ) { measurables, constraints ->
        val gap = TIER_GAP.roundToPx()
        val tabs = measurables.take(TIERS).map { it.measure(constraints) }
        val mark = measurables[TIERS].measure(Constraints())
        val found = tierLabelCentres(
            widths = IntArray(TIERS) { tabs[it].width },
            gap = gap,
            padding = TIER_PADDING.roundToPx(),
            arrow = TIER_ARROW.roundToPx(),
            rtl = layoutDirection == LayoutDirection.Rtl,
        )
        // 只在位置真的变了的时候记下来，否则每次排版都会让上面重新组合一遍
        val known = centres
        if (known == null || !known.contentEquals(found)) centres = found
        val width = (tabs.sumOf { it.width } + gap * (TIERS - 1)).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = tabs.maxOf { it.height }
        layout(width, height) {
            var left = 0
            tabs.forEach { tab ->
                tab.placeRelative(left, 0)
                left += tab.width + gap
            }
            // 位置还没量出来的时候（第一帧）不画
            if (placed) mark.place(markX - mark.width / 2, height - mark.height)
        }
    }
}

/** 一个文字标签。带下拉箭头的（[dropdown]）是「分区」，箭头在面板展开时转上去。横线不在这里，画在 [TierTabs] 上。 */
@Composable
private fun TierTab(
    label: String,
    chosen: Boolean,
    onClick: () -> Unit,
    dropdown: Boolean = false,
    expanded: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // 选中时换颜色：渐变过去，不一下子跳。手指按着的那一档也先变深，一按就有反应；
    // 文字后面不盖按下的那一层，不然会在顶栏上压出一块深色
    val scheme = MaterialTheme.colorScheme
    val colour by animateColorAsState(
        if (chosen || pressed) scheme.onBackground else scheme.onSurfaceVariant,
        Motion.change(),
        label = "tierText",
    )
    val turn by animateFloatAsState(if (expanded) 180f else 0f, Motion.change(), label = "tierArrow")
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .selectable(
                interactionSource = source,
                indication = null,
                selected = chosen,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = TIER_PADDING, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = colour,
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
            // 横线的位置留着，选中和没选中的标签一样高
            Spacer(Modifier.height(MARK_GAP + MARK_HEIGHT))
        }
        if (dropdown) {
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = if (expanded) "收起$ZONES_LABEL" else "展开$ZONES_LABEL",
                tint = colour,
                modifier = Modifier
                    // 文字下面留着横线的位置，箭头往上提这一截的一半，才是对着文字的中间
                    .offset(y = -(MARK_GAP + MARK_HEIGHT) / 2)
                    .size(TIER_ARROW)
                    .rotate(turn),
            )
        }
    }
}

/**
 * 「分区」展开后的面板：各个板块一行最多 [ZONE_COLUMNS] 个，每个是一块淡粉紫底的小方块（里面是它的涂鸦图标，见 [zoneIcon]）加名字，
 * 选中的有渐变描边。板块是固定的（作品展示、教程攻略、求助问答、闲聊同好，和漫展活动），图标不随动态变。
 * 一行放几个看名字放不放得下（[zoneColumns]）：平常五个正好一行，字体放大时四个一行、分两行。
 */
@Composable
fun ZonePanel(
    zones: List<FeedCategory>,
    selected: FeedCategory?,
    onPick: (FeedCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .shadow(2.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
    ) {
        Text("全部$ZONES_LABEL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        // 一行放几个要到这儿量出宽度才知道
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = zoneColumnsFor(zones, maxWidth)
            Column {
                zones.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { zone ->
                            ZoneCell(
                                zone = zone,
                                chosen = zone == selected,
                                onClick = { onPick(zone) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // 最后一行不满时补上空位，剩下的板块才靠左排
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** 这块面板一行放几个板块：按最宽的那个名字算，见 [zoneColumns]。 */
@Composable
private fun zoneColumnsFor(zones: List<FeedCategory>, width: Dp): Int {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val gap = with(density) { ZONE_NAME_GAP.roundToPx() }
    val room = with(density) { width.roundToPx() }
    val widest = remember(zones, style) { zones.maxOf { measurer.measure(it.label, style).size.width } }
    return zoneColumns(widest, gap, room)
}

/** 面板里的一个板块：涂鸦图标的小方块加名字。选中那一下小方块弹一下。 */
@Composable
private fun ZoneCell(zone: FeedCategory, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val iconShape = RoundedCornerShape(14.dp)
    val source = remember { MutableInteractionSource() }
    val pop = remember { Animatable(1f) }
    // 面板每次打开时，现在选中的那个板块也会弹一下
    LaunchedEffect(chosen) {
        if (chosen) {
            pop.snapTo(0.85f)
            pop.animateTo(1f, Motion.pop)
        }
    }
    val scheme = MaterialTheme.colorScheme
    val nameColour by animateColorAsState(
        if (chosen) scheme.primary else scheme.onSurface,
        Motion.change(),
        label = "zoneText",
    )
    Column(
        modifier
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = source, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .let { if (chosen) it.border(2.dp, brandBrush(), iconShape) else it }
                .padding(if (chosen) 3.dp else 0.dp),
        ) {
            Box(Modifier.fillMaxSize().softBrandSurface(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = zoneIcon(zone),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = zone.label,
            style = MaterialTheme.typography.labelLarge,
            color = nameColour,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
