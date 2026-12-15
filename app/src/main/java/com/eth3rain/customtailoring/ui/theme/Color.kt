package com.eth3rain.customtailoring.ui.theme

import androidx.compose.ui.graphics.Color

// 三个主题色的饱和度对齐过 bilibili 会员购（2026-12-13 在真机上量的：它的粉色 HSV 饱和度在 0.49 到 0.61 之间）。
// 色相和亮度都没动，只把饱和度降下来：紫 0.72 → 0.57，玫粉 0.82 → 0.59，蓝紫 0.58 → 0.53。
// 三个颜色上都是白字、也都当文字颜色用，所以亮度不能跟着提：现在每一处的对比度都和降饱和度之前一样（白字 5.2 到 5.9）。

// 主色：紫
val PrimaryLight = Color(0xFF7152BC)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFEBDCFF)
val OnPrimaryContainerLight = Color(0xFF2A0D55)
val PrimaryDark = Color(0xFFC6ADED)
val OnPrimaryDark = Color(0xFF4A1A96)
val PrimaryContainerDark = Color(0xFF5A3D97)
val OnPrimaryContainerDark = Color(0xFFEBDCFF)

// 辅色：玫粉
val SecondaryLight = Color(0xFFB04878)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFFFD9E7)
val OnSecondaryContainerLight = Color(0xFF4A0030)
val SecondaryDark = Color(0xFFF1B9CD)
val OnSecondaryDark = Color(0xFF5C0A3A)
val SecondaryContainerDark = Color(0xFF6E304E)
val OnSecondaryContainerDark = Color(0xFFFFD9E7)

// 第三色：蓝紫
val TertiaryLight = Color(0xFF555CB6)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFDEE0FF)
val OnTertiaryContainerLight = Color(0xFF10145C)
val TertiaryDark = Color(0xFFC1C4F0)
val OnTertiaryDark = Color(0xFF252A78)
val TertiaryContainerDark = Color(0xFF3F467D)
val OnTertiaryContainerDark = Color(0xFFDEE0FF)

val ErrorLight = Color(0xFFBA1A1A)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)
val ErrorDark = Color(0xFFFFB4AB)
val OnErrorDark = Color(0xFF690005)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)

// 中性色：带一点紫的灰白
val BackgroundLight = Color(0xFFFBF3FA)
val OnBackgroundLight = Color(0xFF1D1A20)
val SurfaceVariantLight = Color(0xFFE8E0EA)
val OnSurfaceVariantLight = Color(0xFF4B454E)
val OutlineLight = Color(0xFF7D747E)
val OutlineVariantLight = Color(0xFFCFC4D0)
val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
// 卡片用纯白，衬在淡粉紫的页面底色上
val SurfaceContainerLowLight = Color(0xFFFFFFFF)
val SurfaceContainerLight = Color(0xFFF5ECF4)
val SurfaceContainerHighLight = Color(0xFFEFE7EF)
val SurfaceContainerHighestLight = Color(0xFFE9E1E9)
val SurfaceDimLight = Color(0xFFD8D0D8)
val SurfaceBrightLight = Color(0xFFFEF7FF)
val InverseSurfaceLight = Color(0xFF2E2A32)
val InverseOnSurfaceLight = Color(0xFFF4EDF3)

val BackgroundDark = Color(0xFF17131A)
val OnBackgroundDark = Color(0xFFEBE1EA)
val SurfaceVariantDark = Color(0xFF4B454E)
val OnSurfaceVariantDark = Color(0xFFCFC4D0)
val OutlineDark = Color(0xFF98909A)
val OutlineVariantDark = Color(0xFF4B454E)
val SurfaceContainerLowestDark = Color(0xFF120E15)
val SurfaceContainerLowDark = Color(0xFF1F1B22)
val SurfaceContainerDark = Color(0xFF231F26)
val SurfaceContainerHighDark = Color(0xFF2E2930)
val SurfaceContainerHighestDark = Color(0xFF39333B)
val SurfaceDimDark = Color(0xFF17131A)
val SurfaceBrightDark = Color(0xFF3D373E)
val InverseSurfaceDark = Color(0xFFEBE1EA)
val InverseOnSurfaceDark = Color(0xFF322E35)
