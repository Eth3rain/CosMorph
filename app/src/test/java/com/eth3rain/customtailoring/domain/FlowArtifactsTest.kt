package com.eth3rain.customtailoring.domain

import com.eth3rain.customtailoring.di.AppJson
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 制版数据里后端直接给的那一部分：存得下、读得回，旧记录没有这一项也照样能读。 */
class FlowArtifactsTest {

    private val artifacts = FlowArtifacts(
        title = "男西装 · 后端版型",
        designSummary = listOf("平驳领", "两粒扣"),
        backendDesign = mapOf("button_count" to JsonPrimitive(2), "lapel_style" to JsonPrimitive("notched")),
        panels = listOf(
            FlowPanel("back", "后片", listOf(listOf(0.0, 0.0), listOf(24.4, 0.0), listOf(24.4, 67.6), listOf(0.0, 67.6))),
        ),
        tryOnFront = "file:///android_asset/backend/try_on_front.png",
        tryOnBack = "file:///android_asset/backend/try_on_back.png",
        note = "不随输入变化",
    )

    @Test
    fun `a record saved before backend panels existed still reads`() {
        val old = """{"spec":{"category":"SHIRT"},"sizeSpec":[{"name":"衣长","valueCm":72.0}],"suggestedSize":"L","notes":[],"design":{}}"""

        val pattern = AppJson.decodeFromString(FlowPattern.serializer(), old)

        assertNull(pattern.artifacts)
        assertFalse(pattern.fromBackend)
        assertEquals(listOf(SizeSpecItem("衣长", 72.0)), pattern.sizeSpec)
    }

    @Test
    fun `panels renders and backend design survive a round trip`() {
        val pattern = FlowPattern(spec = PatternSpec(category = GarmentCategory.JACKET), artifacts = artifacts)

        val text = AppJson.encodeToString(FlowPattern.serializer(), pattern)
        val back = AppJson.decodeFromString(FlowPattern.serializer(), text)

        assertEquals(pattern, back)
        assertTrue(back.fromBackend)
        assertEquals("file:///android_asset/backend/try_on_front.png", back.artifacts?.tryOnFront)
    }

    @Test
    fun `a new version of a backend pattern keeps the reference photos the app recorded`() {
        val origin = FlowPattern(
            spec = PatternSpec(
                category = GarmentCategory.JACKET,
                source = PatternSource.REFERENCE,
                referencePhotoPaths = listOf("/photos/ref.jpg"),
            ),
            artifacts = artifacts,
        )

        val merged = FlowRules.mergePattern(origin, FlowPattern(artifacts = artifacts))

        assertEquals(PatternSource.REFERENCE, merged.spec.source)
        assertEquals(listOf("/photos/ref.jpg"), merged.spec.referencePhotoPaths)
        assertTrue(merged.fromBackend)
    }
}
