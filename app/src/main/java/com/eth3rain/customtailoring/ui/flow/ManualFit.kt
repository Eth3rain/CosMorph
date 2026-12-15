package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.*
import com.eth3rain.customtailoring.render3d.SomaSize
import com.eth3rain.customtailoring.render3d.SomaStyle

private data class Input(val title: String, val initial: Float?, val min: Int, val max: Int)

@Composable
internal fun ManualFit(b: SomaSize, s: SomaStyle, apply: (TryOnEdit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("净体与成衣") }
    if (!open) return
    val fields = remember(b,s) { listOf(
        Input("身高",b.height,130,210), Input("净胸围",b.chest,45,150),
        Input("净腰围",b.waist,45,150), Input("净臀围",b.hip,45,150),
        Input("净肩宽",b.shoulder,25,65), Input("胸围松量",s.ease,0,40),
        Input("成衣胸围",s.chestGirth,48,220), Input("中腰",s.waistGirth,48,220),
        Input("成衣肩宽",s.shoulderWidth,24,72), Input("袖口",s.cuffGirth,12,78),
        Input("衣长",s.length,20,170), Input("袖长",s.sleeveLength.takeIf { it > 0 },4,85),
        Input("领围",s.collarGirth,22,90), Input("下摆",s.hemGirth,30,260)
    ) }
    val values = remember(fields) { fields.map { it.initial?.toString().orEmpty() }.toMutableStateList() }
    fun valid(i: Int): Boolean {
        val f = fields[i]
        if (values[i].isBlank() && f.initial == null) return true
        val v = values[i].toDoubleOrNull() ?: return false
        return v >= f.min && v <= f.max
    }
    fun changed(i: Int) = values[i].toDoubleOrNull()?.takeIf { it.toFloat() != fields[i].initial }
    AlertDialog(onDismissRequest = { open = false }, title = { Text("调整尺寸 · cm") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("只提交改动项。成衣胸围单独填写时优先于松量。")
                if (b.sex == Sex.FEMALE) {
                    TextButton(onClick = {
                        listOf("160","84","66","90","38").forEachIndexed { i,v -> values[i]=v }
                    }) { Text("载入女装人台 160/84A · 仅净体") }
                }
                for (row in fields.indices.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in row) {
                            val f = fields[i]
                            OutlinedTextField(values[i], { values[i] = it.replace(',', '.') },
                                modifier = Modifier.weight(1f), label = { Text(f.title) },
                                isError = !valid(i), singleLine = true,
                                supportingText = { if (!valid(i)) Text("${f.min}–${f.max}") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        }
                    }
                }
            }
        }, dismissButton = { TextButton({ open = false }) { Text("取消") } },
        confirmButton = {
            Button(enabled = fields.indices.all { valid(it) } && fields.indices.any { changed(it) != null }, onClick = {
                val ids = listOf(MeasureId.HEIGHT,MeasureId.CHEST,MeasureId.WAIST,MeasureId.HIP,MeasureId.SHOULDER)
                val rows = listOf("胸围","中腰","肩宽","袖口")
                apply(TryOnEdit(
                    measurementsCm = ids.mapIndexedNotNull { i,id -> changed(i)?.let { id to it } }.toMap(),
                    sizeSpec = rows.mapIndexedNotNull { i,name -> changed(i+6)?.let { SizeSpecItem(name,it) } },
                    design = GarmentDesign(lengthCm = changed(10), sleeveLengthCm = changed(11),
                        collarCm = changed(12), hemCm = changed(13), easeCm = changed(5),
                        sleeveType = changed(11)?.let { if (it <= 32) SleeveType.SHORT else SleeveType.LONG })
                ))
                open = false
            }) { Text("应用到试穿") }
        })
}
