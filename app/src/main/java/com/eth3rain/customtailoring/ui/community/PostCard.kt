package com.eth3rain.customtailoring.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.pressScale

/** 动态作者在卡片上的显示信息。 */
data class PostAuthor(
    val nickname: String,
    val avatarPath: String?,
    val isMe: Boolean,
)

/** 作者怎么显示：本人用个人资料里的昵称和头像，其他人用社区里的资料。 */
fun authorOf(authorId: String, nickname: String, avatarPath: String?, users: Map<String, CommunityUser>): PostAuthor {
    if (authorId == CommunityUser.ME) return PostAuthor(nickname, avatarPath, isMe = true)
    val user = users[authorId]
    return PostAuthor(user?.nickname ?: "用户", user?.avatarPath, isMe = false)
}

/** 文字里的 `#话题`（包括微博式的 `#话题#`），用来上色。井号半角、全角都算：中文输入法打出来的常是全角的「＃」。 */
private val topicSpan = PostTopics.SPAN

/**
 * 给动态文字上色：话题用辅色（玫粉）并加粗。
 * # 和后面的字之间加一个「禁止断行」符，换行时不会把 # 单独留在上一行。
 */
fun postText(text: String, topicColor: Color): AnnotatedString = buildAnnotatedString {
    var copied = 0
    for (match in topicSpan.findAll(text)) {
        val range = match.range
        // 话题前面的普通文字
        append(text, copied, range.first)
        val marker = text[range.first].toString()
        val topic = text.substring(range).replaceFirst(marker, "$marker\u2060")
        val start = length
        append(topic)
        addStyle(SpanStyle(color = topicColor, fontWeight = FontWeight.SemiBold), start, length)
        copied = range.last + 1
    }
    append(text, copied, text.length)
}

/** 点赞和评论栏：点赞数、评论数，评论数为 0 时只显示图标。 */
@Composable
fun PostActions(
    post: Post,
    commentCount: Int,
    modifier: Modifier = Modifier,
    onLike: () -> Unit,
    onComment: () -> Unit,
) {
    // 点赞的图标和数字用同一个颜色，赞上之后一起变成玫粉
    val likeTint by animateColorAsState(
        if (post.liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        Motion.change(),
        label = "likeText",
    )
    Row(modifier.fillMaxWidth()) {
        ActionButton(
            label = if (post.likeCount > 0) post.likeCount.toString() else "赞",
            tint = likeTint,
            onClick = onLike,
        ) { LikeGlyph(liked = post.liked, tint = likeTint) }
        Spacer(Modifier.width(8.dp))
        ActionButton(
            label = if (commentCount > 0) commentCount.toString() else "评论",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = onComment,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.Chat,
                contentDescription = "评论",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 点赞、评论这样的胶囊按钮：按下时缩一点，松手弹回来。[icon] 是里面的图标，颜色用 [tint]。 */
@Composable
private fun ActionButton(
    label: String,
    tint: Color,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(interactionSource = source, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

/**
 * 点赞的心形（只管显示）：刚赞上的那一下弹起来（参考 iOS 上点赞的动画），没赞过是描边，赞过是实心。
 * 颜色跟外面的数字一致，所以由外面给。
 */
@Composable
fun LikeGlyph(liked: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val pop = remember { Animatable(1f) }
    // 记着上一次的状态：列表滚动时，已经赞过的再出现一遍不要弹
    var wasLiked by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked && !wasLiked) {
            pop.snapTo(0.4f)
            pop.animateTo(1f, Motion.pop)
        }
        wasLiked = liked
    }
    Icon(
        imageVector = if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
        contentDescription = if (liked) "取消点赞" else "点赞",
        tint = tint,
        modifier = modifier
            .size(20.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
    )
}

/** 瀑布流卡片上可以点的那个心形。[modifier] 给的是点击范围（圆形），心形在正中间。 */
@Composable
fun LikeIcon(liked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        Motion.change(),
        label = "likeTint",
    )
    Box(
        modifier
            .pressScale(source, 0.85f)
            .clip(CircleShape)
            .clickable(interactionSource = source, onClick = onClick)
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        LikeGlyph(liked = liked, tint = tint, modifier = Modifier.fillMaxSize())
    }
}

/** 点赞数：变了的时候旧数字往上走、新数字从下面上来。 */
@Composable
internal fun LikeCount(text: String, tint: Color) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(Motion.change()) { it } + fadeIn(Motion.change())) togetherWith
                (slideOutVertically(Motion.change()) { -it } + fadeOut(Motion.change()))
        },
        label = "likeCount",
    ) { value ->
        Text(value, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}

/**
 * 关注按钮：没关注时是粉紫渐变的「关注」，已关注变成描边的「已关注」，再点一下取消关注。
 * 两种样子之间是渐变过去的：渐变底退掉、描边浮出来、加号收起来。
 * [compact] 是小一号的样子，放在详情页的顶栏里用；[height] 是按钮多高，[modifier] 里可以写 `fillMaxWidth()` 做成通栏的。
 */
@Composable
fun FollowButton(
    following: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    compact: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val brush = brandBrush(saturated = true)
    val fill by animateFloatAsState(if (following) 0f else 1f, Motion.change(), label = "followFill")
    val outline by animateFloatAsState(if (following) 1f else 0f, Motion.change(), label = "followOutline")
    val textColour by animateColorAsState(
        if (following) scheme.onSurfaceVariant else onBrandColor(),
        Motion.change(),
        label = "followText",
    )
    val shape = MaterialTheme.shapes.extraLarge
    Row(
        modifier = modifier
            .height(height)
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(shape)
            .border(1.dp, scheme.outline.copy(alpha = outline), shape)
            .drawWithContent {
                drawRect(brush = brush, alpha = fill)
                drawContent()
            }
            .clickable(interactionSource = source, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        AnimatedVisibility(
            visible = !following,
            enter = fadeIn(Motion.change()) + expandHorizontally(Motion.change()),
            exit = fadeOut(Motion.change()) + shrinkHorizontally(Motion.change()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = textColour, modifier = Modifier.size(if (compact) 14.dp else 16.dp))
                Spacer(Modifier.width(2.dp))
            }
        }
        Text(
            text = if (following) "已关注" else "关注",
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = textColour,
        )
    }
}

/** 话题标签；[onClick] 不为空时可以点进去看同一个话题的动态。 */
@Composable
fun TopicChips(topics: List<String>, modifier: Modifier = Modifier, onClick: ((String) -> Unit)? = null) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        topics.forEach { topic -> TopicPill(topic, onClick = onClick?.let { open -> { open(topic) } }) }
    }
}

/** 一个话题药丸：淡粉底、玫粉字。[onClick] 不为空时可以点进去看这个话题的动态。 */
@Composable
fun TopicPill(topic: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(
        text = "#$topic",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.secondary,
        modifier = modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** 一排话题药丸，可以横向滑动。 */
@Composable
fun TopicPills(topics: List<String>, modifier: Modifier = Modifier, onTopic: (String) -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        topics.forEach { topic -> TopicPill(topic) { onTopic(topic) } }
    }
}

/** 列表里的小缩略图行。 */
@Composable
fun PostThumbs(paths: List<String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        paths.take(3).forEach { path ->
            LocalImage(
                path = path,
                contentDescription = "配图",
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        }
    }
}
