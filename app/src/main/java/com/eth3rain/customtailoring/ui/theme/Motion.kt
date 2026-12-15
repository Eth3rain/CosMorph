package com.eth3rain.customtailoring.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntSize

/**
 * 交互动画的速度和弹性，全 App 共用，参考 iOS 的做法：
 * 按下去要跟手，手指一到就有反应；松手之后慢慢回到原样，带一点弹性；
 * 颜色、位置这些状态的变化走「快出慢进」的曲线，前半段利落，后半段柔和。
 */
object Motion {
    /** 按下去缩到多大：圆按钮、卡片、小药丸。 */
    const val BUTTON_PRESSED = 0.9f
    const val CARD_PRESSED = 0.97f
    const val PILL_PRESSED = 0.94f

    /** 按下去的过程：很短，一按就有反应。 */
    val pressIn: AnimationSpec<Float> = tween(durationMillis = 90, easing = FastOutSlowInEasing)

    /** 松手后按下的那一层退掉。 */
    val highlightOut: AnimationSpec<Float> = tween(durationMillis = 280, easing = LinearOutSlowInEasing)

    /** 松手后的回弹：弹簧，回到原样时会多走一小步再收住。 */
    val release: AnimationSpec<Float> = spring(dampingRatio = 0.55f, stiffness = 520f)

    /** 颜色、大小这些状态切换。 */
    fun <T> change(): FiniteAnimationSpec<T> = tween(durationMillis = 200, easing = FastOutSlowInEasing)

    /** 换一个位置（标签下面的横线滑到另一档）：柔和，收尾时有一点点过冲。 */
    val slide: AnimationSpec<Int> = spring(dampingRatio = 0.8f, stiffness = 520f)

    /** 面板从无到有地展开：略有弹性，落定时轻轻一顿。 */
    val unfold: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

    /** 点赞那一下的弹跳：先超过原大小，再落回来。 */
    val pop: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 700f)
}
