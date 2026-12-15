package com.eth3rain.customtailoring.ui.agent

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.eth3rain.customtailoring.render3d.*
import com.eth3rain.customtailoring.ui.flow.ManualFit
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.domain.ActionType
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.ChatBubble
import com.eth3rain.customtailoring.ui.components.ChatInputBar
import com.eth3rain.customtailoring.ui.components.ChatSuggestionChip
import com.eth3rain.customtailoring.ui.components.EngineBadge
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.actionLabel
import com.eth3rain.customtailoring.ui.components.fixAction
import kotlinx.coroutines.launch

@Composable
fun AgentScreen(
    onClose: () -> Unit,
    /** 向导说要去某个页面：参数是协议里的页面名，例如 records、home、measure。 */
    onOpen: (String) -> Unit,
    /** 「继续上次的」：参数是量体 / 制版 / 试穿页面的路由。 */
    onOpenRoute: (String) -> Unit,
) {
    val vm: AgentViewModel = appViewModel(key = "agent") { AgentViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var confirmAction by remember { mutableStateOf<AgentAction?>(null) }

    fun perform(action: AgentAction) {
        when (action.type) {
            ActionType.TRY_ON -> vm.localFit(action.target,true)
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

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        BackTopBar(
            title = "AI 助手",
            onBack = onClose,
            actions = {
                TextButton(onClick=vm::togglePanel) {Text(if(vm.panelVisible.collectAsState().value)"收起试穿" else "三维试穿")}
                IconButton(onClick = vm::clear, enabled = state.messages.isNotEmpty() || vm.fitting.collectAsState().value != null) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空对话")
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
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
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

        val fitting by vm.fitting.collectAsState()
        val panel by vm.panelVisible.collectAsState()
        val listState = rememberLazyListState()
        LaunchedEffect(state.messages.size, state.busy) {
            if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
        }

        if(panel && fitting!=null){
            val f=fitting!!
            var large by remember { mutableStateOf(false) }
            val height=LocalConfiguration.current.screenHeightDp
            val scene: @Composable () -> Unit = {
                Box(Modifier.fillMaxWidth().height((height*.31f).dp).background(Color(0xfff3f0ed))){
                    TryOnScene(size=f.body,style=f.style(),viewDistance=1.48f,modifier=Modifier.fillMaxSize())
                    TextButton(onClick={ large=true },modifier=Modifier.align(Alignment.TopEnd)){Text("全屏")}
                }
            }
            if(!large)scene() else androidx.compose.ui.window.Dialog(onDismissRequest={large=false},
                properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
                Box(Modifier.fillMaxSize().background(Color(0xfff3f0ed))){
                    TryOnScene(size=f.body,style=f.style(),viewDistance=1.7f,modifier=Modifier.fillMaxSize())
                    TextButton(onClick={large=false},modifier=Modifier.align(Alignment.TopEnd)){Text("返回")}
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
                verticalAlignment=Alignment.CenterVertically){
                ManualFit(f.body,f.style(),vm::adjust)
                OutfitEdit(f,vm::display)
                TextButton(onClick={vm.localFit("撤销")}){Text("撤销")}
                TextButton(onClick=vm::togglePanel){Text("收起")}
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.messages.isEmpty()) {
                item { Welcome() }
            }
            items(state.messages, key = { it.id }) { message -> MessageRow(message, onAction = ::runAction) }
        }

        if (!state.busy) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (Look.entries.map{it.title}+if(fitting!=null)listOf("换成藏蓝色","袖子缩短2厘米","撤销") else emptyList()).forEach { label ->
                    ChatSuggestionChip(label,onClick={vm.send(label)})
                }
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

@Composable
private fun Welcome() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.SmartToy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("试穿一件新衣", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "点下方款式，或输入「换成藏蓝色西装」。本地样衣默认使用 171 cm 女性人台，可手动调整，不会改写量体记录。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MessageRow(message: ChatMessage, onAction: (AgentAction) -> Unit) {
    val fromUser = message.role == ChatRole.USER
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromUser) Alignment.End else Alignment.Start,
    ) {
        ChatBubble(
            text = message.text,
            fromUser = fromUser,
            streaming = message.streaming,
            error = message.error,
        )

        if (message.actions.isNotEmpty() && !message.streaming) {
            Spacer(Modifier.height(6.dp))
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
}
