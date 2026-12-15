package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.CardAction
import com.eth3rain.customtailoring.ui.components.CardMenu
import com.eth3rain.customtailoring.ui.components.PageCountBand
import com.eth3rain.customtailoring.ui.components.PageEmptyState
import com.eth3rain.customtailoring.ui.components.PageTabs
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MyPostsViewModel(private val container: AppContainer) : ViewModel() {
    val posts: StateFlow<List<Post>> = container.community.posts
        .map { list -> list.filter { it.authorId == CommunityUser.ME } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    init {
        viewModelScope.launch { container.community.ensureLoaded() }
    }

    /** 删除本人的动态。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun delete(id: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { container.community.delete(id) }
    }
}

/** 「我的动态」的分类标签（用户 2026-12-14 选的）：全部、带配图的、不带配图的、授权用作拍摄示例的。 */
internal enum class MyPostsTab(val label: String) {
    ALL("全部"),
    PICTURES("图文"),
    WORDS("文字"),
    EXAMPLES("拍摄示例");

    fun matches(post: Post): Boolean = when (this) {
        ALL -> true
        // 图文：置顶的图或视频、正文里的图或视频有一个就算
        PICTURES -> post.mediaPaths.isNotEmpty()
        WORDS -> post.mediaPaths.isEmpty()
        // 同意了并且带了照片的才算（见 [Post.isExample]）
        EXAMPLES -> post.isExample
    }

    /** 空状态的标题。本地账户（[canInteract] 为假）一页都没有动态时先说明为什么要注册或登录，其余各档照常说「还没有」。 */
    fun emptyTitle(canInteract: Boolean): String = when {
        !canInteract && this == ALL -> "云端账户才能发布动态"
        this == ALL -> "还没有发布过动态"
        this == PICTURES -> "还没有图文动态"
        this == WORDS -> "还没有文字动态"
        else -> "还没有拍摄示例"
    }

    /** 空状态的一句说明：云端账户说什么样的动态会出现在这一档，本地账户说注册或登录之后能做什么。 */
    fun emptySubtitle(canInteract: Boolean): String = when {
        // 本地账户发不了动态：哪一档空着，都是先去注册或登录
        !canInteract -> "本地账户只能浏览社区。注册或登录后，可以在这里发动态、修改和删除"
        this == ALL -> "发布过的动态都会显示在这里"
        this == PICTURES -> "发了带配图的动态，会显示在这里"
        this == WORDS -> "只写了文字的动态，会显示在这里"
        else -> "发布时同意「用作拍摄示例」的动态，会显示在这里"
    }
}

/** 一档里的动态，顺序不变（新的在前）。 */
internal fun List<Post>.inTab(tab: MyPostsTab): List<Post> = filter(tab::matches)

/** 分类下面那一行的计数。 */
internal fun postCountLabel(tab: MyPostsTab, count: Int): String = when (tab) {
    MyPostsTab.ALL -> "$count 条动态"
    MyPostsTab.PICTURES -> "$count 条图文"
    MyPostsTab.WORDS -> "$count 条文字"
    MyPostsTab.EXAMPLES -> "$count 条拍摄示例"
}

/** 空状态的图标。 */
internal fun MyPostsTab.emptyIcon(): ImageVector = when (this) {
    MyPostsTab.ALL -> Icons.Outlined.Edit
    MyPostsTab.PICTURES -> Icons.Outlined.Image
    MyPostsTab.WORDS -> Icons.AutoMirrored.Outlined.Article
    MyPostsTab.EXAMPLES -> Icons.Outlined.PhotoCamera
}

/**
 * 「我的」下的页面：本人发布过的动态，可以修改标题和文字，或删除。版式和「我的记录」是同一套（零件在 `ui/components/ListPageChrome.kt`）：
 * 返回键和标题下面是一排分类标签（全部 / 图文 / 文字 / 拍摄示例），再下面一行浅底的计数，然后是两列卡片（见 [MyPostCard]）。
 * 点卡片是修改（[onEdit]）；卡片右上角的「⋯」里也是修改和删除。没有动态时是空状态，右上角的「发布」随时可以发一条新的。
 * 发布、修改、删除都要云端账户；本地账户只能浏览，点了会提示并带去账户页（[onSignIn]）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyPostsScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onCompose: () -> Unit,
    onSignIn: () -> Unit,
) {
    val vm: MyPostsViewModel = appViewModel { MyPostsViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    // 选中的那一档
    var tab by rememberSaveable { mutableStateOf(MyPostsTab.ALL) }
    val shown = remember(posts, tab) { posts.inTab(tab) }
    var pendingDelete by remember { mutableStateOf<Post?>(null) }
    val now = remember { System.currentTimeMillis() }
    val signIn = rememberSignInPrompt(onSignIn)

    PageInk {
        Column(Modifier.fillMaxSize()) {
            // 标题和分类标签在同一块底色上，一直铺到状态栏后面
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                BackTopBar(
                    title = "我的动态",
                    onBack = onBack,
                    actions = {
                        TextButton(onClick = { if (canInteract) onCompose() else signIn() }) { Text("发布") }
                    },
                )
                PageTabs(tabs = MyPostsTab.entries.map { it to it.label }, selected = tab, onSelect = { tab = it })
            }

            PageCountBand(postCountLabel(tab, shown.size))

            if (shown.isEmpty()) {
                PageEmptyState(
                    icon = tab.emptyIcon(),
                    title = tab.emptyTitle(canInteract),
                    subtitle = tab.emptySubtitle(canInteract),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    actionLabel = if (canInteract) "去发布" else "去注册或登录",
                    onAction = { if (canInteract) onCompose() else onSignIn() },
                )
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 32.dp),
                    verticalItemSpacing = 8.dp,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!canInteract) {
                        item(key = "sign-in", span = StaggeredGridItemSpan.FullLine) {
                            SignInNotice(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                onSignIn = onSignIn,
                            )
                        }
                    }
                    items(shown, key = { it.id }) { post ->
                        MyPostCard(
                            post = post,
                            timeLabel = Formats.relativeTime(post.createdAt, now),
                            onOpen = { if (canInteract) onEdit(post.id) else signIn() },
                            onEdit = { if (canInteract) onEdit(post.id) else signIn() },
                            onDelete = { if (canInteract) pendingDelete = post else signIn() },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条动态？") },
            text = { Text("删除后配图会一并删除，且无法恢复。如果它被用作拍摄示例，也会从示例里撤下。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(post.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 「我的动态」里的一条：社区信息流的那种卡片（见 [WaterfallCard]），下面那行换成时间和「已授权用作拍摄示例」——都是本人的动态，不放作者和头像；
 * 右上角的「⋯」里是修改和删除。有几张配图写在封面的角标上。
 */
@Composable
private fun MyPostCard(
    post: Post,
    timeLabel: String,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    WaterfallCard(
        post = post,
        onOpen = onOpen,
        menu = {
            CardMenu(
                listOf(
                    CardAction("修改", Icons.Outlined.Edit, onEdit),
                    CardAction("删除", Icons.Outlined.DeleteOutline, onDelete),
                ),
            )
        },
        footer = {
            // 和记录卡片一样，办成了的事用主题色写
            if (post.isExample) {
                Text(
                    text = "已授权用作拍摄示例",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        },
    )
}
