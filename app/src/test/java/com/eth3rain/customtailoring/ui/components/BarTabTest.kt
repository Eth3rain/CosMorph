package com.eth3rain.customtailoring.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.eth3rain.customtailoring.ui.theme.SurfaceContainerLowDark
import com.eth3rain.customtailoring.ui.theme.SurfaceContainerLowLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * 底部导航栏的三个图标（参考 LOFTER）：房子和我的都是一根粗的圆头线条画出来的、不填充；
 * 加号外面是一圈毛笔画的线框（线条顺着笔势有粗有细、首尾相接），里面一个十字。
 * 底栏上只有图标、没有字：三个图标一样大、都在各自图标框的正中，排成一条线；选中的图标在底栏上看得清，暗色主题里深浅反过来。
 */
class BarTabTest {

    private fun paths(icon: ImageVector): List<VectorPath> {
        // 组里有哪些东西（children）没有公开，只能用反射读；这里是单元测试，类名没有被混淆
        val children = VectorGroup::class.java.getDeclaredField("children").apply { isAccessible = true }
        val found = mutableListOf<VectorPath>()
        fun walk(group: VectorGroup) {
            @Suppress("UNCHECKED_CAST")
            (children.get(group) as List<VectorNode>).forEach { node ->
                if (node is VectorPath) found += node
                if (node is VectorGroup) walk(node)
            }
        }
        walk(icon.root)
        return found
    }

    /** 这一点落在曲线上的位置（不算控制点；闭合那种不带坐标的点给 NaN）。 */
    private fun PathNode.x(): Float = when (this) {
        is PathNode.MoveTo -> x
        is PathNode.LineTo -> x
        // 贝塞尔曲线只算终点：控制点可以在外面
        is PathNode.CurveTo -> x3
        else -> Float.NaN
    }

    private fun PathNode.y(): Float = when (this) {
        is PathNode.MoveTo -> y
        is PathNode.LineTo -> y
        is PathNode.CurveTo -> y3
        else -> Float.NaN
    }

    private fun List<PathNode>.xs() = map { it.x() }.filterNot { it.isNaN() }

    private fun List<PathNode>.ys() = map { it.y() }.filterNot { it.isNaN() }

    /** 一条路径里的几圈：每落一次笔另起一圈。 */
    private fun loops(nodes: List<PathNode>): List<List<PathNode>> {
        val found = mutableListOf<MutableList<PathNode>>()
        nodes.forEach { node ->
            if (node is PathNode.MoveTo) found.add(mutableListOf())
            found.last().add(node)
        }
        return found
    }

    /** 图标的墨迹左右（或者上下）伸到哪：落在曲线上的点伸到的两头，再各往外伸半个线宽。 */
    private fun reach(icon: ImageVector, horizontal: Boolean): Pair<Float, Float> {
        var low = Float.MAX_VALUE
        var high = -Float.MAX_VALUE
        paths(icon).forEach { path ->
            val half = path.strokeLineWidth / 2f
            (if (horizontal) path.pathData.xs() else path.pathData.ys()).forEach { spot ->
                low = minOf(low, spot - half)
                high = maxOf(high, spot + half)
            }
        }
        return low to high
    }

    /** 图标的墨迹左右（或者上下）有多宽。 */
    private fun ink(icon: ImageVector, horizontal: Boolean): Float {
        val (low, high) = reach(icon, horizontal)
        return high - low
    }

    /** 十字四个头上的墨迹伸到哪：每一笔的头和尾，再顺着笔各往外伸半个线宽（圆头）。 */
    private fun tips(icon: ImageVector): List<Pair<Float, Float>> {
        val half = TabIcons.PLUS_STROKE / 2f
        val found = mutableListOf<Pair<Float, Float>>()
        paths(icon).filter { it.fill == null }.forEach { arm ->
            val start = arm.pathData.first() as PathNode.MoveTo
            val end = arm.pathData.last() as PathNode.CurveTo
            val length = hypot(end.x3 - start.x, end.y3 - start.y)
            val dx = (end.x3 - start.x) / length * half
            val dy = (end.y3 - start.y) / length * half
            found += (start.x - dx) to (start.y - dy)
            found += (end.x3 + dx) to (end.y3 + dy)
        }
        return found
    }

