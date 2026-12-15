package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.ui.community.communityHeader
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale

/**
 * 对话页的顶栏，量体 / 制版 / 试穿和使用向导共用。背景是首页顶栏那一套：粉紫渐变从状态栏后面铺下来，上面有飘带、弧线和星星。
 * 第一行是返回、屏幕正中的标题、右边是大模型的头像（点了换头像和名字，见 [onOpenIdentity]），[actions] 排在头像的左边；[below] 接在第一行下面。
 * 标题自己占一层、永远在屏幕正中，两边的东西多宽都不影响它。
 */
@Composable
fun ChatHeader(
    title: String,
    avatarPath: String?,
    onBack: () -> Unit,
    onOpenIdentity: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
) {
    // 和首页的标签一样：底色浅时是深字，暗色主题的渐变深，字跟着变浅
    val ink = MaterialTheme.colorScheme.onBackground
    val identityPress = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxWidth()
            .communityHeader(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            // 背景画在状态栏后面，内容从状态栏下面开始
            .statusBarsPadding()
            .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = ink)
                }
                Spacer(Modifier.weight(1f))
                actions()
                Spacer(Modifier.width(2.dp))
                ModelAvatar(
                    avatarPath = avatarPath,
                    size = 40.dp,
                    // 按下的效果要裁成圆形：裁剪写在 clickable 的外面
                    modifier = Modifier
                        .pressScale(identityPress, Motion.BUTTON_PRESSED)
                        .clip(CircleShape)
                        .clickable(interactionSource = identityPress, onClickLabel = "换头像和名字", onClick = onOpenIdentity),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        below()
    }
}
