package com.eth3rain.customtailoring.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.eth3rain.customtailoring.ui.agent.AgentScreen
import com.eth3rain.customtailoring.ui.community.CommunityScreen
import com.eth3rain.customtailoring.ui.community.ComposeScreen
import com.eth3rain.customtailoring.ui.community.EventDetailScreen
import com.eth3rain.customtailoring.ui.community.FollowingScreen
import com.eth3rain.customtailoring.ui.community.MyPostsScreen
import com.eth3rain.customtailoring.ui.community.PostDetailScreen
import com.eth3rain.customtailoring.ui.community.SearchScreen
import com.eth3rain.customtailoring.ui.community.TopicScreen
import com.eth3rain.customtailoring.ui.community.UserPageScreen
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.flow.GarmentPhotoScreen
import com.eth3rain.customtailoring.ui.components.BarTab
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.MakeLabelColor
import com.eth3rain.customtailoring.ui.components.PlusKey
import com.eth3rain.customtailoring.ui.components.TabIcons
import com.eth3rain.customtailoring.ui.components.barBottomInset
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.unfinishedConversation
import com.eth3rain.customtailoring.ui.me.AccountScreen
import com.eth3rain.customtailoring.ui.me.MeScreen
import com.eth3rain.customtailoring.ui.me.ProfileScreen
import com.eth3rain.customtailoring.ui.measure.MeasureScreen
import com.eth3rain.customtailoring.ui.plus.PlusMenu
import com.eth3rain.customtailoring.ui.plus.PlusMenuViewModel
import com.eth3rain.customtailoring.ui.plus.ResumeDialog
import com.eth3rain.customtailoring.ui.records.RecordDetailScreen
import com.eth3rain.customtailoring.ui.records.RecordsScreen
import com.eth3rain.customtailoring.ui.records.SourcePickerScreen
import com.eth3rain.customtailoring.ui.settings.SettingsScreen
import com.eth3rain.customtailoring.ui.flow.FlowScreen
import com.eth3rain.customtailoring.ui.flow.SketchScreen

private class TopLevelDestination(
    val route: String,
    /** 这一格的名字。底栏上只有图标、不显示字，名字只给读屏软件读。 */
    val label: String,
    val icon: ImageVector,
    /** 选中时图标后面探出来的那一团淡色。 */
    val dot: Color,
)

private val topLevelDestinations = listOf(
    // 原来的「社区」挪到最左边，改叫「首页」
    TopLevelDestination(Routes.COMMUNITY, "首页", TabIcons.home, dot = Color(0xFFF5AFD4)),
    TopLevelDestination(Routes.ME, "我的", TabIcons.me, dot = Color(0xFFBDF3DF)),
)

/**
 * 应用外壳。导航分两层：
 *
 * - 外层管详情页。标签页面在最底下，量体、记录、设置、使用向导等详情页在它上面整屏滑入滑出。
 *   这样进出详情页时，底部导航栏随标签页面一起移动，不会在原地伸缩挤压页面。
 * - 内层管两个标签页（首页、我的），之间只做淡入淡出。底部导航栏中间的「制衣」不是标签页：点开是量体、试穿、制版的菜单（`ui/plus/PlusMenu.kt`）。
 *
 * 返回手势进行中时页面跟着手指滑动，松手后从当前位置继续滑完，两段用的是同一套过渡。
 */