    @Test
    fun `the two tabs are one thick round line and nothing is filled`() {
        val icons = mapOf("首页" to TabIcons.home, "我的" to TabIcons.me)

        icons.forEach { (name, icon) ->
            assertEquals(name, TabIcons.SIDE.toDouble(), icon.viewportWidth.toDouble(), 0.0)
            assertEquals(name, TabIcons.SIDE.toDouble(), icon.viewportHeight.toDouble(), 0.0)
            val paths = paths(icon)
            assertTrue("$name 至少要有一条线", paths.isNotEmpty())
            paths.forEach { path ->
                assertTrue(path.pathData.isNotEmpty())
                assertNull("$name 只描边，不填充", path.fill)
                assertEquals(TabIcons.STROKE.toDouble(), path.strokeLineWidth.toDouble(), 0.0)
                assertEquals(StrokeCap.Round, path.strokeLineCap)
                assertEquals(StrokeJoin.Round, path.strokeLineJoin)
            }
        }
    }

    @Test
    fun `the plus is a brush-drawn frame with two round lines inside`() {
        val (filled, lines) = paths(TabIcons.plus).partition { it.fill != null }

        assertEquals("线框是一整块图形", 1, filled.size)
        assertNull(filled.single().stroke)
        assertEquals(PathFillType.EvenOdd, filled.single().pathFillType)
        assertEquals("线里面一圈、外面一圈，中间是空的", 2, loops(filled.single().pathData).size)
        assertEquals(2, lines.size)
        lines.forEach { line ->
            assertNull(line.fill)
            assertEquals(TabIcons.PLUS_STROKE.toDouble(), line.strokeLineWidth.toDouble(), 0.0)
            assertEquals(StrokeCap.Round, line.strokeLineCap)
            assertEquals(StrokeJoin.Round, line.strokeLineJoin)
        }
    }

    @Test
    fun `the frame's line is thick here and thin there and changes smoothly all the way round`() {
        val (inner, outer) = loops(TabIcons.brushFrame())
        val innerX = inner.xs()
        val innerY = inner.ys()
        val outerX = outer.xs()
        val outerY = outer.ys()
        assertEquals(innerX.size, outerX.size)
        // 外面那圈是倒着排的：第 i 个对应外面那圈的倒数第 i 个，两点的距离就是那里的线宽
        val widths = innerX.indices.map { i -> hypot(innerX[i] - outerX[outerX.size - 1 - i], innerY[i] - outerY[outerY.size - 1 - i]) }
        val least = widths.min()
        val most = widths.max()

        assertTrue("最细的地方 $least", least < 1.2f)
        assertTrue("最粗的地方 $most", most > 3.2f)
        assertTrue("最粗只有最细的 ${most / least} 倍", most > least * 2f)

        // 一路慢慢变粗变细：相邻两点差得不多，绕回开头也是连着的
        val steps = widths.indices.map { i -> abs(widths[(i + 1) % widths.size] - widths[i]) }
        assertTrue("相邻两点最多差 ${steps.max()}", steps.max() < 0.15f)

        // 绕一圈不止鼓一处、细一处
        val turns = widths.indices.map { i -> widths[(i + 1) % widths.size] - widths[i] }.zipWithNext { a, b -> a * b < 0f }
        assertTrue("粗细来回只变了 ${turns.count { it }} 次", turns.count { it } >= 4)
    }

