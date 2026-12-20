package com.eth3rain.customtailoring.ui.community

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.pressScale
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

/** 社区列表的一次快照：按哪个板块、排序、话题筛出来的哪些动态。换板块时，正在淡出的那一份按自己的快照画完。 */
private data class FeedSnapshot(
    val sectionLabel: String,
    val sortName: String,
    val topic: String?,
    val posts: List<Post>,
)

/**
 * 社区标签页。顶栏固定：第一行是头像、三档的文字标签（探索 / 关注 / 分区）和发布按钮，第二行是搜索框。
 *
 * - 探索、关注：最上面是活动的海报轮播，下面是双列瀑布流。
 * - 分区：点开后从顶栏下面向下展开一块面板，一行四个地列出各个板块——按发帖的目的分的四个分区
 *   （作品展示、教程攻略、求助问答、闲聊同好，见 [com.eth3rain.customtailoring.domain.PostZone]）和漫展活动。
 *   选了哪个板块，下面就显示哪个：四个分区是瀑布流（只列发到了这个分区的动态），活动与漫展是活动列表。
 * - 点海报或者活动列表里的卡片，进入整屏的活动详情（[EventDetailScreen]）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommunityScreen(onOpen: (String) -> Unit, onStartModule: (FlowModule) -> Unit) {
    var shortcutsExpanded by rememberSaveable { mutableStateOf(true) }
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

    // 「分区」里的板块是固定的：四个分区和漫展活动
    val zones = remember { CommunityQueries.zones() }
    val sections = remember(zones) { listOf(FeedCategory.RECOMMEND, FeedCategory.FOLLOWING) + zones }

    // 选中的板块、排序、话题和活动类型，「分区」的面板开没开，旋转屏幕、切走再回来之后都保留
    var sectionLabel by rememberSaveable { mutableStateOf(FeedCategory.RECOMMEND.label) }
    var sortName by rememberSaveable { mutableStateOf(FeedSort.SMART.name) }
    var topicFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var kindName by rememberSaveable { mutableStateOf<String?>(null) }
    var showTopics by rememberSaveable { mutableStateOf(false) }
    var zonesOpen by rememberSaveable { mutableStateOf(false) }

    val section = sections.firstOrNull { it.label == sectionLabel } ?: FeedCategory.RECOMMEND
    val sort = FeedSort.entries.firstOrNull { it.name == sortName } ?: FeedSort.SMART
    val kind = EventKind.entries.firstOrNull { it.name == kindName }
    val shown = remember(posts, section, sort, topicFilter, following, now) {
        CommunityQueries.forCategory(posts, section, following, sort, now)
            .filter { topicFilter == null || topicFilter in it.topics }
    }

    /** 换一个板块：面板收起，列表从顶部开始。 */
    fun pick(target: FeedCategory) {
        zonesOpen = false
        sectionLabel = target.label
        topicFilter = null
    }

    // 「分区」的面板开着的时候，返回键先收起面板
    BackHandler(enabled = zonesOpen) { zonesOpen = false }

    Column(Modifier.fillMaxSize()) {
        CommunityHeader(
            self = self,
            selected = section,
            zonesOpen = zonesOpen,
            rowTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            onOpenProfile = { onOpen(Routes.user(CommunityUser.ME)) },
            onSearch = { onOpen(Routes.SEARCH) },
            onCompose = { if (canInteract) onOpen(Routes.compose()) else signIn() },
            onPick = ::pick,
            onToggleZones = { zonesOpen = !zonesOpen },
        )

        Box(Modifier.fillMaxSize()) {
            // 换板块、排序、话题时，旧的内容淡出、新的淡入。整个列表重新建一个，回到顶部，不会停在上一类的滚动位置
            AnimatedContent(
                targetState = FeedSnapshot(sectionLabel, sortName, topicFilter, shown),
                // 只有板块、排序或话题换了才换一份内容；只是动态变了（比如点了个赞）就原地更新
                contentKey = { Triple(it.sectionLabel, it.sortName, it.topic) },
                transitionSpec = {
                    (fadeIn(Motion.change()) + scaleIn(initialScale = 0.98f, animationSpec = Motion.change())) togetherWith
                        fadeOut(Motion.change())
                },
                label = "feed",
            ) { feed ->
                // 正在淡出的那一份按它自己当时的动态画，不会先跳成新板块的内容
                val feedSection = sections.firstOrNull { it.label == feed.sectionLabel } ?: FeedCategory.RECOMMEND
                val feedSort = FeedSort.entries.firstOrNull { it.name == feed.sortName } ?: FeedSort.SMART
                if (feedSection.events) {
                    EventList(
                        events = events,
                        kind = kind,
                        onPickKind = { kindName = it?.name },
                        // 点开是整屏的活动详情
                        onOpen = { onOpen(Routes.event(it.id)) },
                    )
                } else {
                    StaggeredPosts(
                        posts = feed.posts,
                        users = users,
                        self = self,
                        onLike = { vm.toggleLike(it.id, signIn) },
                        onOpen = { onOpen(Routes.post(it.id)) },
                        onOpenAuthor = { onOpen(Routes.user(it)) },
                        header = {
                            // 探索和关注共用一个整行条目，依次展示制衣入口、轮播和登录提示。
                            // 不能等有了海报再往列表前面插条目：瀑布流会把原来顶上那一条（排序药丸）留在原位，新插的条目被挤到屏幕上面看不见
                            // （演示内容升级后第一次打开就是这样：数据比界面晚到，海报要切一下板块才出来）。「分区」的板块直接从顶栏下面开始。
                            if (!feedSection.isZone) {
                                item(key = "feed-top", span = StaggeredGridItemSpan.FullLine) {
                                    Column {
                                        TailoringShortcuts(
                                            expanded = shortcutsExpanded,
                                            onToggle = { shortcutsExpanded = !shortcutsExpanded },
                                            onStart = onStartModule,
                                        )
                                        FeedTop(
                                            events = events,
                                            now = now,
                                            scrolling = !zonesOpen,
                                            signedOut = feedSection == FeedCategory.RECOMMEND && !canInteract,
                                            onOpen = onOpen,
                                        )
                                    }
                                }
                            }
                            if (!feedSection.following) {
                                item(key = "sort", span = StaggeredGridItemSpan.FullLine) {
                                    SortPills(
                                        sort = feedSort,
                                        onSort = { sortName = it.name },
                                        onFilter = { showTopics = true },
                                        topic = feed.topic,
                                    )
                                }
                            }
                            if (feed.posts.isEmpty()) {
                                item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
                                    FeedEmpty(feedSection, feed.topic != null, canInteract, onOpen)
                                }
                            }
                        },
                        footer = { DemoCredits() },
                    )
                }
            }

            // 「分区」的面板从顶栏下面向下展开；开着的时候把下面的内容压淡，点面板外面收起。
            // 这里用全名调用：最外面还套着 Column，直接写名字会被解析成 Column 专用的那一个重载
            androidx.compose.animation.AnimatedVisibility(
                visible = zonesOpen,
                // 面板展开时略有弹性，落定前轻轻一顿；收起时干脆利落
                enter = fadeIn(Motion.change()) + expandVertically(expandFrom = Alignment.Top, animationSpec = Motion.unfold),
                exit = fadeOut(Motion.change()) + shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = Motion.change()),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { zonesOpen = false },
                ) {
                    ZonePanel(
                        zones = zones,
                        selected = section.takeIf { it.isZone },
                        onPick = ::pick,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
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
}

/**
 * 探索和关注最上面的那个整行条目：有配了海报的活动就是轮播，本地账户再加一条登录提示，两样都没有时是空的。
 * 海报在这里面算（不从外面传进来）：活动常常是界面画好之后才读出来的，条目自己跟着重排就行，列表的条目不用增减。
 */
@Composable
private fun FeedTop(
    events: List<CommunityEvent>,
    now: Long,
    scrolling: Boolean,
    signedOut: Boolean,
    onOpen: (String) -> Unit,
) {
    // 配了海报的活动，按开始时间从近到远
    val posters = remember(events, now) { CommunityQueries.posters(events, now) }
    Column {
        if (posters.isNotEmpty()) {
            PosterCarousel(posters = posters, active = scrolling, onOpen = { onOpen(Routes.event(it.id)) })
        }
        if (signedOut) SignInNotice(onSignIn = { onOpen(Routes.ACCOUNT) })
    }
}

/**
 * 没有动态可显示时，各种情况各说清楚：还没有关注的人、按话题筛不出东西、某个分区里还没有动态。
 */
@Composable
private fun FeedEmpty(category: FeedCategory, hasTopic: Boolean, canInteract: Boolean, onOpen: (String) -> Unit) {
    when {
        category.following -> EmptyState(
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
        // 按话题筛过的话，是话题里没东西，不是分区空着
        category.zone != null && !hasTopic -> EmptyState(
            icon = zoneIcon(category),
            title = "「${category.label}」里还没有动态",
            subtitle = if (canInteract) "发动态的时候选这个分区，它就会出现在这里" else "本地账户只能浏览社区。注册或登录后，可以发动态",
            modifier = Modifier.padding(top = 24.dp),
            actionLabel = if (canInteract) "去发布" else "去注册或登录",
            onAction = { onOpen(if (canInteract) Routes.compose() else Routes.ACCOUNT) },
        )
        else -> EmptyState(
            icon = Icons.Outlined.SearchOff,
            title = if (hasTopic) "这个话题下还没有动态" else "还没有动态",
            subtitle = "换个话题或排序看看",
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

/**
 * 顶栏，固定在页面最上面，不随内容滚动：第一行是头像、三档的文字标签（居中）和发布按钮，第二行是搜索框。
 * 背景一直画到状态栏后面。
 */
@Composable
private fun CommunityHeader(
    self: PostAuthor,
    selected: FeedCategory,
    zonesOpen: Boolean,
    rowTop: Dp,
    onOpenProfile: () -> Unit,
    onSearch: () -> Unit,
    onCompose: () -> Unit,
    onPick: (FeedCategory) -> Unit,
    onToggleZones: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .communityHeader(rowTop)
            // 外层框架不再替社区页留状态栏的位置：背景画在状态栏后面，内容从状态栏下面开始
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val profilePress = remember { MutableInteractionSource() }
            Avatar(
                avatarPath = self.avatarPath,
                name = self.nickname,
                // 按下的效果要裁成圆形：裁剪写在 clickable 的外面
                modifier = Modifier
                    .pressScale(profilePress, Motion.BUTTON_PRESSED)
                    .clip(CircleShape)
                    .clickable(interactionSource = profilePress, onClick = onOpenProfile),
            )
            Spacer(Modifier.width(10.dp))
            // 头像和发布按钮一样宽，标签放在它们中间就是屏幕正中
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                TierTabs(selected = selected, zonesOpen = zonesOpen, onPick = onPick, onToggleZones = onToggleZones)
            }
            Spacer(Modifier.width(10.dp))
            val composePress = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .pressScale(composePress, Motion.BUTTON_PRESSED)
                    .clip(CircleShape)
                    .brandSurface()
                    .clickable(interactionSource = composePress, onClick = onCompose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "发布", tint = onBrandColor())
            }
        }
        Spacer(Modifier.height(6.dp))
        SearchEntry(onSearch = onSearch)
    }
}

/** 搜索入口：看起来是输入框，点下去进入搜索页。右边不放「搜索」按钮，整条都是入口。 */
@Composable
private fun SearchEntry(onSearch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onSearch)
            .padding(horizontal = 12.dp),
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
        )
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
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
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
