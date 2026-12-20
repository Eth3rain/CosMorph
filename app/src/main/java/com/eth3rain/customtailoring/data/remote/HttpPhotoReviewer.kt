package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.domain.GarmentPhotoReviewer
import com.eth3rain.customtailoring.domain.MAX_GARMENT_PHOTOS
import com.eth3rain.customtailoring.domain.PhotoReview
import com.eth3rain.customtailoring.domain.PhotoReviewException
import com.eth3rain.customtailoring.domain.PhotoReviewer
import com.eth3rain.customtailoring.domain.PhotoVerdict
import com.eth3rain.customtailoring.domain.PhotoView
import com.eth3rain.customtailoring.util.Urls
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MultipartBody
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * 照片合规检查的云端接口（后端按此实现即可对接，地址用的是设置里的量体服务地址）：
 *
 *  POST {base}/v1/photos/review
 *      multipart：photos（一到多张 jpg，顺序和提交的一致）
 *      服装参考图使用独立的 POST {base}/v1/garments/review。
 *      → {"results":[{"index":0,"accepted":true,"reason":null}, ...]}
 *
 * results 里每一项对应一张照片：index 是照片的序号（从 0 开始），accepted 是不是合格的照片，
 * reason 是不通过的原因，写成给用户看的中文。没有返回结论的照片按不通过处理。
 * view 可选，取 front 或 side，用来把量体所用的正面照和侧面照放在对话附件的前两位。
 */
class HttpPhotoReviewer(
    private val api: CloudApi,
    private val baseUrl: suspend () -> String,
) : PhotoReviewer, GarmentPhotoReviewer {

    override suspend fun review(paths: List<String>): PhotoReview = request(paths, garment = false)

    override suspend fun reviewGarment(paths: List<String>): PhotoReview = request(paths, garment = true)

    private suspend fun request(paths: List<String>, garment: Boolean): PhotoReview {
        require(paths.isNotEmpty()) { "请至少提供一张照片" }

        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        if (garment && (paths.size > MAX_GARMENT_PHOTOS || paths.distinct().size != paths.size)) {
            throw PhotoReviewException("请选择 1 至 4 张不同的服装照片")
        }
        paths.forEachIndexed { index, path ->
            if (garment && File(path).length() > 6L * 1024 * 1024) {
                throw PhotoReviewException("第 ${index + 1} 张照片超过 6 MiB，请压缩后重试")
            }
            body.addFormDataPart("photos", "photo_$index.jpg", ProgressRequestBody(File(path)) { })
        }
        val endpoint = if (garment) "v1/garments/review" else "v1/photos/review"
        val text = try {
            api.execute(
                Request.Builder()
                    .url(Urls.join(Urls.apiBase(baseUrl()), endpoint))
                    .post(body.build())
                    .build(),
            )
        } catch (e: IOException) {
            if (garment) throw PhotoReviewException(when ((e as? CloudApi.HttpError)?.status) {
                413 -> "服装照片过大，请压缩到每张 6 MiB 以内后重试"
                422 -> "请检查照片数量（1 至 4 张）及上传字段 photos 后重试"
                503 -> "服装审核服务暂不可用，请稍后重试"
                else -> "服装审核失败，请检查网络和服务地址后重试"
            })
            throw PhotoReviewException("照片检查失败：${e.message}")
        }
        return try {
            if (garment) parseGarmentReview(paths, text, api.json)
            else parsePhotoReview(paths, text, api.json)
        } catch (e: SerializationException) {
            throw PhotoReviewException(if (garment) "服装审核结果无法识别，请重试" else "照片检查服务返回的内容无法识别")
        }
    }
}

@Serializable
private data class CloudReviewItem(
    val index: Int? = null,
    val accepted: Boolean? = null,
    val reason: String? = null,
    val view: String? = null,
)

@Serializable
private data class CloudReviewResponse(val results: List<CloudReviewItem> = emptyList())

/** 把接口返回的 JSON 换成逐张的结论。序号越界的项丢掉，没有写序号的项按出现顺序算。 */
internal fun parsePhotoReview(paths: List<String>, text: String, json: Json): PhotoReview {
    val response = json.decodeFromString(CloudReviewResponse.serializer(), text)
    val verdicts = response.results.mapIndexedNotNull { position, item ->
        val path = paths.getOrNull(item.index ?: position) ?: return@mapIndexedNotNull null
        val view = when (item.view.takeIf { item.index != null }) {
            "front" -> PhotoView.FRONT
            "side" -> PhotoView.SIDE
            else -> null
        }
        PhotoVerdict(path = path, accepted = item.accepted == true, reason = item.reason, view = view)
    }
    return PhotoReview.of(paths, verdicts)
}

/** 服装审核必须恰好覆盖每个原图索引，不能用返回顺序猜测，也不要求人体视角。 */
internal fun parseGarmentReview(paths: List<String>, text: String, json: Json): PhotoReview {
    val items = json.decodeFromString(CloudReviewResponse.serializer(), text).results
    if (items.size != paths.size || items.map { it.index }.toSet() != paths.indices.toSet() ||
        items.any { it.accepted == null }
    ) throw PhotoReviewException("服装审核结果不完整或序号异常，请重试")
    return PhotoReview(items.sortedBy { it.index }.mapIndexed { index, item ->
        PhotoVerdict(paths[index], item.accepted == true, item.reason)
    })
}
