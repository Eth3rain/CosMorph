package com.eth3rain.customtailoring.ui.community

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** 三档文字标签下面那条横线的位置，和「分区」面板一行放几个板块。 */
class ZonesTest {

    // 三档标签各多宽（像素）：探索、关注，「分区」的文字和探索一样宽，后面多一个下拉箭头
    private val widths = intArrayOf(120, 130, 170)
    private val gap = 10
    private val padding = 25
    private val arrow = 50

    @Test
    fun `the mark is centred under the label text, not under the label plus the dropdown arrow`() {
        // 探索：文字宽 120 - 25×2 = 70，正中间离标签左边 25 + 35 = 60
        // 关注：左边已经排掉 120 + 10，再加 130 / 2
        // 分区：左边已经排掉 120 + 10 + 130 + 10，文字宽 170 - 25×2 - 50 = 70，正中间是 270 + 25 + 35
        // （把箭头算进文字里的话会是 270 + 25 + 60 = 355，横线就偏到箭头那边去了）
        assertArrayEquals(intArrayOf(60, 195, 330), tierLabelCentres(widths, gap, padding, arrow))
    }

    @Test
    fun `in right to left layouts the centres are mirrored`() {
        // 整排宽 120 + 130 + 170 + 10×2 = 440：探索排到最右边，它的文字正中间离左边 440 - 60
        assertArrayEquals(intArrayOf(380, 245, 110), tierLabelCentres(widths, gap, padding, arrow, rtl = true))
    }

    @Test
    fun `only the last tier leaves room for the arrow`() {
        // 最后那一档去掉箭头之后，和前面几档一样宽：三档的横线就都在各自标签的正中间
        val same = intArrayOf(120, 120, 170)
        val centres = tierLabelCentres(same, gap = 0, padding = padding, arrow = arrow)

        assertArrayEquals(intArrayOf(60, 180, 300), centres)
    }

    // 面板里面的宽度（1080 像素宽的屏幕，420 dpi）和名字两边各 4dp 的空隙（11 像素）
    private val panel = 933
    private val zoneGap = 11

    @Test
    fun `at the normal font size all five zones share one row`() {
        // 四个字的名字（labelLarge，14sp）大约 147 像素：五个要 5 × 169 = 845，放得下
        assertEquals(5, zoneColumns(147, zoneGap, panel))
        // 正好放满也算放得下
        assertEquals(5, zoneColumns((panel - 5 * zoneGap * 2) / 5, zoneGap, panel))
    }

    @Test
    fun `with a bigger font the zones go onto two rows, but never none in a row`() {
        // 字体放大到 1.3 倍：名字大约 191 像素，五个要 1065 放不下；四个要 852，所以一行四个、分两行
        assertEquals(4, zoneColumns(191, zoneGap, panel))
        // 再宽就再少放
        assertEquals(3, zoneColumns(212, zoneGap, panel))
        assertEquals(1, zoneColumns(500, zoneGap, panel))
        // 名字比面板还宽、宽度不明（传 0）：也放一个，名字显示省略号
        assertEquals(1, zoneColumns(2000, zoneGap, panel))
        assertEquals(1, zoneColumns(191, zoneGap, 0))
    }
}
