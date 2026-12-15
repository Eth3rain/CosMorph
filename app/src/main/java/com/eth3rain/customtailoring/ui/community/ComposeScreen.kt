package com.eth3rain.customtailoring.ui.community

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.EXAMPLE_CONSENT_TEXT
import com.eth3rain.customtailoring.domain.EXAMPLE_CONSENT_TITLE
import com.eth3rain.customtailoring.domain.MAX_POST_CONTENT
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_POST_TITLE
import com.eth3rain.customtailoring.domain.MAX_VIDEO_BYTES
import com.eth3rain.customtailoring.domain.MAX_POST_VIDEOS
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.domain.PostZone
import com.eth3rain.customtailoring.markdown.EditBlock
import com.eth3rain.customtailoring.markdown.EditorDoc
import com.eth3rain.customtailoring.markdown.Markdown
import com.eth3rain.customtailoring.markdown.MediaKind
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.richtext.FormulaHost
import com.eth3rain.customtailoring.ui.richtext.VideoFrames
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PICTURE_FAILURE = "没能读取这些图片，请换一张试试"
private const val PICTURE_LIMIT = "图片最多 $MAX_POST_IMAGES 张，置顶的也算"
private const val MAX_VIDEO_MB = MAX_VIDEO_BYTES / 1024 / 1024
private const val VIDEO_FAILURE = "这个视频没能读取（每个最大 ${MAX_VIDEO_MB} MB），请换一个试试"
private const val VIDEO_LIMIT = "视频最多 $MAX_POST_VIDEOS 个，置顶的那个也算"

/**
 * 发布页的样子。[doc] 是正文（按块排的），[covers] 是置顶的图、[coverVideo] 是置顶的视频（两个只能有一样），
 * [editing] 是正在写的那一段文字。
 */
data class ComposeUiState(
    val loaded: Boolean = false,
    /** 要编辑的动态已经不存在。 */
    val missing: Boolean = false,
    /** 现在的账户能不能发动态；本地账户只能浏览社区。 */
    val canPublish: Boolean = true,
    val editingId: String? = null,
    /** 标题，选填。 */
    val title: String = "",
    /** 置顶的图的应用内路径，按先后排，可以有多张；没有置顶图是空。 */
    val covers: List<String> = emptyList(),
    /** 置顶的视频的应用内路径，最多一个；有置顶图时是空。 */
    val coverVideo: String? = null,
    /** 正文：一段文字、一张图或一个视频、一个公式各是一块，最后一块永远是文字。 */
    val doc: EditorDoc = EditorDoc.empty(),
    /** 正在写的那一块文字；没有在写正文是空。 */
    val editing: BlockCaret? = null,
    val allowAsExample: Boolean = false,
    /** 发到哪个分区，可以不选。 */
    val zone: PostZone? = null,
    val importing: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    /** 刚打开发布页时页面上的内容：修改时是那条动态原来的样子，新发时是空的。 */
    val opened: ComposeContent = ComposeContent.EMPTY,
) {
    val isEditing: Boolean get() = editingId != null

    /** 现在页面上的内容：会跟着动态存下来的那几样。 */
    val content: ComposeContent
        get() = ComposeContent(title.trim(), markdown.trim(), covers, coverVideo, zone, allowAsExample)

    /** 和刚打开时比有没有改动。有改动又要离开（点「×」或者按返回）时先问一下。 */
    val dirty: Boolean get() = loaded && !missing && content != opened

    /** 有没有置顶（图或视频）。 */
    val hasCover: Boolean get() = covers.isNotEmpty() || coverVideo != null

    private fun blocksOf(kind: MediaKind) = doc.blocks.count { it is EditBlock.Media && MediaKind.of(it.path) == kind }

    /** 图片用了几个名额（上限 [MAX_POST_IMAGES]），置顶的也算。 */
    val pictureCount: Int get() = covers.size + blocksOf(MediaKind.IMAGE)

    /** 视频用了几个名额（上限 [MAX_POST_VIDEOS]），置顶的那个也算。 */
    val videoCount: Int get() = (if (coverVideo != null) 1 else 0) + blocksOf(MediaKind.VIDEO)

    /** 正文里的图片、视频各用了几个名额，不算置顶的：放得下放不下的时候看。 */
    val bodyPictureCount: Int get() = blocksOf(MediaKind.IMAGE)
    val bodyVideoCount: Int get() = blocksOf(MediaKind.VIDEO)

    /** 有照片才能授权用作拍摄示例：置顶有图，或者正文里有图。 */
    val hasPhotos: Boolean get() = pictureCount > 0

    /** 存进动态的正文（Markdown）。 */
    val markdown: String get() = doc.markdown

    /** 只有标题发不出去：正文和置顶（图或视频）至少要有一样。 */
    val canSubmit: Boolean
        get() = loaded && canPublish && !importing && !busy && (markdown.isNotBlank() || hasCover)
}

