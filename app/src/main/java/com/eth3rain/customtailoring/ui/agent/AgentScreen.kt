package com.eth3rain.customtailoring.ui.agent

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.domain.ActionType
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.ui.ModelIdentitySheet
import com.eth3rain.customtailoring.ui.ModelIdentityViewModel
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.components.MascotPose
import com.eth3rain.customtailoring.ui.components.ChatBubble
import com.eth3rain.customtailoring.ui.components.ChatHeader
import com.eth3rain.customtailoring.ui.components.ChatInputBar
import com.eth3rain.customtailoring.ui.components.ChatSuggestionChip
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.ModelAvatar
import com.eth3rain.customtailoring.ui.components.ModelRow
import com.eth3rain.customtailoring.ui.components.UserRow
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import com.eth3rain.customtailoring.ui.community.PageInk
import kotlinx.coroutines.launch

/**
 * 使用向导，和量体 / 制版 / 试穿的对话页是一套样子：粉紫渐变的顶栏（返回、居中的标题、清空对话、大模型的头像），
 * 模型的话是白色的圆角卡片、带着模型的头像和名字，用户的话是粉紫渐变的气泡、带着自己的头像，底下是圆角的输入条。
 */
@Composable
fun AgentScreen(
    onClose: () -> Unit,
    /** 向导说要去某个页面：参数是协议里的页面名，例如 records、community、measure。 */
    onOpen: (String) -> Unit,
    /** 「继续上次的」：参数是量体 / 制版 / 试穿页面的路由。 */
    onOpenRoute: (String) -> Unit,
) {
    val vm: AgentViewModel = appViewModel(key = "agent") { AgentViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val user by vm.profile.collectAsStateWithLifecycle()
    // 大模型的头像和名字（设置里的「模型头像与名字」），和量体、制版、试穿的对话共用
    val identityVm: ModelIdentityViewModel = appViewModel(key = "modelIdentity") { ModelIdentityViewModel(it) }
    val identity by identityVm.settings.collectAsStateWithLifecycle()
    var showIdentity by rememberSaveable { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var confirmAction by remember { mutableStateOf<AgentAction?>(null) }

    fun perform(action: AgentAction) {
        when (action.type) {
            ActionType.NAVIGATE -> {
                onClose()
                onOpen(action.target)
            }

            ActionType.CONTINUE_RECORD -> scope.launch {
                onClose()
                onOpenRoute(vm.continueRoute())
            }
        }
    }

    fun runAction(action: AgentAction) {
        if (action.type == ActionType.NAVIGATE && !vm.isKnownNavigateTarget(action.target)) {
            scope.launch { snackbar.showSnackbar("助手想去一个不存在的页面：${action.target}") }
            return
        }
        if (action.requiresConfirm) confirmAction = action else perform(action)
    }

    PageInk {
        Column(
            Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            ChatHeader(
                title = "使用向导",
                avatarPath = identity.modelAvatar,
                onBack = onClose,
                onOpenIdentity = { showIdentity = true },
                actions = {
                    IconButton(onClick = vm::clear, enabled = state.messages.isNotEmpty()) {
                        Icon(
                            Icons.Outlined.DeleteSweep,
                            contentDescription = "清空对话",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )

            when {
                state.unavailableReason != null -> Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    ErrorNotice(
                        text = "${state.unavailableReason}。可以先在设置里填写服务地址、API Key 和模型名，或者打开演示模式。",
                        actionLabel = state.unavailableAction?.let(::actionLabel),
                        onAction = { fixAction(state.unavailableAction) { onOpen("settings") } },
                    )
                }

                state.gatewayKind != null -> Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EngineBadge(state.gatewayKind!!)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.usedDemo) "当前是内置的演示向导" else "回答由你配置的服务生成",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val listState = rememberLazyListState()
            LaunchedEffect(state.messages.size, state.busy) {
                if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.messages.isEmpty()) {
                    item { Welcome(modelAvatar = identity.modelAvatar, modelName = identity.modelName) }
                }
                itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
                    // 模型连着说几句时，只有第一句上面写名字
                    val firstOfRun = index == 0 || state.messages[index - 1].role != ChatRole.ASSISTANT
                    MessageRow(
                        message = message,
                        modelAvatar = identity.modelAvatar,
                        modelName = identity.modelName,
                        showName = firstOfRun,
                        userAvatar = user.avatarPath,
                        userName = user.displayName,
                        onAction = ::runAction,
                    )
                }
            }

            if (!state.busy) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    suggestionsFor(state).forEach { suggestion ->
                        ChatSuggestionChip(suggestion, onClick = { vm.send(suggestion) })
                    }
                    Spacer(Modifier.width(4.dp))
                }
            }

            ChatInputBar(
                value = state.input,
                onValueChange = vm::setInput,
                onSend = { vm.send(state.input) },
                enabled = !state.busy,
            )
        }
    }

    if (showIdentity) {
        ModelIdentitySheet(onDismiss = { showIdentity = false })
    }

    confirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text("向导的建议") },
            text = { Text("要执行「${action.label}」吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    perform(action)
                }) { Text("执行") }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("取消") } },
        )
    }
}

/** 还没开始聊的时候：中间是大模型的头像和一句自我介绍。 */
@Composable
private fun Welcome(modelAvatar: String?, modelName: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (modelAvatar.isNullOrBlank()) {
            Mascot(MascotPose.WAVE, 112.dp)
        } else {
            ModelAvatar(avatarPath = modelAvatar, size = 72.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text("我是$modelName", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "不知道怎么用这个应用？问我就行。我可以教你操作，也可以直接带你去做某一步。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MessageRow(
    message: ChatMessage,
    modelAvatar: String?,
    modelName: String,
    /** 模型连着说的几句里，是不是第一句（名字只写在它上面）。 */
    showName: Boolean,
    userAvatar: String?,
    userName: String,
    onAction: (AgentAction) -> Unit,
) {
    val fromUser = message.role == ChatRole.USER
    val actions: @Composable () -> Unit = {
        if (message.actions.isNotEmpty() && !message.streaming) {
            Spacer(Modifier.height(4.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
            ) {
                message.actions.forEach { action ->
                    OutlinedButton(onClick = { onAction(action) }) {
                        Icon(Icons.Outlined.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(action.label)
                    }
                }
            }
        }
    }
    if (fromUser) {
        UserRow(avatarPath = userAvatar, name = userName) {
            ChatBubble(text = message.text, fromUser = true, streaming = message.streaming, error = message.error)
            actions()
        }
    } else {
        ModelRow(avatarPath = modelAvatar, name = modelName, showName = showName) {
            ChatBubble(text = message.text, fromUser = false, streaming = message.streaming, error = message.error)
            actions()
        }
    }
}
