package com.eth3rain.customtailoring.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 主题的三个颜色：还是紫、玫粉、蓝紫，饱和度对齐 bilibili 会员购（2026-12-13 量到它的粉色 HSV 饱和度在 0.49 到 0.61 之间），
 * 并且都还能放着白字、也能当文字颜色用。
 */
class PaletteTest {

    private fun linear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun luminance(colour: Color) =
        0.2126f * linear(colour.red) + 0.7152f * linear(colour.green) + 0.0722f * linear(colour.blue)

    private fun contrast(a: Color, b: Color): Float {
        val high = max(luminance(a), luminance(b))
        val low = min(luminance(a), luminance(b))
        return (high + 0.05f) / (low + 0.05f)
    }

    /** HSV 的饱和度：0 到 1。 */
    private fun saturation(colour: Color): Float {
        val high = max(colour.red, max(colour.green, colour.blue))
        val low = min(colour.red, min(colour.green, colour.blue))
        return if (high == 0f) 0f else (high - low) / high
    }

    /** HSV 的色相：0 到 360 度。 */
    private fun hue(colour: Color): Float {
        val high = max(colour.red, max(colour.green, colour.blue))
        val low = min(colour.red, min(colour.green, colour.blue))
        val delta = high - low
        if (delta == 0f) return 0f
        val h = when (high) {
            colour.red -> 60f * (((colour.green - colour.blue) / delta) % 6f)
            colour.green -> 60f * ((colour.blue - colour.red) / delta + 2f)
            else -> 60f * ((colour.red - colour.green) / delta + 4f)
        }
        return (h + 360f) % 360f
    }

    @Test
    fun `the three accents keep their own hues`() {
        // 紫
        assertTrue(hue(PrimaryLight).toString(), hue(PrimaryLight) in 245f..270f)
        // 玫粉
        assertTrue(hue(SecondaryLight).toString(), hue(SecondaryLight) in 315f..345f)
        // 蓝紫
        assertTrue(hue(TertiaryLight).toString(), hue(TertiaryLight) in 225f..250f)
    }

    @Test
    fun `the saturation is as low as the reference and does not creep back up`() {
        val accents = mapOf("紫" to PrimaryLight, "玫粉" to SecondaryLight, "蓝紫" to TertiaryLight)

        accents.forEach { (name, colour) ->
            val s = saturation(colour)
            // 会员购是 0.49 到 0.61；下面留一点余量，上面卡住，免得以后又调回鲜艳的
            assertTrue("$name 的饱和度 $s", s in 0.45f..0.65f)
        }
        // 降之前是 紫 0.72、玫粉 0.82、蓝紫 0.58
        assertTrue(saturation(PrimaryLight) < 0.6f)
        assertTrue(saturation(SecondaryLight) < 0.62f)
    }

    @Test
    fun `white text fits on the accents and the accents work as text`() {
        val accents = listOf(PrimaryLight, SecondaryLight, TertiaryLight)

        accents.forEach { colour ->
            assertTrue("白字 ${contrast(colour, Color.White)}", contrast(colour, Color.White) >= 4.5f)
            // 在页面底色上当文字、当图标用
            assertTrue("页面底色上 ${contrast(colour, BackgroundLight)}", contrast(colour, BackgroundLight) >= 4.5f)
        }
    }

    @Test
    fun `the dark theme keeps its accents readable too`() {
        val pairs = listOf(
            PrimaryDark to OnPrimaryDark,
            SecondaryDark to OnSecondaryDark,
            TertiaryDark to OnTertiaryDark,
        )

        pairs.forEach { (accent, onAccent) ->
            assertTrue(contrast(accent, onAccent) >= 4.5f)
            // 暗色主题里这三个是浅色的，当文字和图标画在深色底色上
            assertTrue(contrast(accent, BackgroundDark) >= 4.5f)
        }
    }
}
