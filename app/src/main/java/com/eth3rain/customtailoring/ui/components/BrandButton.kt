package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.brandBrush
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.ui.theme.pressScale

/**
 * 粉紫渐变的胶囊按钮，和社区的「关注」、发布页的「发布」是一个样子：40dp 高，按下缩一点。
 * 按不了的时候是淡粉的底、灰粉的字；[busy] 时文字前面转一个圈。
 */
@Composable
fun BrandButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val brush = brandBrush(saturated = true)
    Row(
        modifier
            .height(40.dp)
            .pressScale(source, Motion.BUTTON_PRESSED)
            .clip(CircleShape)
            .drawWithContent {
                if (enabled) drawRect(brush = brush) else drawRect(scheme.secondaryContainer.copy(alpha = 0.45f))
                drawContent()
            }
            .clickable(enabled = enabled && !busy, interactionSource = source, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = onBrandColor())
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) onBrandColor() else scheme.secondary.copy(alpha = 0.55f),
            maxLines = 1,
        )
    }
}
