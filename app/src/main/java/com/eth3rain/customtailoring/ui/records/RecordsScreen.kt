package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.data.remote.CloudMeasurement
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.components.MascotPose
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.PageCountBand
import com.eth3rain.customtailoring.ui.components.PageEmptyState
import com.eth3rain.customtailoring.ui.components.displayName
import com.eth3rain.customtailoring.ui.components.inModule
import com.eth3rain.customtailoring.ui.community.PageInk
import kotlinx.coroutines.launch

class RecordsViewModel(container: AppContainer) : ViewModel() {
    private val repository = container.records
    val settings = container.settings.settings
    val cloudMeasurements = container.cloudMeasurements

    val records = repository.records

    init {
        viewModelScope.launch { repository.ensureLoaded() }
    }

    fun restore(detail: CloudMeasurement, onOpen: (String) -> Unit) {
        viewModelScope.launch {
            val body = detail.body
            val profile = FlowProfile(detail.sex, body.heightCm, body.weightKg, confirmed = true)
            val message = FlowMessage(1L, FlowRole.ASSISTANT, "已从云端恢复本次量体。", card = FlowCard(measurements = body))
            val record = TailoringRecord(
                id = java.util.UUID.randomUUID().toString(), createdAt = System.currentTimeMillis(),
                module = FlowModule.MEASURE, name = "云端体型", measurements = body, hints = profile.toHints(),
                flow = FlowState(FlowStage.MEASURE, profile, body, messages = listOf(message)),
            )
            onOpen(repository.save(record).id)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}

/**
 * 「我的记录」：体型、版型和试穿都保存在本机。版式参考 LOFTER 自己的作品列表（2026-12-14 对着手机上的 LOFTER 8.3.80 量的）：
 * 返回键和标题下面是一排分类标签（全部 / 体型 / 版型 / 试穿），再下面一行浅底的计数，然后是两列卡片（见 [RecordCard]）。
 * LOFTER 的作品卡片是图片为主的，量的时候那个账号里没有作品、卡片没量到；卡片是照着社区信息流的卡片做的，封面有图放图、没有图用渐变底加图标（见 [RecordCard]）。
 * 这一套（分类标签、计数行、空状态）的零件在 `ui/components/ListPageChrome.kt`，「我的动态」用的也是它们。
 * 点卡片进详情页（重命名、删除、继续对话都在那里）；卡片封面右上角的「⋯」也可以直接删除。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordsScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val vm: RecordsViewModel = appViewModel { RecordsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle(initialValue = com.eth3rain.customtailoring.data.local.AppSettings())
    var showCloud by remember { mutableStateOf(false) }
    val records by vm.records.collectAsStateWithLifecycle()
    // 选中的那一类；全部时为空
    var filter by rememberSaveable { mutableStateOf<FlowModule?>(null) }
    val shown = remember(records, filter) { records.inModule(filter) }
    var pendingDelete by remember { mutableStateOf<TailoringRecord?>(null) }
    val now = remember { System.currentTimeMillis() }

    PageInk {
        Column(Modifier.fillMaxSize()) {
            // 标题和分类标签在同一块底色上，一直铺到状态栏后面
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                BackTopBar(title = "我的记录", onBack = onBack)
                if (settings.useHumanet) {
                    TextButton(onClick = { showCloud = true }) { Text("云端量体记录") }
                }
                RecordTabs(selected = filter, onSelect = { filter = it })
            }

            PageCountBand(recordCountLabel(filter, shown.size))

            if (shown.isEmpty()) {
                // 量体那一类和「全部」空着时可以去量体；版型、试穿要从底栏中间的加号进
                val canMeasure = filter == null || filter == FlowModule.MEASURE
                PageEmptyState(
                    illustration = if (filter == null) {
                        { Mascot(MascotPose.BOOK, 112.dp) }
                    } else null,
                    icon = when (filter) {
                        FlowModule.MEASURE -> RecordKind.BODY
                        FlowModule.PATTERN -> RecordKind.PATTERN
                        FlowModule.TRYON -> RecordKind.TRYON
                        null -> RecordKind.PLAIN
                    }.icon(),
                    title = when (filter) {
                        FlowModule.MEASURE -> "还没有体型"
                        FlowModule.PATTERN -> "还没有版型"
                        FlowModule.TRYON -> "还没有试穿"
                        null -> "还没有记录"
                    },
                    subtitle = when (filter) {
                        FlowModule.MEASURE -> "完成一次量体后，量体数据会存成体型，显示在这里"
                        FlowModule.PATTERN -> "在底栏中间的「+」里点「制版」，选一个体型就能开始"
                        FlowModule.TRYON -> "在底栏中间的「+」里点「试穿」，选一个体型就能开始"
                        null -> "完成一次量体后，结果会显示在这里"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    actionLabel = if (canMeasure) "开始量体" else null,
                    onAction = if (canMeasure) onCreate else null,
                )
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 32.dp),
                    verticalItemSpacing = 8.dp,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { record ->
                        RecordCard(
                            record = record,
                            now = now,
                            onOpen = { onOpen(record.id) },
                            onDelete = { pendingDelete = record },
                        )
                    }
                }
            }
        }
    }

    if (showCloud) CloudMeasurementsDialog(vm.cloudMeasurements, onRestore = {
        showCloud = false
        vm.restore(it, onOpen)
    }, onDismiss = { showCloud = false })

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条记录？") },
            text = { Text("「${record.displayName()}」及其照片会被删除，且无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(record.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}
