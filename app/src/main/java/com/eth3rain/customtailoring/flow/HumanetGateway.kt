package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 使用现有资料卡确认资料，然后执行真实的照片量体。 */
internal class HumanetGateway(
    private val sample: suspend (HumanetMeasurement) -> FixedDemo,
    private val measure: suspend (List<String>, FlowProfile, String?) -> BodyMeasurements,
) : TailoringGateway {
    override val kind = EngineKind.CLOUD

    override fun chat(request: FlowRequest): Flow<FlowEvent> = flow {
        val state = request.state
        val text = request.message.text
        val advance = FlowRules.isAdvanceRequest(text)
        val body = state.measurements
        val profile = state.profile
        when {
            state.stage == FlowStage.INFO && profile.confirmed && profile.complete && advance && request.blocked == null -> {
                emit(FlowEvent.Token("正在根据正面照和侧面照量体，请稍候。\n"))
                val measured = measure(request.photos, profile, request.recordId)
                emit(FlowEvent.Token("量体完成，已存入云端。可用这组尺寸制版和试穿。"))
                emit(FlowEvent.Block(FlowBlock(stage = FlowStage.MEASURE, measurements = measured)))
            }
            state.stage == FlowStage.INFO -> {
                val reply = DemoFlow.reply(state, text, request.blocked, module = request.module)
                emit(FlowEvent.Token(reply.text))
                emit(FlowEvent.Block(FlowBlock(profile = reply.block?.profile, suggestions = reply.suggestions)))
            }
            body?.fromHumanet != true -> emit(FlowEvent.Error("请先选择当前账号的真实量体记录"))
            state.stage == FlowStage.MEASURE && (!advance || request.module != null) ->
                emit(FlowEvent.Token("请通过下方入口继续制版或试穿。修改人体尺寸需要重新量体。"))
            state.stage == FlowStage.DONE || (state.stage == FlowStage.TRYON && advance && state.pattern != null) -> {
                emit(FlowEvent.Token("请选择保存格式。"))
                emit(FlowEvent.Block(FlowBlock(stage = FlowStage.DONE, exports = DemoFlow.EXPORTS)))
            }
            else -> {
                val garment = sample(HumanetMeasurement(body, profile.sex))
                val fitting = state.stage == FlowStage.TRYON ||
                    (state.stage == FlowStage.PATTERN && request.module == null && advance)
                val stage = if (fitting) FlowStage.TRYON else FlowStage.PATTERN
                emit(FlowEvent.Token(if (fitting) "固定款式试穿预览，人体来自本次量体。"
                    else "实验室固定西装样例。裁片和效果图仅供参考，可继续试穿。"))
                emit(FlowEvent.Block(FlowBlock(stage = stage, pattern = if (fitting) garment.suit else garment.draft,
                    suggestions = if (fitting || request.module == null) listOf("下一步") else emptyList())))
            }
        }
        emit(FlowEvent.Done)
    }
}
