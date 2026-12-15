package com.eth3rain.customtailoring.ui.community

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.Comment
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.MAX_COMMENT_TEXT
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.markdown.Block
import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.ZoomableImageDialog
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.richtext.FormulaHost
import com.eth3rain.customtailoring.ui.richtext.PinnedMedia
import com.eth3rain.customtailoring.ui.richtext.RichBlocks
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PostDetailViewModel(
    container: AppContainer,
    private val postId: String,
) : ViewModel() {
    private val community = container.community

    val post: StateFlow<Post?> = community.posts
        .map { list -> list.firstOrNull { it.id == postId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 这条动态的评论，从旧到新，像对话一样往下读。 */
    val comments: StateFlow<List<Comment>> = community.comments
        .map { CommunityQueries.commentsOf(it, postId).asReversed() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val users = community.users

    val following = community.following

    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    private val _missing = MutableStateFlow(false)

    /** 这条动态已经被删掉。 */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    private val _added = MutableStateFlow<Comment?>(null)

    /** 本人刚发出去的那条评论。界面滚到它之后调用 [scrolledToAdded] 清掉。 */
    val added: StateFlow<Comment?> = _added.asStateFlow()

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            container.profile.ensureLoaded()
            _missing.value = community.posts.value.none { it.id == postId }
        }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleLike(postId) }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleFollow(userId) }
    }

    /**
     * 发一条评论，写进仓库之后它出现在 [added] 里（界面据此滚过去），再调用 [onAdded]。
     * 本地账户只能浏览，这时改为调用 [onRefused]。
     */
    fun addComment(text: String, onAdded: () -> Unit = {}, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch {
            val comment = community.addComment(postId, text)
            if (comment != null) {
                _added.value = comment
                onAdded()
            }
        }
    }

    /** 界面已经滚到刚发的那条评论，不用再滚。 */
    fun scrolledToAdded() {
        _added.value = null
    }

    fun deleteComment(id: String) {
        if (!canInteract.value) return
        viewModelScope.launch { community.deleteComment(id) }
    }
}

/** 顶上那一层现在的样子。 */
internal data class TopMarks(
    /** 状态栏那一条底下还是封面：这一条画黑的。 */
    val onCover: Boolean,
    /** 作者行滚过了顶边：吸一条作者条。 */
    val pinned: Boolean,
    /** 「评论」标题滚过了顶边：在作者条下面吸一个一样的。 */
    val tabs: Boolean,
)

/**
 * 按列表滚到的位置算顶上那一层该画什么（见 [TopMarks]）。位置都是像素，是各项在屏幕上的位置；那一项不在屏幕上就是空。
 * [edge] 是状态栏下面那条栏的底边，也在屏幕上量。
 */
internal fun topMarks(
    hasCover: Boolean,
    coverBottom: Int?,
    headVisible: Boolean,
    authorRowTop: Int?,
    titleIndex: Int,
    firstVisible: Int,
    titleTop: Int?,
    statusBar: Int,
    edge: Int,
): TopMarks = TopMarks(
    onCover = hasCover && coverBottom != null && coverBottom > statusBar,
    // 「标题 + 作者」那一项整个滚出去了，作者行当然也过了
    pinned = !headVisible || (authorRowTop ?: 0) <= edge,
    // 评论标题在第一项前面，说明它已经滚上去了
    tabs = if (firstVisible > titleIndex) true else (titleTop ?: Int.MAX_VALUE) <= edge,
)

/**
 * 动态详情，版式照 bilibili 的图文页：最上面是作者置顶的图或视频（铺满宽度，高度按文件自己的比例，多张图可以左右滑），下面是标题、作者那一行
 * （头像、昵称、时间、关注），再往下是图文正文（Markdown：标题、列表、公式，夹着图片和视频）、话题和时间；
 * 然后是评论。顶上那一层一直是返回键，盖在封面上时是浮着的白键；滚过作者行之后吸一条作者条，「评论」标题也跟着吸顶。
 * 最底下固定一条操作栏：评论输入框、评论数、点赞。
 * 本地账户只能浏览，输入框换成去注册或登录的入口。打开时停在顶部；只有本人刚发出一条评论，才滚到那条评论。
 */
