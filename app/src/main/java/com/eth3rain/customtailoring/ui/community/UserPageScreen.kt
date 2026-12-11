package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.theme.softBrandSurface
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

/** 用户主页：顶上是横幅、头像、简介和关注按钮，下面是这个人的动态瀑布流。 */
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

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = if (vm.isMe) "我的主页" else nickname, onBack = onBack)

        StaggeredPosts(
            posts = posts,
            users = users,
            self = self,
            contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 32.dp),
            onLike = { vm.toggleLike(it.id, signIn) },
            onOpen = { onOpen(Routes.post(it.id)) },
            // 已经在这个人的主页上，卡片上的头像和昵称点了不用有反应
            onOpenAuthor = null,
            header = {
                item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                    ProfileHeader(
                        nickname = nickname,
                        bio = bio,
                        avatarPath = if (vm.isMe) profile.avatarPath else user?.avatarPath,
                        coverPath = if (vm.isMe) null else user?.coverPath,
                        postCount = posts.size,
                        followers = if (vm.isMe) null else user?.followers ?: 0,
                        isMe = vm.isMe,
                        following = following,
                        onFollow = { vm.toggleFollow(signIn) },
                    )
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
            },
        )
    }
}

@Composable
private fun ProfileHeader(
    nickname: String,
    bio: String,
    avatarPath: String?,
    coverPath: String?,
    postCount: Int,
    followers: Int?,
    isMe: Boolean,
    following: Boolean,
    onFollow: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        // 横幅：有图用图，没有就是淡粉紫渐变
        Box(
            Modifier
                .fillMaxWidth()
                .height(132.dp),
        ) {
            if (coverPath != null) {
                LocalImage(
                    path = coverPath,
                    contentDescription = "主页横幅",
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize().softBrandSurface())
            }
        }
        // 头像压在横幅的下沿上：头像、昵称和下面的一行数字整体往上挪，挪出来的空白正好隔开下面的动态
        Column(Modifier.offset(y = (-28).dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Avatar(
                    avatarPath = avatarPath,
                    name = nickname,
                    size = 72.dp,
                    // 白边把头像从横幅里衬出来
                    modifier = Modifier.border(3.dp, MaterialTheme.colorScheme.background, CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).padding(bottom = 2.dp)) {
                    Text(nickname, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        bio.ifBlank { if (isMe) "还没有写简介" else "这个人还没有写简介" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = buildString {
                        append("$postCount 条动态")
                        if (followers != null) append(" · ${Formats.count(followers)} 位关注者")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (isMe) InfoChip("这是你的主页") else FollowButton(following = following, onClick = onFollow)
            }
        }
    }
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
