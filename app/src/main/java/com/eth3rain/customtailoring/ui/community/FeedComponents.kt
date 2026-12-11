package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.FeedCategory
import com.eth3rain.customtailoring.domain.FeedSort
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.softBrandSurface
import com.eth3rain.customtailoring.util.Formats

/** 演示插画的出处，显示在社区信息流的最下面。 */
const val DEMO_CREDITS = "演示插画来自 pixiv 作者「縁-enishi-」，仅用于非商业展示"

// ───────────────────────────── 瀑布流 ─────────────────────────────

/**
 * 瀑布流卡片上的标题：动态文字里第一个话题之前的文字。
 * 话题后面的内容多半是补充说明，卡片上只留开头这一句。
 */
fun feedTitle(text: String): String = text.takeWhile { it != '#' && it != '＃' }.trim()

/** 卡片上封面图的比例（宽 ÷ 高）：按动态的 id 一张竖版、一张方版交替，两列才会错落。 */
fun cardRatio(id: String): Float = if (id.hashCode() % 2 == 0) 0.75f else 1f

/** 纯文字的动态在卡片上的淡彩底色，按动态的 id 在三种容器色里选一个。 */
@Composable
private fun textTint(id: String): Color {
    val scheme = MaterialTheme.colorScheme
    return when ((id.hashCode() % 3 + 3) % 3) {
        0 -> scheme.primaryContainer
        1 -> scheme.secondaryContainer
        else -> scheme.tertiaryContainer
    }
}

/**
 * 瀑布流里的一条动态：封面（或一段文字）、标题、作者和点赞数。
 * 点卡片是 [onOpen]；点头像或昵称是 [onOpenAuthor]（已经在作者的主页上时传 null，点了没有反应）；
 * 点心形是 [onLike]（能不能点由页面决定）。
 */
