package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.data.remote.parsePhotoReview
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.*
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class HumanetIntegrationTest {
    private val gateway = HumanetGateway({ error("Unexpected garment request") }) { _, _, _ ->
        throw IOException("HTTP 503")
    }

    @Test fun humanetOverridesFixedAndNeverFallsBack() {
        val settings = AppSettings(useHumanet = true, flowBackend = FlowBackend.FIXED, demoMode = true)
        val other = DemoTailoringGateway()
        fun resolve(config: AppSettings) = TailoringRouter.choose(config, other, other, other, gateway)
        assertTrue(resolve(settings) is TailoringRouter.Resolved.Unavailable)
        assertSame(gateway, (resolve(settings.copy(cloudBaseUrl = "https://example.com")) as TailoringRouter.Resolved.Ready).gateway)
    }

    @Test fun reversedUploadsUseIndicesAndRequireBothViews() {
        val paths = listOf("side.jpg", "front.jpg")
        val response = """{"results":[{"index":1,"accepted":true,"view":"front"},{"index":0,"accepted":true,"view":"side"}]}"""
        val review = parsePhotoReview(paths, response, AppJson)
        assertTrue(review.passed && review.hasBothViews)
        assertEquals(paths.reversed(), review.pathsForMeasurement())
        assertFalse(parsePhotoReview(paths, response.replace("side", "front"), AppJson).hasBothViews)
    }

    @Test fun serviceErrorDoesNotGenerateMeasurements() = runTest {
        val request = FlowRequest(FlowState(profile = FlowProfile(Sex.MALE, 178.0, 63.0, confirmed = true)),
            emptyList(), emptyList(), FlowMessage(1, FlowRole.USER, "下一步"))
        val error = runCatching { gateway.chat(request).toList() }.exceptionOrNull()
        assertEquals("HTTP 503", error?.message)
    }

    @Test fun realBodySurvivesPersistenceAndSampleReplies() {
        val body = BodyMeasurements(mapOf(MeasureId.CHEST to 102.0), fromHumanet = true)
        val restored = AppJson.decodeFromString<BodyMeasurements>(AppJson.encodeToString(BodyMeasurements.serializer(), body))
        assertEquals(body, FlowRules.apply(FlowState(measurements = restored),
            FlowBlock(measurements = BodyMeasurements(mapOf(MeasureId.CHEST to 88.0)))).measurements)
    }
}