/** 发布页里会跟着动态存下来的几样东西，拿来比「和刚打开时一样不一样」。 */
data class ComposeContent(
    val title: String,
    val markdown: String,
    val covers: List<String>,
    val coverVideo: String?,
    val zone: PostZone?,
    val allowAsExample: Boolean,
) {
    companion object {
        val EMPTY = ComposeContent("", "", emptyList(), null, null, false)
    }
}

class ComposeViewModel(
    private val container: AppContainer,
    postId: String?,
) : ViewModel() {

    private val _state = MutableStateFlow(ComposeUiState())
    val state: StateFlow<ComposeUiState> = _state.asStateFlow()

    /** 这次打开发布页之后导入进来的图片和视频文件：没跟着动态存下的，离开时删掉。 */
    private val staged = ArrayList<String>()

    /** 发布页已经关了：还在往里导入的文件一导入好就删。 */
    @Volatile
    private var closed = false

    init {
        viewModelScope.launch {
            val post = postId?.let { container.community.post(it) }
            _state.value = if (postId != null && post == null) {
                ComposeUiState(loaded = true, missing = true)
            } else {
                // 老写法的动态（一段文字加顶上一排配图）：第一张配图当置顶图，其余的图和文字一起从正文还原出来
                val loaded = ComposeUiState(
                    loaded = true,
                    editingId = post?.id,
                    title = post?.title.orEmpty(),
                    covers = post?.coverPictures.orEmpty(),
                    coverVideo = post?.coverVideo,
                    doc = post?.let { EditorDoc.fromMarkdown(it.body) } ?: EditorDoc.empty(),
                    allowAsExample = post?.allowAsExample == true,
                    zone = post?.zone,
                )
                // 刚打开时的样子记一份，离开时才知道有没有改动
                loaded.copy(opened = loaded.content)
            }
        }
        // 只有云端账户能发动态：登录、退出之后跟着变
        container.communityAccess(viewModelScope)
            .onEach { allowed -> _state.update { it.copy(canPublish = allowed) } }
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        synchronized(staged) {
            closed = true
            staged.forEach { container.postPhotos.delete(it) }
            staged.clear()
        }
    }

    fun setTitle(value: String) {
        _state.update { it.copy(title = value.take(MAX_POST_TITLE)) }
    }

    /** 正在写的那一块文字变了。 */
    fun setText(id: Long, source: String) {
        _state.update { it.copy(doc = it.doc.setText(id, source)) }
    }

    /** 点了某一段的预览，开始写这一段：光标落在末尾（给了 [position] 就落在那里）。 */
    fun edit(id: Long, position: Int? = null) {
        _state.update { state ->
            // 刚才那一段里要是粘进了带空行的整段，现在拆开
            val doc = state.editing?.takeIf { it.id != id }?.let { state.doc.settle(it.id) } ?: state.doc
            state.copy(doc = doc, editing = state.caret(id, position))
        }
    }

    /** 标题那栏按了「下一项」：从正文的第一段写起。 */
    fun editFirst() {
        _state.value.doc.blocks.firstOrNull { it is EditBlock.Text }?.let { edit(it.id) }
    }

    /** 不写正文了：正在写的那一块里要有空行（粘进来的）就在这时拆开。 */
    fun blur() {
        _state.update { state ->
            state.copy(doc = state.editing?.let { state.doc.settle(it.id) } ?: state.doc, editing = null)
        }
    }

    /**
     * 按了回车：在 [id] 这一块的 [at] 处另起一段，接着写新的一段。返回接着写的那一段的源码。
     * [dropLine] 是收掉一个只有列表记号的行（见 [EditorDoc.split]）。
     */
    fun split(id: Long, at: Int, dropLine: Boolean = false): String {
        var source = ""
        _state.update { state ->
            val (doc, next) = state.doc.split(id, at, dropLine)
            source = (doc.block(next) as? EditBlock.Text)?.source.orEmpty()
            state.copy(doc = doc, editing = state.caret(next, 0))
        }
        return source
    }

    fun moveBlock(id: Long, up: Boolean) {
        _state.update { it.copy(doc = it.doc.move(id, up)) }
    }

    /** 删掉一块。这次导入进来的文件跟着删；原来那条动态自己的文件等保存时再清。 */
    fun removeBlock(id: Long) {
        (_state.value.doc.block(id) as? EditBlock.Media)?.let { deleteFile(it.path) }
        _state.update { it.copy(doc = it.doc.remove(id)) }
    }

    /** 改一个原来就有的公式。 */
    fun setFormula(id: Long, tex: String) {
        val clean = tex.trim()
        if (clean.isEmpty()) return
        _state.update { it.copy(doc = it.doc.setTex(id, clean)) }
    }

    /** 插一个独占一行的公式（见 [InsertPoint]），接着写它后面的一段。 */
    fun insertFormula(at: InsertPoint, tex: String) {
        val clean = tex.trim()
        if (clean.isEmpty()) return
        insert(at) { id -> EditBlock.Formula(id, clean) }
    }

    /** 行内公式写进文字里，插在光标处；当时没有在写的那一段，就接在最后一段文字的末尾。 */
    fun insertInlineFormula(at: InsertPoint, tex: String) {
        val clean = tex.trim()
        if (clean.isEmpty()) return
        val snippet = "${'$'}$clean${'$'}"
        _state.update { state ->
            val doc = state.doc
            val editing = at.textId?.let(doc::block) as? EditBlock.Text
            val target = editing ?: (doc.blocks.lastOrNull { it is EditBlock.Text } as? EditBlock.Text) ?: return@update state
            val position = if (editing != null) at.caret.coerceIn(0, target.source.length) else target.source.length
            val source = target.source.substring(0, position) + snippet + target.source.substring(position)
            state.copy(doc = doc.setText(target.id, source), editing = state.caret(target.id, position + snippet.length))
        }
    }

    fun setConsent(value: Boolean) {
        _state.update { it.copy(allowAsExample = value) }
    }

    /** 发到哪个分区；传 null 是不进任何分区。 */
    fun setZone(zone: PostZone?) {
        _state.update { it.copy(zone = zone) }
    }

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.postPhotos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.postPhotos.discardCapture(target)

    /** 往 [at] 插相册里选的图片。 */
    fun addImages(uris: List<Uri>, at: InsertPoint?) {
        // 正文还没读出来时不插：读出来那一刻整个状态会被换成这条动态原来的样子
        val state = _state.value
        val room = MAX_POST_IMAGES - state.pictureCount
        if (!state.loaded || uris.isEmpty() || room <= 0) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.take(room).mapNotNull { importPicture(it) }
            finishImport(imported, room, at, PICTURE_FAILURE)
        }
    }

    /** 往 [at] 插相册里选的视频。 */
    fun addVideos(uris: List<Uri>, at: InsertPoint?) {
        // 正文还没读出来时不插：读出来那一刻整个状态会被换成这条动态原来的样子
        val state = _state.value
        val room = MAX_POST_VIDEOS - state.videoCount
        if (!state.loaded || uris.isEmpty() || room <= 0) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.take(room).mapNotNull { importVideo(it) }
            finishImport(imported, room, at, VIDEO_FAILURE)
        }
    }

    /** 往 [at] 插刚拍的照片。 */
    fun addFromCapture(target: PhotoStore.CaptureTarget, at: InsertPoint?) {
        val room = MAX_POST_IMAGES - _state.value.pictureCount
        if (!_state.value.loaded || room <= 0) {
            container.postPhotos.discardCapture(target)
            return
        }
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = importPictureFile(target.file.path)
            container.postPhotos.discardCapture(target)
            finishImport(listOfNotNull(imported), room, at, "没能读取刚拍的照片")
        }
    }

    /**
     * 置顶加上相册里选的图。置顶的是视频时不加（两个只能选一个）；图片的名额不够了就少加几张，一张都加不下时说明原因。
     * 正文还没读出来时不加：读出来那一刻整个状态会被换成这条动态原来的样子。
     */
    fun addCoverImages(uris: List<Uri>) {
        val state = _state.value
        val room = MAX_POST_IMAGES - state.pictureCount
        if (!state.loaded || uris.isEmpty() || state.coverVideo != null) return
        if (room <= 0) {
            _state.update { it.copy(error = PICTURE_LIMIT) }
            return
        }
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val imported = uris.take(room).mapNotNull { importPicture(it) }
            _state.update { it.copy(covers = if (imported.isEmpty()) it.covers else it.covers + imported, importing = false, error = if (imported.isEmpty()) PICTURE_FAILURE else null) }
        }
    }

    /** 置顶加上刚拍的照片，规矩同 [addCoverImages]。 */
    fun addCoverFromCapture(target: PhotoStore.CaptureTarget) {
        val state = _state.value
        if (!state.loaded || state.coverVideo != null || MAX_POST_IMAGES - state.pictureCount <= 0) {
            container.postPhotos.discardCapture(target)
            return
        }
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val path = importPictureFile(target.file.path)
            container.postPhotos.discardCapture(target)
            _state.update { it.copy(covers = if (path == null) it.covers else it.covers + path, importing = false, error = if (path == null) "没能读取刚拍的照片" else null) }
        }
    }

    /** 置顶换成相册里的 [uri] 这个视频。只能有一个置顶视频；有置顶图时不收，视频的名额不够了也不收。 */
    fun setCoverVideo(uri: Uri) {
        val state = _state.value
        if (!state.loaded || state.covers.isNotEmpty()) return
        if (state.videoCount >= MAX_POST_VIDEOS) {
            _state.update { it.copy(error = VIDEO_LIMIT) }
            return
        }
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val path = importVideo(uri)
            if (path == null) {
                _state.update { it.copy(importing = false, error = VIDEO_FAILURE) }
                return@launch
            }
            _state.value.coverVideo?.let(::deleteFile)
            _state.update { it.copy(coverVideo = path, importing = false) }
        }
    }

    /** 去掉一张置顶图 [path]。它是这次导入的文件时顺手删掉；原来那条动态自己的文件等保存时再清。 */
    fun removeCover(path: String) {
        deleteFile(path)
        _state.update { it.copy(covers = it.covers - path) }
    }

    /** 不置顶视频了。 */
    fun removeCoverVideo() {
        _state.value.coverVideo?.let(::deleteFile)
        _state.update { it.copy(coverVideo = null) }
    }

    /** 置顶全部去掉：置顶的图和置顶的视频都不要了。 */
    fun clearCovers() {
        val state = _state.value
        state.covers.forEach(::deleteFile)
        state.coverVideo?.let(::deleteFile)
        _state.update { it.copy(covers = emptyList(), coverVideo = null) }
    }

    fun submit(onDone: () -> Unit) {
        val current = _state.value
        if (!current.canSubmit) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val draft = PostDraft.of(
                content = current.markdown,
                covers = current.covers,
                coverVideo = current.coverVideo,
                title = current.title,
                zone = current.zone,
                allowAsExample = current.allowAsExample,
            )
            val saved = current.editingId?.let { container.community.update(it, draft) } ?: container.community.publish(draft)
            if (saved == null) {
                _state.update { it.copy(busy = false, error = "没能保存，请再试一次") }
                return@launch
            }
            // 导入的文件都跟着这条动态存下了
            synchronized(staged) { staged.clear() }
            _state.update { it.copy(busy = false) }
            onDone()
        }
    }

    /** 正在写的那一块换成 [id]、光标落在 [position]：编号加一，界面就知道又该对齐一次。 */
    private fun ComposeUiState.caret(id: Long, position: Int?) = BlockCaret(id, position, (editing?.stamp ?: 0) + 1)

    /** 插几块到 [at]，顺序不变。返回新的文档，和接着写的那一块文字的编号。 */
    private fun EditorDoc.withInserted(at: InsertPoint, blocks: List<(Long) -> EditBlock>): Pair<EditorDoc, Long> {
        if (blocks.isEmpty()) return this to -1
        val (split, tail) = insertAtCaret(at.textId, at.caret, blocks.first())
        var doc = split
        blocks.drop(1).forEach { block ->
            doc = doc.insert(doc.indexOf(tail), block(doc.nextId)).copy(nextId = doc.nextId + 1)
        }
        return doc to tail
    }

    private fun insert(at: InsertPoint, make: (Long) -> EditBlock) {
        _state.update { state ->
            val (doc, tail) = state.doc.withInserted(at, listOf(make))
            state.copy(doc = doc, editing = state.caret(tail, 0))
        }
    }

    /** 并入导入好的文件：插到 [at]，接着写后面的字；超出上限的那些导入文件随即删掉。 */
    private fun finishImport(imported: List<String>, room: Int, at: InsertPoint?, failure: String) {
        imported.drop(room).forEach(::deleteFile)
        val added = imported.take(room)
        if (added.isEmpty()) {
            _state.update { it.copy(importing = false, error = failure) }
            return
        }
        _state.update { state ->
            val blocks = added.map { path -> { id: Long -> EditBlock.Media(id, path) } }
            val (doc, tail) = state.doc.withInserted(at ?: InsertPoint(null, 0), blocks)
            state.copy(doc = doc, importing = false, editing = state.caret(tail, 0))
        }
    }

    private suspend fun importPicture(uri: Uri): String? =
        withContext(NonCancellable) { container.postPhotos.import(uri)?.also(::keep) }

    private suspend fun importPictureFile(path: String): String? =
        withContext(NonCancellable) { container.postPhotos.importFile(path)?.also(::keep) }

    private suspend fun importVideo(uri: Uri): String? =
        withContext(Dispatchers.IO + NonCancellable) { container.postVideos.import(uri)?.also(::keep) }

    /** 导入好的文件记下来：没能跟着动态存下的，离开发布页时删掉。发布页已经关了就当场删。 */
    private fun keep(path: String) = synchronized(staged) {
        if (closed) container.postPhotos.delete(path) else staged += path
    }

    /** 删掉这次导入进来的一个文件；不是这次导入的（原来那条动态自己的）不动。 */
    private fun deleteFile(path: String) {
        val mine = synchronized(staged) { staged.remove(path) }
        if (!mine) return
        container.postPhotos.delete(path)
        if (MediaKind.of(path) == MediaKind.VIDEO) VideoFrames.forget(path)
    }
}

