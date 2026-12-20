package com.eth3rain.customtailoring.ui.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.ui.components.Mascot
import com.eth3rain.customtailoring.ui.plus.PlusModule
import com.eth3rain.customtailoring.ui.theme.Motion

@Composable
internal fun TailoringShortcuts(
    expanded: Boolean,
    onToggle: () -> Unit,
    onStart: (FlowModule) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(Motion.change(), expandFrom = Alignment.Top),
            exit = shrinkVertically(Motion.change(), shrinkTowards = Alignment.Top),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlusModule.entries.forEach { module ->
                    ShortcutCard(module, Modifier.weight(1f)) { onStart(module.flow) }
                }
            }
        }
        Row(
            modifier = Modifier
                .padding(vertical = 3.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                .clickable(role = Role.Button, onClick = onToggle)
                .heightIn(min = if (expanded) 22.dp else 32.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = MaterialTheme.colorScheme.primary
            Text(if (expanded) "收起" else "展开制衣工具", color = tint, style = MaterialTheme.typography.labelMedium)
            Icon(
                if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                contentDescription = null, tint = tint, modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ShortcutCard(module: PlusModule, modifier: Modifier, onClick: () -> Unit) {
    val (accent, caption) = when (module) {
        PlusModule.MEASURE -> Color(0xFFDECAFF) to "获取尺寸"
        PlusModule.TRYON -> Color(0xFFFFCEE4) to "3D 预览"
        PlusModule.PATTERN -> Color(0xFFCCD9FF) to "查看纸样"
    }
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent, Color(0xFFFFF8FF), accent)))
            .border(1.dp, Color.White.copy(alpha = 0.9f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
    ) {
        Box(Modifier.weight(1f, fill = false)) {
            Mascot(module.pose, 46.dp)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(module.label, fontWeight = FontWeight.Bold, color = Color(0xFF372047),
                fontSize = 16.sp, lineHeight = 21.sp)
            Text(caption, color = Color(0xFF614C73), fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
