package com.eth3rain.customtailoring.ui.plus

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.sourcesFor
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BAR_HEIGHT
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.components.MascotPose
import com.eth3rain.customtailoring.ui.components.barBottomInset
import com.eth3rain.customtailoring.ui.components.displayName
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** 底部导航栏中间的加号菜单里的三个入口，各对应一个模块（[FlowModule]）。量体是最有特色的一个，在菜单里占满最上面一行。 */
enum class PlusModule(val label: String, val flow: FlowModule, val pose: MascotPose) {
    MEASURE("量体", FlowModule.MEASURE, MascotPose.MEASURE),
    TRYON("试穿", FlowModule.TRYON, MascotPose.TRYON),
    PATTERN("制版", FlowModule.PATTERN, MascotPose.PATTERN),
}

/** 这个模块从头开始时去的第一页：量体从拍照开始；制版、试穿都先选一个体型。 */
fun routeToStart(module: FlowModule): String = when (module) {
    FlowModule.MEASURE -> Routes.measure()
    FlowModule.PATTERN, FlowModule.TRYON -> Routes.pick(module)
}

/**
 * 制版、试穿要用的体型：能用的恰好一个时直接拿它开对话，不用再选；
 * 没有或者有多个时为空，先进选择页（一个都没有时选择页显示空状态）。
 */
fun onlyCandidate(records: List<TailoringRecord>, module: FlowModule): TailoringRecord? = records.sourcesFor(module).singleOrNull()

/**
 * 加号菜单要用的数据。点了入口之后去哪一页由这里决定：这个模块有没聊完的对话时，页面先问用户是接着聊还是重新开始
 * （见 [unfinishedConversation]）；不接着聊就调 [start]。
 */
class PlusMenuViewModel(private val container: AppContainer) : ViewModel() {
    val settings = container.settings.settings
    val records: StateFlow<List<TailoringRecord>> = container.records.records

    /** 要打开的页面，交给标签页去导航。 */
    private val _opened = Channel<String>(Channel.BUFFERED)
    val opened: Flow<String> = _opened.receiveAsFlow()

    init {
        viewModelScope.launch { container.records.ensureLoaded() }
    }

    /**
     * 开始这个模块的新对话。量体从拍照开始；制版、试穿能用的体型恰好一个时直接开出来用它，
     * 有多个或者一个都没有时先进选择页。
     */
    fun start(module: FlowModule) {
        viewModelScope.launch {
            container.records.ensureLoaded()
            container.profile.ensureLoaded()
            val only = onlyCandidate(container.records.records.value, module)?.id
            val started = only?.let { container.records.startModule(module, it, container.profile.current()) }
            _opened.send(if (started != null) Routes.flow(started.id) else routeToStart(module))
        }
    }
}

/** 菜单底下那个「×」的圆底多大。比底栏的内容区小一点，居中之后上下各露出一条。 */
private val CLOSE_SIZE = 48.dp

/** 胶囊按钮离屏幕两边的距离、之间隔多少、多高，以及它离底部导航栏顶上沿多远。 */
private val PILL_MARGIN = 20.dp
private val PILL_GAP = 16.dp
private val PILL_HEIGHT = 88.dp
private val PILL_ABOVE_BAR = 12.dp

/**
 * 点了加号之后盖住整屏的菜单（参考 LOFTER 的加号菜单）：一层面板盖住整个屏幕和底部导航栏，
 * 底下是两行大胶囊按钮——「量体」占满第一行，「试穿」「制版」并排在第二行；原来加号的位置换成一个「×」。
 * 点「×」或者点空白处收起。出现和消失都是交叉淡入淡出，按钮在原位淡入，不滑动。
 * 点一个按钮是 [onPick]，菜单自己不决定去哪一页。
 *
 * 返回键不在这里处理，在 `MainScreen.kt` 里标签页 `NavHost` 的后面（那里的注释写了原因）：
 * 这个菜单画在 `Scaffold` 外面，写在这里的 `BackHandler` 接不到返回键。
 */
