package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.FlowCard
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.flow.FixedDemo
import com.eth3rain.customtailoring.render3d.SomaScene
import com.eth3rain.customtailoring.render3d.ViewPreset
import com.eth3rain.customtailoring.render3d.measurementMarks
import com.eth3rain.customtailoring.util.Formats

@Composable
internal fun DemoReplyCard(demo: FixedDemo, card: FlowCard) {
    when {
        card.pattern?.fromBackend == true -> DemoPattern(demo)
        card.pattern != null -> DemoFit(demo)
        card.measurements != null -> DemoBody(demo)
        card.profile != null -> DataCard {
            Text("示例资料", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ProfileStat("性别", card.profile.sex.label)
                card.profile.heightCm?.let { ProfileStat("身高", "${Formats.plain(it)} cm") }
                card.profile.weightKg?.let { ProfileStat("体重", "${Formats.plain(it)} kg") }
            }
        }
    }
}

@Composable
private fun DemoBody(demo: FixedDemo) {
    DemoModel(demo, fitting = false)
    DataCard {
        Text("Humanet 量体数据", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        MeasureId.entries.forEach { id ->
            val value = demo.measurement.body[id] ?: return@forEach
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(id.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${Formats.plain(value)} ${id.unit}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun DemoFit(demo: FixedDemo) {
    DemoModel(demo, fitting = true)
    DataCard {
        Text("固定西装外套 · 成衣规格", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        SpecGrid(demo.suit)
        DesignAdjustments(demo.suit)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DemoPattern(demo: FixedDemo) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("裁片展开图", "正背效果图").forEachIndexed { index, label ->
            SegmentedButton(
                selected = selected == index,
                onClick = { selected = index },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
            ) { Text(label) }
        }
    }
    if (selected == 0) {
        PatternCard(demo.draft, demo.measurement.body)
    } else {
        TryOnRenders(demo.draft, requireNotNull(demo.draft.artifacts), title = "固定样衣效果图")
    }
}

@Composable
private fun DemoModel(demo: FixedDemo, fitting: Boolean) {
    var preset by remember { mutableStateOf(ViewPreset.FRONT) }
    var nonce by remember { mutableIntStateOf(0) }
    val body = demo.measurement.body
    val labels = remember(demo, fitting) {
        if (fitting) emptyList() else measurementMarks(demo.size, body)
    }
    DataCard(padding = 12.dp) {
        Text(if (fitting) "固定款式试穿预览" else "三维人体", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            listOf(MeasureId.HEIGHT, MeasureId.WEIGHT, MeasureId.CHEST).mapNotNull { id ->
                body[id]?.let { "${id.label} ${Formats.plain(it)} ${id.unit}" }
            }.joinToString("  ·  "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().heightIn(max = 360.dp).aspectRatio(0.95f).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            SomaScene(
                size = demo.size,
                style = if (fitting) demo.style else null,
                showMarks = !fitting,
                labels = labels,
                preset = preset,
                viewNonce = nonce,
                viewDistance = CARD_VIEW_DISTANCE,
                modifier = Modifier.fillMaxSize(),
            )
            RotateHint(Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            ViewPreset.entries.forEach { view ->
                FilterChip(
                    selected = preset == view,
                    onClick = {
                        preset = view
                        nonce++
                    },
                    label = { Text(view.label) },
                )
            }
        }
    }
}
