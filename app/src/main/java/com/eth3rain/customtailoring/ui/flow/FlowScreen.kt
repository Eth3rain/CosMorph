package com.eth3rain.customtailoring.ui.flow

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.export.ExportFormat
import com.eth3rain.customtailoring.flow.FixedDemo
import com.eth3rain.customtailoring.ui.ModelIdentitySheet
import com.eth3rain.customtailoring.ui.ModelIdentityViewModel
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.components.MascotPose
import com.eth3rain.customtailoring.ui.components.BrandButton
import com.eth3rain.customtailoring.ui.components.CHAT_AVATAR
import com.eth3rain.customtailoring.ui.components.ChatBubble
import com.eth3rain.customtailoring.ui.components.ChatHeader
import com.eth3rain.customtailoring.ui.components.ChatInputBar
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.ChatRoundKey
import com.eth3rain.customtailoring.ui.components.ChatSuggestionChip
import com.eth3rain.customtailoring.ui.components.Doodles
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.ModelRow
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import com.eth3rain.customtailoring.ui.components.UserRow
import com.eth3rain.customtailoring.ui.components.WheelSheet
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import com.eth3rain.customtailoring.ui.community.PageInk
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.util.WheelNumber

/**
 * 对话流程页，版式和首页是一套：顶栏是粉紫渐变（返回、居中的模块名、右边的大模型头像），环节做在渐变上的一枚分段胶囊里；
 * 模型的话是白色的圆角卡片、带着模型的头像和名字，用户的话是粉紫渐变的气泡、带着自己的头像；回复下面的数据卡是白色的圆角卡片；
 * 最底下是圆角的输入条。
 * 新的记录一次只做一个模块（量体、制版、试穿，见 [FlowModule]）：标题是模块名，顶部的阶段条只列这个模块的环节，
 * 做完后输入栏上面出现「去试穿」。拆开之前的记录没有模块，一段对话从资料走到保存。
 * 中间是对话，底部可以发文字、发图片。要进入下一环节，用户自己说「下一步」，或者点模型给的快捷回复。
 * 回复下面的数据卡在 [FlowCards] 里；制版数据卡和展开图在 [PatternCard]。
 * [onSketch] 打开勾勒页：用户自己画个大概，再由大模型按图和文字来制版。
 * [onOpenRoute] 打开另一个页面：点「去试穿」时，先去上传试穿的衣服照片，传好后再开新的试穿对话。
 */
