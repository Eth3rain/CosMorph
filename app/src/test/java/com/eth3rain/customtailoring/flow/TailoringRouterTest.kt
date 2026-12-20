package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** 量体与制衣的对话用哪个实现：固定流程最优先，然后是量体服务地址，最后才是演示模式。 */
class TailoringRouterTest {

    private class Gateway(override val kind: EngineKind) : TailoringGateway {
        override fun chat(request: FlowRequest): Flow<FlowEvent> = flow { emit(FlowEvent.Done) }
    }

    private val cloud = Gateway(EngineKind.CLOUD)
    private val demo = Gateway(EngineKind.DEMO)
    private val fixed = Gateway(EngineKind.SAMPLE)

    /** 选中的实现；三个都用不了时为 null。 */
    private fun chosen(settings: AppSettings): TailoringGateway? = when (val resolved = TailoringRouter.choose(settings, cloud, demo, fixed)) {
        is TailoringRouter.Resolved.Ready -> resolved.gateway
        is TailoringRouter.Resolved.DemoFallback -> resolved.gateway
        is TailoringRouter.Resolved.Unavailable -> null
    }

    @Test
    fun `the fixed flow wins over the service address and the demo mode`() {
        val settings = AppSettings(
            flowBackend = FlowBackend.FIXED,
            cloudBaseUrl = "https://api.example.com",
            demoMode = false,
        )

        assertSame(fixed, chosen(settings))
        // 固定流程不需要服务地址
        assertSame(fixed, chosen(AppSettings(flowBackend = FlowBackend.FIXED, demoMode = false)))
    }

    @Test
    fun `without the fixed flow the service address comes first`() {
        assertSame(cloud, chosen(AppSettings(cloudBaseUrl = "https://api.example.com")))
        assertSame(cloud, chosen(AppSettings(cloudBaseUrl = "https://api.example.com", demoMode = false)))
    }

    @Test
    fun `then the demo mode`() {
        assertSame(demo, chosen(AppSettings()))
        assertSame(demo, chosen(AppSettings(cloudBaseUrl = "   ")))
    }

    @Test
    fun `with nothing configured the chat cannot start`() {
        val resolved = TailoringRouter.choose(AppSettings(demoMode = false), cloud, demo, fixed)

        assertNull(chosen(AppSettings(demoMode = false)))
        assertEquals(EngineAction.CONFIGURE_CLOUD, (resolved as TailoringRouter.Resolved.Unavailable).action)
    }
}
