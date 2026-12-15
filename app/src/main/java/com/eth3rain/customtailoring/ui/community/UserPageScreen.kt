package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class UserPageViewModel(
    container: AppContainer,
    private val userId: String,
) : ViewModel() {
    private val community = container.community

    val isMe: Boolean = userId == CommunityUser.ME

    val user: StateFlow<CommunityUser?> = community.users
        .map { it[userId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val posts: StateFlow<List<Post>> = community.posts
        .map { CommunityQueries.byAuthor(it, userId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val following: StateFlow<Boolean> = community.following
        .map { userId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 本人关注了多少人；只有本人的主页用得上（别人的这个数社区里没有）。 */
    val followees: StateFlow<Int> = community.following
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val users = community.users

    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            container.profile.ensureLoaded()
        }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(id: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleLike(id) }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleFollow(userId) }
    }
}

/** 封面多高（不含状态栏）。bilibili 作者主页的封面连状态栏在内是 192dp。 */
private val COVER_HEIGHT = 150.dp

/** 头像多大（bilibili 是 87dp）。 */
private val AVATAR_SIZE = 92.dp

/**
 * 个人主页，版式参考 bilibili 的作者空间：封面从屏幕最上面铺下来，返回键浮在上面；
 * 大头像压在封面的下沿、靠左，右边是「动态 / 关注者」两个数字和一个通栏的关注按钮；
 * 下面是昵称和简介，再往下滑是这个人的动态瀑布流。本人没有封面图，封面那一块用社区顶栏那套粉紫渐变。
 * 点卡片上的心形可以点赞（本地账户只能浏览，点了会提示）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserPageScreen(
    userId: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val vm: UserPageViewModel = appViewModel(key = "user/$userId") { UserPageViewModel(it, userId) }
    val user by vm.user.collectAsStateWithLifecycle()
    val posts by vm.posts.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val followees by vm.followees.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // 本地账户只能浏览：点了关注、点赞，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    // 本人没有社区资料，用个人资料里的昵称、头像和简介
    val nickname = if (vm.isMe) profile.displayName else user?.nickname ?: "用户"
    val bio = if (vm.isMe) profile.bio else user?.bio.orEmpty()
    val self = remember(profile.displayName, profile.avatarPath) {
        PostAuthor(profile.displayName, profile.avatarPath, isMe = true)
    }

    PageInk {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalItemSpacing = 8.dp,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                    ProfileHeader(
                        nickname = nickname,
                        bio = bio,
                        avatarPath = if (vm.isMe) profile.avatarPath else user?.avatarPath,
                        coverPath = if (vm.isMe) null else user?.coverPath,
                        postCount = posts.size,
                        // 别人只看得到关注者的人数；本人的主页上换成「我关注了多少人」
                        followers = if (vm.isMe) null else user?.followers ?: 0,
                        followees = if (vm.isMe) followees else null,
                        isMe = vm.isMe,
                        following = following,
                        onFollow = { vm.toggleFollow(signIn) },
                    )
                }
                item(key = "section", span = StaggeredGridItemSpan.FullLine) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("动态", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = Formats.count(posts.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (posts.isEmpty()) {
                    item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
                        Text(
                            if (vm.isMe) "你还没有发布过动态" else "TA 还没有发布过动态",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                        )
                    }
                }
                items(posts, key = { it.id }) { post ->
                    WaterfallCard(
                        post = post,
                        author = authorOf(post.authorId, self.nickname, self.avatarPath, users),
                        modifier = Modifier.padding(horizontal = 12.dp),
                        onOpen = { onOpen(Routes.post(post.id)) },
                        // 已经在这个人的主页上，卡片上的头像和昵称点了不用有反应
                        onOpenAuthor = null,
                        onLike = { vm.toggleLike(post.id, signIn) },
                    )
                }
            }
            // 返回键浮在封面上，往下滑也一直在
            FloatingBackButton(
                onBack = onBack,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 8.dp, top = 4.dp)
                    .align(Alignment.TopStart),
            )
        }
    }
}

/**
 * 主页的头部。封面的高度里含着状态栏那一截；头像压在封面的下沿上，所以这一行整体往上挪半个头像，
 * 右边的数字和关注按钮正好从封面的下沿开始。
 */
@Composable
private fun ProfileHeader(
    nickname: String,
    bio: String,
    avatarPath: String?,
    coverPath: String?,
    postCount: Int,
    followers: Int?,
    followees: Int?,
    isMe: Boolean,
    following: Boolean,
    onFollow: () -> Unit,
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 有封面图时状态栏的字改成浅色，顶上压一道淡淡的黑：封面包什么样，状态栏上的时间和电量都看得清。
    // 没有封面图时那一块是粉紫渐变，亮色主题里本来就浅、暗色主题里本来就深，不用另管
    if (coverPath != null) LightStatusBarIcons()
    val page = MaterialTheme.colorScheme.surfaceContainerLow
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(COVER_HEIGHT + statusBar),
        ) {
            if (coverPath != null) {
                LocalImage(
                    path = coverPath,
                    contentDescription = "主页封面",
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(statusBar + 24.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0f))),
                        ),
                )
            } else {
                Box(Modifier.fillMaxSize().communityHeader(rowTop = statusBar))
            }
        }
        // 头像压在封面的下沿上：这一行往上挪半个头像，右边的数字和关注按钮正好从封面的下沿开始
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pullUp(AVATAR_SIZE / 2)
                .padding(horizontal = 16.dp),
        ) {
            Avatar(
                avatarPath = avatarPath,
                name = nickname,
                size = AVATAR_SIZE,
                // 一圈和页面同色的边把头像从封面里衬出来
                modifier = Modifier.border(4.dp, page, CircleShape),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Spacer(Modifier.height(AVATAR_SIZE / 2))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stat(value = postCount, label = "动态")
                    if (followers != null) {
                        StatGap()
                        Stat(value = followers, label = "关注者")
                    }
                    if (followees != null) {
                        StatGap()
                        Stat(value = followees, label = "关注")
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (isMe) {
                    InfoChip("这是你的主页")
                } else {
                    FollowButton(
                        following = following,
                        onClick = onFollow,
                        modifier = Modifier.fillMaxWidth(),
                        height = 36.dp,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = nickname,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = bio.ifBlank { if (isMe) "还没有写简介" else "这个人还没有写简介" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** 头像右边的一个数字：数在上、名字在下。 */
@Composable
private fun Stat(value: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = Formats.count(value),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 两个数字之间的一道细分隔线。 */
@Composable
private fun StatGap() {
    Spacer(Modifier.width(16.dp))
    Box(
        Modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
    Spacer(Modifier.width(16.dp))
}

/** 搜索结果里的一位用户：头像、昵称、简介和关注按钮。点这一行进入主页。 */
@Composable
fun UserRow(
    user: CommunityUser,
    following: Boolean,
    onClick: () -> Unit,
    onFollow: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatarPath = user.avatarPath, name = user.nickname, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(user.nickname, style = MaterialTheme.typography.titleSmall)
            Text(
                "${Formats.count(user.followers)} 位关注者" + if (user.bio.isNotBlank()) " · ${user.bio}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        FollowButton(following = following, onClick = onFollow)
    }
}
