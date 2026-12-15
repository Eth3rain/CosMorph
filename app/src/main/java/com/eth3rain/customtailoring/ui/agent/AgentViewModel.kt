package com.eth3rain.customtailoring.ui.agent

import com.eth3rain.customtailoring.render3d.FittingSession
import com.eth3rain.customtailoring.domain.TryOnEdit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.AgentAction
import com.eth3rain.customtailoring.domain.AgentContext
import com.eth3rain.customtailoring.domain.AgentEvent
import com.eth3rain.customtailoring.domain.AgentGateway
import com.eth3rain.customtailoring.domain.AgentMessage
import com.eth3rain.customtailoring.domain.AgentRequest
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.agent.AgentRouter
import com.eth3rain.customtailoring.ui.navigation.Routes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatRole { USER, ASSISTANT }

data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val actions: List<AgentAction> = emptyList(),
    /** 还在接收流式输出。 */
    val streaming: Boolean = false,
    /** 这一条是错误提示而不是助手的回答。 */
    val error: Boolean = false,
)

data class AgentUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    /** 这次对话用的是演示实现还是云端服务。 */
    val gatewayKind: EngineKind? = null,
    /** 没有配置真实的大模型，正在用演示向导。 */
    val usedDemo: Boolean = false,
    val unavailableReason: String? = null,
    val unavailableAction: EngineAction? = null,
)

/** 按当前状态给出的快捷提问。 */
fun suggestionsFor(state: AgentUiState): List<String> = listOf(
    "怎么拍出合格的照片？",
    "照片和数据会保存在哪里？",
    if (state.usedDemo) "演示模式是什么意思？" else "量体结果准不准？",
    "带我去做下一步",
)

class AgentViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AgentUiState())
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    internal val fitting = MutableStateFlow<FittingSession?>(null)
    internal val panelVisible = MutableStateFlow(false)
    private val history = ArrayDeque<FittingSession>()
    internal fun togglePanel() {
        if (fitting.value == null) fitting.value=FittingSession()
        panelVisible.value=!panelVisible.value
    }
    internal fun display(next:FittingSession) {
        fitting.value?.takeIf{it!=next}?.let { history.addLast(it);if(history.size>20)history.removeFirst() }
        fitting.value=next
        panelVisible.value=true
    }
    internal fun adjust(e:TryOnEdit){display((fitting.value?:FittingSession()).edit(e))}
    internal fun localFit(text:String, action:Boolean=false):Boolean {
        val current=fitting.value
        if(current==null && !action && !listOf("A款","衬衫","T恤","t恤","Ｔ恤","西装","礼服","连衣裙","裙","裤").any{text.contains(it)})return false
        val msg=try {
            when(text){
                "撤销","撤销修改" -> {
                    if(current==null && !action)return false
                    if(history.isEmpty())"暂无可撤销的修改" else {
                        fitting.value=history.removeLast();panelVisible.value=true
                        "已撤销 · "+fitting.value!!.summary()
                    }
                }
                else -> {
                    val updated=(current?:FittingSession()).command(text)
                    if(updated==null && !action)return false
                    if(updated==null)"未识别这条试穿指令，请选择款式或填写尺寸" else {
                        display(updated)
                        "本地试穿 · "+updated.summary()
                    }
                }
            }
        }catch(e:IllegalArgumentException){e.message?:"请核对尺寸"}
        val user=ChatMessage(nextId++, ChatRole.USER, text)
        val reply=ChatMessage(nextId++,ChatRole.ASSISTANT,msg)
        _state.update{it.copy(messages=it.messages+user+reply,input=if(action)it.input else "",unavailableReason=null,gatewayKind=null)}
        return true
    }
    private var nextId = 1L

    private var streamJob: Job? = null

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    fun clear() {
        streamJob?.cancel()
        fitting.value=null;panelVisible.value=false;history.clear()
        _state.value = AgentUiState()
    }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.busy) return
        if(localFit(text))return
        val user = ChatMessage(nextId++, ChatRole.USER, text)
        val pending = ChatMessage(nextId++, ChatRole.ASSISTANT, "", streaming = true)
        _state.update {
            it.copy(messages = it.messages + user + pending, input = "", busy = true, unavailableReason = null)
        }
        streamJob = viewModelScope.launch {
            when (val resolved = container.agent.resolve()) {
                is AgentRouter.Resolved.Unavailable -> _state.update {
                    it.copy(
                        messages = it.messages.filterNot { m -> m.id == pending.id },
                        busy = false,
                        unavailableReason = resolved.reason,
                        unavailableAction = resolved.action,
                        gatewayKind = null,
                        usedDemo = false,
                    )
                }
                is AgentRouter.Resolved.Ready -> stream(resolved.gateway, pending.id, usedDemo = false)
                is AgentRouter.Resolved.DemoFallback -> stream(resolved.gateway, pending.id, usedDemo = true)
            }
        }
    }

    private suspend fun stream(gateway: AgentGateway, pendingId: Long, usedDemo: Boolean) {
        val history = _state.value.messages
            .filter { !it.streaming && !it.error && it.text.isNotBlank() }
            .takeLast(12)
            .map { AgentMessage(if (it.role == ChatRole.USER) "user" else "assistant", it.text) }
        val request = AgentRequest(history = history, context = buildContext())

        fun patch(block: (ChatMessage) -> ChatMessage) {
            _state.update { s ->
                s.copy(messages = s.messages.map { if (it.id == pendingId) block(it) else it })
            }
        }

        try {
            gateway.chat(request).collect { event ->
                when (event) {
                    is AgentEvent.Token -> patch { it.copy(text = it.text + event.text) }
                    is AgentEvent.Actions -> patch { it.copy(actions = event.actions) }
                    AgentEvent.Done -> patch { it.copy(streaming = false) }
                    is AgentEvent.Error -> patch { it.copy(streaming = false, error = true, text = event.message) }
                }
            }
        } catch (e: CancellationException) {
            patch { it.copy(streaming = false) }
            throw e
        } catch (e: Exception) {
            patch { it.copy(streaming = false, error = true, text = e.message ?: "连接失败，请稍后再试") }
        } finally {
            _state.update { s ->
                s.copy(
                    busy = false,
                    gatewayKind = gateway.kind,
                    usedDemo = usedDemo,
                    messages = s.messages.map { if (it.id == pendingId) it.copy(streaming = false) else it },
                )
            }
        }
    }

    private suspend fun buildContext(): AgentContext {
        val settings = container.settings.settings.first()
        val latest = container.records.latest()
        val summary = when {
            latest == null -> "还没有任何记录"
            latest.flow?.stage == FlowStage.DONE -> "最近一条记录已经完成量体、制版和三维试穿"
            latest.flow != null -> "最近一条记录的对话停在「${latest.flow.stage.label}」这一步，可以接着聊"
            latest.photoPaths.isNotEmpty() -> "最近一条记录选好了照片，还没有开始对话"
            else -> "最近一条记录还没有照片"
        }
        return AgentContext(
            currentRoute = "agent",
            demoMode = settings.demoMode,
            recordSummary = summary + (fitting.value?.let{"，当前试穿 "+it.summary()}?:""),
        )
    }

    /** 「继续上次的」该去哪：有对话就接着聊，只有照片就先做照片检查，否则从头开始。 */
    suspend fun continueRoute(): String {
        val latest = container.records.latest() ?: return Routes.measure()
        return when {
            latest.flow != null -> Routes.flow(latest.id)
            latest.photoPaths.isNotEmpty() -> Routes.measure(latest.id)
            else -> Routes.measure()
        }
    }

    fun isKnownNavigateTarget(target: String): Boolean = Routes.fromGuide(target) != null
}
