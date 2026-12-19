package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.displayName
import com.eth3rain.customtailoring.ui.components.sourceSummary
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SourcePickerViewModel(
    private val container: AppContainer,
    private val module: FlowModule,
) : ViewModel() {
    /** 能用的记录：制版、试穿都从体型开始，列的是体型。 */
    val sources: StateFlow<List<TailoringRecord>> = container.records.records
        .map { it.sourcesFor(module) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 记录读完了没有。读完之前不说「还没有体型」。 */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** 刚选的那条已经不能用了（比如列出来之后被删掉）。 */
    private val _unavailable = MutableStateFlow(false)
    val unavailable: StateFlow<Boolean> = _unavailable.asStateFlow()

    /** 开出了新对话时发出它的记录编号，页面跳过去。 */
    private val _opened = Channel<String>(Channel.BUFFERED)
    val opened: Flow<String> = _opened.receiveAsFlow()

    /** 衣服照片不在了（比如应用被系统回收过）：先去重新上传衣服照片。 */
    private val _needPhotos = Channel<String>(Channel.BUFFERED)
    val needPhotos: Flow<String> = _needPhotos.receiveAsFlow()

    init {
        viewModelScope.launch {
            container.records.ensureLoaded()
            _loaded.value = true
        }
    }

    /** 用这条记录开一段新对话，用的是它的体型，并带上刚才传好的衣服照片。 */
    fun choose(sourceId: String) {
        val photos = container.garmentDraft.peek(module.name)
        if (photos.isEmpty()) {
            viewModelScope.launch { _needPhotos.send(Routes.garmentPhotos(module)) }
            return
        }
        viewModelScope.launch {
            container.profile.ensureLoaded()
            val started = container.records.startModule(module, sourceId, container.profile.current(), garmentPhotos = photos)
            if (started != null) {
                container.garmentDraft.clear(module.name)
                _opened.send(started.id)
            } else {
                _unavailable.value = true
            }
        }
    }
}

/**
 * 制版、试穿开始之前的选择页：列出能用的体型，点一条就开一段新对话。试穿不依赖制版，所以两个模块选的都是体型。
 * 能用的一个都没有时是空状态，给出「去量体」。
 * [onOpenFlow] 是开出来的那段对话的记录编号；[onOpen] 是空状态按钮要去的页面（拍照量体）。
 */
@Composable
fun SourcePickerScreen(
    module: FlowModule,
    onBack: () -> Unit,
    onOpenFlow: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    val vm: SourcePickerViewModel = appViewModel(key = "pick/${module.name}") { SourcePickerViewModel(it, module) }
    val sources by vm.sources.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val unavailable by vm.unavailable.collectAsStateWithLifecycle()

    LaunchedEffect(vm) {
        vm.opened.collect { onOpenFlow(it) }
    }
    LaunchedEffect(vm) {
        vm.needPhotos.collect { onOpen(it) }
    }

    // 量体不用选，路由里写量体时当成制版
    val patterning = module != FlowModule.TRYON

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "选一个体型", onBack = onBack)

        when {
            !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            sources.isEmpty() -> EmptyState(
                icon = if (patterning) Icons.Outlined.Straighten else Icons.Outlined.ViewInAr,
                title = "还没有体型",
                subtitle = "先量一次体。量体数据会存成体型，以后制版和试穿都能反复用",
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
                actionLabel = "去量体",
                onAction = { onOpen(Routes.measure()) },
            )

            else -> Column(Modifier.weight(1f)) {
                Text(
                    if (patterning) "用哪个体型来制版？点一个就开始" else "用哪个体型来试穿？点一个就开始",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                if (unavailable) {
                    ErrorNotice(
                        text = "刚选的那条已经不能用了，换一条试试",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                LazyColumn(
                    modifier = Modifier.navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                ) {
                    items(sources, key = { it.id }) { record ->
                        SourceRow(record = record, onClick = { vm.choose(record.id) })
                        Spacer(Modifier.size(8.dp))
                    }
                }
            }
        }
    }
}

/** 选择页里的一条：名字、一句话摘要（资料），日期。 */
@Composable
private fun SourceRow(record: TailoringRecord, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    record.displayName(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(4.dp))
            Text(
                record.sourceSummary(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(2.dp))
            Text(
                Formats.dateTime(record.updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
