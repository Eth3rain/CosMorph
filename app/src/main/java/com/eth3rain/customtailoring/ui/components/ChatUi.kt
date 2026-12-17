package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.pressScale

/**
 * 对话气泡，量体 / 制版 / 试穿和使用向导共用。用户的话靠右：粉紫渐变、白字（和社区的「关注」按钮一个颜色）；
 * 模型的话靠左：白色的圆角卡片（和社区的作品卡一样）；出错时换成错误的配色。靠说话人那一侧的下角收小。
 */
@Composable
fun ChatBubble(
    text: String,
    fromUser: Boolean,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    error: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (fromUser) 20.dp else 6.dp,
        bottomEnd = if (fromUser) 6.dp else 20.dp,
    )
    val colour = when {
        error -> scheme.onErrorContainer
        fromUser -> onBrandColor()
        else -> scheme.onSurface
    }
    Box(
        modifier
            .widthIn(max = 320.dp)
            .clip(shape)
            .then(
                when {
                    error -> Modifier.background(scheme.errorContainer, shape)
                    fromUser -> Modifier.brandSurface()
                    else -> Modifier.background(scheme.surfaceContainerLow, shape)
                },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = text.ifBlank { if (streaming) "…" else "" },
                style = MaterialTheme.typography.bodyLarge,
                color = colour,
            )
            if (streaming) {
                Spacer(Modifier.width(3.dp))
                Text("▍", style = MaterialTheme.typography.bodyLarge, color = colour)
            }
        }
    }
}

/** 对话里头像的大小。 */
val CHAT_AVATAR = 32.dp

/**
 * 模型说的一段话：左边是大模型的头像（[avatarPath]、名字见 [ModelAvatar] 和设置里的「模型头像与名字」），右边是 [content]（气泡）。
 * 模型连着说几句时只有第一句上面写名字（[showName]），头像每一句都有。
 */
@Composable
fun ModelRow(
    avatarPath: String?,
    name: String,
    showName: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        ModelAvatar(avatarPath, size = CHAT_AVATAR)
        Spacer(Modifier.width(8.dp))
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            if (showName) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            content()
        }
    }
}

/** 用户说的一段话：内容靠右，最右边是用户自己的头像（「我的 → 个人资料」里的那个）。 */
@Composable
fun UserRow(
    avatarPath: String?,
    name: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
        Spacer(Modifier.width(8.dp))
        Avatar(avatarPath = avatarPath, name = name, size = CHAT_AVATAR)
    }
}

/** 快捷回复：白色的胶囊，细描边，字用主色（和首页的排序药丸是一路的）。自己画的，比组件库的 AssistChip 省高度。 */
@Composable
fun ChatSuggestionChip(text: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .pressScale(source, Motion.PILL_PRESSED)
            .clip(CircleShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.outline.copy(alpha = 0.45f), CircleShape)
            .clickable(interactionSource = source, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 输入栏左边的一个圆按钮（对话页放加号）：白底、细描边、涂鸦风的图标，40dp。 */
@Composable
fun ChatRoundKey(
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size(40.dp)
            .pressScale(source, Motion.BUTTON_PRESSED)
            .clip(CircleShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.outline.copy(alpha = 0.45f), CircleShape)
            .clickable(enabled = enabled, interactionSource = source, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) scheme.onBackground else scheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * 对话输入栏：[leading] 是输入框左边的圆按钮，中间是一个圆角的输入条（至少一行、最多四行），右端是渐变的圆形发送键，
 * 没有字的时候发送键是灰的。白底的一条，给系统的导航栏让出位置。
 * [value] 是页面那边存着的输入内容：发出去之后页面把它清空，输入框跟着清空；平时以输入框为准，改动同步回页面。
 */
@Composable
fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "输入你的问题",
    leading: @Composable RowScope.() -> Unit = {},
) {
    val field = rememberTextFieldState(initialText = value)
    val current by rememberUpdatedState(value)
    // 页面那边换了内容（发出去以后清空），输入框跟着变；自己打字时两边一样，不走这里
    LaunchedEffect(value) {
        if (value != field.text.toString()) field.edit { replace(0, length, value) }
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { if (it != current) onValueChange(it) }
    }
    ChatInputBar(field, onSend, enabled, modifier, placeholder, leading)
}

/** 仅在发送时读取文字的页面可直接持有输入状态，避免重复同步编辑中的内容。 */
@Composable
internal fun ChatInputBar(
    field: TextFieldState,
    onSend: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "输入你的问题",
    leading: @Composable RowScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme

    Surface(modifier.fillMaxWidth(), color = scheme.surfaceContainerLow) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            leading()
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
                    cursorBrush = SolidColor(scheme.primary),
                    decorator = { innerTextField ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceContainerHigh)
                                // 右边给发送键留出位置
                                .padding(start = 16.dp, top = 10.dp, end = 52.dp, bottom = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (field.text.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                SendKey(
                    enabled = enabled && field.text.isNotBlank(),
                    onClick = onSend,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                )
            }
        }
    }
}

/** 发送键：36dp 的圆，能发时是粉紫渐变、里面一只涂鸦的纸飞机；不能发时是灰的。 */
@Composable
private fun SendKey(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size(36.dp)
            .pressScale(source, Motion.BUTTON_PRESSED)
            .clip(CircleShape)
            .then(if (enabled) Modifier.brandSurface() else Modifier.background(scheme.surfaceContainerHighest))
            .clickable(enabled = enabled, interactionSource = source, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Doodles.send,
            contentDescription = "发送",
            tint = if (enabled) onBrandColor() else scheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(22.dp),
        )
    }
}
