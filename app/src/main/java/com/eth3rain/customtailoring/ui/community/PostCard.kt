package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor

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
private val topicSpan = Regex("[#＃][^#＃\\s]+[#＃]?")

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
    Row(modifier.fillMaxWidth()) {
        ActionButton(
            icon = if (post.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            label = if (post.likeCount > 0) post.likeCount.toString() else "赞",
            contentDescription = if (post.liked) "取消点赞" else "点赞",
            emphasized = post.liked,
            onClick = onLike,
        )
        Spacer(Modifier.width(8.dp))
        ActionButton(
            icon = Icons.AutoMirrored.Outlined.Chat,
            label = if (commentCount > 0) commentCount.toString() else "评论",
            contentDescription = "评论",
            emphasized = false,
            onClick = onComment,
        )
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    emphasized: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (emphasized) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

/** 关注按钮：没关注时是粉紫渐变的「关注」，已关注变成描边的「已关注」，再点一下取消关注。 */
@Composable
fun FollowButton(
    following: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (following) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(32.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            shape = MaterialTheme.shapes.extraLarge,
        ) { Text("已关注", style = MaterialTheme.typography.labelLarge) }
    } else {
        Row(
            modifier = modifier
                .height(32.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .brandSurface()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = onBrandColor(), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text("关注", style = MaterialTheme.typography.labelLarge, color = onBrandColor())
        }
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
