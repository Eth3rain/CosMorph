package com.eth3rain.customtailoring.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** 界面上的数值与时间格式，统一使用点号小数和中文日期。 */
object Formats {

    private const val CM = "cm"
    private const val KG = "kg"

    fun value(value: Double, unit: String, decimals: Int = 1): String =
        String.format(Locale.US, "%.${decimals}f %s", value, unit)

    fun cm(value: Double, decimals: Int = 1): String = value(value, CM, decimals)

    fun kg(value: Double, decimals: Int = 1): String = value(value, KG, decimals)

    fun percent(fraction: Double): String =
        String.format(Locale.US, "%d%%", (fraction * 100).toInt())

    /** 给输入框用的紧凑数字：整数不带小数点，否则保留一位。 */
    fun trim(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(Locale.US, "%.1f", value)

    /** 滚轮上和滚轮发出的那句话里的数字：整数不带小数点，否则最多两位小数、末尾的 0 不写（43、43.5、43.25）。 */
    fun plain(value: Double): String =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    fun dateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(epochMs))

    fun date(epochMs: Long): String =
        SimpleDateFormat("M月d日", Locale.CHINA).format(Date(epochMs))

    /** 文件大小。 */
    fun bytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB")
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L

    /** 社区里的相对时间：刚刚、几分钟前、几小时前、昨天 HH:mm，更早的只给日期。 */
    fun relativeTime(epochMs: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - epochMs
        if (diff < MINUTE) return "刚刚"
        // 先按日历比，再看差了多久：昨晚 11 点离现在 21 小时，也应该说「昨天」
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (day) {
            today -> if (diff < HOUR) "${diff / MINUTE} 分钟前" else "${diff / HOUR} 小时前"
            today.minusDays(1) -> "昨天 " + SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(epochMs))
            else -> if (day.year == today.year) {
                date(epochMs)
            } else {
                SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(epochMs))
            }
        }
    }

    /** 活动的时间：同一天是「12月23日」，跨天是「12月23日–25日」，跨月补上月份，跨年两个日期都写全年份。 */
    fun eventDates(startAt: Long, endAt: Long): String {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate()
        val end = Instant.ofEpochMilli(endAt).atZone(zone).toLocalDate()
        if (start == end) return date(startAt)
        val sameYear = start.year == end.year
        val fullDate = SimpleDateFormat("yyyy年M月d日", Locale.CHINA)
        val startText = if (sameYear) date(startAt) else fullDate.format(Date(startAt))
        val endText = when {
            sameYear && start.month == end.month -> String.format(Locale.US, "%d日", end.dayOfMonth)
            sameYear -> date(endAt)
            else -> fullDate.format(Date(endAt))
        }
        return startText + "–" + endText
    }

    /** 界面上常用的整数：1234 显示为 1234，12345 显示为 1.2 万。 */
    fun count(value: Int): String =
        if (value < 10_000) value.toString() else String.format(Locale.US, "%.1f 万", value / 10_000.0)

    fun duration(ms: Long): String = when {
        ms < 1000 -> "$ms ms"
        ms < 60_000 -> String.format(Locale.US, "%.1f 秒", ms / 1000.0)
        else -> String.format(Locale.US, "%d 分 %d 秒", ms / 60_000, ms % 60_000 / 1000)
    }
}
