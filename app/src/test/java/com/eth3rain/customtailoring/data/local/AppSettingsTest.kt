package com.eth3rain.customtailoring.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `a new installation uses the default name and the built-in avatar`() {
        val settings = AppSettings()

        assertEquals("AI 助手", settings.modelName)
        assertEquals(AppSettings.DEFAULT_MODEL_NAME, AppSettings.cleanModelName(settings.modelName))
        assertNull(settings.modelAvatar)
    }

    @Test
    fun `the model name loses the spaces around it and is cut to its limit`() {
        assertEquals("小裁缝", AppSettings.cleanModelName("  小裁缝 "))
        assertEquals("零一二三四五六七八九十甲", AppSettings.cleanModelName("零一二三四五六七八九十甲乙丙"))
        assertEquals(AppSettings.MAX_MODEL_NAME, AppSettings.cleanModelName("零一二三四五六七八九十甲乙丙").length)
    }

    @Test
    fun `a blank model name falls back to the default`() {
        assertEquals("AI 助手", AppSettings.cleanModelName(""))
        assertEquals("AI 助手", AppSettings.cleanModelName("   "))
        assertEquals("AI 助手", AppSettings.cleanModelName("\n \n"))
    }

    @Test
    fun `line breaks in a model name become spaces`() {
        assertEquals("小裁 缝", AppSettings.cleanModelName("小裁\n缝"))
        assertEquals("小裁 缝", AppSettings.cleanModelName("小裁\r\n缝"))
    }

    @Test
    fun `cutting the name never splits an emoji in half`() {
        // 🧵 占两个字符。它整个落在限制里面时留着；限制正好落在它中间时，整个去掉
        assertEquals("零一二三四五六七八九🧵", AppSettings.cleanModelName("零一二三四五六七八九🧵三"))
        assertEquals("零一二三四五六七八九十", AppSettings.cleanModelName("零一二三四五六七八九十🧵三"))
    }

    @Test
    fun `the model avatar is empty until a picture is chosen`() {
        assertNull(AppSettings(modelAvatarPath = "").modelAvatar)
        assertNull(AppSettings(modelAvatarPath = "  ").modelAvatar)
        assertEquals("/data/photos/a.jpg", AppSettings(modelAvatarPath = "/data/photos/a.jpg").modelAvatar)
    }
}
