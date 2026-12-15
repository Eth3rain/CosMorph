package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.util.WheelNumber
import kotlinx.coroutines.launch

/**
 * 调一个数字的面板，从下面弹出来：中间是一列滚轮（见 [NumberWheel]），下面是「取消」和「确定」。
 * 对话页的数据卡和个人资料页的身高、体重都用这一个。
 * 点「确定」时把选中的下标交给 [onPick]（由调用方决定发消息还是直接保存）；点「取消」或关掉面板什么也不做。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WheelSheet(
    number: WheelNumber,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // 只停在全展开这一档（面板不长，不用半展开）。藏起来的那一档也要列上：面板是从那里弹出来的，不列会崩
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var picked by remember(number) { mutableIntStateOf(number.index) }

    fun close() {
        // 先收下去、收完了再关掉，不是一下子消失
        scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = number.label,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.weight(0.3f))
                Text(
                    text = "单位：${number.unitWord}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                IconButton(onClick = ::close) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭")
                }
            }

            Spacer(Modifier.height(12.dp))
            // 滚轮摆在一块稍深一点的圆角底板上，时钟里也是这样
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                NumberWheel(
                    count = number.values.size,
                    text = number::text,
                    selected = picked,
                    onSelect = { picked = it },
                    label = number.label,
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = ::close, modifier = Modifier.weight(1f)) { Text("取消") }
                BrandButton(
                    text = "确定",
                    onClick = {
                        val chosen = picked
                        close()
                        onPick(chosen)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
