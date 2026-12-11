package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.domain.BackendSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** 随包带的后端样例（assets/backend/sample.json 和两张渲染图）：读得出来，内容和从结果包里挑出来时一致。 */
class BackendSampleTest {

    /** 测试的工作目录是 app/；万一不是，从当前目录往上找，再看看它的 app/ 下面。 */
    private fun asset(name: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            listOf(File(dir, "src/main/assets/backend/$name"), File(dir, "app/src/main/assets/backend/$name")).forEach { file ->
                if (file.isFile) return file
            }
            dir = dir!!.parentFile
        }
        error("找不到随包的样例文件 $name")
    }

    private val sample by lazy { BackendSampleStore.parse(asset("sample.json").readText()) }

    @Test
    fun `the job keeps the real order of the backend stages`() {
        assertEquals(
            listOf("生成人体", "量体换算", "上装设计打版", "下装设计打版", "三维适配", "布料模拟", "合体渲染", "导出打包"),
            sample.job.stages.map { it.label },
        )
        assertTrue(sample.job.stages.all { it.detail.isNotBlank() })
        assertEquals(324, sample.job.durationSeconds)
        assertEquals("mens_suit", sample.job.garmentMode)
    }

    @Test
    fun `all 26 measurements are there with their units and sources`() {
        assertEquals(26, sample.measurements.size)
        assertEquals(26, sample.measurements.map { it.key }.distinct().size)
        assertEquals(180.0, sample.measurement("height")!!, 0.0)
        assertEquals(100.0, sample.measurement("bust")!!, 0.0)
        assertEquals(84.0, sample.measurement("waist")!!, 0.0)
        assertEquals(98.0, sample.measurement("hips")!!, 0.0)
        assertEquals(39.593, sample.measurement("shoulder_w")!!, 1e-9)
        assertEquals(58.032, sample.measurement("arm_length")!!, 1e-9)
        assertEquals(52.724, sample.measurement("leg_circ")!!, 1e-9)
        // 角度的单位是度，其余都是厘米
        val angles = sample.measurements.filter { it.unit == "deg" }.map { it.key }.sorted()
        assertEquals(listOf("arm_pose_angle", "hip_inclination", "shoulder_incl"), angles)
        assertTrue(sample.measurements.all { it.unit == "cm" || it.unit == "deg" })
        assertTrue(sample.measurements.all { it.source in setOf("user_input", "derived", "base_inherited") })
    }

    @Test
    fun `the six panels are closed outlines in centimetres`() {
        val panels = sample.pattern.panels
        assertEquals(listOf("back", "collar", "front_center", "front_side", "sleeve_big", "sleeve_small"), panels.map { it.name })
        assertEquals(listOf("后片", "领片", "前中片", "前侧片", "大袖", "小袖"), panels.map { it.label })
        assertEquals("cm", sample.pattern.units)

        val expected = mapOf(
            "后片" to (24.4 to 67.6),
            "领片" to (29.4 to 38.9),
            "前中片" to (29.7 to 66.6),
            "前侧片" to (17.0 to 45.3),
            "大袖" to (24.3 to 60.6),
            "小袖" to (15.9 to 55.9),
        )
        panels.forEach { panel ->
            assertTrue("${panel.label} 的点太少", panel.points.size >= 20)
            panel.points.forEach { point ->
                assertEquals("${panel.label} 里有不是两个数的点", 2, point.size)
                assertFalse("${panel.label} 里有不是数字的点", point.any { it.isNaN() || it.isInfinite() })
            }
            // 终点不和起点重复：重复的那个已经在生成时去掉
            assertFalse("${panel.label} 的终点和起点重复", panel.points.first() == panel.points.last())
            assertTrue("${panel.label} 的面积太小", area(panel.points) > 100.0)

            val xs = panel.points.map { it[0] }
            val ys = panel.points.map { it[1] }
            val (width, height) = expected.getValue(panel.label)
            assertEquals("${panel.label} 的宽", width, xs.max() - xs.min(), 0.1)
            assertEquals("${panel.label} 的高", height, ys.max() - ys.min(), 0.1)
        }
    }

    @Test
    fun `both renders ship next to the data`() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        listOf(sample.tryOn.front, sample.tryOn.back).forEach { name ->
            val file = asset(name)
            assertTrue("$name 太小", file.length() > 10_000)
            assertTrue("$name 不是 PNG", file.readBytes().copyOfRange(0, 8).contentEquals(pngHeader))
        }
        assertEquals("file:///android_asset/backend/${sample.tryOn.front}", BackendSample.assetUri(sample.tryOn.front))
        assertEquals(720, sample.tryOn.width)
        assertEquals(720, sample.tryOn.height)
    }

    @Test
    fun `nothing from the backend team's server came along`() {
        val text = asset("sample.json").readText()
        listOf("/gly/", "chatgarment", "65f8ec98", "e49f11a3", "知乎").forEach { part ->
            assertFalse("样例里带着不该带的片段：$part", part in text)
        }
        assertEquals(listOf("平驳领", "两粒扣", "六开身", "圆下摆"), sample.garment.summary)
        assertEquals(15, sample.garment.design.size)
    }

    private fun area(points: List<List<Double>>): Double {
        var twice = 0.0
        points.indices.forEach { i ->
            val a = points[i]
            val b = points[(i + 1) % points.size]
            twice += a[0] * b[1] - b[0] * a[1]
        }
        return abs(twice) / 2
    }
}