@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    // 「要切到哪个标签页」的请求。使用向导在详情页里发起切换时，需要先退回标签页面再切换。
    var pendingTab by rememberSaveable { mutableStateOf<String?>(null) }

    fun openTab(route: String) {
        pendingTab = route
        navController.popBackStack(route = Routes.MAIN, inclusive = false)
    }

    fun back() {
        navController.popBackStack()
    }

    /** 使用向导说要去某个页面：标签页先退回标签页面再切换，其余页面从当前位置打开。 */
    fun openFromGuide(target: String) {
        val route = Routes.fromGuide(target) ?: return
        if (route in Routes.topLevel) openTab(route) else navController.navigate(route)
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.MAIN,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { pagePushEnter() },
                exitTransition = { pagePushExit() },
                popEnterTransition = { pagePopEnter() },
                popExitTransition = { pagePopExit() },
                // 手势进行中沿手势方向滑动；这些过渡和松手后的返回过渡是同一套，衔接处没有跳变
                predictivePopEnterTransition = { swipeEdge -> pagePopEnter(swipeEdge) },
                predictivePopExitTransition = { swipeEdge -> pagePopExit(swipeEdge) },
            ) {
                composable(Routes.MAIN) {
                    MainTabsScreen(
                        pendingTab = pendingTab,
                        onTabConsumed = { pendingTab = null },
                        onOpenDetail = navController::navigate,
                    )
                }

                composable(Routes.DEMO) { entry ->
                    val module = FlowModule.valueOf(requireNotNull(entry.arguments?.getString("module")))
                    var uploaded by rememberSaveable(module) { mutableStateOf(false) }
                    Page {
                        if (!uploaded && module == FlowModule.MEASURE) {
                            MeasureScreen(
                                recordId = null,
                                onBack = ::back,
                                onDone = { uploaded = true },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onDemoReady = { uploaded = true },
                            )
                        } else if (!uploaded) {
                            GarmentPhotoScreen(
                                module = module,
                                sourceId = null,
                                keepGarment = false,
                                onBack = ::back,
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onOpenFlow = { uploaded = true },
                                onOpenPick = { uploaded = true },
                                onDemoReady = { uploaded = true },
                            )
                        } else FlowScreen(
                            recordId = null,
                            demoEntry = module,
                            onBack = ::back,
                            onDemoNext = { next ->
                                if (navController.currentBackStackEntry == entry) {
                                    navController.navigate(Routes.demo(next)) { popUpTo(Routes.MAIN) }
                                }
                            },
                        )
                    }
                }

                composable(
                    route = Routes.MEASURE,
                    arguments = listOf(navArgument("recordId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    Page {
                        MeasureScreen(
                            recordId = entry.arguments?.getString("recordId"),
                            onBack = ::back,
                            // 照片通过检查后，后面的事都在对话里完成
                            onDone = { recordId ->
                                navController.navigate(Routes.flow(recordId)) {
                                    popUpTo(Routes.MAIN)
                                }
                            },
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }
                }

                composable(
                    route = Routes.COMPOSE,
                    arguments = listOf(navArgument("postId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    Page {
                        ComposeScreen(
                            postId = entry.arguments?.getString("postId"),
                            onClose = ::back,
                            onSignIn = { navController.navigate(Routes.ACCOUNT) },
                        )
                    }
                }

                composable(Routes.MY_POSTS) {
                    Page {
                        MyPostsScreen(
                            onBack = ::back,
                            onEdit = { navController.navigate(Routes.compose(it)) },
                            onCompose = { navController.navigate(Routes.compose()) },
                            onSignIn = { navController.navigate(Routes.ACCOUNT) },
                        )
                    }
                }

                composable(
                    route = Routes.FLOW,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        FlowScreen(
                            recordId = entry.arguments?.getString("recordId").orEmpty(),
                            onBack = ::back,
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                            onSketch = { navController.navigate(Routes.sketch(entry.arguments?.getString("recordId").orEmpty())) },
                            // 「去试穿」先去上传试穿的衣服照片，传好并通过检查后再开出新对话
                            onOpenRoute = navController::navigate,
                        )
                    }
                }

                composable(
                    route = Routes.GARMENT,
                    arguments = listOf(
                        navArgument("module") {
                            type = NavType.StringType
                            defaultValue = FlowModule.PATTERN.name
                        },
                        navArgument("sourceId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("keepGarment") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) { entry ->
                    Page {
                        GarmentPhotoScreen(
                            // 路由里写的是量体、或者认不出的名字时，当成制版
                            module = Routes.pickModule(entry.arguments?.getString("module")) ?: FlowModule.PATTERN,
                            sourceId = entry.arguments?.getString("sourceId"),
                            keepGarment = entry.arguments?.getBoolean("keepGarment") ?: false,
                            onBack = ::back,
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                            // 开出新对话：用它换掉这一页，返回时直接回到标签页面
                            onOpenFlow = { nextId ->
                                navController.navigate(Routes.flow(nextId)) {
                                    popUpTo(Routes.MAIN)
                                }
                            },
                            // 没有体型或者有好几个：去选一个体型，选好后再开对话
                            onOpenPick = { module -> navController.navigate(Routes.pick(module)) },
                        )
                    }
                }

                composable(
                    route = Routes.PICK,
                    arguments = listOf(navArgument("module") {
                        type = NavType.StringType
                        defaultValue = FlowModule.PATTERN.name
                    }),
                ) { entry ->
                    Page {
                        SourcePickerScreen(
                            // 路由里写的是量体、或者认不出的名字时，当成制版
                            module = Routes.pickModule(entry.arguments?.getString("module")) ?: FlowModule.PATTERN,
                            onBack = ::back,
                            // 选好就开出了一段新对话：用它换掉这一页，返回时直接回到标签页面
                            onOpenFlow = { nextId ->
                                navController.navigate(Routes.flow(nextId)) {
                                    popUpTo(Routes.MAIN)
                                }
                            },
                            // 一个都没有时的「去量体」，以及衣服照片不在了时回到上传页
                            onOpen = { route ->
                                navController.navigate(route) {
                                    popUpTo(Routes.MAIN)
                                }
                            },
                        )
                    }
                }

                composable(
                    route = Routes.SKETCH,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        // 勾勒页要用对话页的状态机：去对话页在返回栈里的条目那里取同一个实例
                        val flowEntry = navController.getBackStackEntry(Routes.FLOW)
                        SketchScreen(
                            recordId = entry.arguments?.getString("recordId").orEmpty(),
                            onBack = ::back,
                            owner = flowEntry,
                        )
                    }
                }

                composable(Routes.SEARCH) {
                    Page {
                        SearchScreen(onBack = ::back, onOpen = navController::navigate)
                    }
                }

                composable(
                    route = Routes.TOPIC,
                    arguments = listOf(navArgument("topic") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        TopicScreen(
                            topic = entry.arguments?.getString("topic").orEmpty(),
                            onBack = ::back,
                            onOpen = navController::navigate,
                        )
                    }
                }

                composable(
                    route = Routes.POST,
                    arguments = listOf(navArgument("postId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        PostDetailScreen(
                            postId = entry.arguments?.getString("postId").orEmpty(),
                            onBack = ::back,
                            onOpen = navController::navigate,
                        )
                    }
                }

                composable(
                    route = Routes.USER,
                    arguments = listOf(navArgument("userId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        UserPageScreen(
                            userId = entry.arguments?.getString("userId").orEmpty(),
                            onBack = ::back,
                            onOpen = navController::navigate,
                        )
                    }
                }

                composable(
                    route = Routes.EVENT,
                    arguments = listOf(navArgument("eventId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        EventDetailScreen(
                            eventId = entry.arguments?.getString("eventId").orEmpty(),
                            onBack = ::back,
                        )
                    }
                }

                composable(
                    route = Routes.RECORD_DETAIL,
                    arguments = listOf(navArgument("recordId") { type = NavType.StringType }),
                ) { entry ->
                    Page {
                        RecordDetailScreen(
                            recordId = entry.arguments?.getString("recordId").orEmpty(),
                            onBack = ::back,
                            onMeasure = { navController.navigate(Routes.measure(it)) },
                            onFlow = { navController.navigate(Routes.flow(it)) },
                            // 去试穿也要先上传衣服照片
                            onTryOn = { id ->
                                navController.navigate(
                                    Routes.garmentPhotos(FlowModule.TRYON, sourceId = id, keepGarment = true),
                                )
                            },
                        )
                    }
                }

                composable(Routes.ACCOUNT) {
                    Page {
                        AccountScreen(
                            onBack = ::back,
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }
                }

                composable(Routes.PROFILE) {
                    Page { ProfileScreen(onBack = ::back) }
                }

                composable(Routes.FOLLOWING) {
                    Page {
                        FollowingScreen(onBack = ::back, onOpen = navController::navigate)
                    }
                }

                composable(Routes.RECORDS) {
                    Page {
                        RecordsScreen(
                            onBack = ::back,
                            onOpen = { navController.navigate(Routes.recordDetail(it)) },
                            onCreate = { navController.navigate(Routes.measure()) },
                        )
                    }
                }

                composable(Routes.SETTINGS) {
                    Page { SettingsScreen(onBack = ::back) }
                }

                composable(Routes.AGENT) {
                    Page {
                        AgentScreen(
                            onClose = ::back,
                            onOpen = ::openFromGuide,
                            onOpenRoute = navController::navigate,
                        )
                    }
                }
            }

            // 提示条盖在最上层，标签页面和详情页都能用
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    }
}

/** 详情页的不透明底色。页面滑动时不会透出下面的页面。 */
@Composable
private fun Page(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) { content() }
}

/**
 * 底部的两个标签页（首页、我的），中间是「制衣」圆按钮和它的菜单，连同底部导航栏。
 * 「使用向导」已收进「我的」页的入口里，不再放悬浮按钮。
 */
@Composable
private fun MainTabsScreen(
    pendingTab: String?,
    onTabConsumed: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tabController = rememberNavController()
    val currentEntry by tabController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route

    LaunchedEffect(pendingTab) {
        val target = pendingTab ?: return@LaunchedEffect
        tabController.navigateTopLevel(target)
        onTabConsumed()
    }

    // 加号菜单：点了哪个入口、这个模块有没有没聊完的对话。有的话先问是接着聊还是重新开始
    val plusVm: PlusMenuViewModel = appViewModel { PlusMenuViewModel(it) }
    val records by plusVm.records.collectAsStateWithLifecycle()
    val flowSettings by plusVm.settings.collectAsStateWithLifecycle(initialValue = com.eth3rain.customtailoring.data.local.AppSettings())
    var demoEnabled by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    // 记下正在问的是哪个模块；用户选完或者取消后清掉
    var asking by rememberSaveable { mutableStateOf<FlowModule?>(null) }
    val askedModule = asking
    val pending = askedModule?.let { module -> remember(records, module) { unfinishedConversation(records, module) } }

    // 从头开始之后去哪一页，由加号菜单的状态机决定：收起菜单和询问，打开那一页
    LaunchedEffect(plusVm) {
        plusVm.opened.collect { route ->
            asking = null
            menuOpen = false
            onOpenDetail(route)
        }
    }

    fun pick(module: FlowModule) {
        if (demoEnabled && !flowSettings.useHumanet) {
            menuOpen = false
            onOpenDetail(Routes.demo(module))
            return
        }
        if (unfinishedConversation(records, module) != null) asking = module else plusVm.start(module)
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // 不用 Material3 的 NavigationBar：它固定有 80dp 高，这里要的是 bilibili 底栏那样的 62dp（图标 + 文字）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            // 横屏时导航按键或圆角屏幕的边缘在左边、右边
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                            // 手势导航时底栏一直铺到屏幕底（bilibili、LOFTER 都这样），三键导航时让出那一条按键
                            .padding(bottom = barBottomInset())
                            // 高度按最高的一项算（至少是 62dp）。定下了高度，里面每一格才能放心地撑满它，三个图标和文字才落在同一条线上
                            .height(IntrinsicSize.Min),
                    ) {
                        // 底栏三格：小房子「首页」、中间的「制衣」圆按钮、笑脸「我的」各占三分之一；图标下面都有字，都在各自那一格的正中
                        topLevelDestinations.forEachIndexed { index, destination ->
                            if (index > 0) PlusSlot { menuOpen = true }
                            BarTab(
                                label = destination.label,
                                icon = destination.icon,
                                dot = destination.dot,
                                selected = currentRoute == destination.route,
                                onClick = { tabController.navigateTopLevel(destination.route) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            // 状态栏那一条不在这里统一留白，交给各个标签页自己处理：首页的粉紫顶栏和「我的」的平整底色都要铺到状态栏后面。
            val layoutDirection = LocalLayoutDirection.current
            NavHost(
                navController = tabController,
                startDestination = Routes.COMMUNITY,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                        bottom = innerPadding.calculateBottomPadding(),
                    ),
                enterTransition = { tabFadeIn() },
                exitTransition = { tabFadeOut() },
                popEnterTransition = { tabFadeIn() },
                popExitTransition = { tabFadeOut() },
                predictivePopEnterTransition = { tabFadeIn() },
                predictivePopExitTransition = { tabFadeOut() },
            ) {
                composable(Routes.COMMUNITY) {
                    CommunityScreen(onOpen = onOpenDetail, onStartModule = ::pick)
                }
                composable(Routes.ME) {
                    MeScreen(onOpen = onOpenDetail)
                }
            }

            // 加号菜单开着的时候，返回键先收起菜单。这一句必须写在上面这个 NavHost 的后面：
            // 同时有多个 BackHandler 时，组合得晚的那个先接到返回键；而 Scaffold 的内容（包括这个 NavHost）
            // 是在布局时才组合的，所以写在 Scaffold 外面的 PlusMenu 里的 BackHandler 排在它前面，接不到返回键——
            // 在「我的」上菜单没收起，底下反倒退回了「首页」（2026-12-12 出过）。
            BackHandler(enabled = menuOpen) { menuOpen = false }
        }

        // 加号菜单盖在整个标签页和底部导航栏上面
        PlusMenu(
            visible = menuOpen,
            onDismiss = { menuOpen = false },
            onPick = { pick(it.flow) },
            demoEnabled = demoEnabled && !flowSettings.useHumanet,
            humanet = flowSettings.useHumanet,
            onDemoChange = { demoEnabled = it },
        )
        if (askedModule != null && pending != null) {
            ResumeDialog(
                unfinished = pending,
                module = askedModule,
                onResume = {
                    asking = null
                    menuOpen = false
                    onOpenDetail(Routes.flow(pending.id))
                },
                onRestart = {
                    asking = null
                    plusVm.start(askedModule)
                },
                onCancel = { asking = null },
            )
        }
    }
}

/**
 * 底部导航栏中间那一格「制衣」：点它打开制作菜单（量体、试穿、制版）。
 *
 * 这里写 `fillMaxHeight()` 是安全的，前提是外面那一行用 `height(IntrinsicSize.Min)` 定了高度：
 * Scaffold 给底部栏的高度上限是整个屏幕那么高，如果那一行自己不定高度，撑满高度的子项会连白底的导航栏一起长到整屏，把页面全盖住
 * （2026-12-12 出过这个错）。现在那一行的高度等于最高的一项（至少是 62dp），这一格撑满它，图标和文字整体由 `Box` 竖直居中，
 * 和两边标签页的图标、文字保持同一基线。
 */
@Composable
private fun RowScope.PlusSlot(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            // 读屏软件要知道这一格是干什么的
            .semantics { contentDescription = "制衣入口：量体、试穿和制版" },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PlusKey(pressed = source)
            Text(
                text = "制衣",
                color = MakeLabelColor,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                letterSpacing = 0.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