@Composable
fun WaterfallCard(
    post: Post,
    author: PostAuthor,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onOpenAuthor: (() -> Unit)?,
    onLike: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val cover = post.imagePaths.firstOrNull()
    val title = feedTitle(post.text).ifBlank { post.topics.firstOrNull()?.let { "#$it" }.orEmpty() }
    Column(
        modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onOpen),
    ) {
        if (cover != null) {
            Box(Modifier.fillMaxWidth()) {
                LocalImage(path = cover, contentDescription = "配图", ratio = cardRatio(post.id))
                post.topics.firstOrNull()?.let { topic ->
                    Text(
                        text = "#$topic",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(MaterialTheme.shapes.extraLarge)
                            .background(Color.White.copy(alpha = 0.92f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (post.imagePaths.size > 1) {
                    Text(
                        text = "共 ${post.imagePaths.size} 张",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        } else {
            Text(
                text = post.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(textTint(post.id))
                    .padding(12.dp),
            )
        }

        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)) {
            if (title.isNotBlank() && cover != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(
                    avatarPath = author.avatarPath,
                    name = author.nickname,
                    size = 20.dp,
                    modifier = Modifier.let { if (onOpenAuthor != null) it.clickable(onClick = onOpenAuthor) else it },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = author.nickname,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .let { if (onOpenAuthor != null) it.clickable(onClick = onOpenAuthor) else it },
                )
                Spacer(Modifier.width(6.dp))
                val liked = post.liked
                val likeTint = if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                Icon(
                    imageVector = if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (liked) "取消点赞" else "点赞",
                    tint = likeTint,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onLike)
                        .padding(5.dp),
                )
                Text(
                    text = if (post.likeCount > 0) Formats.count(post.likeCount) else "赞",
                    style = MaterialTheme.typography.labelMedium,
                    color = likeTint,
                )
            }
        }
    }
}

/** 双列瀑布流。[header] 和 [footer] 占满整行。[onOpenAuthor] 传 null 时，卡片上的头像和昵称点了没有反应。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StaggeredPosts(
    posts: List<Post>,
    users: Map<String, CommunityUser>,
    self: PostAuthor,
    modifier: Modifier = Modifier,
    header: (LazyStaggeredGridScope.() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 96.dp),
    onLike: (Post) -> Unit,
    onOpen: (Post) -> Unit,
    onOpenAuthor: ((String) -> Unit)?,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalItemSpacing = 8.dp,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        header?.invoke(this)
        items(posts, key = { it.id }) { post ->
            WaterfallCard(
                post = post,
                author = authorOf(post.authorId, self.nickname, self.avatarPath, users),
                onOpen = { onOpen(post) },
                onOpenAuthor = onOpenAuthor?.let { open -> { open(post.authorId) } },
                onLike = { onLike(post) },
            )
        }
        footer?.let { block ->
            item(key = "footer", span = StaggeredGridItemSpan.FullLine) { block() }
        }
    }
}

/** 信息流最下面的一行：演示插画的出处。 */
@Composable
fun DemoCredits() {
    Text(
        text = DEMO_CREDITS,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    )
}

// ───────────────────────────── 分类入口 ─────────────────────────────

/** 分类入口用的小图标。推荐、关注、漫展活动各有各的；按话题分的分类优先用动态的配图，没有配图时用标签图标。 */
fun categoryIcon(category: FeedCategory): ImageVector = when {
    category.following -> Icons.Outlined.FavoriteBorder
    category.events -> Icons.Outlined.Storefront
    category.topic != null -> Icons.Outlined.Tag
    else -> Icons.Outlined.AutoAwesome
}

/** 一排方形的分类入口，可以横向滑动。选中的有粉紫描边和下面的小三角。 */
@Composable
fun CategoryRow(
    categories: List<FeedCategory>,
    selected: FeedCategory,
    coverOf: (FeedCategory) -> String?,
    onPick: (FeedCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        categories.forEach { category ->
            val chosen = category == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(60.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { onPick(category) }
                    .padding(top = 4.dp),
            ) {
                Box(contentAlignment = Alignment.TopCenter) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(shape)
                            .let { if (chosen) it.border(2.dp, brandBrush(), shape) else it },
                    ) {
                        val cover = coverOf(category)
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(if (chosen) 3.dp else 0.dp)
                                .clip(RoundedCornerShape(13.dp)),
                        ) {
                            if (cover != null) {
                                LocalImage(path = cover, contentDescription = null, modifier = Modifier.fillMaxSize())
                            } else {
                                Box(Modifier.softBrandSurface(), contentAlignment = Alignment.Center) {
                                    Icon(categoryIcon(category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    // 小三角：指向下面的列表，告诉人现在看的是哪个分类
                    if (chosen) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 4.dp)
                                .size(10.dp)
                                .rotate(45f)
                                .brandSurface(),
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ───────────────────────────── 活动卡 ─────────────────────────────

private fun EventKind.icon(): ImageVector = when (this) {
    EventKind.CONVENTION -> Icons.Outlined.Storefront
    EventKind.MEETUP -> Icons.Outlined.Groups
    EventKind.SHOOT -> Icons.Outlined.PhotoCamera
    EventKind.WORKSHOP -> Icons.Outlined.School
}

/** 「活动与漫展」：四个入口各带场次数量；右上角「全部」进完整列表。 */
@Composable
fun ActivityCard(
    events: List<CommunityEvent>,
    onOpenKind: (EventKind) -> Unit,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("✦", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(6.dp))
            Text("活动与漫展", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenAll) {
                Text("全部", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Row(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)) {
            EventKind.entries.forEach { kind ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenKind(kind) }
                        .padding(vertical = 6.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .softBrandSurface(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(kind.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(kind.label, style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${events.count { it.kind == kind }} 场",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ───────────────────────────── 筛选药丸 ─────────────────────────────

/** 一个药丸：选中时是实心的主色。 */
@Composable
fun FeedPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) scheme.primary else scheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (selected) scheme.onPrimary else scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant)
    }
}

/** 排序药丸（综合 / 最新 / 最热），右边的「筛选」打开话题选择；选了话题后显示在最后，点一下取消。 */
@Composable
fun SortPills(
    sort: FeedSort,
    onSort: (FeedSort) -> Unit,
    onFilter: () -> Unit,
    modifier: Modifier = Modifier,
    topic: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeedSort.entries.forEach { item -> FeedPill(item.label, selected = sort == item, onClick = { onSort(item) }) }
        if (topic != null) {
            FeedPill(
                text = "#$topic ✕",
                selected = false,
                onClick = onFilter,
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.secondary, CircleShape),
            )
        }
        FeedPill(text = "筛选", selected = false, onClick = onFilter, icon = Icons.Outlined.Tune)
    }
}
