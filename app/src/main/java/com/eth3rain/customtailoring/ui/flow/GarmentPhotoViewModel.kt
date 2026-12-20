package com.eth3rain.customtailoring.ui.flow

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.GarmentPhotoReviewer
import com.eth3rain.customtailoring.domain.MAX_GARMENT_PHOTOS
import com.eth3rain.customtailoring.domain.PhotoDeduper
import com.eth3rain.customtailoring.domain.PhotoReviewException
import com.eth3rain.customtailoring.ui.plus.onlyCandidate
import com.eth3rain.customtailoring.util.FileHashes
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GarmentPhotoUiState(
    val photoPaths: List<String> = emptyList(),
    val error: String? = null,

    /** 正在导入照片。 */
    val importing: Boolean = false,

    /** 正在检查照片是不是合格的衣服照。 */
    val reviewing: Boolean = false,

    /** 检查不通过的照片：路径 → 原因。 */
    val photoProblems: Map<String, String> = emptyMap(),

    /** 照片检查没能完成的原因，例如服务没有响应。 */
    val reviewError: String? = null,
    val reviewErrorAction: EngineAction? = null,
    val approved: Boolean = false,
    val starting: Boolean = false,
) {
    val locked: Boolean get() = importing || reviewing || starting
    val canProceed: Boolean get() = approved && photoPaths.isNotEmpty() && !locked &&
        photoProblems.isEmpty() && reviewError == null

    /** 只有拿到完整逐图结论后，才能沿用剩余照片的通过状态。 */
    fun withoutPhoto(path: String): GarmentPhotoUiState {
        if (locked || path !in photoPaths) return this
        val remaining = photoPaths - path
        if (remaining.isEmpty()) return GarmentPhotoUiState()
        val problems = photoProblems - path
        return copy(photoPaths = remaining, photoProblems = problems,
            approved = (approved || photoProblems.isNotEmpty()) && reviewError == null && problems.isEmpty())
    }
}

internal const val GARMENT_PROGRESS = "正在识别服装，请稍候"

/** 入口页和对话附件共用同一审核规则。仅显式选择的固定演示保持离线。 */
internal suspend fun checkGarments(
    paths: List<String>,
    settings: AppSettings,
    reviewer: GarmentPhotoReviewer,
): GarmentPhotoUiState {
    val batch = GarmentPhotoUiState(photoPaths = paths)
    if (paths.size !in 1..MAX_GARMENT_PHOTOS || paths.distinct().size != paths.size) {
        return batch.copy(reviewError = "请选择 1 至 4 张不同的服装照片")
    }
    if (settings.fixedFlow && !settings.useHumanet) return batch.copy(approved = true)
    if (!settings.cloudConfigured) return batch.copy(
        reviewError = "请先填写量体服务地址，再重试服装审核",
        reviewErrorAction = EngineAction.CONFIGURE_CLOUD,
    )
    return try {
        val result = reviewer.reviewGarment(paths)
        if (result.verdicts.map { it.path } != paths) return batch.copy(reviewError = "服装审核结果不完整，请重试")
        batch.copy(approved = result.passed, photoProblems = result.failures.associate {
            it.path to (it.reason ?: "服装照片未通过审核")
        })
    } catch (e: CancellationException) {
        throw e
    } catch (e: PhotoReviewException) {
        batch.copy(reviewError = e.message ?: "服装审核失败，请重试")
    } catch (e: Exception) {
        batch.copy(reviewError = "无法完成服装审核，请检查服务地址和网络后重试")
    }
}

/** 检查通过之后去哪儿：直接进对话，或者先去选一个体型。 */
sealed interface GarmentStart {
    data class OpenFlow(val recordId: String) : GarmentStart

    data class OpenPicker(val module: FlowModule) : GarmentStart
}

/**
 * 制版、试穿的第一步：传要照着做的衣服照片（至少 1 张、最多 [MAX_GARMENT_PHOTOS] 张），
 * 导入时自动审核，点「下一步」开对话：能从体型直接开始就直接开，否则先进选体型页。
 * 从量体、制版接着去试穿时，带着来源记录进来，检查通过后用它开出试穿对话。
 */
