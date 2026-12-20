package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.EngineAction
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.flow.first

/**
 * 量体与制衣对话的选择入口，按顺序看三件事：
 * 后端类型选了固定流程就用内置的后端样例；否则填了量体服务地址就用它；再否则演示模式下用演示实现顶上。
 */
class TailoringRouter(
    private val settings: SettingsRepository,
    private val cloud: TailoringGateway,
    private val demo: TailoringGateway,
    private val fixed: TailoringGateway,
    private val humanet: TailoringGateway,
) {
    sealed interface Resolved {
        data class Ready(val gateway: TailoringGateway) : Resolved

        /** 量体服务还没配置，用演示实现顶上了，界面要提示用户这是演示。 */
        data class DemoFallback(val gateway: TailoringGateway) : Resolved

        data class Unavailable(val reason: String, val action: EngineAction) : Resolved
    }

    suspend fun resolve(): Resolved = choose(settings.settings.first(), cloud, demo, fixed, humanet)

    companion object {
        /** 只看设置来决定用哪个实现，不含读盘。 */
        internal fun choose(
            current: AppSettings,
            cloud: TailoringGateway,
            demo: TailoringGateway,
            fixed: TailoringGateway,
            humanet: TailoringGateway? = null,
        ): Resolved = when {
            current.useHumanet && current.cloudConfigured && humanet != null -> Resolved.Ready(humanet)
            current.useHumanet -> Resolved.Unavailable("请填写量体服务地址", EngineAction.CONFIGURE_CLOUD)
            current.flowBackend == FlowBackend.FIXED -> Resolved.Ready(fixed)
            current.cloudConfigured -> Resolved.Ready(cloud)
            current.demoMode -> Resolved.DemoFallback(demo)
            else -> Resolved.Unavailable("还没有填写量体服务地址", EngineAction.CONFIGURE_CLOUD)
        }
    }
}
