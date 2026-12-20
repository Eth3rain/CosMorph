package com.eth3rain.customtailoring.ui.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.res.stringResource
import com.eth3rain.customtailoring.BuildConfig
import com.eth3rain.customtailoring.R
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.data.local.ThemeMode
import com.eth3rain.customtailoring.data.remote.ConnectionTester
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.ui.ModelIdentitySheet
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.ModelAvatar
import com.eth3rain.customtailoring.ui.components.ScreenTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 「测试连接」的状态。 */
sealed interface TestState {
    data object Idle : TestState
    data object Running : TestState
    data class Done(val ok: Boolean, val message: String) : TestState
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _cloudTest = MutableStateFlow<TestState>(TestState.Idle)
    val cloudTest: StateFlow<TestState> = _cloudTest.asStateFlow()

    private val _agentTest = MutableStateFlow<TestState>(TestState.Idle)
    val agentTest: StateFlow<TestState> = _agentTest.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun testCloud() {
        runTest(_cloudTest) { container.connectionTester.testCloud(settings.value.cloudBaseUrl) }
    }

    fun testAgent() {
        runTest(_agentTest) {
            container.connectionTester.testAgent(settings.value.agentBaseUrl, settings.value.agentApiKey)
        }
    }

    private fun runTest(
        target: MutableStateFlow<TestState>,
        block: suspend () -> ConnectionTester.Result,
    ) {
        target.value = TestState.Running
        viewModelScope.launch {
            target.value = when (val result = block()) {
                is ConnectionTester.Result.Ok -> TestState.Done(ok = true, message = result.message)
                is ConnectionTester.Result.Failed -> TestState.Done(ok = false, message = result.message)
            }
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm: SettingsViewModel = appViewModel { SettingsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val cloudTest by vm.cloudTest.collectAsStateWithLifecycle()
    val agentTest by vm.agentTest.collectAsStateWithLifecycle()
    var showIdentity by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(title = "设置", subtitle = "量体服务、使用向导与外观", onBack = onBack)

        // 键盘弹出来时列表跟着缩短，正在输的那一行滑得到键盘上面
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item { SettingsSection("外观") }
            item {
                SettingSwitch(
                    title = "跟随壁纸取色",
                    subtitle = "Android 12 及以上可用，关闭后使用品牌配色",
                    checked = settings.dynamicColor,
                    onCheckedChange = { value -> vm.update { it.copy(dynamicColor = value) } },
                )
            }

            item { SettingsSection("量体服务") }
            item {
                ModelIdentityRow(
                    avatarPath = settings.modelAvatar,
                    name = settings.modelName,
                    onClick = { showIdentity = true },
                )
            }
            item {
                SettingChoice(
                    title = "后端类型",
                    subtitle = "量体、制版、试穿的对话由谁来回答",
                    selected = settings.flowBackend,
                    onSelect = { backend -> vm.update { it.copy(flowBackend = backend) } },
                )
            }
            if (!settings.useHumanet && settings.flowBackend == FlowBackend.FIXED) {
                item {
                    SettingNote(
                        "固定流程不联网，也不用填服务地址。对话里的量体数据、版型和试穿图都来自内置的后端样例" +
                            "（后端一次真实的男西装任务），不随输入变化，也不能在对话里修改。",
                    )
                }
            }
            item {
                SettingSwitch(
                    title = "演示模式",
                    subtitle = "未填写量体服务地址时，用演示数据演示量体、制版和试穿",
                    checked = settings.demoMode,
                    onCheckedChange = { value -> vm.update { it.copy(demoMode = value) } },
                )
            }
            item {
                SettingField(
                    value = settings.cloudBaseUrl,
                    onValueChange = { value -> vm.update { it.copy(cloudBaseUrl = value) } },
                    label = "量体服务地址",
                    placeholder = "https://api.example.com",
                    trailing = {
                        TextButton(onClick = vm::testCloud, enabled = cloudTest != TestState.Running) { Text("测试") }
                    },
                )
            }
            item { TestResult(cloudTest, Modifier.padding(horizontal = 20.dp)) }
            item {
                SettingSwitch(
                    title = "Humanet 真实量体",
                    subtitle = "优先于后端类型和演示模式。登录后使用正侧面照片量体，用 SOMA 试穿固定样衣。",
                    checked = settings.useHumanet,
                    onCheckedChange = { value -> vm.update { it.copy(useHumanet = value) } },
                )
            }

            item { SettingsSection("使用向导") }
            item {
                SettingField(
                    value = settings.agentBaseUrl,
                    onValueChange = { value -> vm.update { it.copy(agentBaseUrl = value) } },
                    label = "向导服务地址（OpenAI 兼容）",
                    placeholder = "https://api.example.com/v1",
                )
            }
            item {
                ApiKeyField(
                    value = settings.agentApiKey,
                    onValueChange = { value -> vm.update { it.copy(agentApiKey = value) } },
                    label = "API Key",
                    placeholder = "sk-…",
                )
            }
            item {
                SettingField(
                    value = settings.agentModel,
                    onValueChange = { value -> vm.update { it.copy(agentModel = value) } },
                    label = "模型名",
                    placeholder = "由你的向导服务决定",
                    keyboardType = KeyboardType.Text,
                    trailing = {
                        TextButton(onClick = vm::testAgent, enabled = agentTest != TestState.Running) { Text("测试") }
                    },
                )
            }
            item { TestResult(agentTest, Modifier.padding(horizontal = 20.dp)) }

            item { SettingsSection("关于") }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("${stringResource(R.string.app_name)}（CosMorph）v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "隐私说明：量体和制版由云端大模型完成，照片和身体数据会发送到上面配置的量体服务；" +
                            "和向导对话时，内容会发送到你自己配置的向导服务器。" +
                            "后端类型选「固定流程」时，量体与制衣的对话不联网，照片和身体数据不会发送出去。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showIdentity) {
        ModelIdentitySheet(onDismiss = { showIdentity = false })
    }
}

/** 「模型头像与名字」：左边是现在的头像，点这一行打开换头像和名字的面板。量体、制版、试穿和使用向导的对话共用。 */
@Composable
private fun ModelIdentityRow(avatarPath: String?, name: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelAvatar(avatarPath = avatarPath, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("模型头像与名字", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(
                if (avatarPath == null) "$name · 默认头像" else name,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SettingRow(title = title, subtitle = subtitle, trailing = {
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    })
}

/**
 * 主题深浅的三个按钮（自动 / 浅色 / 深色）。应用固定用浅色了，设置里不再有这一行（2026-12-14 用户说不要暗色模式）；
 * 源码留着，以后想恢复时在「外观」里加回一行 [SettingRow] 就行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeModeSelector(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val labels = mapOf(ThemeMode.SYSTEM to "自动", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色")
    SingleChoiceSegmentedButtonRow {
        ThemeMode.entries.forEachIndexed { index, item ->
            SegmentedButton(
                selected = mode == item,
                onClick = { onChange(item) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                label = { Text(labels.getValue(item), maxLines = 1) },
            )
        }
    }
}

/** 几个选项里选一个的分段按钮，占满一行，放在标题和说明的下面（选项的名字比较长，放在右边放不下）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingChoice(title: String, subtitle: String, selected: FlowBackend, onSelect: (FlowBackend) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            FlowBackend.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = FlowBackend.entries.size),
                    label = { Text(item.label, maxLines = 1) },
                )
            }
        }
    }
}

/** 一段补充说明，跟在它解释的那个设置项后面。 */
@Composable
private fun SettingNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
}

/**
 * 绑定到设置项的文本框。输入时立即写入，但只有未聚焦时才接收外部的新值，
 * 避免异步写盘回传时把正在输入的内容冲掉。
 */
@Composable
private fun SettingField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    keyboardType: KeyboardType = KeyboardType.Uri,
    trailing: (@Composable () -> Unit)? = null,
) {
    var text by rememberSaveable { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(value, focused) {
        if (!focused) text = value
    }

    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onValueChange(it)
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .onFocusChanged { focused = it.isFocused },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
        trailingIcon = trailing,
        supportingText = supportingText?.let { hint -> { Text(hint) } },
        shape = MaterialTheme.shapes.medium,
    )
}

/** API Key 输入框：默认隐藏内容，右侧按钮切换是否明文显示。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(value)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val latestValue by rememberUpdatedState(value)
    var show by rememberSaveable { mutableStateOf(false) }

    // 未聚焦时才接收外部的新值，避免写盘回传冲掉正在输入的内容
    LaunchedEffect(value, focused) {
        if (!focused && state.text.toString() != value) state.edit { replace(0, length, value) }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != latestValue) onValueChange(text)
        }
    }

    val toggle: @Composable () -> Unit = {
        IconButton(onClick = { show = !show }) {
            Icon(
                if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (show) "隐藏 API Key" else "显示 API Key",
            )
        }
    }
    val fieldModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 6.dp)

    if (show) {
        OutlinedTextField(
            state = state,
            modifier = fieldModifier,
            interactionSource = interactionSource,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = toggle,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            shape = MaterialTheme.shapes.medium,
        )
    } else {
        OutlinedSecureTextField(
            state = state,
            modifier = fieldModifier,
            interactionSource = interactionSource,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = toggle,
            shape = MaterialTheme.shapes.medium,
        )
    }
}

@Composable
private fun TestResult(state: TestState, modifier: Modifier = Modifier) {
    when (state) {
        TestState.Idle -> Unit
        TestState.Running -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("正在连接…", style = MaterialTheme.typography.bodySmall)
        }
        is TestState.Done -> Text(
            state.message,
            style = MaterialTheme.typography.bodySmall,
            color = if (state.ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            modifier = modifier.padding(vertical = 4.dp),
        )
    }
}
