package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 一次离线对话只加载一组样例，所有卡片随对应的回复一起出现。 */
internal class FixedDemoGateway(val module: FlowModule, private val load: suspend () -> FixedDemo) : TailoringGateway {
    override val kind = EngineKind.SAMPLE
    var demo: FixedDemo? = null
        private set

    val nextModule: FlowModule?
        get() = when (module) {
            FlowModule.MEASURE -> FlowModule.TRYON
            FlowModule.TRYON -> FlowModule.PATTERN
            FlowModule.PATTERN -> null
        }

    fun finished(state: FlowState) = when (module) {
        FlowModule.MEASURE -> module.isFinished(state)
        FlowModule.TRYON, FlowModule.PATTERN -> state.pattern != null
    }

    override fun chat(request: FlowRequest): Flow<FlowEvent> = flow {
        if (finished(request.state) || request.state.stage != module.start) {
            emit(FlowEvent.Done)
            return@flow
        }
        val data = demo ?: load().also { demo = it }
        val stage = request.state.stage
        val text = request.message.text
        val body = data.measurement.body
        val profile = FlowProfile(
            sex = data.measurement.sex,
            heightCm = body.heightCm,
            weightKg = body.weightKg,
        )
        suspend fun answer(message: String, block: FlowBlock = FlowBlock()) {
            message.chunked(2).forEach {
                emit(FlowEvent.Token(it))
                delay(52)
            }
            emit(FlowEvent.Block(block))
        }

        when (module) {
            FlowModule.MEASURE -> if (advances(stage, text)) {
                fun cm(id: MeasureId) = Formats.plain(body.values.getValue(id))
                val summary = "胸围 ${cm(MeasureId.CHEST)} cm、腰围 ${cm(MeasureId.WAIST)} cm、臀围 ${cm(MeasureId.HIP)} cm"
                answer(
                    "正在整理量体结果……\n量好了！$summary。可以拖动下方的三维人体，查看不同角度。",
                    FlowBlock(stage = FlowStage.MEASURE, profile = profile.copy(confirmed = true), measurements = body),
                )
            } else {
                answer(
                    if (text == OPENING) "好，我们先确认量体资料。这次用的是内置样例，确认后我会根据这组数据展示三维人体。"
                    else "这次使用${profile.summary()} 的示例资料。确认后就可以开始量体。",
                    FlowBlock(profile = profile, suggestions = listOf(CONFIRM)),
                )
            }
            FlowModule.TRYON -> answer(
                "已为示例人体穿上固定规格的西装外套。你可以拖动旋转，看看肩线和衣摆。",
                FlowBlock(profile = profile.copy(confirmed = true), measurements = body, pattern = data.suit),
            )
            FlowModule.PATTERN -> {
                val style = requireNotNull(data.draft.artifacts).designSummary.joinToString("、")
                answer(
                    "西装制版完成。款式是$style。下方可以查看六片裁片和正背效果图。",
                    FlowBlock(profile = profile.copy(confirmed = true), measurements = body, pattern = data.draft),
                )
            }
        }
        emit(FlowEvent.Done)
    }

    companion object {
        const val OPENING = "我想定制一件西装，先帮我量体吧。"

        fun opening(module: FlowModule) = when (module) {
            FlowModule.MEASURE -> OPENING
            FlowModule.PATTERN -> "帮我做一件西装，想先看看版型。"
            FlowModule.TRYON -> "我想试穿这件西装外套。"
        }

        private const val CONFIRM = "确认，开始量体"

        fun advances(stage: FlowStage, text: String): Boolean {
            if (stage != FlowStage.INFO) return false
            val command = text.trim().trimEnd('。', '！', '!').replace(" ", "").lowercase()
            return command in listOf(CONFIRM, "下一步", "继续", "好的", "好", "ok", "确认", "确认资料", "开始量体", "量体", "采用这组数据")
        }
    }
}
