package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FollowingViewModel(private val container: AppContainer) : ViewModel() {
    private val community = container.community

    /** 已关注的社区作者，关注者多的在前。 */
    val followed: StateFlow<List<CommunityUser>> = combine(community.users, community.following) { users, following ->
        CommunityQueries.followedUsers(users, following)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val followingIds: StateFlow<Set<String>> = community.following

    /** 社区数据读完了没有。读完之前不显示「还没有关注任何人」。 */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** 现在的账户能不能关注和取消关注；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            _ready.value = true
        }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleFollow(userId) }
    }
}

/**
 * 「我的关注」页：从「我的」里的「关注」数字或入口进来，列出已关注的社区作者。
 * 点一行进对方的个人主页，点右边按钮可以取消关注（本地账户只能浏览，点了会提示去登录）。
 */
@Composable
fun FollowingScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val vm: FollowingViewModel = appViewModel { FollowingViewModel(it) }
    val followed by vm.followed.collectAsStateWithLifecycle()
    val followingIds by vm.followingIds.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    PageInk {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle(
                title = "我的关注",
                subtitle = when {
                    followed.isNotEmpty() -> "共关注 ${followed.size} 位作者"
                    canInteract -> "关注作者后，首页的「关注」里会显示他们的动态"
                    else -> "本地账户只能浏览社区，注册或登录后可以关注作者"
                },
                onBack = onBack,
            )

            when {
                // 数据还没读到：先转个圈，免得先闪一下「还没有关注任何人」
                !ready -> Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                followed.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.PeopleOutline,
                    title = if (canInteract) "还没有关注任何人" else "云端账户才能关注作者",
                    subtitle = if (canInteract) {
                        "去社区找找感兴趣的作者，点「关注」就会出现在这里"
                    } else {
                        "本地账户只能浏览社区。注册或登录后，可以关注喜欢的作者"
                    },
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding(),
                    actionLabel = if (canInteract) "去发现作者" else "去注册或登录",
                    onAction = { onOpen(if (canInteract) Routes.SEARCH else Routes.ACCOUNT) },
                )

                else -> LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                ) {
                    if (!canInteract) {
                        item(key = "sign-in") {
                            SignInNotice(
                                modifier = Modifier.padding(bottom = 12.dp),
                                onSignIn = { onOpen(Routes.ACCOUNT) },
                            )
                        }
                    }
                    itemsIndexed(followed, key = { _, user -> user.id }) { index, user ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        }
                        UserRow(
                            user = user,
                            following = user.id in followingIds,
                            onClick = { onOpen(Routes.user(user.id)) },
                            onFollow = { vm.toggleFollow(user.id, signIn) },
                        )
                    }
                }
            }
        }
    }
}