    @Test
    fun `the frame sits in the middle of the icon and the cross in the middle of the frame`() {
        val (inner, outer) = loops(TabIcons.brushFrame())
        val outerX = outer.xs()
        val outerY = outer.ys()
        assertEquals(TabIcons.SIDE / 2f, (outerX.max() + outerX.min()) / 2f, 0.4f)
        assertEquals(TabIcons.SIDE / 2f, (outerY.max() + outerY.min()) / 2f, 0.4f)

        val innerX = inner.xs()
        val innerY = inner.ys()
        val tips = tips(TabIcons.plus)
        val centreX = tips.sumOf { it.first.toDouble() }.toFloat() / tips.size
        val centreY = tips.sumOf { it.second.toDouble() }.toFloat() / tips.size
        assertEquals("十字偏左右", (innerX.max() + innerX.min()) / 2f, centreX, 0.4f)
        assertEquals("十字偏上下", (innerY.max() + innerY.min()) / 2f, centreY, 0.4f)

        // 十字四个头的墨迹到线里面那道边各留了多少空
        val gaps = tips.map { tip -> innerX.indices.minOf { i -> hypot(tip.first - innerX[i], tip.second - innerY[i]) } }
        gaps.forEach { assertTrue("十字离框太近：$gaps", it >= 1.5f) }
        assertTrue("四面留白不一样多：$gaps", gaps.max() - gaps.min() < 0.8f)
    }

    @Test
    fun `in the icon box the frame is as wide and tall as the house`() {
        // 三个图标画在同样大的框里。加号的线框在框里要和房子一样宽、一样高，不能缩成中间一个小方块
        val icons = mapOf("加号" to TabIcons.plus, "我的" to TabIcons.me)

        icons.forEach { (name, icon) ->
            val wide = ink(icon, horizontal = true) / ink(TabIcons.home, horizontal = true)
            val tall = ink(icon, horizontal = false) / ink(TabIcons.home, horizontal = false)
            assertTrue("$name 的宽是小房子的 $wide", wide in 0.85f..1.15f)
            assertTrue("$name 的高是小房子的 $tall", tall in 0.85f..1.15f)
        }
    }

    @Test
    fun `the three icons are the same size and each sits in the middle of its box`() {
        // 底栏上只有图标、没有字，三个图标画在同样大的框里、各占一格。要看着一样大、排在一条线上，
        // 每个图标的墨迹就得差不多大、都在框的正中（房子屋顶的尖、笑脸的呆毛不是落在曲线上的点，量得出一点偏差）
        val icons = mapOf("首页" to TabIcons.home, "加号" to TabIcons.plus, "我的" to TabIcons.me)
        val middle = TabIcons.SIDE / 2f

        icons.forEach { (name, icon) ->
            val (left, right) = reach(icon, horizontal = true)
            val (top, bottom) = reach(icon, horizontal = false)
            assertEquals("$name 的墨迹左右没居中", middle, (left + right) / 2f, 1.0f)
            assertEquals("$name 的墨迹上下没居中", middle, (top + bottom) / 2f, 1.0f)
            // 墨迹差不多占满框，四边又都留得出空
            assertTrue("$name 左右只有 ${right - left}", right - left in 17.5f..23.5f)
            assertTrue("$name 上下只有 ${bottom - top}", bottom - top in 17.5f..23.5f)
        }

        // 图标框放得进底栏，上下都留着空
        assertTrue("图标框 $BAR_ICON", BAR_ICON < BAR_HEIGHT)
    }

    private fun linear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun luminance(colour: Color) =
        0.2126f * linear(colour.red) + 0.7152f * linear(colour.green) + 0.0722f * linear(colour.blue)

    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test
    fun `the selected icon is readable on the bar in both themes`() {
        // 底栏的底色就是主题里的 surfaceContainerLow。底栏上没有字，选中的是哪一格全靠图标认
        val bars = listOf(false to SurfaceContainerLowLight, true to SurfaceContainerLowDark)

        bars.forEach { (dark, bar) ->
            assertTrue("选中的图标（暗色=$dark）", contrast(tabInk(dark), bar) >= 4.5f)
        }
    }

    @Test
    fun `the unselected icon is light and the dark theme swaps light and dark`() {
        assertTrue(luminance(tabIdle(dark = false)) > luminance(tabInk(dark = false)))
        assertTrue(luminance(tabIdle(dark = true)) < luminance(tabInk(dark = true)))
        assertTrue(luminance(tabInk(dark = false)) < 0.2f)
        assertTrue(luminance(tabInk(dark = true)) > 0.5f)
    }
}
