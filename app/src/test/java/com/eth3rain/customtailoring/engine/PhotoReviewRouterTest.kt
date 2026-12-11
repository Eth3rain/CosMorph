package com.eth3rain.customtailoring.engine

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.PhotoReview
import com.eth3rain.customtailoring.domain.PhotoReviewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** 照片检查用哪个实现：固定流程不联网，直接用内置的检查；其余和原来一样。 */
class PhotoReviewRouterTest {

    private class Reviewer : PhotoReviewer {
        override suspend fun review(paths: List<String>): PhotoReview = PhotoReview.of(paths, emptyList())
    }

    private val cloud = Reviewer()
    private val demo = Reviewer()

    private fun chosen(settings: AppSettings): Pair<PhotoReviewer, Boolean> = when (val resolved = PhotoReviewRouter.choose(settings, cloud, demo)) {
        is PhotoReviewRouter.Resolved.Ready -> resolved.reviewer to false
        is PhotoReviewRouter.Resolved.DemoFallback -> resolved.reviewer to true
        is PhotoReviewRouter.Resolved.Unavailable -> error("照片检查不可用")
    }

    @Test
    fun `the fixed flow never calls the photo service even when an address is configured`() {
        // 填过服务地址的手机切到固定流程后不能卡在量体第一步
        val (reviewer, fallback) = chosen(AppSettings(flowBackend = FlowBackend.FIXED, cloudBaseUrl = "https://api.example.com", demoMode = false))

        assertSame(demo, reviewer)
        assertEquals(true, fallback)
    }

    @Test
    fun `otherwise the address wins and then the demo mode`() {
        assertSame(cloud, chosen(AppSettings(cloudBaseUrl = "https://api.example.com")).first)
        assertSame(demo, chosen(AppSettings()).first)
        val resolved = PhotoReviewRouter.choose(AppSettings(demoMode = false), cloud, demo)
        assertEquals(EngineAction.CONFIGURE_CLOUD, (resolved as PhotoReviewRouter.Resolved.Unavailable).action)
    }
}
