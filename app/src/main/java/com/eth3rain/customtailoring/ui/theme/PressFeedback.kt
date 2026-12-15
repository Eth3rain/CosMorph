package com.eth3rain.customtailoring.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 按下时的反馈，参考 iOS：手指一按下去，整个控件马上盖上一层淡淡的 [colour]；松手后这一层慢慢退掉。不画水波纹。
 *
 * 主题把它放进 `LocalIndication`，所以 `clickable`、`selectable` 这些都自动用它。
 * 底色深、上面的字是浅色的控件要换颜色的话，自己建一个传给 `clickable` 的 `indication`。
 */
class PressHighlight(private val colour: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = HighlightNode(interactionSource, colour)

    // clickable 靠 equals 判断按下效果换没换：不比颜色的话，每次重组都会把这一层重建一遍
    override fun equals(other: Any?): Boolean = other is PressHighlight && other.colour == colour
    override fun hashCode(): Int = colour.hashCode()
}

/** 按下时盖的那一层最深到多少。 */
private const val PRESSED_ALPHA = 0.16f

private class HighlightNode(
    private val interactionSource: InteractionSource,
    private val colour: Color,
) : Modifier.Node(), DrawModifierNode {
    private val level = Animatable(0f)
    private var job: Job? = null

    // 深浅每变一次只重画这一层，不用把整个控件重新组合
    override val shouldAutoInvalidate: Boolean = false

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> fade(1f, Motion.pressIn)
                    is PressInteraction.Release, is PressInteraction.Cancel -> fade(0f, Motion.highlightOut)
                    else -> Unit
                }
            }
        }
    }

    /** 新的一次按下打断上一次还没退完的：连着点的时候，每一下都要马上有反应。 */
    private fun fade(target: Float, spec: AnimationSpec<Float>) {
        job?.cancel()
        job = coroutineScope.launch {
            level.animateTo(target, spec) { invalidateDraw() }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val depth = level.value
        if (depth > 0f) drawRect(color = colour, alpha = depth * PRESSED_ALPHA)
    }
}

/**
 * 按下去缩到 [pressedScale]，松手弹回原样（参考 iOS 的卡片和圆按钮）。
 * 要和 `clickable` 共用同一个 [interactionSource]，并且写在裁剪、阴影这些的前面，缩放才作用到整个外观。
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = Motion.CARD_PRESSED): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (pressed) Motion.pressIn else Motion.release,
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
