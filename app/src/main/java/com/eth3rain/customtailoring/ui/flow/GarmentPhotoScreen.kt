package com.eth3rain.customtailoring.ui.flow

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.MAX_GARMENT_PHOTOS
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BottomActions
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.components.MascotPose
import com.eth3rain.customtailoring.ui.components.PhotoGrid

/**
 * 制版、试穿的第一步：上传要照着做的衣服照片（至少 1 张、最多 [MAX_GARMENT_PHOTOS] 张）。
 * 联网模式导入后自动审核，全部通过才能点「下一步」：能从体型直接开始就进对话，否则去选一个体型。
 * [sourceId] 是从哪条记录接着去试穿（量体或制版），从头开始时为空。
 */
@Composable
fun GarmentPhotoScreen(
    module: FlowModule,
    sourceId: String?,
    keepGarment: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onDemoReady: (() -> Unit)? = null,
    onOpenFlow: (String) -> Unit,
    onOpenPick: (FlowModule) -> Unit,
) {
    val vm: GarmentPhotoViewModel = appViewModel(key = "garment/${module.name}/${sourceId.orEmpty()}/$keepGarment") {
        GarmentPhotoViewModel(it, module, sourceId, keepGarment, demo = onDemoReady != null)
    }
    val state by vm.state.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_GARMENT_PHOTOS),
    ) { uris -> vm.addFromUris(uris) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addFromCapture(target) else vm.discardCapture(target)
        }
    }

    fun takePhoto() {
        val target = vm.newCaptureTarget()
        pendingCapture = target
        camera.launch(target.uri)
    }

    fun pickPhotos() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(vm) {
        vm.notices.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(vm) {
        vm.step.collect { step ->
            when (step) {
                is GarmentStart.OpenFlow -> onOpenFlow(step.recordId)
                is GarmentStart.OpenPicker -> onOpenPick(step.module)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "AI ${module.label}", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("上传衣服照片", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "先传要${if (module == FlowModule.PATTERN) "制版" else "试穿"}的衣服照片，至少 1 张、最多 $MAX_GARMENT_PHOTOS 张。${if (onDemoReady != null) "固定演示仅在本机使用照片。" else "联网模式下选图后自动审核。"}固定样例不随图片变化。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Mascot(if (module == FlowModule.PATTERN) MascotPose.PATTERN else MascotPose.TRYON, 68.dp)
            }
            Spacer(Modifier.height(16.dp))
            GarmentTips()

            Spacer(Modifier.height(24.dp))
            Text("选择照片", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "可以拍照，也可以从相册里选；正面拍一张，背面和细节可加拍",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            val canAdd = !state.locked && state.photoPaths.size < MAX_GARMENT_PHOTOS
            if (state.photoPaths.isEmpty()) {
                Button(
                    onClick = ::takePhoto,
                    enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("拍照")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = ::pickPhotos,
                    enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("从相册选择")
                }
            } else {
                Text("已选 ${state.photoPaths.size} 张", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                PhotoGrid(state.photoPaths, onRemove = if (state.locked) null else vm::removePhoto, problems = state.photoProblems)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = ::takePhoto, enabled = canAdd, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("拍照", maxLines = 1)
                    }
                    OutlinedButton(onClick = ::pickPhotos, enabled = canAdd, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("相册", maxLines = 1)
                    }
                }
            }

            if (state.importing) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    "正在处理照片…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorNotice(it)
            }
            Spacer(Modifier.height(24.dp))
        }

        BottomActions {
            val problemCount = state.photoPaths.count { it in state.photoProblems }
            val reviewError = state.reviewError
            when {
                state.reviewing -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(GARMENT_PROGRESS, style = MaterialTheme.typography.bodyMedium)
                }

                reviewError != null -> ErrorNotice(
                    text = reviewError,
                    actionLabel = "重试",
                    onAction = vm::retryReview,
                )

                problemCount > 0 -> ErrorNotice(
                    text = "有 $problemCount 张照片不符合要求，暂时不能进入下一步。请按照片下的提示替换或移除。",
                )
            }
            if (state.reviewErrorAction != null) {
                OutlinedButton(onClick = onOpenSettings) { Text("设置量体服务地址") }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onDemoReady ?: { vm.next() },
                enabled = state.canProceed,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("下一步") }
        }
    }
}

/** 一条衣服照片的拍摄要点。 */
private data class GarmentTip(val icon: ImageVector, val title: String, val detail: String)

private val GARMENT_TIPS = listOf(
    GarmentTip(Icons.Outlined.Checkroom, "整件入镜", "把衣服平铺或挂起来拍，领口、袖子和下摆都拍进去"),
    GarmentTip(Icons.Outlined.Wallpaper, "光线充足", "找光线均匀的地方，避免逆光、反光和明显阴影"),
    GarmentTip(Icons.Outlined.PhotoLibrary, "可加拍细节", "背面、领口、袖口或面料纹理都可以多拍一张"),
)

@Composable
private fun GarmentTips() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("拍摄要点", style = MaterialTheme.typography.titleSmall)
        GARMENT_TIPS.forEach { tip ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    tip.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(tip.title, style = MaterialTheme.typography.labelLarge)
                    Text(
                        tip.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