@Composable
fun FlowScreen(
    recordId: String?,
    demoEntry: FlowModule = FlowModule.MEASURE,
    onDemoNext: (FlowModule) -> Unit = {},
    onBack: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onSketch: () -> Unit = {},
    onOpenRoute: (String) -> Unit = {},
) {
    val demoChat = recordId == null
    val vm: FlowViewModel = appViewModel(key = if (demoChat) "demo/${demoEntry.name}" else "flow/$recordId") { FlowViewModel(it, recordId, demoEntry) }
    val state by vm.state.collectAsStateWithLifecycle()
    state.attachment?.let { batch ->
        AlertDialog(
            onDismissRequest = vm::dismissAttachment,
            title = { Text(when {
                batch.importing -> "正在处理照片…"
                batch.reviewing -> GARMENT_PROGRESS
                batch.error != null -> "照片导入失败"
                batch.photoProblems.isNotEmpty() -> "请移除未通过审核的照片"
                batch.reviewError != null -> "服装审核未完成"
                else -> "发送剩余照片？"
            }) },
            text = {
                if (batch.locked) CircularProgressIndicator()
                else Column(Modifier.verticalScroll(rememberScrollState())) {
                    (batch.error ?: batch.reviewError)?.let { Text(it) }
                    PhotoGrid(batch.photoPaths, onRemove = vm::removeAttachment, problems = batch.photoProblems)
                    if (batch.reviewErrorAction != null) {
                        TextButton(onClick = onOpenSettings) { Text("设置量体服务地址") }
                    }
                }
            },
            confirmButton = {
                if (!batch.locked && batch.photoPaths.isNotEmpty() && batch.photoProblems.isEmpty()) {
                    TextButton(onClick = vm::retryAttachment) {
                        Text(if (batch.reviewError != null) "重试" else "发送")
                    }
                }
            },
            dismissButton = {
                if (!batch.locked) TextButton(onClick = vm::dismissAttachment) { Text("取消") }
            },
        )
    }
    // 大模型的头像和名字（设置里的「模型头像与名字」）
    val identityVm: ModelIdentityViewModel = appViewModel(key = "modelIdentity") { ModelIdentityViewModel(it) }
    val identity by identityVm.settings.collectAsStateWithLifecycle()
    var showIdentity by rememberSaveable { mutableStateOf(false) }
    // 数据卡上点了哪个数字：不为空时下面弹出滚轮面板（见 [WheelSheet]）。面板挂在页面上，不挂在对话列表的某一条里
    var tuning by remember { mutableStateOf<WheelNumber?>(null) }

    LaunchedEffect(vm) {
        vm.nextModule.collect { next ->
            onOpenRoute(Routes.garmentPhotos(next, sourceId = recordId, keepGarment = true))
        }
    }

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4),
    ) { uris -> vm.addFromUris(uris) }

    val onPickImage = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // 保存卡上的四个按钮各用一个启动器：系统「保存到」能选的文件类型在创建启动器时就定下来
    val exporters = ExportFormat.entries.associateWith { format ->
        rememberExporter(format, onCreated = { uri, name -> vm.export(format, uri, name) }, fileName = { vm.suggestedFileName(format) })
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addFromCapture(target) else vm.discardCapture(target)
        }
    }

    PageInk {
        Column(
            Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            // 记录读完之前不写标题：它是模块名，读错了再改会闪一下
            ChatHeader(
                title = when {
                    demoChat -> "${demoEntry.label}演示"
                    state.loaded -> state.module?.label ?: "量体制版"
                    else -> ""
                },
                avatarPath = identity.modelAvatar,
                onBack = onBack,
                onOpenIdentity = { showIdentity = true },
                // 阶段条只列这个模块的环节；拆开之前的整段对话列全部
                below = {
                    if (state.loaded && !state.missing) {
                        val stages = if (demoChat) demoEntry.stages.filterNot { it == FlowStage.DONE }
                            else state.module?.stages ?: FlowStage.entries
                        StageCapsule(stage = state.stage, stages = stages, demoChat = demoChat)
                    }
                },
            )

            when {
                !state.loaded -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.missing -> EmptyState(
                    icon = Icons.Outlined.SmartToy,
                    title = "记录不存在",
                    subtitle = "它可能已经被删除",
                    modifier = Modifier.fillMaxWidth(),
                    actionLabel = "返回",
                    onAction = onBack,
                )

                else -> {
                    val reason = state.unavailableReason
                    if (reason != null) {
                        ErrorNotice(
                            text = "$reason，暂时不能开始对话。可以填写量体服务地址，或者打开演示模式。",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            actionLabel = state.unavailableAction?.let(::actionLabel),
                            onAction = { fixAction(state.unavailableAction, onOpenSettings) },
                        )
                    } else if (!demoChat && state.gatewayKind != null) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EngineBadge(state.gatewayKind!!)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    state.usedDemo -> "当前是内置的演示对话"
                                    state.gatewayKind == EngineKind.SAMPLE -> "固定流程 · 结果来自内置的后端样例"
                                    else -> "回答由量体服务生成"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Conversation(
                        state = state,
                        demo = vm.fixedDemo,
                        modelName = identity.modelName,
                        modelAvatar = identity.modelAvatar,
                        modifier = Modifier.weight(1f),
                        onSuggestion = vm::send,
                        onRetry = vm::retry,
                        onSaveProfile = vm::saveProfile,
                        onPickImage = onPickImage,
                        onSketch = onSketch,
                        onTune = { tuning = it },
                        onExport = { format -> exporters[format]?.invoke() },
                    )

                    if (demoChat) {
                        val chat = requireNotNull(vm.fixedChat)
                        val finished = chat.finished(state.toFlowState())
                        val next = chat.nextModule
                        if (finished && next != null) {
                            FinishedBar(demoEntry, starting = false, demoNext = next) { onDemoNext(next) }
                        }
                        DemoChatActions(state, finished, next == null, vm::send, { onDemoNext(demoEntry) }, onBack)
                        return@Column
                    }

                    // 量体、制版一出来就做完了：输入栏上面给出接着做的按钮（都是去试穿）。试穿要说「下一步」才到保存，由模型带着走
                    val finished = remember(state.module, state.measurements, state.pattern) {
                        state.module?.takeIf { it != FlowModule.TRYON && it.isFinished(state.toFlowState()) }
                    }
                    if (finished != null) {
                        FinishedBar(module = finished, starting = state.startingNext, demoNext = state.followUp.takeIf { state.measurements?.fromHumanet == true }, onGo = vm::goToNextModule)
                    }

                    // 定衣服的两种方式（发参考图、自己勾勒）出现在制版，也出现在试穿还没有衣服的时候；
                    // 版型是后端直接给的时款式改不了，不给这个入口
                    val choosingGarment = state.stage == FlowStage.PATTERN ||
                        (state.module == FlowModule.TRYON && state.stage == FlowStage.TRYON && state.pattern == null)

                    ChatInputBar(
                        value = state.input,
                        onValueChange = vm::setInput,
                        onSend = { vm.send(state.input) },
                        enabled = !state.busy,
                        placeholder = "说说你的想法",
                        leading = {
                            AttachMenu(
                                enabled = !state.busy,
                                showSketch = choosingGarment && state.pattern?.artifacts == null,
                                onPick = onPickImage,
                                onSketch = onSketch,
                                onCapture = {
                                    val target = vm.newCaptureTarget()
                                    pendingCapture = target
                                    camera.launch(target.uri)
                                },
                            )
                        },
                    )
                }
            }
        }
    }

    if (showIdentity) {
        ModelIdentitySheet(onDismiss = { showIdentity = false })
    }

    // 调好了就把那句「肩宽改为 43 厘米」当作用户说的话发出去，卡片随模型的回复更新。没调过数就只是关掉，不去打扰模型
    tuning?.let { number ->
        WheelSheet(
            number = number,
            onDismiss = { tuning = null },
            onPick = { index -> if (index != number.index) vm.send(number.sentence(index)) },
        )
    }
}

