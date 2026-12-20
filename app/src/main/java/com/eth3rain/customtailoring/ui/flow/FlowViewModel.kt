package com.eth3rain.customtailoring.ui.flow

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.domain.holdsGarment
import com.eth3rain.customtailoring.export.ExportData
import com.eth3rain.customtailoring.export.ExportFiles
import com.eth3rain.customtailoring.export.ExportFormat
import com.eth3rain.customtailoring.export.FlowExporter
import com.eth3rain.customtailoring.flow.FixedDemoGateway
import com.eth3rain.customtailoring.flow.TailoringRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FlowUiState(
    val loaded: Boolean = false,
    /** 这条记录已经不存在。 */
    val missing: Boolean = false,
    val stage: FlowStage = FlowStage.INFO,
    val profile: FlowProfile = FlowProfile(),
    val measurements: BodyMeasurements? = null,
    val pattern: FlowPattern? = null,
    val exports: List<String> = emptyList(),
    val messages: List<FlowMessage> = emptyList(),
    val input: String = "",
    val busy: Boolean = false,
    // 尚未通过审核的附件不能写入对话或持久化。
    val attachment: GarmentPhotoUiState? = null,
    /** 这次对话用的是云端的大模型，还是演示实现。 */
    val gatewayKind: EngineKind? = null,
    val usedDemo: Boolean = false,
    val unavailableReason: String? = null,
    val unavailableAction: EngineAction? = null,
    /** 「我的 → 个人资料」里现在的内容，用来判断对话里确认的资料存没存进去。 */
    val userProfile: UserProfile = UserProfile(),
    /** 记录的名字和创建时间，导出文件时写进去。 */
    val recordName: String = "",
    val createdAt: Long = 0,
    /** 正在导出的格式；没有在导出时是 null。 */
    val exporting: ExportFormat? = null,
    /** 最近一次导出的结果：成功了是存下来的文件名，失败了是原因。 */
    val exportNotice: String? = null,
    val exportFailed: Boolean = false,
    /** 这条记录属于哪个模块（量体、制版、试穿）。拆开之前的整段对话没有模块，从头走到尾。 */
    val module: FlowModule? = null,
    /** 制版、试穿用的那条记录叫什么（体型、版型的名字），开头那句话说出来。 */
    val sourceName: String? = null,
    /** 那条记录是一个版型（从制版接着去试穿）；只拿着体型进来时为假。 */
    val sourceGarment: Boolean = false,
    /** 正在开出下一段对话（「去试穿」）。 */
    val startingNext: Boolean = false,
) {
    /** 存进记录、发给模型的状态：不带出错的提示，也不带还在输出中的那一条。 */
    fun toFlowState(): FlowState = FlowState(
        stage = stage,
        profile = profile,
        measurements = measurements,
        pattern = pattern,
        exports = exports,
        messages = messages.filterNot { it.error || it.streaming },
    )
}

/**
 * 对话流程页的状态机。选完照片、通过检查之后进来，和大模型一问一答地做完一段对话：
 * 拆开之前的记录从资料 → 量体 → 制版 → 试穿 → 保存一路走完；新的记录只做一个模块（量体、制版、试穿，见 [FlowModule]）自己的环节。
 * 每一轮的把关规则在 [FlowRules]，这里只负责调度和存盘。
 */
