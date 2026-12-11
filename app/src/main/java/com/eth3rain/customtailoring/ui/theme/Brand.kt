package com.eth3rain.customtailoring.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * 品牌渐变：粉到紫，从左上到右下。
 * 两个颜色取自当前的配色（辅色玫粉、主色紫），所以暗色主题和设置里的「跟随壁纸取色」下也跟着变。
 */
@Composable
fun brandBrush(saturated: Boolean = true): Brush {
    val scheme = MaterialTheme.colorScheme
    val colors = if (saturated) {
        listOf(scheme.secondary, scheme.primary)
    } else {
        listOf(scheme.secondaryContainer, scheme.primaryContainer)
    }
    return Brush.linearGradient(colors)
}

/** 饱和的粉紫渐变底：发布按钮、选中的描边。上面的文字用 [onBrandColor]。 */
@Composable
fun Modifier.brandSurface(): Modifier = background(brandBrush(saturated = true))

/** 淡的粉紫渐变底：社区顶栏这样的大块背景。 */
@Composable
fun Modifier.softBrandSurface(): Modifier = background(brandBrush(saturated = false))

/**
 * 饱和渐变上的文字和图标。按渐变两头颜色混合后的亮度决定：渐变深就用白字，渐变浅就用深紫字。
 * 亮色主题的粉紫渐变是深色的，暗色主题的是浅色的；开了「跟随壁纸取色」也按实际颜色算。
 */
@Composable
fun onBrandColor(): Color {
    val scheme = MaterialTheme.colorScheme
    val mixed = lerp(scheme.secondary, scheme.primary, 0.5f)
    return if (mixed.luminance() > BRAND_LIGHT_LUMINANCE) ON_BRIGHT_BRAND else ON_DARK_BRAND
}

/** 混合色的亮度过了这条线，就改用深色字。 */
private const val BRAND_LIGHT_LUMINANCE = 0.2f

private val ON_DARK_BRAND = Color(0xFFFFFFFF)

private val ON_BRIGHT_BRAND = Color(0xFF2A0D55)