/**
 * 输入栏左边的附件按钮（涂鸦的加号）。相册、拍照和自己勾勒收在一个菜单里，把宽度留给输入框。
 * 勾勒是定衣服的一种方式，只在制版、以及试穿还没有衣服时显示。
 */
@Composable
private fun AttachMenu(enabled: Boolean, showSketch: Boolean, onPick: () -> Unit, onCapture: () -> Unit, onSketch: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ChatRoundKey(icon = Doodles.plus, enabled = enabled, onClick = { open = true }, contentDescription = "添加图片")
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("从相册选图") },
                leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                onClick = {
                    open = false
                    onPick()
                },
            )
            DropdownMenuItem(
                text = { Text("拍照") },
                leadingIcon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
                onClick = {
                    open = false
                    onCapture()
                },
            )
            if (showSketch) {
                DropdownMenuItem(
                    text = { Text("自己勾勒") },
                    leadingIcon = { Icon(Icons.Outlined.Draw, contentDescription = null) },
                    onClick = {
                        open = false
                        onSketch()
                    },
                )
            }
        }
    }
}

/**
 * 量体、制版做完后，输入栏上面的一条：白色的圆角卡片，写着结果已经存下来了，右边是渐变的「去试穿」。
 * [starting] 是正在开出下一段对话。
 */
@Composable
private fun FinishedBar(module: FlowModule, starting: Boolean, demoNext: FlowModule? = null, onGo: () -> Unit) {
    val measuring = module == FlowModule.MEASURE
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            if (config.screenWidthDp >= 360 * config.fontScale) {
                Mascot(MascotPose.CHEER, 44.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (demoNext != null) "${module.label}完成，是否要${demoNext.label}？"
                    else if (measuring) "量体完成，已存为体型" else "版型已保存",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (demoNext != null) "将在新对话中开始"
                    else if (measuring) "以后制版和试穿都能反复用" else "制版数据在上方，可以导出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            BrandButton(text = (demoNext ?: module.next)?.let { "去${it.label}" } ?: "", onClick = onGo, enabled = !starting, busy = starting)
        }
    }
}

/**
 * 系统的「保存到」：返回的是用户选的位置，对话框里预先填的名字由 [fileName] 给出（没有可存的数据时是 null，不弹对话框）。
 * 用户可能过一会儿才点保存，所以把弹出去的那个名字记下来，连同位置一起交给 [onCreated]。
 */
