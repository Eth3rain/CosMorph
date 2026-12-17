package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.BackendSample
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.render3d.SomaSize
import com.eth3rain.customtailoring.render3d.SomaStyle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 交接版 HttpMeasurements 的响应映射，离线样例和联调共用。 */
@Serializable
private data class MeasurementPayload(
    @SerialName("height_cm") val heightCm: Double,
    @SerialName("weight_kg") val weightKg: Double? = null,
    @SerialName("measurements_cm") val dimensions: Map<String, Double>,
    @SerialName("body_type") val bodyType: String,
)

internal data class HumanetMeasurement(val body: BodyMeasurements, val sex: Sex) {
    companion object {
        private val dimensionKeys = mapOf(
            "neck_circumference" to MeasureId.NECK,
            "shoulder_width" to MeasureId.SHOULDER,
            "chest_circumference" to MeasureId.CHEST,
            "waist_circumference" to MeasureId.WAIST,
            "hip_circumference" to MeasureId.HIP,
            "upper_arm_circumference" to MeasureId.UPPER_ARM,
            "arm_length" to MeasureId.ARM_LENGTH,
            "thigh_circumference" to MeasureId.THIGH,
            "leg_length" to MeasureId.LEG_LENGTH,
        )

        fun decode(text: String): HumanetMeasurement {
            val payload = AppJson.decodeFromString<MeasurementPayload>(text)
            val values = buildMap {
                put(MeasureId.HEIGHT, payload.heightCm)
                payload.weightKg?.let { put(MeasureId.WEIGHT, it) }
                for ((key, id) in dimensionKeys) {
                    put(id, requireNotNull(payload.dimensions[key]) { "缺少量体尺寸 $key" })
                }
            }
            require(values.values.all { it.isFinite() && it > 0 }) { "量体尺寸无效" }
            val sex = when (payload.bodyType) {
                "male" -> Sex.MALE
                "female" -> Sex.FEMALE
                else -> Sex.UNSPECIFIED
            }
            return HumanetMeasurement(BodyMeasurements(values), sex)
        }
    }
}

/** 一次演示只创建一个人体。制衣样图的 job.config 不参与人体拟合。 */
internal class FixedDemo(
    val measurement: HumanetMeasurement,
    sample: BackendSample,
    val suit: FlowPattern,
) {
    val size = SomaSize.from(measurement.body, measurement.sex)
    val draft = fixedPattern(sample).let { pattern ->
        val reference = requireNotNull(pattern.artifacts)
        require(reference.panels.isNotEmpty() && reference.tryOnFront != null && reference.tryOnBack != null)
        pattern.copy(
            notes = emptyList(),
            artifacts = reference.copy(note = "裁片和效果图来自固定样衣，仅供款式参考。"),
        )
    }

    init {
        require(suit.spec.category == GarmentCategory.JACKET)
        val rows = suit.sizeSpec.associate { it.name to it.valueCm }
        require(listOf("衣长", "胸围", "肩宽", "领围", "中腰", "下摆", "袖长", "袖口").all {
            rows.getValue(it).let { cm -> cm.isFinite() && cm > 0 }
        })
    }

    val style = SomaStyle.from(GarmentMeasures(suit, measurement.body, measurement.sex))
}
