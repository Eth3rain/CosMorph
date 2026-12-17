package com.eth3rain.customtailoring.data.local

import android.content.Context
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BackendSample
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.flow.FixedDemo
import com.eth3rain.customtailoring.flow.HumanetMeasurement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * 内置的后端样例（[BackendSample]）：第一次用到时从 assets/backend/sample.json 读出来，之后一直用内存里的这一份。
 * 文件随 App 打包，读得到；内容不对时解析会抛出，由对话页显示成出错提示。
 */
class BackendSampleStore(context: Context, private val json: Json = AppJson) {

    private val assets = context.applicationContext.assets

    @Volatile
    private var cached: BackendSample? = null

    suspend fun get(): BackendSample = cached ?: withContext(Dispatchers.IO) {
        cached ?: load().also { cached = it }
    }

    // 联调时只需把 measurement 换成读取 /v1/measurements 响应的实现。
    internal suspend fun demo(
        measurement: suspend () -> HumanetMeasurement = {
            HumanetMeasurement.decode(readAsset("humanet-measurements.json"))
        },
    ): FixedDemo = withContext(Dispatchers.IO) {
        val body = measurement()
        val suit = json.decodeFromString<FlowPattern>(readAsset("soma-fixed-suit.json"))
        FixedDemo(body, get(), suit)
    }

    private fun readAsset(name: String) =
        assets.open("${BackendSample.ASSET_DIR}/$name").bufferedReader().use { it.readText() }

    /** 每次都重新读文件。 */
    fun load(): BackendSample = assets.open(ASSET_PATH).bufferedReader().use { parse(it.readText(), json) }

    companion object {
        val ASSET_PATH = "${BackendSample.ASSET_DIR}/${BackendSample.FILE_NAME}"

        /** 把 sample.json 的内容读成对象。单独拿出来，测试不用碰 assets。 */
        internal fun parse(text: String, json: Json = AppJson): BackendSample =
            json.decodeFromString(BackendSample.serializer(), text)
    }
}