@Composable
fun PlusMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    onPick: (PlusModule) -> Unit,
    demoEnabled: Boolean,
    humanet: Boolean = false,
    onDemoChange: (Boolean) -> Unit,
) {
    // 两处都用全名调用，免得外面套着 Column / Row 时被解析成它们专用的重载
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = fadeIn(Motion.change()),
        exit = fadeOut(Motion.change()),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // 点空白处收起
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        ) {
            // 按钮比面板晚一点淡入
            androidx.compose.animation.AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(durationMillis = 240, delayMillis = 60, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(durationMillis = 120)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        // 按钮排在底部导航栏的上面。底栏底下给系统导航让出的位置，和底栏自己用的是同一个数（见 barBottomInset）
                        .padding(
                            start = PILL_MARGIN,
                            top = 0.dp,
                            end = PILL_MARGIN,
                            bottom = barBottomInset() + BAR_HEIGHT + PILL_ABOVE_BAR,
                        ),
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .toggleable(enabled = !humanet, value = demoEnabled, role = Role.Switch, onValueChange = onDemoChange)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (humanet) "Humanet 真实量体" else "固定演示", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (humanet) "如需固定演示，请先在设置关闭真实量体" else if (demoEnabled) "使用固定样例对话，无需上传照片" else "开启后，三个板块均使用演示数据",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            enabled = !humanet,
                            checked = demoEnabled,
                            onCheckedChange = onDemoChange,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    Spacer(Modifier.height(PILL_GAP))
                    PlusPill(
                        module = PlusModule.MEASURE,
                        colour = MaterialTheme.colorScheme.primary,
                        // 量体是主角：占满一行，带一句说明
                        note = if (demoEnabled) "确认示例资料，查看三维人体" else "上传全身照，AI 量出你的身体数据",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onPick(PlusModule.MEASURE) },
                    )
                    Spacer(Modifier.height(PILL_GAP))
                    Row(horizontalArrangement = Arrangement.spacedBy(PILL_GAP)) {
                        PlusPill(
                            module = PlusModule.TRYON,
                            colour = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                            onClick = { onPick(PlusModule.TRYON) },
                        )
                        PlusPill(
                            module = PlusModule.PATTERN,
                            colour = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                            onClick = { onPick(PlusModule.PATTERN) },
                        )
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(durationMillis = 240, delayMillis = 60, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(durationMillis = 120)),
                // 「×」在原来加号的位置：底栏内容区的正中间
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = barBottomInset() + (BAR_HEIGHT - CLOSE_SIZE) / 2),
            ) {
                CloseKey(onClick = onDismiss)
            }
        }
    }
}

/**
 * 点了一个入口，但这个模块有一段对话还没聊完时的询问：接着聊完，还是重新开始。
 * 说的是这段对话还差什么结果（还没量完、还没出版型、还没保存），不提停在哪一步。
 * 重新开始是什么，按 [module] 说：量体是重新拍照，制版、试穿是重选一个体型。
 * 点对话框外面是 [onCancel]，什么都不做，回到菜单。
 */
@Composable
fun ResumeDialog(
    unfinished: TailoringRecord,
    module: FlowModule,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onCancel: () -> Unit,
) {
    val restart = when (module) {
        FlowModule.MEASURE -> "重新开始会从拍照量体来一遍，"
        FlowModule.PATTERN, FlowModule.TRYON -> "重新开始会重选一个体型，"
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("有一段对话还没聊完") },
        text = {
            Text(
                "「${unfinished.displayName()}」${module.unfinishedText}。要接着聊完，还是重新开始？\n" +
                    "${restart}这段对话留在「我的 → 我的记录」里。",
            )
        },
        confirmButton = { TextButton(onClick = onResume) { Text("继续对话") } },
        dismissButton = { TextButton(onClick = onRestart) { Text("重新开始") } },
    )
}

/**
 * 胶囊从左往右变浅多少：右端仍要放得下白色的字，不能浅到接近白色。
 * 主题色降了饱和度之后离白色更近了，同样的幅度会浅得更多，所以浅得比以前少（2026-12-13 从 0.35 改成 0.25，右端白字的对比度还在 3 : 1 以上）。
 */
private const val PILL_LIFT = 0.25f
private const val PILL_LIFT_DARKENED = 0.2f

/**
 * 菜单里的一个大胶囊：从 [colour] 横向渐变到浅色，吉祥物和白色标题，按下时缩一点。
 * 有 [note] 时写在名字下面一行，吉祥物和文字整组居中，不往渐变浅的那头偏。
 */
@Composable
private fun PlusPill(
    module: PlusModule,
    colour: Color,
    modifier: Modifier = Modifier,
    note: String? = null,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    // 上面的字是白的，底色要够深：主题色太浅时（暗色主题、跟随壁纸取色）压暗一些
    val light = colour.luminance() >= 0.25f
    val base = if (light) lerp(colour, Color.Black, 0.45f) else colour
    // 压暗过的底色本来就偏灰，再往白变浅，字就看不清了，所以浅得少一些
    val lift = if (light) PILL_LIFT_DARKENED else PILL_LIFT
    val brush = Brush.horizontalGradient(listOf(base, lerp(base, Color.White, lift)))
    Row(
        modifier
            .height(PILL_HEIGHT)
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(CircleShape)
            .background(brush)
            .clickable(interactionSource = source, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (module == PlusModule.MEASURE) {
            Mascot(module.pose, 76.dp)
        } else {
            // 两个半宽入口优先留出标题所需的宽度。
            Box(Modifier.weight(1f, fill = false)) {
                Mascot(module.pose, 64.dp)
            }
        }
        Spacer(Modifier.width(6.dp))
        Column {
            Text(module.label, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
            if (note != null) {
                // 字放大或者屏幕窄的时候放不下就省略
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 菜单底下那个「×」：浅色的圆底，深色的叉，和原来的加号在同一位置。 */
@Composable
private fun CloseKey(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(CLOSE_SIZE)
            .pressScale(source, Motion.BUTTON_PRESSED)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(interactionSource = source, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Close, contentDescription = "收起", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
    }
}
