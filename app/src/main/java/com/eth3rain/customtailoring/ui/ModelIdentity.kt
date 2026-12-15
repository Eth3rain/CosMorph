package com.eth3rain.customtailoring.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.ui.components.BrandButton
import com.eth3rain.customtailoring.ui.components.ModelAvatar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 大模型在对话里的头像和名字。设置还没读到之前先按默认的样子显示。 */
class ModelIdentityViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    /** 从相册里选了一张做头像。 */
    fun setAvatar(uri: Uri) {
        viewModelScope.launch { container.modelAvatar.set(uri) }
    }

    /** 恢复默认的涂鸦头像。 */
    fun clearAvatar() {
        viewModelScope.launch { container.modelAvatar.clear() }
    }

    /** 改名字；去掉首尾空白、截到上限这些由设置那边做，读出来的就是整理过的。 */
    fun setName(raw: String) {
        viewModelScope.launch { container.settings.update { it.copy(modelName = raw) } }
    }
}

/**
 * 换大模型头像和名字的面板，从下面弹出来。对话页顶栏上点模型的头像、设置里的「模型头像与名字」都打开这一个。
 * 改动即时保存：选完图、改完名字，对话里马上就换了。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelIdentitySheet(onDismiss: () -> Unit) {
    val vm: ModelIdentityViewModel = appViewModel { ModelIdentityViewModel(it) }
    val identity by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // 只停在全展开这一档（面板不长，不用半展开）。藏起来的那一档也要列上：面板是从那里弹出来的，不列会崩
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

    fun close() {
        // 先收下去、收完了再关掉，不是一下子消失
        scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) onDismiss() }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::setAvatar)
    }

    val nameField = rememberTextFieldState(initialText = identity.modelName)
    LaunchedEffect(nameField) {
        snapshotFlow { nameField.text.toString() }.collect { vm.setName(it) }
    }
    LaunchedEffect(identity.modelName) {
        // 存下来的名字和输入框里的不一样时（多打了字、打了换行）以存下来的为准；输入框空着的时候不动它
        val typed = nameField.text.toString()
        if (typed.isNotBlank() && typed != identity.modelName) nameField.edit { replace(0, length, identity.modelName) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "模型的头像和名字",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = ::close) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭")
                }
            }

            Spacer(Modifier.height(12.dp))
            ModelAvatar(avatarPath = identity.modelAvatar, size = 88.dp)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrandButton(
                    text = "从相册选择",
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = vm::clearAvatar,
                    enabled = identity.modelAvatar != null,
                    modifier = Modifier.weight(1f),
                ) { Text("恢复默认", maxLines = 1) }
            }

            Spacer(Modifier.height(20.dp))
            TextField(
                state = nameField,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("名字") },
                supportingText = { Text("${nameField.text.length} / ${AppSettings.MAX_MODEL_NAME}") },
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = InputTransformation.maxLengthTrim(AppSettings.MAX_MODEL_NAME),
                shape = MaterialTheme.shapes.large,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "量体、制版、试穿和使用向导的对话里都显示这一个。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(20.dp))
            BrandButton(text = "完成", onClick = ::close, modifier = Modifier.fillMaxWidth())
        }
    }
}