@Composable
private fun rememberExporter(format: ExportFormat, onCreated: (Uri, String) -> Unit, fileName: () -> String?): () -> Unit {
    var launchedName by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
        if (uri != null) onCreated(uri, launchedName)
    }
    return {
        fileName()?.let { name ->
            launchedName = name
            launcher.launch(name)
        }
    }
}

/** 对话列表。进入页面时滚到最后一条；用户发了消息也滚到最后一条，看得到模型的回复。 */
@Composable
private fun Conversation(
    state: FlowUiState,
    demo: FixedDemo?,
    modelName: String,
    modelAvatar: String?,
    modifier: Modifier = Modifier,
    onSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
    onSaveProfile: () -> Unit,
    onPickImage: () -> Unit,
    onSketch: () -> Unit,
    /** 点了数据卡上的一个数字：打开滚轮。 */
    onTune: (WheelNumber) -> Unit,
    onExport: (ExportFormat) -> Unit,
) {
    val listState = rememberLazyListState()
    // 进入页面时滚到最后一条；之后每多一条消息也滚到最后一条，看得到模型的回复
    LaunchedEffect(state.messages.size, state.busy) {
        val last = state.messages.lastIndex
        if (last < 0) return@LaunchedEffect
        listState.animateScrollToItem(last)
        // 文本换行时跟随最后一个气泡。用户翻到旧消息后不抢回滚动位置。
        if (demo != null && state.busy) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.takeIf { it.index == last }?.size }
                .collect { height ->
                    if (height != null && !listState.isScrollInProgress && listState.canScrollForward) {
                        listState.scrollToItem(last)
                    }
                }
        }
    }

    // 快捷回复只显示在最后一条模型回复下面
    val lastReply = state.messages.lastOrNull { it.role == FlowRole.ASSISTANT && !it.error }?.id
    // 同一种数据卡只完整显示最后一张，之前的收成一行，免得对话被长表格撑满。
    // 旧记录里有加减按钮引出的回复（viaModule），它们不当作卡片所在：整张卡片留在原来那条回复上
    val lastMeasurements = state.messages.lastOrNull { it.card?.measurements != null && !it.viaModule }?.id
    // 制版数据卡显示的是当前最新的制版数据，只留最后给出的那一张
    val lastPattern = state.messages.lastOrNull { it.card?.pattern != null && !it.viaModule }?.id
    // 三维试穿卡挂在试穿、保存阶段最后一条说完的回复上。回复还在生成时它留在上一条回复上，三维视图不会先消失再出现
    val tryOnHost = if (state.stage == FlowStage.TRYON || state.stage == FlowStage.DONE) {
        state.messages.lastOrNull { it.role == FlowRole.ASSISTANT && !it.error && !it.streaming }?.id
    } else {
        null
    }
    // 保存卡只挂在保存环节最后一条说完的回复上，只留一张：之后在对话里继续改衣服，新的回复不会再长出第二张。
    // 模型列出过格式就用它列的；一次都没列过时给出全部四种，全部完成后总有地方可以保存。
    // 制版模块出了版型就做完了：保存卡挂在给出这一版的那条回复上，同样能导出。
    val saveHost = when {
        state.stage == FlowStage.DONE -> tryOnHost
        state.module == FlowModule.PATTERN && state.pattern != null -> lastPattern
        else -> null
    }
    val saveFormats = state.exports.ifEmpty { ExportFormat.entries.map { it.key } }
    // 试穿模块不摆制版数据卡：衣服穿在三维人体上就看得到了。试穿不依赖制版，这里不显示制版数据
    val patternCard = state.module != FlowModule.TRYON
    // 定衣服的两种方式（发参考图、自己勾勒）挂在制版阶段、以及试穿还没有衣服时最后一条回复上
    val choosing = state.stage == FlowStage.PATTERN || (state.stage == FlowStage.TRYON && state.pattern == null)
    // 资料卡在资料阶段固定挂在最后一条回复下面（模型没给资料卡时也能直接填写），之后只留最后给出的那张
    val lastProfile = if (state.stage == FlowStage.INFO) {
        lastReply
    } else {
        state.messages.lastOrNull { it.card?.profile != null && !it.viaModule }?.id
    }

    val context = CardContext(
        profile = state.profile,
        userProfile = state.userProfile,
        profileEditable = state.stage == FlowStage.INFO,
        // 模型在回话时先不能调：数还在变，等它说完再调
        measureEditable = state.measurements?.fromHumanet != true && state.stage == FlowStage.MEASURE && !state.busy,
        onSuggestion = onSuggestion,
        onRetry = onRetry,
        onSaveProfile = onSaveProfile,
        patternEditable = state.stage == FlowStage.PATTERN,
        // 制版这一步和试穿这一步都能改衣服上的数
        sizeEditable = (state.stage == FlowStage.PATTERN || state.stage == FlowStage.TRYON) && !state.busy,
        onPickImage = onPickImage,
        onSketch = onSketch,
        onTune = onTune,
        onExport = onExport,
        exporting = state.exporting,
        exportNotice = state.exportNotice,
        exportFailed = state.exportFailed,
    )

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
            // 模型连着说几句时，只有第一句上面写名字
            val firstOfRun = index == 0 || state.messages[index - 1].role != FlowRole.ASSISTANT
            MessageItem(
                message = message,
                modelName = modelName,
                modelAvatar = modelAvatar,
                showName = firstOfRun,
                userAvatar = state.userProfile.avatarPath,
                userName = state.userProfile.displayName,
                demo = demo,
                withSuggestions = demo == null && !state.busy && message.id == lastReply,
                // 完整显示的卡片上是当前最新的数据
                profileModule = state.profile.takeIf { message.id == lastProfile && message.role == FlowRole.ASSISTANT },
                measureModule = state.measurements.takeIf { message.id == lastMeasurements },
                patternModule = state.pattern.takeIf { message.id == lastPattern && message.role == FlowRole.ASSISTANT && patternCard },
                patternActions = choosing && message.id == lastReply,
                patternCard = patternCard,
                body = state.measurements,
                tryOn = state.pattern.takeIf { message.id == tryOnHost },
                save = saveFormats.takeIf { message.id == saveHost && message.role == FlowRole.ASSISTANT },
                context = context,
            )
        }
    }
}

