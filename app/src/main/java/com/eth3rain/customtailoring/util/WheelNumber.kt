package com.eth3rain.customtailoring.util

import com.eth3rain.customtailoring.domain.MeasureId
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 一个可以用滚轮调的数字：它叫什么、现在是多少、单位，以及滚轮上有哪几格（[values]）、现在这个数在第几格（[index]）。
 * 滚轮上的数从 0 起、每次加一格，到一个够大的上限为止（长度 250 厘米、体重 300 公斤、年龄 120 岁），不管现在是什么数，上下都有得调。
 * 现在这个数不在格子上时（大模型给的 43.3），把它原样插到对应的位置：打开滚轮时选中的就是它，不会被悄悄换成别的数。
 */
class WheelNumber private constructor(
    /** 这一项叫什么，例如「肩宽」「袖长」。说给大模型听的那句话也用它。 */
    val label: String,
    /** 现在的数。 */
    val value: Double,
    /** 单位，cm、kg 或 岁。 */
    val unit: String,
    /** 滚轮上的几格，从小到大。第 [index] 格就是 [value]。 */
    val values: List<Double>,
    val index: Int,
) {
    /** 单位的中文叫法。 */
    val unitWord: String get() = when (unit) {
        KG -> "公斤"
        AGE -> "岁"
        else -> "厘米"
    }

    /** 滚轮上第 [i] 格写的字。 */
    fun text(i: Int): String = Formats.plain(values[i])

    /** 把这一项改成第 [i] 格时说给大模型听的那句话，例如「肩宽改为 43 厘米」。数据由大模型更新，卡片跟着变。 */
    fun sentence(i: Int): String = "${label}改为 ${text(i)} $unitWord"

    companion object {
        private const val CM = "cm"
        private const val KG = "kg"
        private const val AGE = "岁"

        /** 半格：长度和体重最细调到 0.5。 */
        const val HALF = 0.5
        const val WHOLE = 1.0

        /** 长度、体重各自的上限。 */
        const val CM_MAX = 250.0
        const val KG_MAX = 300.0

        /** 松量的上限。 */
        const val EASE_MAX = 40.0

        /** 年龄的上限。 */
        const val AGE_MAX = 120.0

        /** 还没有身高、体重时滚轮从几开始：和演示数据用的默认值一样。 */
        const val DEFAULT_HEIGHT = 168.0
        const val DEFAULT_WEIGHT = 62.0

        /** 还没有年龄时滚轮从几岁开始。 */
        const val DEFAULT_AGE = 25.0

        /** 身高，整厘米一格。还没有数时从 [DEFAULT_HEIGHT] 起。 */
        fun height(value: Double?): WheelNumber = of("身高", value ?: DEFAULT_HEIGHT, CM, WHOLE, CM_MAX)

        /** 体重，半公斤一格。还没有数时从 [DEFAULT_WEIGHT] 起。 */
        fun weight(value: Double?): WheelNumber = of("体重", value ?: DEFAULT_WEIGHT, KG, HALF, KG_MAX)

        /** 年龄，整岁一格。还没有数时从 [DEFAULT_AGE] 起。只在个人资料页用，不说给大模型听。 */
        fun age(value: Double?): WheelNumber = of("年龄", value ?: DEFAULT_AGE, AGE, WHOLE, AGE_MAX)

        /** 量体数据的一项：身高整厘米，体重半公斤，其余半厘米。 */
        fun measurement(id: MeasureId, value: Double): WheelNumber = of(
            label = id.label,
            value = value,
            unit = id.unit,
            step = if (id == MeasureId.HEIGHT) WHOLE else HALF,
            max = if (id.isWeight) KG_MAX else CM_MAX,
        )

        /** 成品规格里的一项（衣长、袖长、胸围……），半厘米一格。 */
        fun size(name: String, valueCm: Double): WheelNumber = of(name, valueCm, CM, HALF, CM_MAX)

        /** 松量，整厘米一格。 */
        fun ease(valueCm: Double): WheelNumber = of("松量", valueCm, CM, WHOLE, EASE_MAX)

        /** 0、[step]、2 [step]……一直到 [max] 的格子，再加上现在的这个数。 */
        fun of(label: String, value: Double, unit: String, step: Double, max: Double): WheelNumber {
            val slots = (max / step).roundToInt() + 1
            val slot = (value / step).roundToInt()
            val onGrid = slot in 0 until slots && abs(slot * step - value) < 1e-6
            if (onGrid) return WheelNumber(label, value, unit, List(slots) { it * step }, slot)

            // 不在格子上，或者超出了范围：按大小插进格子里
            val below = (floor(value / step).toInt() + 1).coerceIn(0, slots)
            val values = List(below) { it * step } + value + List(slots - below) { (below + it) * step }
            return WheelNumber(label, value, unit, values, below)
        }
    }
}