class GarmentPhotoViewModel(
    private val container: AppContainer,
    private val module: FlowModule,
    private val sourceId: String?,
    private val keepGarment: Boolean,
    private val demo: Boolean = false,
) : ViewModel() {

    private val _state = MutableStateFlow(GarmentPhotoUiState())
    val state: StateFlow<GarmentPhotoUiState> = _state.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)

    /** 只显示一次的提示，例如「这张照片已经添加过了」。 */
    val notices: Flow<String> = _notices.receiveAsFlow()

    private val _step = Channel<GarmentStart>(Channel.BUFFERED)
    val step: Flow<GarmentStart> = _step.receiveAsFlow()

    // 每个新模块都从空列表开始。沿用版型时也不能用上一次的图片代替本次上传。
    override fun onCleared() {
        if (demo) state.value.photoPaths.forEach(container.photos::delete)
    }

    /** 从系统相机拍照用的临时文件。 */
    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.photos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.photos.discardCapture(target)

    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty() || state.value.locked) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.mapNotNull { container.photos.import(it) }
            acceptImported(imported, failureMessage = "没能读取这些照片，请换一张试试")
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        if (state.value.locked) return discardCapture(target)
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = container.photos.importFile(target.file.path)
            container.photos.discardCapture(target)
            acceptImported(listOfNotNull(imported), failureMessage = "没能读取刚拍的照片")
        }
    }

    /** 把导入好的照片并入当前列表：和已有的重复的不要，超出上限的也丢掉。 */
    private suspend fun acceptImported(imported: List<String>, failureMessage: String) {
        if (imported.isEmpty()) {
            _state.update { it.copy(importing = false, error = failureMessage) }
            return
        }
        val picked = withContext(Dispatchers.IO) {
            val existing = _state.value.photoPaths.map { FileHashes.sha256(File(it)) ?: it }
            val candidates = imported.mapNotNull { path ->
                FileHashes.sha256(File(path))?.let { PhotoDeduper.Candidate(path = path, digest = it) }
            }
            PhotoDeduper.pickNew(existingDigests = existing, candidates = candidates)
        }
        (imported - picked.added).forEach(container.photos::delete)
        val skipped = picked.duplicates.size
        if (skipped > 0) {
            _notices.send(
                when {
                    picked.added.isEmpty() && skipped == 1 -> "这张照片已经添加过了"
                    picked.added.isEmpty() -> "这几张照片都已经添加过了"
                    else -> "已跳过 $skipped 张重复的照片"
                },
            )
        }
        if (picked.added.isEmpty()) {
            _state.update { it.copy(importing = false, error = if (skipped > 0) null else failureMessage) }
            return
        }
        val merged = (_state.value.photoPaths + picked.added).distinct()
        val photos = merged.take(MAX_GARMENT_PHOTOS)
        merged.drop(MAX_GARMENT_PHOTOS).forEach(container.photos::delete)
        if (merged.size > photos.size) {
            _notices.send("最多用 $MAX_GARMENT_PHOTOS 张照片，多出的 ${merged.size - photos.size} 张没有加入")
        }
        review(photos)
    }

    fun removePhoto(path: String) {
        val current = state.value
        if (current.locked || path !in current.photoPaths) return
        container.photos.delete(path)
        _state.value = current.withoutPhoto(path)
    }

    fun retryReview() {
        val current = state.value
        if (!current.locked && current.reviewError != null) review(current.photoPaths)
    }

    private fun review(photos: List<String>) {
        _state.value = GarmentPhotoUiState(photoPaths = photos, reviewing = !demo, approved = demo)
        if (demo) return
        viewModelScope.launch {
            _state.value = checkGarments(photos, container.settings.settings.first(), container.garmentReviewer)
        }
    }

    fun next() {
        val current = state.value
        if (demo || !current.canProceed) return
        _state.value = current.copy(starting = true, error = null)
        viewModelScope.launch {
            try {
                start(current.photoPaths)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = "无法开始，请重试") }
            } finally {
                _state.update { it.copy(starting = false) }
            }
        }
    }

    /** 检查通过：带着照片开出对话，或者去选一个体型。 */
    private suspend fun start(photos: List<String>) {
        container.profile.ensureLoaded()
        if (sourceId != null) {
            val started = container.records.startModule(
                module = module,
                sourceId = sourceId,
                userProfile = container.profile.current(),
                keepGarment = keepGarment,
                garmentPhotos = photos,
            )
            if (started != null) {
                _step.send(GarmentStart.OpenFlow(started.id))
            } else {
                _state.update { it.copy(error = "没能接着做：这条记录已经不能用了") }
            }
            return
        }
        container.records.ensureLoaded()
        val only = onlyCandidate(container.records.records.value, module)
        val started = only?.let {
            container.records.startModule(module, it.id, container.profile.current(), garmentPhotos = photos)
        }
        if (started != null) {
            _step.send(GarmentStart.OpenFlow(started.id))
        } else {
            // 没有体型或者有好几个：先去选一个体型，照片暂存在这里，选出体型开对话时取走
            container.garmentDraft.put(module.name, photos)
            _step.send(GarmentStart.OpenPicker(module))
        }
    }
}
