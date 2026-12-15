package com.eth3rain.customtailoring.ui.community

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 暗色主题下底色更深，同样浓度的白色会显得更亮，整体收一点。 */
@Composable
private fun decorationStrength(): Float = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.75f else 1f

/**
 * 社区主页顶栏的背景，参考会员购：粉色到紫色的渐变从屏幕最上面（状态栏后面）铺下来，
 * 上面叠着柔光飘带、两个上角的同心弧线和一小块斜纹，再点几颗星星、菱形、圆环和圆点；
 * 最下面淡出到页面底色。
 * 颜色取自当前配色（辅色、主色和它们的容器色），暗色主题和「跟随壁纸取色」下跟着变。
 *
 * [rowTop] 是状态栏的高度：顶栏第一行（头像、三档标签、发布按钮）从它下面开始，
 * 标签那一行附近的小装饰按它定位。
 */
@Composable
fun Modifier.communityHeader(rowTop: Dp): Modifier {
    val scheme = MaterialTheme.colorScheme
    val strength = decorationStrength()
    val rose = scheme.secondary
    val violet = scheme.primary

    return drawWithCache {
        val width = size.width
        val height = size.height
        val row = rowTop.toPx()
        // 横向的位置按宽度的一定比例来，纵向和大小用 dp
        fun at(fraction: Float) = width * fraction
        fun dp(value: Float) = value.dp.toPx()
        fun white(alpha: Float) = Color.White.copy(alpha = alpha * strength)
        /** 离顶栏底边 [value] dp 高。 */
        fun aboveBottom(value: Float) = height - dp(value)
        /** 标签那一行里、离这一行的顶边 [value] dp 高。 */
        fun inRow(value: Float) = row + dp(value)

        val base = Brush.verticalGradient(
            0f to scheme.secondaryContainer,
            (height - dp(24f)) / height.coerceAtLeast(1f) to scheme.primaryContainer,
            1f to scheme.primaryContainer.copy(alpha = 0f),
            startY = 0f,
            endY = height,
        )
        val bigSparkle = sparklePath(Offset(at(0.284f), dp(18f)), dp(9f))
        val smallSparkle = sparklePath(Offset(at(0.335f), dp(40f)), dp(5f))
        val triangleAt = Offset(dp(58f), inRow(12f))
        val triangle = trianglePath(triangleAt, dp(6f))
        val tabGlow = Offset(at(0.5f), inRow(36f))

        onDrawBehind {
            drawRect(base)

            // 柔光色块：两个上角各一团，三条飘带，标签下面一条淡淡的
            glow(Offset(-dp(6f), dp(4f)), dp(92f), white(0.28f))
            glow(Offset(width + dp(4f), dp(6f)), dp(70f), white(0.18f))
            softRibbon(Offset(at(0.09f), dp(26f)), dp(96f), dp(26f), -34f, white(0.38f))
            softRibbon(Offset(at(0.69f), dp(10f)), dp(130f), dp(20f), 6f, white(0.32f))
            softRibbon(Offset(at(0.94f), dp(50f)), dp(80f), dp(24f), 48f, white(0.29f))
            softRibbon(tabGlow, dp(150f), dp(18f), 0f, white(0.2f))

            // 线条：左上角和右上角的同心弧线，右上角靠中间的一小块斜纹
            arcStroke(Offset.Zero, dp(60f), 16f, 100f, dp(12f), white(0.52f))
            arcStroke(Offset.Zero, dp(96f), 22f, 92f, dp(5f), white(0.36f))
            val farCorner = Offset(width, 0f)
            arcStroke(farCorner, dp(60f), 80f, 100f, dp(12f), white(0.47f))
            arcStroke(farCorner, dp(96f), 66f, 94f, dp(5f), white(0.32f))
            hatch(at(0.60f), dp(2f), at(0.72f), dp(46f), dp(8f), dp(2f), white(0.28f))

            // 小色块：星星、圆点、圆环、菱形、三角形。标签那一行的只放在头像和标签、标签和发布按钮之间的空当里
            drawPath(bigSparkle, white(0.95f))
            drawPath(smallSparkle, white(0.85f))
            drawCircle(white(0.7f), dp(3f), Offset(at(0.378f), dp(26f)))
            rotate(-20f, pivot = triangleAt) { drawPath(triangle, rose.copy(alpha = 0.6f)) }
            drawCircle(white(0.7f), dp(2.5f), Offset(dp(66f), inRow(36f)))
            drawCircle(white(0.75f), dp(6f), Offset(width - dp(61f), inRow(30f)), style = Stroke(dp(2f)))
            smallSquare(Offset(width - dp(61f), inRow(11f)), dp(6f), 45f, rose.copy(alpha = 0.55f), dp(1.2f))
            drawCircle(white(0.7f), dp(3.5f), Offset(dp(8f), aboveBottom(6f)))
            smallSquare(Offset(width - dp(9f), aboveBottom(9f)), dp(8f), 20f, violet.copy(alpha = 0.3f), dp(2f))
        }
    }
}