/**
 * 发布或编辑一条动态，版式参考 bilibili 的图文编辑器：整页白底，顶栏是「×」、居中的标题和右边的「发布」胶囊
 * （没内容时是淡粉色、点不了）。往下依次是置顶图或视频的格子、选填的标题、正文、话题、分区和拍摄示例授权。
 *
 * 正文按段编辑（用户 2026-12-14 选的）：每一段平时显示排版后的样子，点了才在原位置出现输入框写 Markdown 源码；
 * 图、视频、公式各占一块，从底下的工具栏插在光标处。工具栏贴在键盘上面。回车另起一段。
 * 只有云端账户能发动态：本地账户进来时发布按钮不可用，页面上给出原因（[onSignIn] 进入账户页）。
 */
@Composable
fun ComposeScreen(
    postId: String?,
    onClose: () -> Unit,
    onSignIn: () -> Unit,
) {
    val vm: ComposeViewModel = appViewModel(key = "compose") { ComposeViewModel(it, postId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val field = remember { BodyField() }
    val focusManager = LocalFocusManager.current

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }
    var showTerms by remember { mutableStateOf(false) }
    var formula by remember { mutableStateOf<FormulaRequest?>(null) }
    // 选图、选视频之前先记下插在哪儿：系统相册打开的时候输入框会失去焦点，回来就不知道光标在哪了
    var pendingInsert by remember { mutableStateOf<InsertPoint?>(null) }
    // 有改动又要离开：先问一下。正在保存时不让走：存到一半走掉，这次导入的文件会被当成没人用的删掉，动态里就是坏图
    var confirmLeave by remember { mutableStateOf(false) }
    fun leave() {
        when {
            state.busy -> Unit
            state.dirty -> confirmLeave = true
            else -> onClose()
        }
    }
    BackHandler(enabled = state.busy || state.dirty) { if (!state.busy) confirmLeave = true }

    // 标题是一个输入框。内容载入之后（或者换成编辑另一条动态时）把它填进输入框；之后以输入框为准，改动同步给 viewModel
    val titleField = rememberTextFieldState()
    LaunchedEffect(state.loaded, state.editingId) {
        if (state.loaded) titleField.edit { replace(0, length, state.title) }
    }
    LaunchedEffect(titleField) {
        snapshotFlow { titleField.text.toString() }.collect { vm.setTitle(it) }
    }

    // 现在往哪儿插：正在写的那一段的光标处；没在写文字就接在最后
    fun insertPoint() = InsertPoint(state.editing?.id, if (state.editing == null) 0 else field.caret)

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_POST_IMAGES),
    ) { uris ->
        val at = pendingInsert
        pendingInsert = null
        vm.addImages(uris, at)
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_POST_VIDEOS),
    ) { uris ->
        val at = pendingInsert
        pendingInsert = null
        vm.addVideos(uris, at)
    }
    // 置顶的图可以一次选好几张；置顶的视频只能有一个，和图分开选，两个不会选混
    val coverImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_POST_IMAGES),
    ) { uris -> vm.addCoverImages(uris) }
    val coverVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setCoverVideo(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        val at = pendingInsert
        pendingCapture = null
        pendingInsert = null
        if (target != null) {
            when {
                !saved -> vm.discardCapture(target)
                // 拍之前没记插入位置的，是给置顶拍的
                at == null -> vm.addCoverFromCapture(target)
                else -> vm.addFromCapture(target, at)
            }
        }
    }

    PageInk {
        // 公式的预览要靠一个挂在窗口上的 WebView
        FormulaHost()
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(start = 4.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = ::leave, enabled = !state.busy) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭")
                }
                Text(
                    text = if (state.isEditing) "编辑动态" else "发布动态",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                PublishButton(
                    text = if (state.isEditing) "保存" else "发布",
                    enabled = state.canSubmit,
                    busy = state.busy,
                    onClick = { vm.submit(onClose) },
                )
            }

            when {
                !state.loaded -> Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.missing -> Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                    EmptyState(
                        icon = Icons.Outlined.Edit,
                        title = "动态不存在",
                        subtitle = "它可能已经被删除",
                        modifier = Modifier.fillMaxWidth(),
                        actionLabel = "返回",
                        onAction = onClose,
                    )
                }

                else -> Column(Modifier.weight(1f)) {
                    val length = state.markdown.length
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            // 点在空白的地方：不写正文了，键盘收起
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    focusManager.clearFocus()
                                    vm.blur()
                                }
                            }
                            .padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(2.dp))
                        // 本地账户只能浏览社区：发布按钮不可用，这里给出原因和去账户页的入口
                        if (!state.canPublish) {
                            SignInNotice(onSignIn = onSignIn)
                            Spacer(Modifier.height(12.dp))
                        }

                        CoverSlot(
                            covers = state.covers,
                            coverVideo = state.coverVideo,
                            importing = state.importing,
                            onAddPictures = {
                                coverImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onShoot = {
                                val target = vm.newCaptureTarget()
                                pendingCapture = target
                                pendingInsert = null
                                camera.launch(target.uri)
                            },
                            onPickVideo = {
                                coverVideoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            onRemove = vm::removeCover,
                            onRemoveVideo = vm::removeCoverVideo,
                            onClear = vm::clearCovers,
                        )
                        Spacer(Modifier.height(14.dp))

                        BareField(
                            state = titleField,
                            limit = MAX_POST_TITLE,
                            placeholder = "给作品起个标题（选填）",
                            textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            singleLine = true,
                            imeAction = ImeAction.Next,
                            onKeyboardAction = { vm.editFirst() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) vm.blur() }
                                .heightIn(min = 44.dp),
                        )
                        if (titleField.text.isNotEmpty()) {
                            Counter("${titleField.text.length} / $MAX_POST_TITLE")
                            Spacer(Modifier.height(4.dp))
                        }

                        Spacer(Modifier.height(6.dp))
                        BodyBlocks(
                            doc = state.doc,
                            caret = state.editing,
                            field = field,
                            onEdit = { vm.edit(it) },
                            onText = vm::setText,
                            onSplit = vm::split,
                            onMove = vm::moveBlock,
                            onRemove = vm::removeBlock,
                            onEditFormula = { id, tex -> formula = FormulaRequest(tex, blockId = id) },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "图片 ${state.pictureCount}/$MAX_POST_IMAGES · 视频 ${state.videoCount}/$MAX_POST_VIDEOS" +
                                if (length >= MAX_POST_CONTENT * 4 / 5) " · 正文 $length/$MAX_POST_CONTENT" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(Modifier.height(16.dp))
                        val plain = remember(state.markdown) { Markdown.plainText(state.markdown) }
                        TopicRow(topics = remember(plain) { PostTopics.extract(plain) })

                        Spacer(Modifier.height(14.dp))
                        ZoneRow(zone = state.zone, onPick = vm::setZone)

                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(4.dp))
                        ConsentRow(
                            checked = state.allowAsExample,
                            enabled = state.hasPhotos,
                            onChange = vm::setConsent,
                            onReadTerms = { showTerms = true },
                        )

                        state.error?.let { error ->
                            Spacer(Modifier.height(12.dp))
                            ErrorNotice(error)
                        }
                        Spacer(Modifier.height(24.dp))
                    }

                    EditorToolbar(
                        field = field,
                        styling = state.editing != null,
                        picturesLeft = MAX_POST_IMAGES - state.pictureCount,
                        videosLeft = MAX_POST_VIDEOS - state.videoCount,
                        onPickImages = {
                            pendingInsert = insertPoint()
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onShoot = {
                            val target = vm.newCaptureTarget()
                            pendingCapture = target
                            pendingInsert = insertPoint()
                            camera.launch(target.uri)
                        },
                        onPickVideos = {
                            pendingInsert = insertPoint()
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        onFormula = { formula = FormulaRequest("", at = insertPoint()) },
                    )
                }
            }
        }
    }

    formula?.let { request ->
        FormulaDialog(
            request = request,
            onDismiss = { formula = null },
            onConfirm = { tex, display ->
                formula = null
                when {
                    request.blockId != null -> vm.setFormula(request.blockId, tex)
                    display -> vm.insertFormula(request.at ?: InsertPoint(null, 0), tex)
                    else -> vm.insertInlineFormula(request.at ?: InsertPoint(null, 0), tex)
                }
            },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(if (state.isEditing) "放弃这次修改？" else "放弃这条动态？") },
            text = { Text(if (state.isEditing) "改动还没有保存，离开就没了。" else "写的内容还没有发布，离开就没了。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onClose()
                }) { Text("放弃", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("继续编辑") } },
        )
    }

    if (showTerms) {
        AlertDialog(
            onDismissRequest = { showTerms = false },
            title = { Text(EXAMPLE_CONSENT_TITLE) },
            text = { Text(EXAMPLE_CONSENT_TEXT) },
            confirmButton = { TextButton(onClick = { showTerms = false }) { Text("知道了") } },
        )
    }
}

