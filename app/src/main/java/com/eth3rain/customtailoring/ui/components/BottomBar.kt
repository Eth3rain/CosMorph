package com.eth3rain.customtailoring.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 底部导航栏（首页｜制衣｜我的）共用的东西：多高、底下给系统导航留多少、三个图标的画法、颜色，以及两边的标签页。
 * 样式参考 LOFTER 和 bilibili 的底栏：三个图标一样大、排成一条线，图标下面各有一行小字；
 * 两边是涂鸦风的线条，没选中浅灰、选中近黑，选中时图标左上角后面探出一团淡色；中间是粉紫渐变的「制衣」圆按钮。
 * 整条比 Material3 默认的矮。加号菜单（`ui/plus/PlusMenu.kt`）里「×」和胶囊按钮的位置也按这里的数算。
 */

/**
 * 底栏内容区有多高。加文字后从 53dp 调到 62dp：图标 28dp、间隔 2dp、文字一行约 12dp，上下各留 10dp。
 * 底下还要留出三键导航那一条按键，见 [barBottomInset]。
 */
val BAR_HEIGHT = 62.dp

/**
 * 底栏三个图标的图标框，一样大；三个都放在各自那一格的正中，下面再跟一行文字。
 * 图标比常见的 24dp 大一圈：框里的墨迹都有 22dp 上下（房子约 22dp 见方，中间圆按钮直径约 25dp）。
 */
internal val BAR_ICON = 28.dp

/** 选中时图标左上角后面那一团淡色：多大、放在图标框的哪里（直径和位置是照 LOFTER 量的，图标框放大到 [BAR_ICON] 后跟着等比放大）。 */
private val DOT_SIZE = 14.6.dp
private val DOT_OFFSET_X = 0.6.dp

private val INK_LIGHT = Color(0xFF2E2E2E)
private val IDLE_LIGHT = Color(0xFFB3B3B3)
private val INK_DARK = Color(0xFFEDEDED)
private val IDLE_DARK = Color(0xFF6F6A74)

/**
 * 底栏底下要给系统让出多少。手势导航时是底部手势条的高度（约 24dp），给图标下方的文字让出位置、不被手势条压住；
 * 三键导航时是那一条按键的高度，取两者中较大的一个。底栏背景仍然一直铺到屏幕最底。
 */
@Composable
fun barBottomInset(): Dp {
    val bars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tappable = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
    return if (bars > tappable) bars else tappable
}

/** 选中时图标的颜色，也是加号的颜色：亮色主题里近黑，暗色主题里近白。 */
internal fun tabInk(dark: Boolean): Color = if (dark) INK_DARK else INK_LIGHT

/** 没选中时图标的颜色：浅灰，和选中时的近黑拉开，一眼看得出在哪一格。 */
internal fun tabIdle(dark: Boolean): Color = if (dark) IDLE_DARK else IDLE_LIGHT