class FlowViewModel(
    private val container: AppContainer,
    /** 只有固定演示没有记录，整个会话留在内存中。 */
    private val recordId: String?,
    private val demoEntry: FlowModule = FlowModule.MEASURE,
) : ViewModel() {

    internal val fixedChat = if (recordId == null) FixedDemoGateway(demoEntry) { container.backendSample.demo() } else null
    internal val fixedDemo get() = fixedChat?.demo

    private val _state = MutableStateFlow(FlowUiState())
    val state: StateFlow<FlowUiState> = _state.asStateFlow()

    /** 做完点「去试穿」时发出下一个模块：页面先去上传衣服照片，传好并通过检查后再开下一段对话。 */
    private val _nextModule = Channel<FlowModule>(Channel.BUFFERED)
    val nextModule: Flow<FlowModule> = _nextModule.receiveAsFlow()

    private var photos: List<String> = emptyList()

    private var nextId = 1L

    private var job: Job? = null

    /** 上一轮模型想进入下一阶段、被拦下的原因，随下一次请求告诉模型。 */
    private var blocked: String? = null

    /** 最近一次发出去的用户消息，出错时用它重试。 */
    private var lastUser: FlowMessage? = null

    /** 带了参考图或勾勒图、模型还没有给出制版数据的那一轮：来源 → 图片。 */
    private var pendingOrigin: Pair<PatternSource, List<String>>? = null

    /** 这条记录的对话里有没有演示实现给出的量体或制版数据。演示过一次就一直记着，存盘时写进记录，导出的文件里要标明。 */
    private var demoData = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        container.profile.ensureLoaded()
        if (recordId == null) {
            startDemo()
            return
        }
        val record = container.records.get(recordId)
        if (record == null) {
            _state.update { it.copy(loaded = true, missing = true) }
            return
        }
        photos = record.photoPaths
        demoData = record.demoData
        val module = record.module
        // 用的是哪个体型、哪个版型：来源记录还在时才说得出是哪一个。起过名字时说名字，它是一个版型时说「版型」
        val source = record.sourceId?.let { container.records.get(it) }
        val sourceName = source?.name?.takeIf { name -> name.isNotBlank() }
        val sourceGarment = source?.holdsGarment() == true
        val saved = record.flow
        if (saved == null || saved.messages.isEmpty()) {
            // 新开始一次对话：资料先带上这条记录的辅助信息（旧版本量体时填的），缺的项再用「我的 → 个人资料」里填过的
            val profile = saved?.profile?.takeIf { it != FlowProfile() } ?: FlowProfile.from(record.hints, container.profile.current())
            _state.value = FlowUiState(
                loaded = true,
                recordName = record.name,
                createdAt = record.createdAt,
                stage = saved?.stage ?: FlowStage.INFO,
                profile = profile,
                measurements = saved?.measurements,
                pattern = saved?.pattern,
                exports = saved?.exports.orEmpty(),
                userProfile = container.profile.current(),
                module = module,
                sourceName = sourceName,
                sourceGarment = sourceGarment,
            )
            // 制版、试穿开始前传的衣服照片跟着第一句话一起发出去，作为参照的参考图
            deliver(
                FlowMessage(nextId++, FlowRole.USER, opening, imagePaths = record.garmentPhotoPaths),
                PatternSource.REFERENCE.takeIf { record.garmentPhotoPaths.isNotEmpty() },
            )
        } else {
            nextId = saved.messages.maxOf { it.id } + 1
            // 上次没等到回复的那一句还能重试
            lastUser = saved.messages.lastOrNull { it.role == FlowRole.USER }
            _state.value = FlowUiState(
                loaded = true,
                recordName = record.name,
                createdAt = record.createdAt,
                stage = saved.stage,
                profile = saved.profile,
                measurements = saved.measurements,
                pattern = saved.pattern,
                exports = saved.exports,
                messages = saved.messages,
                userProfile = container.profile.current(),
                module = module,
                sourceName = sourceName,
                sourceGarment = sourceGarment,
            )
        }
    }

    /** 进这段对话时说的第一句话，按模块来；试穿还看有没有带着版型。拆开之前的整段对话是 [FlowRequest.OPENING]。 */
    private val opening: String
        get() {
            val current = _state.value
            return current.module?.opening(withGarment = current.pattern != null) ?: FlowRequest.OPENING
        }

    internal fun startDemo() {
        if (fixedChat == null || _state.value.busy) return
        blocked = null
        _state.value = FlowUiState(loaded = true, stage = demoEntry.start, userProfile = container.profile.profile.value)
        deliver(FlowMessage(nextId++, FlowRole.USER, FixedDemoGateway.opening(demoEntry)))
    }

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.busy || _state.value.attachment != null || fixedChat?.finished(_state.value.toFlowState()) == true) return
        val current = _state.value
        // 量体、制版已经做完，用户又说「下一步」：页面直接告诉他去哪，不问模型
        if (current.measurements?.fromHumanet == true && current.followUp != null &&
            current.module?.isFinished(current.toFlowState()) == true && FlowRules.isAdvanceRequest(text)
        ) return goToNextModule()
        val notice = current.module?.noticeWhenDone(text, current.toFlowState())
        if (notice != null) {
            _state.update {
                it.copy(messages = it.messages + FlowMessage(nextId++, FlowRole.NOTICE, notice), input = "")
            }
            viewModelScope.launch { persist(_state.value.toFlowState()) }
            return
        }
        deliver(FlowMessage(nextId++, FlowRole.USER, text))
    }

    /**
     * 量体做完、制版做完点「去试穿」：先把现在的结果存盘，再让页面先去上传衣服照片；
     * 照片通过检查后会开出试穿的对话，从制版接着去的把做好的版型一起带过去。
     */
    fun goToNextModule() {
        if (recordId == null) return
        val current = _state.value
        val next = current.followUp ?: return
        if (current.busy || current.attachment != null || current.startingNext) return
        _state.update { it.copy(startingNext = true) }
        viewModelScope.launch {
            persist(current.toFlowState())
            _state.update { it.copy(startingNext = false) }
            _nextModule.send(next)
        }
    }

    /** 把上一句再发一遍。 */
    fun retry() {
        val again = lastUser ?: return
        if (_state.value.busy || _state.value.attachment != null) return
        _state.update { it.copy(messages = it.messages.filterNot { message -> message.error }) }
        deliver(again.copy(id = nextId++))
    }

    // ───────────────────────── 保存 ─────────────────────────

    /** 导出用的那份数据。量体和制版的数据都出来了才有东西可存。 */
    private fun exportData(now: Long = System.currentTimeMillis()): ExportData? {
        val state = _state.value
        val measurements = state.measurements ?: return null
        val pattern = state.pattern ?: return null
        return ExportData(
            recordName = state.recordName,
            createdAt = state.createdAt,
            exportedAt = now,
            profile = state.profile,
            measurements = measurements,
            pattern = pattern,
            // 演示实现给出的数据导出后要标明，免得被当成真实的量体结果
            demo = demoData,
        )
    }

    /** 系统的「保存到」对话框里预先填好的文件名。没有可存的数据时返回 null，页面就不弹对话框。 */
    fun suggestedFileName(format: ExportFormat): String? = exportData()?.let { FlowExporter.suggestedFileName(it, format) }

    /**
     * 用户在系统「保存到」里选好了位置：把数据按 [format] 写到 [uri]。
     * 结果提示里说的是实际存下来的文件名：对话框里可以改名，所以写完后问一下存到的位置，
     * 问不到才是 [fileName]（页面在弹对话框前用 [suggestedFileName] 算好的那个）。
     * 画图和写文件在 IO 线程上做，结果写进 [FlowUiState.exportNotice]。
     */
    fun export(format: ExportFormat, uri: Uri, fileName: String) {
        val data = exportData() ?: return
        if (_state.value.exporting != null) return
        _state.update { it.copy(exporting = format, exportNotice = null, exportFailed = false) }
        viewModelScope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    ExportFiles.write(container.appContext, data, format, uri)
                    ExportFiles.displayName(container.appContext, uri, fileName)
                }
            }
            _state.update {
                it.copy(
                    exporting = null,
                    exportFailed = outcome.isFailure,
                    exportNotice = outcome.fold(
                        onSuccess = { name -> "已保存：$name" },
                        onFailure = { "保存失败：${it.message ?: "请换一个位置再试"}" },
                    ),
                )
            }
        }
    }

    // ───────────────────────── 个人资料 ─────────────────────────

    /** 把对话里确认的性别、身高、体重存进「我的 → 个人资料」，下次量体可以直接采用。 */
    fun saveProfile() {
        if (recordId == null) return
        val flow = _state.value.profile
        if (!flow.confirmed) return
        viewModelScope.launch {
            container.profile.update {
                it.copy(sex = flow.sex, heightCm = flow.heightCm, weightKg = flow.weightKg, age = flow.age ?: it.age)
            }
            _state.update { it.copy(userProfile = container.profile.current()) }
        }
    }

    // ───────────────────────── 附件：相册、拍照和勾勒 ─────────────────────────

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty() || !canAttach()) return
        importReference { uris.take(MAX_ATTACHMENTS).mapNotNull { container.photos.import(it) } }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        if (!canAttach()) return discardCapture(target)
        importReference {
            try {
                listOfNotNull(container.photos.importFile(target.file.path))
            } finally {
                discardCapture(target)
            }
        }
    }

    private fun canAttach() = with(_state.value) {
        loaded && !busy && !startingNext && attachment == null && fixedChat == null
    }

    private fun importReference(load: suspend () -> List<String>) {
        _state.update { it.copy(attachment = GarmentPhotoUiState(importing = true)) }
        viewModelScope.launch {
            val paths = load()
            if (paths.isEmpty()) {
                _state.update { it.copy(attachment = GarmentPhotoUiState(error = "无法读取照片，请重新选择")) }
                return@launch
            }
            val current = _state.value
            if (current.module == FlowModule.PATTERN || current.module == FlowModule.TRYON ||
                current.stage == FlowStage.PATTERN || current.stage == FlowStage.TRYON
            ) {
                reviewAttachment(paths)
            } else {
                sendReference(paths)
            }
        }
    }

    private fun reviewAttachment(paths: List<String>) {
        _state.update { it.copy(attachment = GarmentPhotoUiState(photoPaths = paths, reviewing = true)) }
        viewModelScope.launch {
            val result = checkGarments(paths, container.settings.settings.first(), container.garmentReviewer)
            if (result.canProceed) sendReference(paths)
            else _state.update { it.copy(attachment = result) }
        }
    }

    private fun sendReference(paths: List<String>) {
        _state.update { it.copy(attachment = null) }
        deliver(FlowMessage(nextId++, FlowRole.USER, _state.value.input.trim(), imagePaths = paths), PatternSource.REFERENCE)
    }

    fun retryAttachment() {
        val batch = _state.value.attachment ?: return
        if (!batch.locked && batch.photoPaths.isNotEmpty() && batch.photoProblems.isEmpty()) {
            if (batch.canProceed) sendReference(batch.photoPaths) else reviewAttachment(batch.photoPaths)
        }
    }

    fun removeAttachment(path: String) {
        val batch = _state.value.attachment ?: return
        if (batch.locked || path !in batch.photoPaths) return
        container.photos.delete(path)
        val remaining = batch.withoutPhoto(path)
        _state.update { it.copy(attachment = remaining.takeIf { it.photoPaths.isNotEmpty() }) }
    }

    fun dismissAttachment() {
        val batch = _state.value.attachment ?: return
        if (batch.locked) return
        batch.photoPaths.forEach(container.photos::delete)
        _state.update { it.copy(attachment = null) }
    }

    override fun onCleared() {
        _state.value.attachment?.photoPaths?.forEach(container.photos::delete)
    }

    /**
     * 勾勒页画完了：线条已经存成图片，连同品类和要求一起发给模型。
     * 模型还在回上一句时先等着，回完了再发，勾勒不会丢。
     */
    fun addSketch(bitmap: Bitmap, text: String) {
        viewModelScope.launch {
            // 存盘不在半路被打断：存了一半又拿不到路径，会留下没人引用的文件
            val path = withContext(Dispatchers.IO + NonCancellable) { container.photos.savePng(bitmap, PhotoStore.SKETCH_PREFIX) }
            try {
                _state.first { !it.busy && it.attachment == null }
            } catch (e: CancellationException) {
                // 没等到模型回完就离开了对话页：这张图没人引用了
                container.photos.delete(path)
                throw e
            }
            deliver(FlowMessage(nextId++, FlowRole.USER, text, imagePaths = listOf(path)), PatternSource.SKETCH)
        }
    }

    // ───────────────────────── 一轮对话 ─────────────────────────

    /**
     * 发出用户的一句话并等模型回复。[source] 是这一句带了参考图（[PatternSource.REFERENCE]）
     * 还是勾勒图（[PatternSource.SKETCH]），没有带图时为 null。
     */
    private fun deliver(user: FlowMessage, source: PatternSource? = null) {
        if (_state.value.busy || _state.value.attachment != null) return
        lastUser = user
        val pending = FlowMessage(nextId++, FlowRole.ASSISTANT, streaming = true)
        _state.update {
            it.copy(
                messages = it.messages + user + pending,
                input = "",
                busy = true,
                unavailableReason = null,
                unavailableAction = null,
            )
        }
        // 带了图片的这一句先存盘：图片文件从此有记录引用着，这一轮中途中断也不会留下没人管的文件
        if (user.imagePaths.isNotEmpty()) viewModelScope.launch { persist(_state.value.toFlowState()) }
        job = viewModelScope.launch {
            // 固定演示与设置里的后端选择隔离，即使配置了云端也不会发送用户输入。
            if (fixedChat != null) {
                stream(fixedChat, pending, user, source = null, usedDemo = false)
                return@launch
            }
            when (val resolved = container.tailoring.resolve()) {
                is TailoringRouter.Resolved.Unavailable -> {
                    // 这一问一答都收不回来时，刚为它导入的图片也删掉
                    user.imagePaths.forEach { container.photos.delete(it) }
                    _state.update {
                        it.copy(
                            // 没有模型可用时把这一问一答都收回来，输入框里的字留着
                            messages = it.messages.filterNot { message -> message.id == pending.id || message.id == user.id },
                            busy = false,
                            input = if (user.text == opening || user.imagePaths.isNotEmpty()) "" else user.text,
                            unavailableReason = resolved.reason,
                            unavailableAction = resolved.action,
                        )
                    }
                }

                is TailoringRouter.Resolved.Ready -> stream(resolved.gateway, pending, user, source, usedDemo = false)
                is TailoringRouter.Resolved.DemoFallback -> stream(resolved.gateway, pending, user, source, usedDemo = true)
            }
        }
    }

    private suspend fun stream(gateway: TailoringGateway, pending: FlowMessage, user: FlowMessage, source: PatternSource?, usedDemo: Boolean) {
        val before = _state.value
        val history = before.messages.filter {
            it.id != pending.id && it.id != user.id && !it.error && it.role != FlowRole.NOTICE
        }
        val request = FlowRequest(
            state = before.toFlowState().copy(messages = emptyList()),
            photos = photos,
            history = history,
            message = user,
            blocked = blocked.also { blocked = null },
            module = before.module,
            sourceName = before.sourceName,
            sourceGarment = before.sourceGarment,
            recordId = recordId,
        )
        var block: FlowBlock? = null

        fun patch(change: (FlowMessage) -> FlowMessage) {
            _state.update { s -> s.copy(messages = s.messages.map { if (it.id == pending.id) change(it) else it }) }
        }

        try {
            gateway.chat(request).collect { event ->
                when (event) {
                    is FlowEvent.Token -> patch { it.copy(text = it.text + event.text) }
                    is FlowEvent.Block -> block = event.block
                    FlowEvent.Done -> patch { it.copy(streaming = false) }
                    is FlowEvent.Error -> patch { it.copy(streaming = false, error = true, text = event.message) }
                }
            }
        } catch (e: CancellationException) {
            patch { it.copy(streaming = false) }
            throw e
        } catch (e: Exception) {
            patch { it.copy(streaming = false, error = true, text = e.message ?: "连接失败，请稍后再试") }
        } finally {
            _state.update { it.copy(busy = false, gatewayKind = gateway.kind, usedDemo = usedDemo) }
        }

        val reply = _state.value.messages.firstOrNull { it.id == pending.id } ?: return
        // 演示实现给出的量体或制版数据马上并进状态：从这一刻起这条记录里就有了演示数据
        if (usedDemo && !reply.error && (block?.measurements != null || block?.pattern != null)) demoData = true
        settle(before.toFlowState().copy(messages = emptyList()), block, reply, user, source)
    }

    /**
     * 一轮结束：把数据块并入状态，再决定放不放行模型声明的阶段，最后存盘。
     * 回复出错时对话原样存下来，下次进来还能重试；被拦下时插一条提示，并把原因留给下一次请求。
     * [block] 为空表示这一轮模型只说了话，没有附带数据。
     * [user] 是用户这一轮发的那句；带了参考图或勾勒图（[source]）时，款式来源和图片由应用记在制版数据上。
     */
    private suspend fun settle(base: FlowState, block: FlowBlock?, reply: FlowMessage, user: FlowMessage, source: PatternSource?) {
        // 出错的这一轮不算数：数据不并入，阶段不前进
        val data = block?.takeIf { !reply.error } ?: FlowBlock()
        var next = FlowRules.apply(base, data)
        var notice: String? = null
        val requested = data.stage
        val module = _state.value.module
        if (requested != null && requested != next.stage) {
            // 模块只做到自己的最后一个环节为止；没有模块的整段对话一直到保存
            val intent = if (fixedChat != null && FixedDemoGateway.advances(next.stage, user.text)) "下一步" else user.text
            when (val verdict = FlowRules.check(next.stage, requested, next, intent, limit = fixedChat?.module?.end ?: module?.end ?: FlowStage.DONE)) {
                is FlowRules.Advance.Allowed -> next = next.copy(stage = verdict.stage)
                is FlowRules.Advance.Blocked -> {
                    notice = verdict.userReason
                    blocked = verdict.reason
                }

                FlowRules.Advance.Unchanged -> Unit
            }
        }
        // 图片是应用带进对话的，这一版款式照着哪张图做由应用说了算，不靠模型转述。
        // 带图的那一轮模型没有给出制版数据时先记着，等它给出来再标上去。
        val origin = source?.let { it to user.imagePaths } ?: pendingOrigin
        val produced = if (!reply.error) next.pattern.takeIf { data.pattern != null } else null
        if (origin != null && produced != null) {
            next = next.copy(pattern = produced.copy(spec = produced.spec.copy(source = origin.first, referencePhotoPaths = origin.second)))
            pendingOrigin = null
        } else if (origin != null && source != null && !reply.error) {
            pendingOrigin = origin
        }
        val answered = if (reply.error) {
            reply
        } else {
            reply.copy(
                streaming = false,
                card = FlowCard(
                    profile = data.profile?.let { next.profile },
                    measurements = data.measurements?.let { next.measurements },
                    pattern = data.pattern?.let { next.pattern },
                    exports = data.exports.orEmpty(),
                ).takeUnless { it.isEmpty },
                suggestions = data.suggestions.filter { it.isNotBlank() }.distinct().take(MAX_SUGGESTIONS),
            )
        }
        val messages = _state.value.messages.map { if (it.id == reply.id) answered else it } +
            (notice?.let { listOf(FlowMessage(nextId++, FlowRole.NOTICE, it)) } ?: emptyList())
        val finalState = next.copy(messages = messages)
        _state.update {
            it.copy(
                stage = finalState.stage,
                profile = finalState.profile,
                measurements = finalState.measurements,
                pattern = finalState.pattern,
                exports = finalState.exports,
                messages = messages,
            )
        }
        persist(finalState)
    }

    /** 对话状态存进记录；量体和制版的结果同时写进记录原有的字段，详情页照常能看。 */
    private suspend fun persist(flow: FlowState) {
        if (recordId == null) return
        val record = container.records.get(recordId) ?: return
        container.records.save(
            record.copy(
                flow = flow,
                hints = if (flow.profile != FlowProfile()) flow.profile.toHints() else record.hints,
                measurements = flow.measurements ?: record.measurements,
                pattern = flow.pattern?.toPatternResult() ?: record.pattern,
                demoData = demoData,
            ),
        )
    }

    private companion object {
        /** 一次最多带几张图。 */
        const val MAX_ATTACHMENTS = 4

        /** 最多显示几条快捷回复。 */
        const val MAX_SUGGESTIONS = 4
    }
}

internal val FlowUiState.followUp: FlowModule?
    get() = if (module == FlowModule.MEASURE && measurements?.fromHumanet == true) FlowModule.PATTERN else module?.next