@Composable
fun PostDetailScreen(
    postId: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val vm: PostDetailViewModel = appViewModel(key = "post/$postId") { PostDetailViewModel(it, postId) }
    val post by vm.post.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val added by vm.added.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    val now = remember { System.currentTimeMillis() }
    // 本地账户只能浏览：点了点赞、关注，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    var draft by rememberSaveable { mutableStateOf("") }
    // 正在全屏看的配图
    var zoomed by rememberSaveable { mutableStateOf<String?>(null) }
    // 评论输入框。里面的文字另存一份，页面重建时照着还原
    val commentField = rememberTextFieldState(initialText = draft)
    LaunchedEffect(commentField) {
        snapshotFlow { commentField.text }.collect { draft = it.toString() }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 自己发出一条评论后，滚到那条评论。评论先写进仓库、这里的列表随后才更新，所以等列表里有了它再滚。
    // 打开页面时评论是从没有读到有，那不算新评论，不滚。
    LaunchedEffect(added, comments) {
        // 只认真置顶了的：没置顶的动态正文里也有图，不能拿来当置顶（见 Post.hasPinned）
        val hasCover = vm.post.value?.hasPinned == true
        val target = scrollTarget(added, comments, hasCover) ?: return@LaunchedEffect
        listState.animateScrollToItem(target)
        vm.scrolledToAdded()
    }

    val current = post
    val authorId = current?.authorId
    val author = current?.let { authorOf(it.authorId, profile.displayName, profile.avatarPath, users) }
    val mine = authorId == CommunityUser.ME
    val page = MaterialTheme.colorScheme.surfaceContainerLow
    // 顶上那条栏的高度：没吸顶时只有返回键，吸顶后是作者条
    val barHeight = 52.dp

    PageInk {
        Box(
            Modifier
                .fillMaxSize()
                .background(page)
                .imePadding(),
        ) {
            when {
                missing -> Column(Modifier.fillMaxSize()) {
                    DetailTopBar(onBack, Modifier.statusBarsPadding())
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.Chat,
                        title = "动态不存在",
                        subtitle = "它可能已经被作者删除",
                        modifier = Modifier.fillMaxWidth(),
                        actionLabel = "返回",
                        onAction = onBack,
                    )
                }

                // 还没读到数据
                current == null -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                else -> {
                    // 有没有置顶只认真置顶了的（老动态的第一张配图算）。不能用 coverPath：新版动态没置顶时它也会拿正文里的第一张图，
                    // 那样这一项画出来是零高度，作者一行就顶到吸顶的作者条底下，看着像有两条、还滑不上去
                    val hasCover = current.hasPinned
                    val blocks = remember(current.body) { Markdown.parse(current.body) }
                    val hasMath = remember(current.body) { Markdown.hasMath(current.body) }
                    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                    // 作者行在屏幕上的位置，跟着滚动更新
                    var authorRow by remember { mutableIntStateOf(0) }
                    val density = LocalDensity.current
                    val marks by remember(listState, hasCover) {
                        derivedStateOf {
                            val info = listState.layoutInfo
                            val status = with(density) { statusBar.toPx() }.toInt()
                            // 列表报的各项位置是从顶上留白之后算起的，换成屏幕上的位置
                            val shift = -info.viewportStartOffset
                            fun item(key: String) = info.visibleItemsInfo.firstOrNull { it.key == key }
                            topMarks(
                                hasCover = hasCover,
                                coverBottom = item("cover")?.let { shift + it.offset + it.size },
                                headVisible = item("head") != null,
                                // 「标题 + 作者」那一项滚出去之后作者行就没有了，记着的那个位置不再用
                                authorRowTop = authorRow.takeIf { item("head") != null },
                                titleIndex = if (hasCover) 2 else 1,
                                firstVisible = info.visibleItemsInfo.firstOrNull()?.index ?: 0,
                                titleTop = item("comments-title")?.let { shift + it.offset },
                                statusBar = status,
                                edge = status + with(density) { barHeight.toPx() }.toInt(),
                            )
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = statusBar, bottom = 96.dp),
                    ) {
                        if (hasCover) {
                            item(key = "cover") { Cover(current, onImage = { zoomed = it }) }
                        }
                        item(key = "head") {
                            PostHead(
                                post = current,
                                author = author!!,
                                mine = mine,
                                following = authorId in following,
                                // 没有封面时上面是浮着的返回键那一条
                                topPadding = if (hasCover) 16.dp else barHeight,
                                timeLabel = Formats.relativeTime(current.createdAt, now),
                                onOpenAuthor = if (mine) null else { { onOpen(Routes.user(authorId!!)) } },
                                onFollow = { vm.toggleFollow(authorId!!, signIn) },
                                onAuthorRow = { authorRow = it },
                            )
                        }
                        item(key = "body") {
                            PostBody(current, blocks, Formats.relativeTime(current.createdAt, now), hasMath, onTopic = { onOpen(Routes.topic(it)) }, onImage = { zoomed = it })
                        }
                        item(key = "comments-title") { CommentsTabs(count = comments.size) }
                        items(comments, key = { it.id }) { comment ->
                            CommentRow(
                                comment = comment,
                                author = authorOf(comment.authorId, profile.displayName, profile.avatarPath, users),
                                timeLabel = Formats.relativeTime(comment.createdAt, now),
                                onOpenAuthor = { onOpen(Routes.user(comment.authorId)) },
                                // 删除自己的评论也要云端账户
                                onDelete = if (comment.authorId == CommunityUser.ME && canInteract) {
                                    { vm.deleteComment(comment.id) }
                                } else {
                                    null
                                },
                            )
                        }
                        if (comments.isNotEmpty()) {
                            item(key = "comments-end") { CommentsEnd() }
                        }
                    }

                    // 浮在列表上面的那一层：状态栏那一条、返回键或吸顶的作者条、吸顶的评论标题
                    Column(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                        Box(Modifier.fillMaxWidth().height(statusBar).background(if (marks.onCover) Color.Black else page))
                        Crossfade(marks.pinned, label = "topBar") { pinned ->
                            if (pinned) {
                                AuthorBar(
                                    height = barHeight,
                                    avatarPath = author!!.avatarPath,
                                    name = author.nickname,
                                    onBack = onBack,
                                    onOpenAuthor = if (mine) null else { { onOpen(Routes.user(authorId!!)) } },
                                    follow = if (mine) null else {
                                        { FollowButton(following = authorId in following, onClick = { vm.toggleFollow(authorId!!, signIn) }, compact = true) }
                                    },
                                )
                            } else {
                                Row(
                                    Modifier.fillMaxWidth().height(barHeight).padding(start = 8.dp, end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (marks.onCover) FloatingBackButton(onBack) else BackIcon(onBack)
                                }
                            }
                        }
                        if (marks.tabs) CommentsTabs(count = comments.size, modifier = Modifier.background(page))
                    }
                    // 盖在封面上时状态栏那一条是黑的，图标改成浅色
                    if (marks.onCover) LightStatusBarIcons()

                    DetailBar(
                        post = current,
                        commentCount = comments.size,
                        field = commentField,
                        canComment = canInteract,
                        onSend = {
                            vm.addComment(
                                commentField.text.toString(),
                                onAdded = { commentField.edit { replace(0, length, "") } },
                                onRefused = signIn,
                            )
                        },
                        onSignIn = { onOpen(Routes.ACCOUNT) },
                        onLike = { vm.toggleLike(signIn) },
                        onComments = { scope.launch { listState.animateScrollToItem(if (hasCover) 2 else 1) } },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            zoomed?.let { path ->
                ZoomableImageDialog(path = path, contentDescription = "配图", onDismiss = { zoomed = null })
            }
        }
    }
}

/** 返回键：图标的颜色跟着底色走。 */
@Composable
private fun BackIcon(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
    }
}

/** 只有一个返回键的顶栏（动态不存在的时候用）。 */
@Composable
private fun DetailTopBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        BackIcon(onBack)
    }
}

/** 滚过作者行之后吸在顶上的那条：返回、小头像、昵称、关注。 */
@Composable
private fun AuthorBar(
    height: Dp,
    avatarPath: String?,
    name: String,
    onBack: () -> Unit,
    onOpenAuthor: (() -> Unit)?,
    follow: (@Composable () -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackIcon(onBack)
        Row(
            Modifier
                .weight(1f)
                .clip(MaterialTheme.shapes.extraLarge)
                .let { if (onOpenAuthor != null) it.clickable(onClick = onOpenAuthor) else it }
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(avatarPath = avatarPath, name = name, size = 26.dp)
            Spacer(Modifier.width(8.dp))
            Text(text = name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        follow?.invoke()
    }
}

/** 置顶的图（可以有多张，左右滑）或视频：铺满宽度，高度按文件自己的比例，不裁。图点开放大，视频点开就地播放。 */
@Composable
private fun Cover(post: Post, onImage: (String) -> Unit) {
    PinnedMedia(pictures = post.coverPictures, video = post.coverVideo, onImage = onImage)
}

/** 标题，和下面的作者那一行：头像、昵称、时间、关注。 */
@Composable
private fun PostHead(
    post: Post,
    author: PostAuthor,
    mine: Boolean,
    following: Boolean,
    topPadding: Dp,
    timeLabel: String,
    onOpenAuthor: (() -> Unit)?,
    onFollow: () -> Unit,
    onAuthorRow: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = topPadding)) {
        if (post.title.isNotBlank()) {
            Text(
                text = post.title,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
        }
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { onAuthorRow(it.positionInRoot().y.toInt()) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(
                avatarPath = author.avatarPath,
                name = author.nickname,
                size = 48.dp,
                // 按下的效果要裁成圆形：裁剪写在 clickable 的外面
                modifier = Modifier.clip(CircleShape).let { if (onOpenAuthor != null) it.clickable(onClick = onOpenAuthor) else it },
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                // 关注了的人昵称用辅色（bilibili 是这样）
                Text(
                    text = author.nickname,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (following) scheme.secondary else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(text = timeLabel, fontSize = 14.sp, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            if (!mine) {
                Spacer(Modifier.width(10.dp))
                FollowButton(following = following, onClick = onFollow, height = 28.dp, compact = true)
            }
        }
    }
}

/** 图文正文，后面是话题和一行时间。 */
@Composable
private fun PostBody(
    post: Post,
    blocks: List<Block>,
    timeLabel: String,
    hasMath: Boolean,
    onTopic: (String) -> Unit,
    onImage: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 24.dp)) {
        // 正文里有公式：把排公式的 WebView 挂在页面上（看不见）
        if (hasMath) FormulaHost()
        RichBlocks(blocks, onImage = onImage)
        if (post.topics.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            TopicChips(post.topics, onClick = onTopic)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (post.isExample) InfoChip("已授权用作拍摄示例")
        }
    }
}

/** 评论区的标题：粗体的「评论 N」，底下一道短线（bilibili 的标签样式）。 */
@Composable
private fun CommentsTabs(count: Int, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
        Text(text = if (count > 0) "评论 $count" else "评论", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(18.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.secondary),
        )
        if (count == 0) {
            Spacer(Modifier.height(10.dp))
            Text(text = "还没有评论，来说点什么吧", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CommentsEnd() {
    Text(
        text = "没有更多评论了",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
    )
}

/** 一条评论：头像、昵称、内容，下面一行时间和删除（本人的评论才能删）。 */
@Composable
private fun CommentRow(
    comment: Comment,
    author: PostAuthor,
    timeLabel: String,
    onOpenAuthor: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Avatar(
            avatarPath = author.avatarPath,
            name = author.nickname,
            size = 36.dp,
            // 按下的效果要裁成圆形：裁剪写在 clickable 的外面
            modifier = Modifier.clip(CircleShape).clickable(onClick = onOpenAuthor),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = author.nickname,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(comment.text, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (onDelete != null) {
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * 页面最底下的操作栏：左边是评论输入框（本地账户换成去注册或登录的入口），右边是评论数和点赞，
 * 图标在上、数字在下，和 bilibili 的图文页一样（评论在前，点赞在后）。
 */
@Composable
private fun DetailBar(
    post: Post,
    commentCount: Int,
    field: TextFieldState,
    canComment: Boolean,
    onSend: () -> Unit,
    onSignIn: () -> Unit,
    onLike: () -> Unit,
    onComments: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val ink = MaterialTheme.colorScheme.onSurface
    val likeTint by animateColorAsState(
        if (post.liked) MaterialTheme.colorScheme.secondary else ink,
        Motion.change(),
        label = "likeText",
    )
    val fieldShape = RoundedCornerShape(22.dp)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canComment) {
                TextField(
                    state = field,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                    placeholder = { Text("说点什么…", style = MaterialTheme.typography.bodyMedium) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    // 评论最多 200 字，多打的进不来
                    inputTransformation = InputTransformation.maxLengthTrim(MAX_COMMENT_TEXT),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
                    shape = fieldShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = container,
                        unfocusedContainerColor = container,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp),
                    // 写了字才有发送键
                    trailingIcon = if (field.text.isNotBlank()) {
                        {
                            IconButton(onClick = onSend) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送评论", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else {
                        null
                    },
                )
            } else {
                // 本地账户只能浏览：输入框换成去注册或登录的入口
                Surface(shape = fieldShape, color = container, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "注册或登录后才能评论",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable(onClick = onSignIn)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            BarAction(text = if (commentCount > 0) Formats.count(commentCount) else "评论", tint = ink, onClick = onComments) {
                Icon(
                    Icons.AutoMirrored.Outlined.Chat,
                    contentDescription = "评论",
                    tint = ink,
                    modifier = Modifier.size(20.dp),
                )
            }
            BarAction(text = if (post.likeCount > 0) Formats.count(post.likeCount) else "赞", tint = likeTint, onClick = onLike) {
                LikeGlyph(liked = post.liked, tint = likeTint)
            }
        }
    }
}

/** 操作栏上的一个键：图标在上，数字或名字在下；按下时缩一点。 */
@Composable
private fun BarAction(text: String, tint: Color, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(52.dp)
            .pressScale(source, Motion.BUTTON_PRESSED)
            .clip(MaterialTheme.shapes.small)
            .clickable(interactionSource = source, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        Spacer(Modifier.height(2.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

/**
 * 要不要滚、滚到哪：本人刚发的评论（[added]）在评论列表里的位置。没有刚发的评论，或者列表里还没有它，就不滚（返回空）。
 * 不能靠评论数量变多来判断：刚打开页面时列表先是空的、读到数据后才变多，那样会一打开就滚到底部。
 * 列表里评论前面是「标题和作者」「评论」标题两项，有置顶图的话再加一项。
 */
internal fun scrollTarget(added: Comment?, comments: List<Comment>, hasCover: Boolean = false): Int? {
    val target = added ?: return null
    val index = comments.indexOfFirst { it.id == target.id }
    return if (index >= 0) index + if (hasCover) 3 else 2 else null
}