@Composable
private fun MessageItem(
    message: FlowMessage,
    demo: FixedDemo?,
    modelName: String,
    modelAvatar: String?,
    /** 模型连着说的几句里，是不是第一句（名字只写在它上面）。 */
    showName: Boolean,
    userAvatar: String?,
    userName: String,
    withSuggestions: Boolean,
    /** 该完整显示资料卡的那条回复拿到当前的资料，其它回复拿到 null。 */
    profileModule: FlowProfile?,
    /** 该完整显示量体数据卡的那条回复拿到当前的量体数据，其它回复拿到 null。 */
    measureModule: BodyMeasurements?,
    /** 该完整显示制版数据卡的那条回复拿到当前的制版数据，其它回复拿到 null。 */
    patternModule: FlowPattern?,
    /** 在这条回复上给出定衣服的两种方式。 */
    patternActions: Boolean,
    /** 这段对话里摆不摆制版数据卡（试穿模块不摆）。 */
    patternCard: Boolean,
    /** 当前的量体数据，画展开图和三维试穿用。 */
    body: BodyMeasurements?,
    /** 该挂三维试穿卡的那条回复拿到当前的制版数据，其它回复拿到 null。 */
    tryOn: FlowPattern?,
    /** 该挂保存卡的那条回复拿到可以保存的格式，其它回复拿到 null。 */
    save: List<String>?,
    context: CardContext,
) {
    when (message.role) {
        FlowRole.NOTICE -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                message.text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        FlowRole.USER -> UserRow(avatarPath = userAvatar, name = userName) {
            if (message.text.isNotBlank()) ChatBubble(text = message.text, fromUser = true)
            if (message.imagePaths.isNotEmpty()) {
                PhotoGrid(message.imagePaths)
            }
        }

        FlowRole.ASSISTANT -> Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hasText = message.text.isNotBlank() || message.streaming || message.error
            if (hasText) {
                ModelRow(avatarPath = modelAvatar, name = modelName, showName = showName) {
                    if (message.text.isNotBlank() || message.streaming) {
                        ChatBubble(
                            text = message.text,
                            fromUser = false,
                            streaming = message.streaming,
                            error = message.error,
                        )
                    }
                    if (message.error) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = context.onRetry) { Text("重试") }
                    }
                }
            }
            val card = message.card
            if (demo != null) {
                // 演示卡片跟随原回复，追问或进入下一阶段后仍可往上翻看。
                if (!message.streaming && !message.error && card != null) DemoReplyCard(demo, card)
                return@Column
            }
            // 卡里的格式列表不算内容：保存卡只挂在保存环节的最后一条回复上（[save]）
            val hasCard = card != null && (card.profile != null || card.measurements != null || (patternCard && card.pattern != null))
            val hasActions = patternActions && patternModule == null
            if (!message.streaming && !message.error && (hasCard || profileModule != null || patternModule != null || tryOn != null || save != null || hasActions)) {
                // 数据卡比气泡宽（三维人体、规格表），所以不缩进到头像后面，铺满一行
                FlowCardView(
                    card = card ?: FlowCard(),
                    profile = profileModule,
                    measurements = measureModule,
                    pattern = patternModule,
                    patternCard = patternCard,
                    body = body,
                    tryOn = tryOn,
                    save = save,
                    patternActions = patternActions,
                    // 旧记录里由加减按钮引出的回复（viaModule）不提示「最新结果在下方」：整张卡片就在它上面
                    collapsed = !message.viaModule,
                    context = context,
                )
            }
            if (withSuggestions && message.suggestions.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        // 和气泡的左边对齐（让出头像那一列）
                        .padding(start = CHAT_AVATAR + 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    message.suggestions.forEach { suggestion ->
                        ChatSuggestionChip(suggestion, onClick = { context.onSuggestion(suggestion) })
                    }
                }
            }
        }
    }
}

