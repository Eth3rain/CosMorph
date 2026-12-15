package com.eth3rain.customtailoring.util

import com.eth3rain.customtailoring.domain.MeasureId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelNumberTest {

    /** 半厘米一格、0 到 50 的小滚轮，省得测试里数到几百。 */
    private fun number(label: String, value: Double, step: Double = WheelNumber.HALF, max: Double = 50.0) =
        WheelNumber.of(label, value, "cm", step, max)

    @Test
    fun `a number on the grid is selected as it is`() {
        val shoulder = number("肩宽", 43.0)

        assertEquals("肩宽", shoulder.label)
        assertEquals(43.0, shoulder.value, 0.0)
        assertEquals(0.0, shoulder.values.first(), 0.0)
        assertEquals(50.0, shoulder.values.last(), 0.0)
        assertEquals(101, shoulder.values.size)
        assertEquals(43.0, shoulder.values[shoulder.index], 0.0)
        assertEquals(86, shoulder.index)
        assertEquals("43", shoulder.text(shoulder.index))
    }

    @Test
    fun `a number off the grid is inserted where it belongs and is what gets selected`() {
        val odd = number("肩宽", 43.3)

        assertEquals(listOf(42.0, 42.5, 43.0, 43.3, 43.5), odd.values.subList(84, 89))
        assertEquals(43.3, odd.values[odd.index], 0.0)
        assertEquals(87, odd.index)
        assertEquals(43.0, odd.values[86], 0.0)
        assertEquals("43.3", odd.text(87))
        assertEquals(102, odd.values.size)
    }

    @Test
    fun `a number beyond the range is still there, at the end`() {
        val huge = number("肩宽", 60.0)
        assertEquals(60.0, huge.values.last(), 0.0)
        assertEquals(huge.values.lastIndex, huge.index)

        val below = number("肩宽", -2.0)
        assertEquals(-2.0, below.values.first(), 0.0)
        assertEquals(0, below.index)
    }

    @Test
    fun `floating point noise does not count as off the grid`() {
        val noisy = number("肩宽", 43.5 + 1e-9)

        assertEquals(101, noisy.values.size)
        assertEquals("43.5", noisy.text(noisy.index))
    }

    @Test
    fun `height goes by whole centimetres and starts at 168 when there is nothing yet`() {
        val height = WheelNumber.height(175.0)
        assertEquals(251, height.values.size)
        assertEquals(175, height.index)
        assertEquals("cm", height.unit)
        assertEquals("175", height.text(175))

        val blank = WheelNumber.height(null)
        assertEquals(168.0, blank.value, 0.0)
        assertEquals(168, blank.index)
    }

    @Test
    fun `weight goes by half a kilogram and has plenty of room`() {
        val weight = WheelNumber.weight(62.5)
        assertEquals(601, weight.values.size)
        assertEquals(125, weight.index)
        assertEquals("62.5", weight.text(125))
        assertEquals("公斤", weight.unitWord)

        assertEquals(62.0, WheelNumber.weight(null).value, 0.0)
    }

    @Test
    fun `age goes by whole years and starts at 25 when there is nothing yet`() {
        val age = WheelNumber.age(30.0)
        assertEquals("年龄", age.label)
        assertEquals(121, age.values.size)
        assertEquals(30, age.index)
        assertEquals("30", age.text(30))
        assertEquals("岁", age.unitWord)

        val blank = WheelNumber.age(null)
        assertEquals(25.0, blank.value, 0.0)
        assertEquals(25, blank.index)
    }

    @Test
    fun `measurements take their unit and step from the item`() {
        val height = WheelNumber.measurement(MeasureId.HEIGHT, 170.0)
        assertEquals("身高", height.label)
        assertEquals("cm", height.unit)
        assertEquals(251, height.values.size)

        val weight = WheelNumber.measurement(MeasureId.WEIGHT, 65.0)
        assertEquals("kg", weight.unit)
        assertEquals(601, weight.values.size)
        assertEquals(130, weight.index)

        val waist = WheelNumber.measurement(MeasureId.WAIST, 78.5)
        assertEquals("cm", waist.unit)
        assertEquals(501, waist.values.size)
        assertEquals(157, waist.index)
        assertEquals("厘米", waist.unitWord)
    }

    @Test
    fun `a size of the garment goes by half a centimetre`() {
        val sleeve = WheelNumber.size("袖长", 58.0)
        assertEquals(501, sleeve.values.size)
        assertEquals(116, sleeve.index)
    }

    @Test
    fun `ease goes by whole centimetres`() {
        assertEquals(41, WheelNumber.ease(8.0).values.size)
        assertEquals("8", WheelNumber.ease(8.0).text(8))
    }

    @Test
    fun `the sentence names the item and the chosen number with its unit in Chinese`() {
        val shoulder = number("肩宽", 43.5)
        assertEquals("肩宽改为 43 厘米", shoulder.sentence(shoulder.index - 1))
        assertEquals("肩宽改为 43.5 厘米", shoulder.sentence(shoulder.index))

        val weight = WheelNumber.weight(62.5)
        assertEquals("体重改为 62.5 公斤", weight.sentence(weight.index))

        val odd = number("肩宽", 43.3)
        assertEquals("肩宽改为 43.3 厘米", odd.sentence(odd.index))
    }

    @Test
    fun `every list is sorted and the selected entry is the current value`() {
        val samples = listOf(-1.0, 0.0, 0.25, 7.3, 19.9, 20.0, 20.1, 49.5, 50.0, 99.0)
        for (value in samples) {
            for (step in listOf(WheelNumber.HALF, WheelNumber.WHOLE)) {
                val wheel = number("胸围", value, step)
                assertTrue(wheel.values.zipWithNext().all { (a, b) -> a < b })
                assertEquals(value, wheel.values[wheel.index], 1e-9)
                assertEquals(wheel.index, wheel.values.indexOfFirst { it == wheel.values[wheel.index] })
            }
        }
    }
}
