package com.eth3rain.customtailoring.ui.community

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.FeedCategory
import com.eth3rain.customtailoring.domain.FeedSort
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.MediaKind
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.Doodles
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.richtext.PlayBadge
import com.eth3rain.customtailoring.ui.richtext.VideoPoster
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale
import com.eth3rain.customtailoring.util.Formats

/** 演示插画的出处，显示在社区信息流的最下面。 */
const val DEMO_CREDITS = "演示插画来自 pixiv 作者「縁-enishi-」「Stella素材屋さん」「月夜の素材店」，仅用于非商业展示"

// ───────────────────────────── 瀑布流 ─────────────────────────────

/**
 * 瀑布流卡片上的标题：动态文字里第一个话题之前的文字。
 * 话题后面的内容多半是补充说明，卡片上只留开头这一句。
 */
fun feedTitle(text: String): String = text.takeWhile { it != '#' && it != '＃' }.trim()

/**
 * 卡片和小列表上显示的标题：作者填了标题就用标题；没填（加标题之前发的动态都是这样）就用正文里第一个话题之前的那一句；
 * 都没有就用第一个话题。
 */
fun postTitle(post: Post): String =
    post.title.ifBlank { feedTitle(post.text) }.ifBlank { post.topics.firstOrNull()?.let { "#$it" }.orEmpty() }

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
 * [menu] 是压在封面右上角的东西（纯文字的动态压在正文上面），例如「更多操作」的菜单；给了它，封面上的话题和纯文字的正文会给它让出位置。
 * [footer] 给了时用它换掉作者和点赞那一行（「我的动态」里都是本人的动态，不放作者），这时 [author]、[onOpenAuthor]、[onLike] 不起作用。
 */
@Composable
fun WaterfallCard(
    post: Post,
    author: PostAuthor? = null,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onOpenAuthor: (() -> Unit)? = null,
    onLike: () -> Unit = {},
    menu: (@Composable BoxScope.() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    // 封面是置顶的图或视频；没有置顶的老动态和图文用正文里的第一张图
    val cover = post.coverPath
    val coverIsVideo = cover != null && MediaKind.of(cover) == MediaKind.VIDEO
    val title = postTitle(post)
    val source = remember { MutableInteractionSource() }
    // 右上角有菜单、又是纯文字的动态时，最上面多留一行给它
    val lead = if (menu != null && cover == null) 40.dp else 0.dp
    Column(
        modifier
            .fillMaxWidth()
            .pressScale(source)
            .shadow(1.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(interactionSource = source, onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (cover != null) {
                Box(Modifier.fillMaxWidth()) {
                    if (coverIsVideo) {
                        // 置顶的是视频：封面上放一帧画面和播放键
                        Box(Modifier.fillMaxWidth().aspectRatio(cardRatio(post.id))) {
                            VideoPoster(path = cover, contentDescription = "置顶的视频", modifier = Modifier.fillMaxSize())
                            PlayBadge(Modifier.align(Alignment.Center))
                        }
                    } else {
                        LocalImage(path = cover, contentDescription = "配图", ratio = cardRatio(post.id))
                    }
                    post.topics.firstOrNull()?.let { topic ->
                        Text(
                            text = "#$topic",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                // 右上角有菜单时，话题长了在这里换行，不钻到菜单底下
                                .padding(start = 6.dp, end = 6.dp + if (menu != null) 34.dp else 0.dp, top = 6.dp)
                                .clip(MaterialTheme.shapes.extraLarge)
                                .background(Color.White.copy(alpha = 0.92f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    val pictures = post.picturePaths.size
                    if (pictures > 1) {
                        Text(
                            text = "共 ${pictures} 张",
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
                Column(Modifier.fillMaxWidth()) {
                    // 给菜单留的那一行只加在最上面的那个元素前面：有标题时标题往下挪，正文不留空
                    val headed = post.title.isNotBlank()
                    if (headed) {
                        // 纯文字的动态自己带了标题：标题排在正文上面
                        Text(
                            text = post.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = lead + 10.dp),
                        )
                    }
                    // 纯文字的动态：正文铺满卡片（作者起了标题时排在标题下面）
                    Text(
                        text = post.text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(textTint(post.id))
                            .padding(start = 12.dp, end = 12.dp, top = if (headed) 12.dp else lead + 12.dp, bottom = 12.dp),
                    )
                }
            }
            menu?.invoke(this)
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
            if (footer != null) {
                footer()
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (author != null) {
                        // 头像按下的效果要裁成圆形：裁剪写在 clickable 的外面
                        Avatar(
                            avatarPath = author.avatarPath,
                            name = author.nickname,
                            size = 20.dp,
                            modifier = Modifier.let { if (onOpenAuthor != null) it.clip(CircleShape).clickable(onClick = onOpenAuthor) else it },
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
                    } else {
                        // 没有作者可显示：点赞靠右
                        Spacer(Modifier.weight(1f))
                    }
                    val liked = post.liked
                    val likeTint by animateColorAsState(
                        if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        Motion.change(),
                        label = "likeTint",
                    )
                    LikeIcon(liked = liked, onClick = onLike, modifier = Modifier.size(28.dp))
                    LikeCount(text = if (post.likeCount > 0) Formats.count(post.likeCount) else "赞", tint = likeTint)
                }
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
    contentPadding: PaddingValues = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 32.dp),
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

// ───────────────────────────── 图标和药丸 ─────────────────────────────

/**
 * 「分区」里的板块在面板上的涂鸦图标（和底栏的图标是一套画法，用户 2026-12-14 从两套草稿里逐个挑的）：
 * 四个分区各一个物件，漫展活动是一面旗。板块是固定的，图标不随动态变。
 */
fun zoneIcon(category: FeedCategory): ImageVector = when {
    category.events -> Doodles.flag
    category.zone == PostZone.SHOWCASE -> Doodles.hangerDress
    category.zone == PostZone.GUIDE -> Doodles.openBook
    category.zone == PostZone.HELP -> Doodles.askBubble
    category.zone == PostZone.CHAT -> Doodles.chatBubbles
    // 探索、关注不在面板里；真用上了就给一颗闪光的星星
    else -> Icons.Outlined.AutoAwesome
}

/**
 * 一个药丸：选中时是实心的主色，选中和不选中之间颜色渐变过去。
 * [outlined] 时没选中的带一圈细描边：放在白底的页面上，光靠淡底看不出是个按钮。
 */
@Composable
fun FeedPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    outlined: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val container by animateColorAsState(
        if (selected) scheme.primary else scheme.surfaceContainerLow,
        Motion.change(),
        label = "pillFill",
    )
    val edge by animateColorAsState(
        if (outlined && !selected) scheme.outlineVariant else Color.Transparent,
        Motion.change(),
        label = "pillEdge",
    )
    val content by animateColorAsState(
        if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        Motion.change(),
        label = "pillText",
    )
    Row(
        modifier = modifier
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(CircleShape)
            .background(container)
            .let { if (outlined) it.border(1.dp, edge, CircleShape) else it }
            .clickable(interactionSource = source, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content)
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
