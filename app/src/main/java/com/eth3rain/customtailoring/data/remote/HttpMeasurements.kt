package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.data.local.AccountRepository
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.flow.HumanetMeasurement
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.util.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class CloudMeasurementSummary(
    val id: String,
    @SerialName("height_cm") val heightCm: Double,
    @SerialName("created_at") val createdAt: Long,
)

data class CloudMeasurement(val body: BodyMeasurements, val sex: Sex)

class HttpMeasurements(
    private val client: OkHttpClient,
    private val json: Json,
    private val account: AccountRepository,
    private val baseUrl: suspend () -> String,
) {
    suspend fun measure(paths: List<String>, profile: FlowProfile, requestId: String?): BodyMeasurements =
        withContext(Dispatchers.IO) {
            if (paths.size < 2) throw IOException("请返回照片检查，上传一张正面照和一张侧面照")
            val height = profile.heightCm ?: throw IOException("请先确认身高")
            val weight = profile.weightKg ?: throw IOException("请先确认体重")
            val bodyType = when (profile.sex) {
                Sex.MALE -> "male"
                Sex.FEMALE -> "female"
                Sex.UNSPECIFIED -> throw IOException("请先确认性别")
            }
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("height_cm", height.toString())
                .addFormDataPart("weight_kg", weight.toString())
                .addFormDataPart("body_type", bodyType)
            listOf("front", "side").zip(paths).forEach { (view, path) ->
                val photo = File(path)
                if (!photo.isFile) throw IOException("照片文件已找不到，请重新选择")
                form.addFormDataPart(view, "$view.jpg", ProgressRequestBody(photo) {})
            }
            val request = authorizedRequest("v1/measurements").post(form.build())
            if (requestId != null) request.header("Idempotency-Key", requestId)
            decodeMeasurement(getBody(request.build())).body
        }

    suspend fun list(): List<CloudMeasurementSummary> = withContext(Dispatchers.IO) {
        json.decodeFromString(getBody(authorizedRequest("v1/measurements").build()))
    }

    suspend fun detail(id: String): CloudMeasurement = withContext(Dispatchers.IO) {
        require(id.matches(Regex("[0-9]+"))) { "量体记录编号无效" }
        decodeMeasurement(getBody(authorizedRequest("v1/measurements/$id").build()))
    }

    private suspend fun authorizedRequest(path: String): Request.Builder {
        account.ensureLoaded()
        val base = Urls.apiBase(baseUrl())
        val session = account.state.value.session
        if (base.isBlank() || session == null || session.issuerBaseUrl != base) {
            throw IOException("请先到「我的 → 账户」登录当前量体服务")
        }
        return Request.Builder().url(Urls.join(base, path)).header("Authorization", "Bearer ${session.token}")
    }

    private fun getBody(request: Request): String = client.newCall(request).execute().use { response ->
        val body = response.body.string()
        if (request.header("Authorization") != "Bearer ${account.state.value.session?.token}") {
            throw IOException("账号已切换，请重试")
        }
        if (response.isSuccessful) return@use body
        val detail = runCatching {
            val error = json.parseToJsonElement(body).jsonObject
            val detail = error["detail"] ?: error["error"]
            (detail as? JsonPrimitive)?.content ?: detail?.toString()?.take(500)
        }.getOrNull()
        val message = when (response.code) {
            401 -> "登录已过期，请重新登录"
            422 -> "请核对资料或重拍正侧面照片。HTTP 422 ${detail.orEmpty()}"
            else -> "量体服务返回 HTTP ${response.code} ${detail.orEmpty()}"
        }
        throw IOException(message)
    }

    private fun decodeMeasurement(body: String): CloudMeasurement {
        val result = HumanetMeasurement.decode(body)
        return CloudMeasurement(result.body.copy(fromHumanet = true), result.sex)
    }
}