/** 暗色主题里底栏是深色的，线条的深浅反过来。 */
@Composable
private fun isDarkBar(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * 底栏的三个图标（参考 LOFTER 底栏的做法）：涂鸦风的线条——一根 [TabIcons.STROKE] 粗、圆头的线画到底，形状略有点歪。
 * 图标是自己画的，只学了风格。两个标签没选中和选中用的是同一个形状，只换颜色，见 [BarTab]。
 * 加号外面还圈着一道毛笔画的线框，线条顺着笔势有粗有细，见 [TabIcons.brushFrame]。
 */
internal object TabIcons {
    /** 线有多粗（图标框的边长是 24，画出来是 [BAR_ICON] 那么大，线也就有 2.9dp 粗）。LOFTER 的图标约 24dp、线约 2.5dp。 */
    const val STROKE = 2.5f
    const val SIDE = 24f

    // 线框是照着毛笔画的样子做的：中心线是一圈略歪略斜的圆角方框，线宽顺着笔势一路变粗变细，首尾相接。
    // 下面这些数和出预览图用的脚本（.tmp/tools/brush_path.py）里的一样，改的时候两边一起改。
    /** 中心线离图标中心多远（半宽、半高）。 */
    private const val FRAME_HALF_X = 8.2f
    private const val FRAME_HALF_Y = 7.9f

    /** 四个角的圆角半径：左上、右上、右下、左下，各不相同。 */
    private val FRAME_CORNERS = floatArrayOf(6.0f, 3.4f, 5.4f, 3.0f)

    /** 四条边向外鼓多少：上、右、下、左（负数是向里凹一点）。 */
    private val FRAME_BOWS = floatArrayOf(0.3f, -0.25f, 0.35f, 0.2f)

    /** 笔势表：从上边的左端出发顺时针走，走到哪（0 到 1）、那里多粗，两个一组，中间平滑地连起来。 */
    internal val FRAME_WIDTHS = floatArrayOf(
        0f, 1f, 0.1f, 3.2f, 0.24f, 2.3f, 0.38f, 2.7f, 0.5f, 2f, 0.62f, 2.9f, 0.73f, 3.4f, 0.86f, 2.1f, 0.94f, 1.4f,
    )

    /** 毛笔是斜着走的：比最细处多出来的线宽里，有这么大一部分全给里面那道边，外面那道边起伏小一些。 */
    private const val FRAME_LEAN = 0.3f

    /** 相邻两个控制点之间再取几个点。 */
    private const val FRAME_STEPS = 16

    /** 线框里那个加号的线有多粗（地方小，比两边的图标细一点）。 */
    const val PLUS_STROKE = 2.2f

    private const val DEGREE = (PI / 180).toFloat()
    private val SIDE_X = floatArrayOf(-1f, 1f, 1f, -1f)
    private val SIDE_Y = floatArrayOf(-1f, -1f, 1f, 1f)

    /** 首页：小房子，屋顶的尖偏右一点，门洞开在底边中间。 */
    val home: ImageVector = icon("TabHome") {
        line(
            "M7.0 20.8 L5.5 20.8 C4.6 20.8 4.1 20.2 4.1 19.3 C3.9 17.1 4.3 14.7 4.1 12.5 " +
                "C4.1 12.0 4.3 11.6 4.6 11.3 L11.2 4.8 C11.9 4.1 13.0 4.1 13.7 4.8 L19.9 11.2 " +
                "C20.2 11.5 20.4 11.9 20.4 12.4 C20.2 14.6 20.5 17.1 20.4 19.3 C20.4 20.2 19.9 20.8 19.0 20.8 L17.5 20.8",
        )
        line("M9.7 20.8 L9.7 17.3 C9.7 15.7 10.7 14.7 12.15 14.7 C13.6 14.7 14.6 15.7 14.6 17.3 L14.6 20.8")
    }

    /** 加号：外面一圈毛笔画的线框（见 [brushFrame]），里面一个十字（两笔，都略有点弯）。 */
    val plus: ImageVector = icon("TabPlus") {
        addPath(pathData = brushFrame(), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        line("M8.35 11.95 C9.85 11.8 13.85 12.05 15.35 11.85", PLUS_STROKE)
        line("M11.95 7.95 C11.8 10.2 12.05 13.6 11.85 15.8", PLUS_STROKE)
    }

    /** 我的：一张圆脸，顶上一根呆毛，两个点和一张笑着的嘴。 */
    val me: ImageVector = icon("TabMe") {
        line(
            "M12.05 4.4 C16.8 4.4 20.65 8.0 20.65 12.6 C20.65 17.2 16.8 20.8 12.05 20.8 " +
                "C7.3 20.8 3.45 17.2 3.45 12.6 C3.45 8.0 7.3 4.4 12.05 4.4 Z",
        )
        line("M12.5 4.7 C12.8 3.2 13.8 2.3 15.2 2.1")
        line("M8.9 11.2 L8.9 11.9")
        line("M15.2 11.2 L15.2 11.9")
        line("M9.9 16.2 C10.9 17.3 13.2 17.3 14.2 16.2")
    }

    /**
     * 加号外面那圈线框，照着毛笔画的样子做：中心线是一圈略歪略斜的圆角方框（[framePoints]），
     * 线宽顺着笔势一路变粗变细（[frameWidth]），首尾相接，没有接缝。
     * 描边只能一样粗，所以这里把线的外沿和内沿各描一圈，当成一个只填充的图形返回（偶奇填充，中间是空的）。
     * 两圈的点一一对应；外面那圈是倒着排的，所以第 i 个对应外面那圈的倒数第 i 个。
     */
    fun brushFrame(): List<PathNode> {
        val points = framePoints()
        val count = points.size * FRAME_STEPS
        // 中心线上每个点在哪、多粗
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val widths = FloatArray(count)
        for (i in points.indices) {
            val a = points[(i + points.size - 1) % points.size]
            val b = points[i]
            val c = points[(i + 1) % points.size]
            val d = points[(i + 2) % points.size]
            for (k in 0 until FRAME_STEPS) {
                val t = k.toFloat() / FRAME_STEPS
                xs[i * FRAME_STEPS + k] = curve(a.first, b.first, c.first, d.first, t)
                ys[i * FRAME_STEPS + k] = curve(a.second, b.second, c.second, d.second, t)
            }
        }
        for (j in 0 until count) widths[j] = frameWidth(j.toFloat() / count)
        val least = widths.min()

        // 每个点沿着法线往里、往外各挪一点，就是线里面那道边、外面那道边
        val innerX = FloatArray(count)
        val innerY = FloatArray(count)
        val outerX = FloatArray(count)
        val outerY = FloatArray(count)
        for (j in 0 until count) {
            val dx = xs[(j + 1) % count] - xs[(j + count - 1) % count]
            val dy = ys[(j + 1) % count] - ys[(j + count - 1) % count]
            val length = hypot(dx, dy)
            // 顺时针走的时候，(-dy, dx) 指向框的里面
            val outside = least / 2f + (widths[j] - least) * (1f - FRAME_LEAN) / 2f
            val inside = widths[j] - outside
            innerX[j] = xs[j] - dy / length * inside
            innerY[j] = ys[j] + dx / length * inside
            outerX[j] = xs[j] + dy / length * outside
            outerY[j] = ys[j] - dx / length * outside
        }

        fun outline(px: FloatArray, py: FloatArray, backwards: Boolean): List<PathNode> = buildList {
            for (step in 0 until count) {
                val j = if (backwards) count - 1 - step else step
                add(if (step == 0) PathNode.MoveTo(px[j], py[j]) else PathNode.LineTo(px[j], py[j]))
            }
            add(PathNode.Close)
        }
        return outline(innerX, innerY, backwards = false) + outline(outerX, outerY, backwards = true)
    }

    /** 线框的中心线：20 个控制点，顺时针排一圈，从上边的左端起（每个角三个点、每条边两个点）。 */
    private fun framePoints(): List<Pair<Float, Float>> {
        val centre = SIDE / 2f
        val starts = floatArrayOf(180f, 270f, 0f, 90f)      // 每个角的圆弧从哪个方向开始（度）
        val points = mutableListOf<Pair<Float, Float>>()
        for (k in 0..3) {
            val radius = FRAME_CORNERS[k]
            val ax = centre + SIDE_X[k] * (FRAME_HALF_X - radius)
            val ay = centre + SIDE_Y[k] * (FRAME_HALF_Y - radius)
            for (part in 0..2) {
                // 这个角的三等分点，最后一个点是下一条边的起点
                val angle = (starts[k] + 45f * part) * DEGREE
                points += (ax + radius * cos(angle)) to (ay + radius * sin(angle))
            }
            // 下一条边（顺时针）从这头的圆弧终点连到下一个角的圆弧起点
            val next = (k + 1) % 4
            val nextAngle = starts[next] * DEGREE
            val endX = centre + SIDE_X[next] * (FRAME_HALF_X - FRAME_CORNERS[next]) + FRAME_CORNERS[next] * cos(nextAngle)
            val endY = centre + SIDE_Y[next] * (FRAME_HALF_Y - FRAME_CORNERS[next]) + FRAME_CORNERS[next] * sin(nextAngle)
            val start = points.last()
            val length = hypot(endX - start.first, endY - start.second)
            // 顺时针走时朝外的那一边
            for (part in 1..2) {
                // 从 1/3、2/3 处各取一点，向外鼓一点
                val s = part / 3f
                val bow = FRAME_BOWS[k] * (1f - (2f * s - 1f) * (2f * s - 1f))
                points += (start.first + (endX - start.first) * s + (endY - start.second) / length * bow) to
                    (start.second + (endY - start.second) * s - (endX - start.first) / length * bow)
            }
        }
        // 让第一个点落在上边的左端
        return (2 until 22).map { points[it % 20] }
    }

    /** 笔势表上走到处 [u] 时的线宽：表里相邻两组之间用样条平滑地连起来，绕回开头也是连着的。 */
    private fun frameWidth(u: Float): Float {
        val knots = FRAME_WIDTHS.size / 2
        var j = knots - 1
        while (FRAME_WIDTHS[2 * j] > u) j--               // 落在哪两组之间
        fun width(k: Int) = FRAME_WIDTHS[2 * ((k + knots) % knots) + 1]
        val from = FRAME_WIDTHS[2 * j]
        val to = if (j + 1 < knots) FRAME_WIDTHS[2 * j + 2] else 1f
        return curve(width(j - 1), width(j), width(j + 1), width(j + 2), (u - from) / (to - from))
    }

    /** 过控制点 b、c 的一段 Catmull-Rom 样条：走到 t（0 到 1）时的值，a、d 是前后两个控制点。 */
    private fun curve(a: Float, b: Float, c: Float, d: Float, t: Float): Float =
        0.5f * (2f * b + (-a + c) * t + (2f * a - 5f * b + 4f * c - d) * t * t + (-a + 3f * b - 3f * c + d) * t * t * t)

    /** 一个 24×24 的图标框，里面画几笔。颜色由画它的地方定（`Icon` 的 tint）。 */
    private fun icon(name: String, draw: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = SIDE,
            viewportHeight = SIDE,
        ).apply(draw).build()

    /** 往图标里加一条线：只描边、不填充，圆头、圆角，默认 [STROKE] 粗。 */
    private fun ImageVector.Builder.line(path: String, width: Float = STROKE) {
        addPath(
            pathData = addPathNodes(path),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

/**
 * 底栏中间的「制衣」图标：粉紫渐变圆底 + 白色小裙子、剪刀和星光（见 [drawMakeIcon]），整体和两边的图标一样大（[BAR_ICON]）。
 * 按下的效果跟着 [pressed] 走（缩一点），点击本身由外面那一格处理。
 */
@Composable
fun PlusKey(pressed: InteractionSource, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(BAR_ICON)
            .pressScale(pressed, Motion.BUTTON_PRESSED),
    ) {
        val unit = size.minDimension / 24f
        withTransform({
            translate(
                left = (size.width - 24f * unit) / 2f,
                top = (size.height - 24f * unit) / 2f,
            )
            scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero)
        }) {
            drawMakeIcon()
        }
    }
}

/**
 * 底栏的一个标签：涂鸦风的线条图标（[icon]）下面跟一行小字（[label]）。图标框是 [BAR_ICON]，和中间的制衣按钮排在同一条线上。
 * 没选中时图标和文字都是浅灰；选中后变成近黑（暗色主题里是近白），图标左上角后面还探出一团淡色的 [dot]。
 * 这一块至少 [BAR_HEIGHT] 那么高；外面那一行按最高的一项定高度，这一格再撑满它，所以 [modifier] 里可以写 `fillMaxHeight()`。
 * 按下时盖一层，用的是全 App 共用的那种按下效果。
 */
@Composable
fun BarTab(
    label: String,
    icon: ImageVector,
    dot: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isDarkBar()
    val tint by animateColorAsState(
        targetValue = if (selected) tabInk(dark) else tabIdle(dark),
        animationSpec = Motion.change(),
        label = "tabTint",
    )
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = BAR_HEIGHT)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(Modifier.size(BAR_ICON)) {
                TabDot(selected = selected, colour = dot)
                // 图标下面已经有可见的文字，读屏软件会读那行文字，这里不再重复描述
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
            }
            Text(
                text = label,
                color = tint,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                letterSpacing = 0.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** 选中时图标左上角后面那一团淡色：中间实、边上淡出；换标签时跟着淡入淡出、稍微长一下。画在图标下面。 */
@Composable
private fun BoxScope.TabDot(selected: Boolean, colour: Color) {
    val shown by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = Motion.change(),
        label = "tabDot",
    )
    if (shown > 0.01f) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = DOT_OFFSET_X)
                .size(DOT_SIZE)
                .graphicsLayer {
                    alpha = shown
                    scaleX = 0.7f + 0.3f * shown
                    scaleY = 0.7f + 0.3f * shown
                }
                .drawBehind {
                    // 半径取这一块的短边的一半，颜色到圆边上正好淡完；圆心不写，就是这一块的中间
                    val brush = Brush.radialGradient(
                        colorStops = arrayOf(0f to colour, 0.35f to colour, 1f to colour.copy(alpha = 0f)),
                        radius = size.minDimension / 2f,
                    )
                    drawCircle(brush = brush, radius = size.minDimension / 2f)
                },
        )
    }
}
