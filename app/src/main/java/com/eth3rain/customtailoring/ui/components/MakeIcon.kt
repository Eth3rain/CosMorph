package com.eth3rain.customtailoring.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

/**
 * 底栏中间「制衣」入口的图标：粉紫渐变圆底上，白色小裙子和一把斜着裁剪的剪刀，右上角一颗小星光。
 * 图案按 24 x 24 的坐标系绘制，由调用方缩放；和左右两个涂鸦线条图标不同，这里是自绘的 Canvas 图标，
 * 因为圆底需要走渐变，纯 ImageVector 单色填充做不出这个效果。
 */

/** 中间「制衣」文字的颜色，和圆底的主色呼应。 */
internal val MakeLabelColor = Color(0xFF7152BC)

private val MakeCircleBrush = Brush.linearGradient(
    colors = listOf(Color(0xFFC79CF8), Color(0xFF8E68E4), Color(0xFF6C4BCB)),
    start = Offset(0f, 0f),
    end = Offset(24f, 24f),
)

private val White = Color(0xFFFFFFFF)

private val DressPath = Path().apply {
    moveTo(9.5f, 5.8f)
    cubicTo(10.2f, 6.4f, 11.1f, 6.8f, 12.0f, 6.8f)
    cubicTo(12.9f, 6.8f, 13.8f, 6.4f, 14.5f, 5.8f)
    cubicTo(15.6f, 5.9f, 16.5f, 6.5f, 17.1f, 7.5f)
    lineTo(15.8f, 9.5f)
    lineTo(14.8f, 8.7f)
    cubicTo(14.4f, 9.6f, 14.5f, 10.6f, 14.8f, 11.5f)
    cubicTo(15.7f, 13.7f, 17.0f, 16.3f, 18.4f, 18.8f)
    cubicTo(16.2f, 19.8f, 14.0f, 20.1f, 12.0f, 20.1f)
    cubicTo(10.0f, 20.1f, 7.8f, 19.8f, 5.6f, 18.8f)
    cubicTo(7.0f, 16.3f, 8.3f, 13.7f, 9.2f, 11.5f)
    cubicTo(9.5f, 10.6f, 9.6f, 9.6f, 9.2f, 8.7f)
    lineTo(8.2f, 9.5f)
    lineTo(6.9f, 7.5f)
    cubicTo(7.5f, 6.5f, 8.4f, 5.9f, 9.5f, 5.8f)
    close()
}

private val DressWaistPath = Path().apply {
    moveTo(9.0f, 11.8f)
    cubicTo(10.4f, 12.4f, 13.6f, 12.4f, 15.0f, 11.8f)
}

private val DressPleatPath = Path().apply {
    moveTo(12.0f, 12.8f)
    cubicTo(11.9f, 14.7f, 11.7f, 16.6f, 11.5f, 18.8f)
}

private val ScissorHandleLeft = Path().apply {
    moveTo(5.0f, 18.2f)
    cubicTo(4.0f, 15.8f, 5.2f, 13.6f, 7.4f, 13.6f)
    cubicTo(9.6f, 13.6f, 10.8f, 15.8f, 9.8f, 18.2f)
    cubicTo(9.1f, 19.8f, 5.7f, 19.8f, 5.0f, 18.2f)
    close()
}

private val ScissorHandleRight = Path().apply {
    moveTo(19.0f, 18.2f)
    cubicTo(20.0f, 15.8f, 18.8f, 13.6f, 16.6f, 13.6f)
    cubicTo(14.4f, 13.6f, 13.2f, 15.8f, 14.2f, 18.2f)
    cubicTo(14.9f, 19.8f, 18.3f, 19.8f, 19.0f, 18.2f)
    close()
}

private val ScissorBladeOne = Path().apply {
    moveTo(9.8f, 15.4f)
    cubicTo(12.4f, 12.6f, 15.6f, 8.4f, 19.2f, 4.0f)
}

private val ScissorBladeTwo = Path().apply {
    moveTo(14.2f, 15.4f)
    cubicTo(11.6f, 12.6f, 8.4f, 8.4f, 4.8f, 4.0f)
}

private val SparklePath = Path().apply {
    moveTo(19.6f, 2.4f)
    lineTo(20.2f, 4.2f)
    lineTo(22.0f, 4.8f)
    lineTo(20.2f, 5.4f)
    lineTo(19.6f, 7.2f)
    lineTo(19.0f, 5.4f)
    lineTo(17.2f, 4.8f)
    lineTo(19.0f, 4.2f)
    close()
}

internal fun DrawScope.drawMakeIcon() {
    drawCircle(brush = MakeCircleBrush, radius = 10.7f, center = Offset(12f, 12f))

    // 小裙子
    withTransform({
        translate(left = -1.35f, top = -1.65f)
        scale(scaleX = 0.85f, scaleY = 0.85f, pivot = Offset.Zero)
    }) {
        drawPath(DressPath, color = White, style = Stroke(width = 2.53f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(DressWaistPath, color = White, alpha = 0.55f, style = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(DressPleatPath, color = White, alpha = 0.34f, style = Stroke(width = 1.35f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // 斜着沿裙侧裁剪的剪刀
    withTransform({
        translate(left = 17.1f, top = 16.4f)
        rotate(degrees = -35f, pivot = Offset.Zero)
        scale(scaleX = 0.54f, scaleY = 0.54f, pivot = Offset.Zero)
        translate(left = -12f, top = -12f)
    }) {
        val scissorStroke = Stroke(width = 3.43f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(ScissorHandleLeft, color = White, style = scissorStroke)
        drawPath(ScissorHandleRight, color = White, style = scissorStroke)
        drawPath(ScissorBladeOne, color = White, style = scissorStroke)
        drawPath(ScissorBladeTwo, color = White, style = scissorStroke)
        drawCircle(color = White, radius = 1.05f, center = Offset(12f, 12.2f))
    }

    // 右上角小星光
    withTransform({
        translate(left = -0.8f, top = -1.0f)
        scale(scaleX = 0.9f, scaleY = 0.9f, pivot = Offset.Zero)
    }) {
        drawPath(SparklePath, color = White)
    }
}
