package com.eth3rain.customtailoring.ui.community

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.PressHighlight
import com.eth3rain.customtailoring.ui.theme.pressScale

/**
 * 整屏页面上浮在左上角的返回键（活动详情、个人主页用）：半透明的深色圆角方块，盖在顶上那张图或封面上面。
 * 按下去缩一点；它本来就深，按下时盖一层白才看得出来。
 */
@Composable
internal fun FloatingBackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val highlight = remember { PressHighlight(Color.White) }
    Box(
        modifier
            .pressScale(source, Motion.BUTTON_PRESSED)
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = source,
                indication = highlight,
                onClick = onBack,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = Color.White)
    }
}

/** 顶上是深色的图时，状态栏的图标改成浅色的；离开这个页面时改回去。 */
@Composable
internal fun LightStatusBarIcons() {
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val wasLight = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (wasLight != null) controller?.isAppearanceLightStatusBars = wasLight }
    }
}

/**
 * 整屏页面里文字的默认颜色。详情页不在底栏那层 Scaffold 里面，没有谁给文字定颜色，默认是纯黑：
 * 亮色主题里看不出问题，暗色主题里就是黑字压在深色底上。页面的底色是 surfaceContainerLow，文字配 onSurface。
 */
@Composable
fun PageInk(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
}

/** 往上挪 [up]，占的位置也跟着少 [up]。`offset` 只挪画的位置，下面会空出一条；压在上一行下沿上的东西用这个。 */
internal fun Modifier.pullUp(up: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val rise = up.roundToPx()
    layout(placeable.width, (placeable.height - rise).coerceAtLeast(0)) {
        placeable.place(0, -rise)
    }
}