/**
 * 顶部的环节：资料 · 量体 · 制版 · 试穿 · 保存，做在顶栏渐变上的一枚分段胶囊里。[stages] 是这段对话会走的环节，只做某个模块的对话只列它自己的。
 * 走到的那一环是粉紫渐变；走过的前面带一个勾；还没到的字淡一些。
 */
@Composable
private fun StageCapsule(stage: FlowStage, stages: List<FlowStage>, demoChat: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    // 亮色主题的渐变浅，轨道用半透明的白；暗色主题的渐变深，换成半透明的黑
    val dark = scheme.background.luminance() < 0.5f
    val ink = scheme.onBackground
    val brush = brandBrush(saturated = true)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(CircleShape)
            .background(if (dark) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.55f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        stages.forEach { item ->
            val current = item == stage
            val done = item.ordinal < stage.ordinal
            Row(
                Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(CircleShape)
                    .then(if (current) Modifier.background(brush) else Modifier),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (done) {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = "已完成",
                        tint = scheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    when {
                        demoChat && item == FlowStage.DONE -> "完成"
                        else -> item.label
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        current -> onBrandColor()
                        done -> ink
                        else -> ink.copy(alpha = 0.6f)
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/** 长卡片下的快捷回复可能在屏幕外，演示时始终放在输入栏上方。 */
@Composable
private fun DemoChatActions(
    state: FlowUiState,
    finished: Boolean,
    lastModule: Boolean,
    send: (String) -> Unit,
    restart: () -> Unit,
    exit: () -> Unit,
) {
    if (finished && lastModule) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = restart, modifier = Modifier.weight(1f)) { Text("再来一次") }
            BrandButton("退出演示", onClick = exit, modifier = Modifier.weight(1f))
        }
        return
    }
    val field = rememberTextFieldState()
    fun submit(text: String) {
        if (finished || state.busy || text.isBlank()) return
        send(text)
        field.edit { replace(0, length, "") }
    }
    val suggestions = state.messages.lastOrNull()?.suggestions.orEmpty()
    if (!finished && !state.busy && suggestions.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            suggestions.forEach { suggestion -> ChatSuggestionChip(suggestion) { submit(suggestion) } }
        }
    }
    ChatInputBar(
        field = field,
        onSend = { submit(field.text.toString()) },
        enabled = !finished && !state.busy,
        placeholder = when {
            finished -> "本次对话已结束"
            state.busy -> "正在回复…"
            else -> "输入问题，或说「下一步」"
        },
    )
}