// ───────────────────────────── 画法 ─────────────────────────────

/** 一团柔光：从中心向外淡出的圆。 */
private fun DrawScope.glow(center: Offset, radius: Float, colour: Color) {
    drawCircle(
        brush = Brush.radialGradient(listOf(colour, colour.copy(alpha = 0f)), center = center, radius = radius),
        radius = radius,
        center = center,
    )
}

/** 一条柔光飘带：转过一个角度的扁椭圆，同样向外淡出。 */
private fun DrawScope.softRibbon(center: Offset, radiusX: Float, radiusY: Float, degrees: Float, colour: Color) {
    val brush = Brush.radialGradient(listOf(colour, colour.copy(alpha = 0f)), center = center, radius = radiusX)
    rotate(degrees, pivot = center) {
        scale(1f, radiusY / radiusX, pivot = center) { drawCircle(brush, radius = radiusX, center = center) }
    }
}

/** 一段弧线，两头是圆的。角度从三点钟方向算，顺时针为正。 */
private fun DrawScope.arcStroke(
    center: Offset,
    radius: Float,
    startAngle: Float,
    sweepAngle: Float,
    strokeWidth: Float,
    colour: Color,
) {
    drawArc(
        color = colour,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(strokeWidth, cap = StrokeCap.Round),
    )
}

/** 一小块斜纹：间隔相同的斜线，只画在左上 (l, t) 到右下 (r, b) 的矩形里。 */
private fun DrawScope.hatch(l: Float, t: Float, r: Float, b: Float, gap: Float, strokeWidth: Float, colour: Color) {
    val rise = b - t
    clipRect(l, t, r, b) {
        var x = l - rise
        while (x < r) {
            drawLine(colour, Offset(x, b), Offset(x + rise, t), strokeWidth = strokeWidth)
            x += gap
        }
    }
}

/** 一个转过角度的圆角小方块。 */
private fun DrawScope.smallSquare(center: Offset, side: Float, degrees: Float, colour: Color, radius: Float) {
    val half = side / 2f
    rotate(degrees, pivot = center) {
        drawRoundRect(colour, Offset(center.x - half, center.y - half), Size(side, side), CornerRadius(radius))
    }
}

/** 四角星：四条边都往中心凹。 */
private fun sparklePath(center: Offset, radius: Float): Path {
    val pull = radius * 0.18f
    val x = center.x
    val y = center.y
    return Path().apply {
        moveTo(x, y - radius)
        quadraticTo(x + pull, y - pull, x + radius, y)
        quadraticTo(x + pull, y + pull, x, y + radius)
        quadraticTo(x - pull, y + pull, x - radius, y)
        quadraticTo(x - pull, y - pull, x, y - radius)
        close()
    }
}

/** 一个小三角形，尖朝上。 */
private fun trianglePath(center: Offset, radius: Float): Path = Path().apply {
    moveTo(center.x, center.y - radius)
    lineTo(center.x + radius * 0.87f, center.y + radius * 0.5f)
    lineTo(center.x - radius * 0.87f, center.y + radius * 0.5f)
    close()
}