/** 顶栏右边的「发布」：能发时是粉紫渐变、白字；发不了时是淡粉色、浅字，点了没有反应。 */
@Composable
private fun PublishButton(text: String, enabled: Boolean, busy: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val brush = brandBrush(saturated = true)
    val fill by animateFloatAsState(if (enabled) 1f else 0f, Motion.change(), label = "publishFill")
    val colour by animateColorAsState(
        if (enabled) onBrandColor() else scheme.secondary.copy(alpha = 0.55f),
        Motion.change(),
        label = "publishText",
    )
    Row(
        modifier = Modifier
            .height(32.dp)
            .width(64.dp)
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(CircleShape)
            .background(scheme.secondaryContainer.copy(alpha = 0.45f))
            .drawWithContent {
                drawRect(brush = brush, alpha = fill)
                drawContent()
            }
            .clickable(interactionSource = source, enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colour)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge, color = colour)
        }
    }
}

/** 话题那一行：正文里写的 #话题 会显示在这里；没有话题时给一句提示。 */
@Composable
private fun TopicRow(topics: List<String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Outlined.Tag,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        if (topics.isEmpty()) {
            Text(
                text = "在正文里写 #话题，会被自动识别，方便别人搜到",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TopicChips(topics, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 分区那一行：发到哪个分区。点一枚选中，再点一次取消；一枚都不选的话，这条动态只出现在「探索」里。
 * 下面一句话说选了之后发到哪儿；选没选都有这一行，选的时候下面的内容不会上下跳。字体放大时四枚放不下一行，会自己换行。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZoneRow(zone: PostZone?, onPick: (PostZone?) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Category,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "发到哪个分区",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PostZone.entries.forEach { item ->
                FeedPill(
                    text = item.label,
                    selected = zone == item,
                    onClick = { onPick(if (zone == item) null else item) },
                    outlined = true,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (zone == null) "不选分区的话，这条动态只出现在「探索」里" else "会发到「${zone.label}」里",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 拍摄示例授权：自愿勾选，不勾选也能发布。 */
@Composable
private fun ConsentRow(
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    onReadTerms: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (enabled) it.clickable { onChange(!checked) } else it },
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text("同意用作拍摄示例", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                if (enabled) {
                    "量体第一步的拍摄要点里会展示这些照片，帮助其他用户拍出合格的照片。"
                } else {
                    "给这条动态加上照片后，可以授权把它们用作拍摄示例。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onReadTerms,
                contentPadding = PaddingValues(0.dp),
            ) { Text("查看授权说明") }
        }
    }
}
