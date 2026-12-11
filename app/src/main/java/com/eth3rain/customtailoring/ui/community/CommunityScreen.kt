package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.EventKind
import com.eth3rain.customtailoring.domain.FeedCategory
import com.eth3rain.customtailoring.domain.FeedSort
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.softBrandSurface
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 社区数据和相关操作。社区里的各个页面各用一个实例，数据都在仓库里，互不相干。 */
class CommunityViewModel(private val container: AppContainer) : ViewModel() {
    val posts = container.community.posts
    val users = container.community.users
    val comments = container.community.comments
    val following = container.community.following
    val events = container.community.events
    val profile = container.profile.profile

    /** 现在的账户能不能发帖、关注、点赞、评论；本地账户只能浏览。 */
    val canInteract = container.communityAccess(viewModelScope)

    /** 热门话题。 */
    val hotTopics: StateFlow<List<String>> = posts
        .map { CommunityQueries.hotTopics(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            container.community.ensureLoaded()
            container.profile.ensureLoaded()
        }
    }

    /** 点赞或取消点赞。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleLike(id: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { container.community.toggleLike(id) }
    }

    /** 关注或取消关注。本地账户只能浏览，这时改为调用 [onRefused]。 */
    fun toggleFollow(userId: String, onRefused: () -> Unit = {}) {
        if (!canInteract.value) return onRefused()
        viewModelScope.launch { container.community.toggleFollow(userId) }
    }
}

/**
 * 社区标签页：顶上是固定的搜索栏，下面是分类入口、活动卡、筛选和双列瀑布流。
 * 选「漫展活动」分类时换成活动列表。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommunityScreen(onOpen: (String) -> Unit) {
    val vm: CommunityViewModel = appViewModel { CommunityViewModel(it) }
    val posts by vm.posts.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val following by vm.following.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val hotTopics by vm.hotTopics.collectAsStateWithLifecycle()
    val canInteract by vm.canInteract.collectAsStateWithLifecycle()
    // 本人用个人资料里的昵称和头像
    val self = remember(profile.displayName, profile.avatarPath) {
        PostAuthor(profile.displayName, profile.avatarPath, isMe = true)
    }
    // 进入页面时取一次当前时间，滚动过程中排序不会跳来跳去
    val now = remember { System.currentTimeMillis() }
    // 本地账户只能浏览：点了发帖、点赞、关注，提示并带去账户页
    val signIn = rememberSignInPrompt { onOpen(Routes.ACCOUNT) }

    val categories = remember(hotTopics) { CommunityQueries.categories(hotTopics) }

    // 选中的分类、排序、话题和活动类型，旋转屏幕、切走再回来之后都保留
    var categoryLabel by rememberSaveable { mutableStateOf(FeedCategory.RECOMMEND.label) }
    var sortName by rememberSaveable { mutableStateOf(FeedSort.SMART.name) }
    var topicFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var showTopics by rememberSaveable { mutableStateOf(false) }
    var openEvent by remember { mutableStateOf<CommunityEvent?>(null) }

    val category = categories.firstOrNull { it.label == categoryLabel } ?: FeedCategory.RECOMMEND
    val sort = FeedSort.entries.firstOrNull { it.name == sortName } ?: FeedSort.SMART
    val kind = EventKind.entries.firstOrNull { it.name == kindName }
    val shown = remember(posts, category, sort, topicFilter, following, now) {
        CommunityQueries.forCategory(posts, category, following, sort, now)
            .filter { topicFilter == null || topicFilter in it.topics }
    }

    // 分类入口的小图跟着内容走：推荐取点赞最多的动态的配图，关注取第一位关注的人的头像，
    // 漫展活动取最近一场的封面，话题取这个话题下点赞最多的动态的配图
    val coverOf = remember(posts, users, following, events) {
        { target: FeedCategory ->
            when {
                target.events -> events.firstOrNull()?.coverPath
                target.following -> following.firstOrNull()?.let { users[it]?.avatarPath }
                target.topic != null -> CommunityQueries.inTopic(posts, target.topic)
                    .maxByOrNull { it.likeCount }?.imagePaths?.firstOrNull()
                else -> posts.maxByOrNull { it.likeCount }?.imagePaths?.firstOrNull()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        CommunityHeader(
            self = self,
            onOpenProfile = { onOpen(Routes.user(CommunityUser.ME)) },
            onSearch = { onOpen(Routes.SEARCH) },
            onCompose = { if (canInteract) onOpen(Routes.compose()) else signIn() },
        )

        if (category.events) {
            EventList(
                events = events,
                kind = kind,
                onPickKind = { kindName = it?.name },
                onOpen = { openEvent = it },
            )
        } else {
            // 换分类、排序、话题时整个列表重新建一个，回到顶部，不会停在上一类的滚动位置
            key(categoryLabel, sortName, topicFilter) {
                StaggeredPosts(
                    posts = shown,
                    users = users,
                    self = self,
                    onLike = { vm.toggleLike(it.id, signIn) },
                    onOpen = { onOpen(Routes.post(it.id)) },
                    onOpenAuthor = { onOpen(Routes.user(it)) },
                    header = {
                        item(key = "categories", span = StaggeredGridItemSpan.FullLine) {
                            CategoryRow(
                                categories = categories,
                                selected = category,
                                coverOf = coverOf,
                                onPick = { picked ->
                                    categoryLabel = picked.label
                                    topicFilter = null
                                },
                            )
                        }
                        if (category == FeedCategory.RECOMMEND) {
                            item(key = "activity", span = StaggeredGridItemSpan.FullLine) {
                                ActivityCard(
                                    events = events,
                                    onOpenKind = { picked ->
                                        categoryLabel = FeedCategory.EVENTS.label
                                        topicFilter = null
                                        kindName = picked.name
                                    },
                                    onOpenAll = {
                                        categoryLabel = FeedCategory.EVENTS.label
                                        topicFilter = null
                                        kindName = null
                                    },
                                )
                            }
                            // 本地账户只能浏览：列表顶上常驻一条提示，点「去注册或登录」进入账户页
                            if (!canInteract) {
                                item(key = "sign-in", span = StaggeredGridItemSpan.FullLine) {
                                    SignInNotice(onSignIn = { onOpen(Routes.ACCOUNT) })
                                }
                            }
                        }
                        if (!category.following) {
                            item(key = "sort", span = StaggeredGridItemSpan.FullLine) {
                                SortPills(
                                    sort = sort,
                                    onSort = { sortName = it.name },
                                    onFilter = { showTopics = true },
                                    topic = topicFilter,
                                )
                            }
                        }
                        if (shown.isEmpty()) {
                            item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
                                FeedEmpty(
                                    category = category,
                                    hasTopic = topicFilter != null,
                                    canInteract = canInteract,
                                    onOpen = onOpen,
                                )
                            }
                        }
                    },
                    footer = { DemoCredits() },
                )
            }
        }
    }

    if (showTopics) {
        TopicPickerDialog(
            topics = hotTopics,
            selected = topicFilter,
            onPick = { topic ->
                topicFilter = topic
                showTopics = false
            },
            onDismiss = { showTopics = false },
        )
    }
    openEvent?.let { event -> EventDialog(event, onDismiss = { openEvent = null }) }
}

/** 没有动态可显示时：还没有关注的人、这个话题下还没有内容，两种情况各说清楚。 */
@Composable
private fun FeedEmpty(category: FeedCategory, hasTopic: Boolean, canInteract: Boolean, onOpen: (String) -> Unit) {
    if (category.following) {
        EmptyState(
            icon = Icons.Outlined.GroupAdd,
            title = if (canInteract) "还没有关注的人" else "云端账户才能关注别人",
            subtitle = if (canInteract) {
                "点别人名字右边的「关注」，他们的新动态就会出现在这里"
            } else {
                "本地账户只能浏览社区。注册或登录后，可以关注作者、点赞和评论"
            },
            modifier = Modifier.padding(top = 24.dp),
            actionLabel = if (canInteract) "去找找看" else "去注册或登录",
            onAction = { onOpen(if (canInteract) Routes.SEARCH else Routes.ACCOUNT) },
        )
    } else {
        EmptyState(
            icon = Icons.Outlined.SearchOff,
            title = if (hasTopic) "这个话题下还没有动态" else "还没有动态",
            subtitle = "换个话题或排序看看",
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

/** 顶栏：左边头像，中间搜索框，右边发布按钮。固定在页面最上面，不随内容滚动。 */
@Composable
private fun CommunityHeader(
    self: PostAuthor,
    onOpenProfile: () -> Unit,
    onSearch: () -> Unit,
    onCompose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .softBrandSurface()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            avatarPath = self.avatarPath,
            name = self.nickname,
            modifier = Modifier.clickable(onClick = onOpenProfile),
        )
        Spacer(Modifier.width(10.dp))
        // 搜索入口：看起来是输入框，点下去进入搜索页
        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClick = onSearch)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "搜 cos 服、话题、作者",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "搜索",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = onBrandColor(),
                modifier = Modifier
                    .clip(CircleShape)
                    .brandSurface()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .brandSurface()
                .clickable(onClick = onCompose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "发布", tint = onBrandColor())
        }
    }
}

