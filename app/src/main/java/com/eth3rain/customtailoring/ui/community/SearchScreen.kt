package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 搜索词的最大长度。 */
private const val MAX_QUERY = 30

/** 搜索结果，按话题、用户、动态分组。 */
data class SearchResults(
    val topics: List<String> = emptyList(),
    val users: List<CommunityUser> = emptyList(),
    val posts: List<Post> = emptyList(),
) {
    val isEmpty: Boolean get() = topics.isEmpty() && users.isEmpty() && posts.isEmpty()
}

class SearchViewModel(private val container: AppContainer) : ViewModel() {
    private val community = container.community

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val results: StateFlow<SearchResults> = combine(community.posts, community.users, _query) { posts, users, query ->
        SearchResults(
            topics = CommunityQueries.matchTopics(posts, query),
            users = CommunityQueries.matchUsers(users.values, query),
            posts = CommunityQueries.search(posts, users, query),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchResults())

    val hotTopics: StateFlow<List<String>> = community.posts
        .map { CommunityQueries.hotTopics(it, limit = 12) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 还没有关注的用户，没有搜索词时推荐给用户。 */
    val suggested: StateFlow<List<CommunityUser>> = combine(community.users, community.following) { users, following ->
        users.values.filterNot { it.id in following }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val users = community.users

    val following = community.following

    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            container.profile.ensureLoaded()
        }
    }

    fun setQuery(value: String) {
        _query.value = value.take(MAX_QUERY)
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleFollow(userId) }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(id: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { community.toggleLike(id) }
    }
}

/**
 * 搜索页：没有输入时是热门话题和推荐的作者；输入后按话题、用户、动态分组显示，动态是双列瀑布流。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val vm: SearchViewModel = appViewModel(key = "search") { SearchViewModel(it) }
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val hotTopics by vm.hotTopics.collectAsStateWithLifecycle()
    val suggested by vm.suggested.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    val self = remember(profile.displayName, profile.avatarPath) {
        PostAuthor(profile.displayName, profile.avatarPath, isMe = true)
    }
    // 本地账户只能浏览：点了关注、点赞，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        BackTopBar(title = "搜索", onBack = onBack)

        SearchField(
            value = query,
            onChange = vm::setQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        )

        StaggeredPosts(
            posts = if (query.isBlank()) emptyList() else results.posts,
            users = users,
            self = self,
            contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 32.dp),
            onLike = { vm.toggleLike(it.id, signIn) },
            onOpen = { onOpen(Routes.post(it.id)) },
            onOpenAuthor = { onOpen(Routes.user(it)) },
            header = {
                if (query.isBlank()) {
                    if (hotTopics.isNotEmpty()) {
                        item(key = "hot-title", span = StaggeredGridItemSpan.FullLine) {
                            SectionLabel("热门话题", "点一个话题，看大家都在聊什么")
                        }
                        item(key = "hot-topics", span = StaggeredGridItemSpan.FullLine) {
                            WrappedTopics(hotTopics) { onOpen(Routes.topic(it)) }
                        }
                    }
                    if (suggested.isNotEmpty()) {
                        item(key = "suggested-title", span = StaggeredGridItemSpan.FullLine) {
                            SectionLabel(
                                "推荐的 cos 作者",
                                if (canInteract) {
                                    "点「关注」后，回到首页的「关注」分类就能看到他们的动态"
                                } else {
                                    "本地账户只能浏览社区，注册或登录云端账户后才能关注"
                                },
                            )
                        }
                        suggested.forEach { user ->
                            item(key = "user/${user.id}", span = StaggeredGridItemSpan.FullLine) {
                                UserRow(
                                    user = user,
                                    following = user.id in following,
                                    onClick = { onOpen(Routes.user(user.id)) },
                                    onFollow = { vm.toggleFollow(user.id, signIn) },
                                )
                            }
                        }
                    }
                    // 话题和作者都还没有：数据还没读到，先转个圈
                    if (hotTopics.isEmpty() && suggested.isEmpty()) {
                        item(key = "loading", span = StaggeredGridItemSpan.FullLine) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator() }
                        }
                    }
                } else {
                    if (results.isEmpty) {
                        item(key = "none", span = StaggeredGridItemSpan.FullLine) {
                            EmptyState(
                                icon = Icons.Outlined.SearchOff,
                                title = "没有找到相关内容",
                                subtitle = "换个关键词试试，比如服装（和服）、话题或昵称",
                                modifier = Modifier.padding(top = 24.dp),
                            )
                        }
                    }
                    if (results.topics.isNotEmpty()) {
                        item(key = "topic-title", span = StaggeredGridItemSpan.FullLine) { SectionLabel("话题") }
                        item(key = "topics", span = StaggeredGridItemSpan.FullLine) {
                            WrappedTopics(results.topics) { onOpen(Routes.topic(it)) }
                        }
                    }
                    if (results.users.isNotEmpty()) {
                        item(key = "user-title", span = StaggeredGridItemSpan.FullLine) { SectionLabel("用户") }
                        results.users.forEach { user ->
                            item(key = "user/${user.id}", span = StaggeredGridItemSpan.FullLine) {
                                UserRow(
                                    user = user,
                                    following = user.id in following,
                                    onClick = { onOpen(Routes.user(user.id)) },
                                    onFollow = { vm.toggleFollow(user.id, signIn) },
                                )
                            }
                        }
                    }
                    if (results.posts.isNotEmpty()) {
                        item(key = "post-title", span = StaggeredGridItemSpan.FullLine) { SectionLabel("动态") }
                    }
                }
            },
        )
    }
}

/** 话题页：带这个话题的全部动态，双列瀑布流。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopicScreen(topic: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val vm: CommunityViewModel = appViewModel(key = "topic") { CommunityViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val shown = remember(posts, topic) { CommunityQueries.inTopic(posts, topic) }
    val self = remember(profile.displayName, profile.avatarPath) {
        PostAuthor(profile.displayName, profile.avatarPath, isMe = true)
    }
    // 本地账户只能浏览：点了点赞，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "#$topic", onBack = onBack)
        StaggeredPosts(
            posts = shown,
            users = users,
            self = self,
            contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 32.dp),
            onLike = { vm.toggleLike(it.id, signIn) },
            onOpen = { onOpen(Routes.post(it.id)) },
            onOpenAuthor = { onOpen(Routes.user(it)) },
            header = {
                item(key = "count", span = StaggeredGridItemSpan.FullLine) {
                    Text(
                        if (shown.isEmpty()) "还没有这个话题的动态" else "共 ${shown.size} 条动态",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                    )
                }
            },
        )
    }
}

/** 搜索框：胶囊形，白底，输入后右边有清空按钮。 */
@Composable
private fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        placeholder = { Text("搜动态、话题或用户", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "清空")
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun SectionLabel(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 话题多的时候自动换行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WrappedTopics(topics: List<String>, onTopic: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        topics.forEach { topic -> TopicPill(topic) { onTopic(topic) } }
    }
}
