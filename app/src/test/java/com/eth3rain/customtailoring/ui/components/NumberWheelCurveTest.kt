package com.eth3rain.customtailoring.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberWheelCurveTest {

    @Test
    fun `the ink goes from the full colour to 22 percent and 8 percent and then fades out`() {
        assertEquals(1f, wheelInk(0f), 1e-6f)
        assertEquals(0.22f, wheelInk(1f), 1e-6f)
        assertEquals(0.08f, wheelInk(2f), 1e-6f)
        assertEquals(0f, wheelInk(2.5f), 1e-6f)
        assertEquals(0f, wheelInk(3f), 1e-6f)
        assertEquals(1f, wheelInk(-0.3f), 1e-6f)
    }

    @Test
    fun `the ink only gets lighter further from the centre`() {
        var previous = 2f
        var d = 0f
        while (d <= 3f) {
            assertTrue("at $d", wheelInk(d) <= previous)
            previous = wheelInk(d)
            d += 0.05f
        }
    }

    @Test
    fun `the bold share hands over to the lighter weight right at the first neighbour, where both are the same size`() {
        assertEquals(1f, wheelBoldAlpha(0f), 1e-6f)
        assertEquals(0f, wheelRestAlpha(0f), 1e-6f)
        // 中间到紧邻一行之间只有粗体那一份，不会和另一份叠成重影
        assertEquals(wheelInk(0.5f), wheelBoldAlpha(0.5f), 1e-6f)
        assertEquals(0f, wheelRestAlpha(0.5f), 1e-6f)
        assertEquals(wheelInk(0.9f), wheelBoldAlpha(0.9f), 1e-6f)
        // 紧邻一行起只有普通字重那一份
        assertEquals(0f, wheelBoldAlpha(1f), 1e-6f)
        assertEquals(wheelInk(1f), wheelRestAlpha(1f), 1e-6f)
        assertEquals(0f, wheelBoldAlpha(2f), 1e-6f)
        assertEquals(wheelInk(2f), wheelRestAlpha(2f), 1e-6f)

        // 交接的地方两份加起来还是那么深
        assertEquals(wheelInk(0.96f) / 2f, wheelBoldAlpha(0.96f), 1e-6f)
        assertEquals(wheelInk(0.96f) / 2f, wheelRestAlpha(0.96f), 1e-6f)
        // 交接时两份一样大：粗体缩到八成，正好是普通字重那一份的字号
        assertEquals(
            WHEEL_NEAR_SIZE.value * wheelRestScale(1f),
            WHEEL_BIG_SIZE.value * wheelBoldScale(1f),
            0.5f,
        )

        var d = 0f
        while (d <= 3f) {
            assertEquals(wheelInk(d), wheelBoldAlpha(d) + wheelRestAlpha(d), 1e-5f)
            d += 0.05f
        }
    }

    @Test
    fun `the neighbours are eight tenths and six tenths of the selected size`() {
        assertEquals(1f, wheelBoldScale(0f), 1e-6f)
        assertEquals(0.81f, wheelBoldScale(1f), 1e-6f)
        assertEquals(0.81f, wheelBoldScale(2f), 1e-6f)

        assertEquals(1f, wheelRestScale(0f), 1e-6f)
        assertEquals(1f, wheelRestScale(1f), 1e-6f)
        // 最外一行：50 的字缩到约 0.72，合起来是 62 的六成
        assertEquals(0.58f, WHEEL_NEAR_SIZE.value / WHEEL_BIG_SIZE.value * wheelRestScale(2f), 0.01f)
        assertEquals(0.81f, WHEEL_NEAR_SIZE.value / WHEEL_BIG_SIZE.value, 0.01f)
    }

    @Test
    fun `the wheel shows five rows of sixty`() {
        assertEquals(5, WHEEL_ROWS)
        assertEquals(60f, WHEEL_ROW_HEIGHT.value, 0f)
    }

    @Test
    fun `numbers are shifted so their visual centre sits in the middle of the row, whatever the font's line height`() {
        // 还没排版时不挪
        assertEquals(0f, wheelCentering(0f, Float.NaN, 100f), 0f)

        // 行很高的字体（中文字体、小米的 MiSans 都是上升 1.16、下降 0.29 个字号左右）：按行高居中时数字偏下，要往上挪
        val tallHeight = 62f * 1.448f
        val tallBaseline = 62f * 1.16f
        val tall = wheelCentering(tallHeight, tallBaseline, 62f)
        assertEquals(tallHeight / 2f - (tallBaseline - WHEEL_DIGIT_HALF * 62f), tall, 1e-4f)
        assertTrue("up, by a few dp: $tall", tall < 0f && tall > -8f)

        // 行矮的字体（Roboto 上升 0.927、下降 0.244）：数字略偏上，要往下挪一点点
        val short = wheelCentering(62f * 1.171f, 62f * 0.927f, 62f)
        assertTrue("down, by a hair: $short", short > 0f && short < 3f)

        // 挪的距离和字号成正比：小一号的那份缩放之后和大的那份对得齐
        val ratio = WHEEL_NEAR_SIZE.value / WHEEL_BIG_SIZE.value
        val near = wheelCentering(tallHeight * ratio, tallBaseline * ratio, 62f * ratio)
        assertEquals(tall, near / ratio, 1e-3f)
    }
}