/** 活动列表：上面是类型药丸（全部、漫展、面基、约拍、讲座），下面是活动卡片。 */
@Composable
private fun EventList(
    events: List<CommunityEvent>,
    kind: EventKind?,
    onPickKind: (EventKind?) -> Unit,
    onOpen: (CommunityEvent) -> Unit,
) {
    val now = remember { System.currentTimeMillis() }
    val shown = remember(events, kind, now) {
        if (kind == null) events else CommunityQueries.eventsOfKind(events, kind, now)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FeedPill("全部", selected = kind == null, onClick = { onPickKind(null) })
            EventKind.entries.forEach { item -> FeedPill(item.label, selected = kind == item, onClick = { onPickKind(item) }) }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.id }) { event -> EventCard(event, onOpen = { onOpen(event) }) }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Outlined.Storefront,
                        title = if (kind == null) "最近没有活动" else "最近没有${kind.label}",
                        subtitle = "新的活动会出现在这里",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
            }
            item(key = "credits") { DemoCredits() }
        }
    }
}

/** 话题选择：选一个只看这个话题，选「全部话题」取消筛选。 */
@Composable
private fun TopicPickerDialog(
    topics: List<String>,
    selected: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("按话题筛选") },
        text = {
            Column {
                TopicChoice("全部话题", chosen = selected == null, onClick = { onPick(null) })
                topics.forEach { topic -> TopicChoice("#$topic", chosen = selected == topic, onClick = { onPick(topic) }) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TopicChoice(text: String, chosen: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (chosen) Text("✓", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
    }
}
