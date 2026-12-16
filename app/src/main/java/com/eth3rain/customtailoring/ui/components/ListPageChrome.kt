package com.eth3rain.customtailoring.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.OnSurfaceVariantLight

/*
 * 「我的记录」「我的动态」这类列表页共用的几块：分类标签、计数行、空状态、卡片右上角的「⋯」。
 * 版式是 2026-12-14 对着手机上的 LOFTER 8.3.80 自己的作品列表量的，先用在「我的记录」上，「我的动态」照着它改。
 */

/** 分类标签每一格的宽度、离左边的距离，整条的高度，以及选中那一格下面短线的宽和高。 */
private val TAB_WIDTH = 93.dp
private val TAB_START = 29.dp
private val TAB_HEIGHT = 61.dp
private val TAB_LINE = 18.dp
private val TAB_LINE_HEIGHT = 3.dp

/**
 * 分类标签一行，照着 LOFTER 自己的作品列表量：从左边 29dp 起每格 93dp，整条 61dp 高；
 * 没选中的是 17sp 的灰字，选中的 19sp 粗体深色，下面一条 18×3dp 的圆角短线（LOFTER 是它的主题青色，这里换成我们的主题色），换档时滑过去。
 * 屏幕窄时每格等分变窄，不出滚动条。[tabs] 是各档和它们的名字，[selected] 是选中的那一档。
 */
@Composable
fun <T> PageTabs(tabs: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tabWidth = minOf(TAB_WIDTH, (maxWidth - TAB_START - 4.dp) / tabs.size)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TAB_START),
        ) {
            tabs.forEach { (item, label) ->
                val chosen = item == selected
                Box(
                    modifier = Modifier
                        .width(tabWidth)
                        .height(TAB_HEIGHT)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            role = Role.Tab,
                            onClick = { onSelect(item) },
                        )
                        .semantics { this.selected = chosen },
                    contentAlignment = Alignment.Center,
                ) {
                    // 字比整条的中线略靠上，给下面的短线留位置
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (chosen) 19.sp else 17.sp,
                            lineHeight = if (chosen) 26.sp else 24.sp,
                            letterSpacing = 0.sp,
                        ),
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                        color = if (chosen) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                }
            }
        }
        val index = tabs.indexOfFirst { it.first == selected }.coerceAtLeast(0)
        val lineX by animateDpAsState(
            targetValue = TAB_START + tabWidth * index + (tabWidth - TAB_LINE) / 2,
            animationSpec = Motion.change(),
            label = "pageTabLine",
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = lineX)
                .padding(bottom = 8.dp)
                .size(TAB_LINE, TAB_LINE_HEIGHT)
                .clip(CircleShape)
                .background(scheme.primary),
        )
    }
}

/** 分类下面的一行计数，浅一点的底色，44dp 高（LOFTER 是「0 个讨论」那一条）。 */
@Composable
fun PageCountBand(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
    )
}

/**
 * 没有内容时的样子，照着 LOFTER 空作品区的做法：一张插画或线框图标、一行灰色的标题和一句说明，
 * 下面一枚淡底深字的胶囊按钮（34dp 高）。没有可做的动作时不放按钮。
 */
@Composable
fun PageEmptyState(
    icon: ImageVector,
    illustration: (@Composable () -> Unit)? = null,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (illustration != null) {
            illustration()
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.outline,
                modifier = Modifier.size(56.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp),
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.primary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAction),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** 卡片右上角「⋯」菜单里的一项。 */
class CardAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * 卡片右上角的「⋯」：白色的小圆（28dp），点开是 [actions] 的菜单。放在封面的 Box 里，自己靠到右上角。
 * 圆底是白的，所以暗色主题下图标也用深色（取亮色主题的 onSurfaceVariant）。
 */
@Composable
fun BoxScope.CardMenu(actions: List<CardAction>) {
    var open by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.9f))
                .clickable(role = Role.Button, onClickLabel = "更多操作", onClick = { open = true }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.MoreVert,
                contentDescription = "更多操作",
                tint = OnSurfaceVariantLight,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    onClick = {
                        open = false
                        action.onClick()
                    },
                )
            }
        }
    }
}
