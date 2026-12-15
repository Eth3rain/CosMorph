package com.eth3rain.customtailoring.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MathJax 排出来的 SVG 能不能读成可以画的东西。样例是真的 MathJax 3.2.2 的输出，放在测试资源的 mathjax 目录里。 */
class MathSvgTest {

    private fun svg(name: String): String =
        javaClass.getResourceAsStream("/mathjax/$name.svg")!!.bufferedReader(Charsets.UTF_8).readText()

    /** 浮点算出来的矩阵，各个分量留一点误差。 */
    private fun assertAffine(expected: Affine, actual: Affine) {
        fun close(a: Float, b: Float) = assertEquals(a, b, 1e-3f)
        close(expected.a, actual.a)
        close(expected.b, actual.b)
        close(expected.c, actual.c)
        close(expected.d, actual.d)
        close(expected.e, actual.e)
        close(expected.f, actual.f)
    }

    @Test
    fun `affine transforms apply the left one first`() {
        val translateThenScale = Affine.translate(10f, 20f) * Affine.scale(2f, 3f)

        assertEquals(22f, translateThenScale.x(1f, 1f), 1e-4f)
        assertEquals(63f, translateThenScale.y(1f, 1f), 1e-4f)

        val scaleThenTranslate = Affine.scale(2f, 3f) * Affine.translate(10f, 20f)
        assertEquals(12f, scaleThenTranslate.x(1f, 1f), 1e-4f)
        assertEquals(23f, scaleThenTranslate.y(1f, 1f), 1e-4f)
    }

    @Test
    fun `an inline formula with a superscript gives its size and where each stroke goes`() {
        val layout = MathSvg.parse(svg("x2"))!!

        // 1008.6 个单位宽；基线以上 833.9，以下 11
        assertEquals(1.0086f, layout.widthEm, 1e-4f)
        assertEquals(0.8339f, layout.ascentEm, 1e-4f)
        assertEquals(0.011f, layout.depthEm, 1e-3f)
        assertEquals(2, layout.glyphs.size)

        val base = layout.glyphs[0] as Glyph.Path
        val top = layout.glyphs[1] as Glyph.Path
        // 最外层的 scale(1,-1)：TeX 的 y 向上，SVG 的 y 向下
        assertAffine(Affine(1f, 0f, 0f, -1f, 0f, 0f), base.matrix)
        assertTrue(base.data.startsWith("M52 289"))
        // 上标先缩到 0.707，再挪到 (605, 363)，再翻转
        assertEquals(605f, top.matrix.x(0f, 0f), 1e-3f)
        assertEquals(-363f, top.matrix.y(0f, 0f), 1e-3f)
        assertEquals(0.707f, top.matrix.a, 1e-6f)
        assertEquals(-0.707f, top.matrix.d, 1e-6f)
    }

    @Test
    fun `scaled to a font size the strokes land in a box whose top-left corner is the origin`() {
        val layout = MathSvg.parse(svg("x2"))!!

        // 17 像素一个字号：每个单位 0.017 像素
        assertEquals(17.146f, layout.widthPx(17f), 0.01f)
        val base = layout.at(0.017f)[0] as Glyph.Path
        // 基线起点 (0, 0) 离外框的顶边正好是一个 ascent
        assertEquals(0f, base.matrix.x(0f, 0f), 1e-4f)
        assertEquals(14.176f, base.matrix.y(0f, 0f), 1e-3f)
        // TeX 里基线以上 800 个单位的点：离顶边 (833.9 - 800) × 0.017
        assertEquals(1.7f, base.matrix.x(100f, 800f), 1e-4f)
        assertEquals(0.576f, base.matrix.y(100f, 800f), 1e-3f)
        // 上标的起点
        val top = layout.at(0.017f)[1] as Glyph.Path
        assertEquals(10.285f, top.matrix.x(0f, 0f), 1e-3f)
        assertEquals((833.9f - 363f) * 0.017f, top.matrix.y(0f, 0f), 1e-3f)
    }

    @Test
    fun `letters inside a formula sit on the baseline and keep their colour`() {
        val layout = MathSvg.parse(svg("red"))!!

        val letters = layout.glyphs.filterIsInstance<Glyph.Text>()
        assertEquals(listOf("胸", "围", "净", "胸", "围", "放", "松", "量"), letters.map { it.text })
        // 「胸围」是红的，后面的用文字的颜色
        assertEquals(0xFFFF0000.toInt(), letters[0].fill)
        assertEquals(0xFFFF0000.toInt(), letters[1].fill)
        assertNull(letters[2].fill)
        assertEquals("serif", letters[0].family)
        assertAffine(Affine(1f, 0f, 0f, 1f, 0f, 0f), letters[0].matrix)
        assertEquals(915.8f, letters[1].matrix.e, 1e-3f)
        assertEquals(0f, letters[1].matrix.f, 1e-6f)

        val placed = layout.at(0.017f).filterIsInstance<Glyph.Text>()
        // 字号 884 个单位 → 15.028 像素；基线离顶边 750 个单位 → 12.75 像素
        assertEquals(15.028f, placed[0].fontSize, 1e-3f)
        assertAffine(Affine(1f, 0f, 0f, 1f, 0f, 12.75f), placed[0].matrix)
        assertEquals(915.8f * 0.017f, placed[1].matrix.e, 1e-3f)
    }

    @Test
    fun `a fraction bar is a rectangle`() {
        val layout = MathSvg.parse(svg("frac"))!!

        // 基线以上 1370，以下 697
        assertEquals(1.37f, layout.ascentEm, 1e-6f)
        assertEquals(0.697f, layout.depthEm, 1e-3f)
        val bars = layout.glyphs.filterIsInstance<Glyph.Rect>()
        assertEquals(1, bars.size)
        assertEquals(2380.4f, bars[0].width, 1e-3f)
        assertEquals(60f, bars[0].height, 1e-6f)
        assertEquals(120f, bars[0].x, 1e-6f)
        assertEquals(220f, bars[0].y, 1e-6f)
        assertAffine(Affine(1f, 0f, 0f, -1f, 0f, 0f), bars[0].matrix)
    }

    @Test
    fun `transform lists and colour values are read`() {
        // 列表里写在后面的先作用于点：先缩放再平移，原点落在 (10, 20)
        assertAffine(Affine(0.5f, 0f, 0f, 0.5f, 10f, 20f), MathSvg.transform("translate(10, 20) scale(0.5)"))
        // 先平移再翻转：原点落在 (1, -2)
        assertAffine(Affine(1f, 0f, 0f, -1f, 1f, -2f), MathSvg.transform("scale(1,-1) translate(1,2)"))
        assertAffine(Affine(2f, 0f, 0f, 3f, 0f, 0f), MathSvg.transform("scale(2,3)"))

        assertEquals(0xFFFF0000.toInt(), MathSvg.colour("red"))
        assertEquals(0xFF00FF00.toInt(), MathSvg.colour("#0f0"))
        assertEquals(0xFF010203.toInt(), MathSvg.colour("rgb(1, 2, 3)"))
        assertEquals(0, MathSvg.colour("none"))
        assertNull(MathSvg.colour("currentColor"))
        assertNull(MathSvg.colour("not-a-colour"))
    }

    @Test
    fun `anything without an svg gives nothing`() {
        assertNull(MathSvg.parse("<div>不是公式</div>"))
        assertNull(MathSvg.parse(""))
    }
}
