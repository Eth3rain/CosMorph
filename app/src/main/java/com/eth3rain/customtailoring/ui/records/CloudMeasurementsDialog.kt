package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.data.remote.CloudMeasurementSummary
import com.eth3rain.customtailoring.data.remote.CloudMeasurement
import com.eth3rain.customtailoring.data.remote.HttpMeasurements
import com.eth3rain.customtailoring.ui.flow.BodyDialog
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.CancellationException

@Composable
internal fun CloudMeasurementsDialog(service: HttpMeasurements, onRestore: (CloudMeasurement) -> Unit, onDismiss: () -> Unit) {
    var records by remember { mutableStateOf<List<CloudMeasurementSummary>?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var body by remember { mutableStateOf<CloudMeasurement?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(service, selected) {
        error = null
        try {
            val id = selected
            if (id == null) records = service.list()
            else body = service.detail(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "读取云端量体记录失败"
        }
    }

    val detail = body
    if (detail != null) {
        BodyDialog(detail.body, detail.sex, onRestore = { onRestore(detail) }, onDismiss = {
            body = null
            selected = null
        })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("云端量体记录") },
        text = {
            val history = records
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                error?.let { Text(it) }
                when {
                    selected != null && error == null -> Text("正在加载尺寸和三维人体…")
                    history == null && error == null -> Text("正在读取记录…")
                    history?.isEmpty() == true -> Text("当前账号还没有云端量体记录")
                    else -> history.orEmpty().forEach { record ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { selected = record.id },
                            enabled = selected == null || error != null,
                        ) {
                            Text("${Formats.dateTime(record.createdAt)} · ${Formats.trim(record.heightCm)} cm")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
