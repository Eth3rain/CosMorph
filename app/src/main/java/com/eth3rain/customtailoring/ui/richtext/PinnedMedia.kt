package com.eth3rain.customtailoring.ui.richtext

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.components.imageRatio
import com.eth3rain.customtailoring.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 置顶的图（可以有多张，左右滑）或视频：宽度铺满，高度按文件自己的宽高比（见 [pinnedRatio]），整个都在、不裁。
 * [play] 为假时视频只显示封面和播放键（发布页里用）。多张图时角上写「n / N」，放在 [indicatorAt]。
 * [pager] 是翻页的状态：要在外面知道停在第几张（发布页删掉停着的那一张），就自己建一个传进来。
 * [onImage] 给了就是点一张图要做的事（帖子页上是放大）。
 */
@Composable
fun PinnedMedia(
    pictures: List<String>,
    video: String?,
    modifier: Modifier = Modifier,
    tallest: Float = PINNED_TALLEST,
    play: Boolean = true,
    indicatorAt: Alignment = Alignment.BottomEnd,
    pager: PagerState? = null,
    onImage: ((String) -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        if (video != null) {
            if (play) {
                InlineVideo(video, Modifier.fillMaxWidth(), limit = tallest..PINNED_WIDEST)
            } else {
                // 视频的比例要读文件才知道，读出来之前按 16 : 9
                val size by produceState<Pair<Int, Int>?>(null, video) {
                    value = withContext(Dispatchers.IO) { VideoFrames.size(video) }
                }
                val ratio = pinnedRatio(size?.let { (w, h) -> if (h > 0) w.toFloat() / h else 0f }, tallest)
                Box(Modifier.fillMaxWidth().aspectRatio(ratio)) {
                    VideoPoster(video, "置顶的视频", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    PlayBadge(Modifier.align(Alignment.Center))
                }
            }
            return@BoxWithConstraints
        }

        // 几张图的宽高比一次都读出来：换页时高度不用先跳到默认的 16 : 9 再回来
        val ratios by produceState(emptyMap<String, Float>(), pictures) {
            value = withContext(Dispatchers.IO) { pictures.associate { it to (imageRatio(it) ?: 0f) } }
        }
        fun ratioOf(path: String) = pinnedRatio(ratios[path]?.takeIf { it > 0f }, tallest)

        when (pictures.size) {
            0 -> Unit
            1 -> PinnedPicture(
                pictures[0],
                Modifier.fillMaxWidth().height(width / ratioOf(pictures[0])),
                onImage,
            )
            else -> {
                val state = pager ?: rememberPagerState { pictures.size }
                val current = pictures.getOrNull(state.currentPage) ?: pictures.first()
                // 高度跟着停在这一张的比例走，换页时平滑地变
                val height by animateDpAsState(width / ratioOf(current), Motion.change(), label = "pinned")
                Box(Modifier.fillMaxWidth().height(height)) {
                    HorizontalPager(state = state, modifier = Modifier.fillMaxSize(), key = { pictures[it] }) { page ->
                        PinnedPicture(pictures[page], Modifier.fillMaxSize(), onImage)
                    }
                    PageLabel("${state.currentPage + 1} / ${pictures.size}", Modifier.align(indicatorAt).padding(8.dp))
                }
            }
        }
    }
}

/** 一张置顶图：整个放进给它的地方，不裁；[onImage] 给了就是点它要做的事。 */
@Composable
private fun PinnedPicture(path: String, modifier: Modifier, onImage: ((String) -> Unit)?) {
    LocalImage(
        path = path,
        contentDescription = if (onImage != null) "置顶图，点开可以放大" else "置顶图",
        modifier = modifier.let { if (onImage != null) it.clickable { onImage(path) } else it },
        contentScale = ContentScale.Fit,
    )
}

/** 角上的页码「n / N」：半透明的黑底白字。 */
@Composable
private fun PageLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
