package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.util.Formats
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * 海报的比例（宽 ÷ 高）。B 站会员购的横幅是 2.65，用户嫌那么扁，要第一版（2.4）再高一些，所以定在 2.2。
 * 打包的背景图是 2.4，显示时左右各裁掉一条。
 */
const val POSTER_RATIO = 2.2f

/** 每张海报停多久，再自动翻到下一张。 */
private const val POSTER_HOLD_MS = 3_000L

/**
 * 轮播一共排这么多「页」，页码按海报的张数循环，起点在中间。翻出 [RECENTRE_AFTER] 页之后会被悄悄挪回中间，
 * 所以不管往哪头翻、翻多久，都没有翻不动的时候。
 */
private const val LOOP_PAGES = 100_000
private const val RECENTRE_AFTER = 10_000

/** 信息流两侧的留白。轮播按它向两边撑开，一直画到屏幕边上，相邻的海报才露得出来。 */
private val BLEED = 12.dp

/** 海报离屏幕左右两边的距离。 */
private val MARGIN = 16.dp

/** 海报之间的间隙。两边露出的相邻海报各是「[MARGIN] 减 [GAP]」这么宽，左右一样（参考 B 站会员购）。 */
private val GAP = 8.dp

/** 压在海报左边的深紫色，从左往右淡出，白字压在上面才看得清。 */
private val Scrim = Color(0xFF221232)
private val PosterTextShadow = Shadow(color = Color.Black.copy(alpha = 0.4f), blurRadius = 6f, offset = Offset(0f, 2f))

/**
 * 探索顶上的海报轮播（参考 B 站会员购的横幅）：当前的海报差不多占满一行，左右各露出相邻海报的一窄条，宽度相同。
 * 可以一直翻：往左往右都没有尽头，海报按张数循环。[active] 为真时，每张停三秒自动翻到下一张
 * （手按着或拖着的时候不翻，页面不在前台、被别的面板盖住的时候也不翻）。点海报是 [onOpen]。
 */
@Composable
fun PosterCarousel(
    posters: List<CommunityEvent>,
    active: Boolean,
    onOpen: (CommunityEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (posters.isEmpty()) return
    // 张数变了就从头开始，页码和海报的对应关系才不会错位
    key(posters.size) {
        val count = posters.size
        // 起点落在第一张海报上
        val startPage = (LOOP_PAGES / 2 / count) * count
        val pagerState = rememberPagerState(initialPage = startPage) { LOOP_PAGES }
        val dragged by pagerState.interactionSource.collectIsDraggedAsState()
        val pressed by pagerState.interactionSource.collectIsPressedAsState()
        val lifecycleOwner = LocalLifecycleOwner.current
        val stage by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

        // 页码离中间太远就悄悄挪回去：还是同一张海报，不用动画
        LaunchedEffect(pagerState.settledPage) {
            val page = pagerState.settledPage
            if (abs(page - startPage) > RECENTRE_AFTER) pagerState.scrollToPage(startPage + CommunityQueries.posterIndex(page, count))
        }
        // 每停稳一页就重新计时：停三秒翻到下一页
        LaunchedEffect(active, stage, dragged, pressed, pagerState.settledPage) {
            if (!active || !stage.isAtLeast(Lifecycle.State.RESUMED) || dragged || pressed || count < 2) return@LaunchedEffect
            delay(POSTER_HOLD_MS)
            pagerState.animateScrollToPage(pagerState.settledPage + 1)
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .bleed(BLEED),
            // 两边留得一样多：上一张和下一张露出来的宽度才相同
            contentPadding = PaddingValues(start = MARGIN, end = MARGIN),
            pageSpacing = GAP,
            userScrollEnabled = count > 1,
        ) { page ->
            PosterCard(
                event = posters[CommunityQueries.posterIndex(page, count)],
                onOpen = onOpen,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(POSTER_RATIO),
            )
        }
    }
}

/**
 * 一张海报：横版的场景图打底，右边是人物图，左边压一层深紫色，写活动的类型、名称、时间和城市。
 */
@Composable
private fun PosterCard(event: CommunityEvent, onOpen: (CommunityEvent) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onOpen(event) },
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            LocalImage(path = event.bannerPath, contentDescription = null, modifier = Modifier.matchParentSize())
            Box(
                Modifier
                    .matchParentSize()
                    .background(Brush.horizontalGradient(0f to Scrim.copy(alpha = 0.8f), 1f to Scrim.copy(alpha = 0f))),
            )
            // 类型在左上角，名称、时间和城市在左下角
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = event.kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = onBrandColor(),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .brandSurface()
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
                Column {
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, shadow = PosterTextShadow),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOf(Formats.eventDates(event.startAt, event.endAt), event.city).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge.copy(shadow = PosterTextShadow),
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (event.bannerFigurePath != null) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(3f / 4f),
            ) {
                LocalImage(path = event.bannerFigurePath, contentDescription = null, modifier = Modifier.matchParentSize())
                // 人物图左缘的一道阴影，和左边的背景接上
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(24.dp)
                        .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent)),
                )
            }
        }
    }
}

/**
 * 把一个横向的东西向左右各撑出 [horizontal]，一直画到容器边上：它自己仍然按原来的宽度排版，
 * 多出来的部分画在容器两侧的留白里。轮播用它在屏幕两边露出相邻的海报。
 */
private fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = if (constraints.hasBoundedWidth) horizontal.roundToPx() * 2 else 0
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
