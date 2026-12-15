package com.eth3rain.customtailoring.ui.me

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.community.PageInk
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BoundTextField
import com.eth3rain.customtailoring.ui.components.WheelSheet
import com.eth3rain.customtailoring.util.Formats
import com.eth3rain.customtailoring.util.WheelNumber
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    val profile: StateFlow<UserProfile> = container.profile.profile

    init {
        viewModelScope.launch { container.profile.ensureLoaded() }
    }

    fun update(transform: (UserProfile) -> UserProfile) {
        viewModelScope.launch { container.profile.update(transform) }
    }

    /** 从相册选一张做头像；换下来的头像文件随即删除。 */
    fun setAvatar(uri: Uri) {
        viewModelScope.launch {
            val imported = container.photos.import(uri) ?: return@launch
            val previous = container.profile.current().avatarPath
            container.profile.update { it.copy(avatarPath = imported) }
            previous?.let(container.photos::delete)
        }
    }

    fun removeAvatar() {
        viewModelScope.launch {
            val previous = container.profile.current().avatarPath ?: return@launch
            container.profile.update { it.copy(avatarPath = null) }
            container.photos.delete(previous)
        }
    }
}

/** 正在用滚轮调的那一项：它的滚轮，和选中之后怎么写进资料。 */
private class Tuning(
    val number: WheelNumber,
    val apply: (UserProfile, Double) -> UserProfile,
)

/**
 * 个人资料页。昵称、性别、简介改动即时保存；身高、体重、年龄点开是从下面弹出的滚轮面板（见 [WheelSheet]），点「确定」才保存，点「取消」不变。
 * 整页包在 [PageInk] 里：这页不在底栏那层 Scaffold 里面，不包的话文字默认是纯黑，暗色主题下看不见（2026-12-14 用户指出「头像」「性别」两处）。
 */
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val vm: ProfileViewModel = appViewModel { ProfileViewModel(it) }
    val profile by vm.profile.collectAsStateWithLifecycle()
    var tuning by remember { mutableStateOf<Tuning?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::setAvatar)
    }

    PageInk {
        Column(Modifier.fillMaxSize()) {
            BackTopBar(title = "个人资料", onBack = onBack)

            // 键盘弹出来时这一段跟着缩短，正在输的那一格滑得到键盘上面
            Column(
                modifier = Modifier
                    .weight(1f)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
            ) {
                Spacer(Modifier.height(12.dp))
                AvatarRow(
                    avatarPath = profile.avatarPath,
                    onPick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onRemove = vm::removeAvatar,
                )
                Spacer(Modifier.height(20.dp))

                BoundTextField(
                    value = profile.nickname,
                    onValueChange = { nickname -> vm.update { it.copy(nickname = nickname.take(UserProfile.MAX_NICKNAME)) } },
                    label = "昵称",
                    supportingText = "${profile.nickname.length} / ${UserProfile.MAX_NICKNAME}",
                )
                Spacer(Modifier.height(16.dp))

                Text("性别", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SexSelector(profile.sex, onSelect = { sex -> vm.update { it.copy(sex = sex) } })
                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WheelPickerBox(
                        label = "身高",
                        valueText = profile.heightCm?.let { "${Formats.plain(it)} cm" },
                        onClick = {
                            tuning = Tuning(WheelNumber.height(profile.heightCm)) { it, value -> it.copy(heightCm = value) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    WheelPickerBox(
                        label = "体重",
                        valueText = profile.weightKg?.let { "${Formats.plain(it)} kg" },
                        onClick = {
                            tuning = Tuning(WheelNumber.weight(profile.weightKg)) { it, value -> it.copy(weightKg = value) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                WheelPickerBox(
                    label = "年龄",
                    valueText = profile.age?.let { "$it 岁" },
                    onClick = {
                        tuning = Tuning(WheelNumber.age(profile.age?.toDouble())) { it, value -> it.copy(age = value.toInt()) }
                    },
                    modifier = Modifier.fillMaxWidth(0.48f),
                )
                Spacer(Modifier.height(16.dp))

                BoundTextField(
                    value = profile.bio,
                    onValueChange = { bio -> vm.update { it.copy(bio = bio.take(UserProfile.MAX_BIO)) } },
                    label = "简介（选填）",
                    placeholder = "介绍一下自己",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    supportingText = "${profile.bio.length} / ${UserProfile.MAX_BIO}",
                )
                Spacer(Modifier.height(20.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        "量体时，大模型会读取你的性别、身高和体重。三项都填好，开始量体后就可以直接采用。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // 点「确定」才保存。没填过时滚轮停在默认的 168 / 62 / 25 上，不滑动直接点「确定」也算填上了
    tuning?.let { target ->
        WheelSheet(
            number = target.number,
            onDismiss = { tuning = null },
            onPick = { index -> vm.update { target.apply(it, target.number.values[index]) } },
        )
    }
}

/**
 * 点开滚轮的那一格：样子和旁边的输入框一样是一圈细描边，上面一行小字是名字，下面是现在的数值；没填过时写「点击选择」。
 * 右边的上下两个箭头说明点了是选，不是打字。
 */
@Composable
private fun WheelPickerBox(
    label: String,
    valueText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        border = BorderStroke(1.dp, scheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = "用滚轮选择$label", onClick = onClick)
                .padding(start = 16.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = valueText ?: "点击选择",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (valueText != null) FontWeight.Medium else FontWeight.Normal,
                    color = if (valueText != null) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Icon(
                Icons.Outlined.UnfoldMore,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun AvatarRow(avatarPath: String?, onPick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onPick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(File(avatarPath)).build(),
                    contentDescription = "头像",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    Icons.Outlined.Person,
                    contentDescription = "头像",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("头像", style = MaterialTheme.typography.titleMedium)
            Text(
                "点击从相册选择",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (avatarPath != null) {
                TextButton(
                    onClick = onRemove,
                    contentPadding = PaddingValues(0.dp),
                ) { Text("恢复默认头像") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SexSelector(selected: Sex, onSelect: (Sex) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Sex.entries.forEachIndexed { index, sex ->
            SegmentedButton(
                selected = selected == sex,
                onClick = { onSelect(sex) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = Sex.entries.size),
                label = { Text(sex.label, maxLines = 1) },
            )
        }
    }
}
