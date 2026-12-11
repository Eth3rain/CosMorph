package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 随 App 打包的后端样例：后端一次真实任务的输入、处理阶段和结果（男西装，身高 180 cm）。
 * 内容在 assets/backend/sample.json，由 BackendSampleStore 读出来，只给固定流程用。
 */
@Serializable
data class BackendSample(
    val source: String = "",
    val job: BackendJob = BackendJob(),
    val standard: BackendStandard = BackendStandard(),
    val measurements: List<BackendMeasurement> = emptyList(),
    /** 样例的各项结果在结果包里的位置，说明数据来源时用。 */
    val files: Map<String, String> = emptyMap(),
    val garment: BackendGarment = BackendGarment(),
    val pattern: BackendPattern = BackendPattern(),
    val tryOn: BackendTryOn = BackendTryOn(),
) {
    /** 某一项量体的数值（height、bust、waist、shoulder_w……），没有这一项时为 null。 */
    fun measurement(key: String): Double? = measurements.firstOrNull { it.key == key }?.value

    companion object {
        /** 随包资源所在的目录（assets 下）和数据文件的名字。 */
        const val ASSET_DIR = "backend"
        const val FILE_NAME = "sample.json"

        /** 随包资源里一张图片的地址，交给图片加载器。 */
        fun assetUri(name: String): String = "file:///android_asset/$ASSET_DIR/$name"
    }
}

/** 这份样例对应的任务：输入和后端真实的处理顺序。 */
@Serializable
data class BackendJob(
    val garmentMode: String = "",
    val createdAt: String = "",
    /** 后端跑完这一次任务实际用的秒数。 */
    val durationSeconds: Int = 0,
    val config: BackendJobConfig = BackendJobConfig(),
    val stages: List<BackendStage> = emptyList(),
)

/** 提交任务时填的身材数据。 */
@Serializable
data class BackendJobConfig(
    val gender: String = "",
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val chestCm: Double? = null,
    val waistCm: Double? = null,
    val hipsCm: Double? = null,
)

/** 处理的一段：名称和它做了什么。 */
@Serializable
data class BackendStage(val label: String = "", val detail: String = "")

@Serializable
data class BackendStandard(val name: String = "", val bodyType: String = "", val method: String = "")

/** 26 项量体里的一项。[key] 是后端的字段名，[source] 是后端审计里记的来源（user_input、derived、base_inherited）。 */
@Serializable
data class BackendMeasurement(
    val key: String = "",
    val value: Double = 0.0,
    val unit: String = "cm",
    val source: String = "",
)

/** 款式：后端预测出的设计参数（字段名是后端的），和给人看的摘要。 */
@Serializable
data class BackendGarment(
    val design: Map<String, JsonElement> = emptyMap(),
    val summary: List<String> = emptyList(),
)

@Serializable
data class BackendPattern(
    val units: String = "cm",
    val panels: List<FlowPanel> = emptyList(),
)

/** 试穿渲染图：随包资源里的文件名和像素大小。 */
@Serializable
data class BackendTryOn(
    val front: String = "",
    val back: String = "",
    val width: Int = 0,
    val height: Int = 0,
)
