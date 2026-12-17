package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 一次离线对话只加载一组样例，所有卡片随对应的回复一起出现。 */
internal class FixedDemoGateway(private val load: suspend () -> FixedDemo) : TailoringGateway {
    override val kind = EngineKind.SAMPLE
    var demo: FixedDemo? = null
        private set

    override fun chat(request: FlowRequest): Flow<FlowEvent> = flow {
        val data = demo ?: load().also { demo = it }
        val stage = request.state.stage
        val text = request.message.text
        val body = data.measurement.body
        val profile = FlowProfile(
            sex = data.measurement.sex,
            heightCm = body.heightCm,
            weightKg = body.weightKg,
        )
        val rows = data.suit.sizeSpec.associate { it.name to Formats.plain(it.valueCm) }
        fun cm(id: MeasureId) = Formats.plain(body.values.getValue(id))
        val summary = "胸围 ${cm(MeasureId.CHEST)} cm、腰围 ${cm(MeasureId.WAIST)} cm、臀围 ${cm(MeasureId.HIP)} cm"
        val reference = requireNotNull(data.draft.artifacts)
        val style = reference.designSummary.joinToString("、")
        val specs = "外套衣长 ${rows.getValue("衣长")} cm，胸围 ${rows.getValue("胸围")} cm，袖长 ${rows.getValue("袖长")} cm。"

        suspend fun answer(message: String, block: FlowBlock = FlowBlock()) {
            message.chunked(2).forEach {
                emit(FlowEvent.Token(it))
                delay(52)
            }
            emit(FlowEvent.Block(block.copy(suggestions = suggestions(block.stage ?: stage))))
        }

        when {
            stage == FlowStage.INFO && text == OPENING -> answer(
                "好，我们先确认量体资料。这次用的是内置样例，确认后我会根据这组数据展示三维人体。",
                FlowBlock(profile = profile),
            )
            advances(stage, text) -> when (stage) {
                FlowStage.INFO -> answer(
                    "正在整理量体结果……\n量好了！$summary。下方的人体可以拖动旋转，确认后我们就来做西装。",
                    FlowBlock(stage = FlowStage.MEASURE, profile = profile.copy(confirmed = true), measurements = body),
                )
                FlowStage.MEASURE -> answer(
                    "这件西装采用$style。\n我把六片裁片和正背效果图放在一起了。先看看款式，喜欢的话就试穿一下吧。",
                    FlowBlock(stage = FlowStage.PATTERN, pattern = data.draft),
                )
                FlowStage.PATTERN -> answer(
                    "我来把这件固定规格的西装外套穿到刚才的量体模型上。\n穿好了！转到侧面和背面，看看肩线和衣摆吧。",
                    FlowBlock(stage = FlowStage.TRYON, pattern = data.suit),
                )
                FlowStage.TRYON -> answer(
                    "这次西装试穿完成了。你可以往上翻看量体数据、裁片和试穿效果，也可以重新体验一次。",
                    FlowBlock(stage = FlowStage.DONE),
                )
                FlowStage.DONE -> Unit
            }
            stage == FlowStage.INFO -> answer("这次使用${profile.summary()} 的示例资料。确认后就可以开始量体。")
            text.contains("三围") -> answer("这次量到的三围是$summary。试穿时沿用的就是这组数据。")
            text.contains("款式") || text.contains("裁片") -> answer(
                "这款西装的设计是$style。六片裁片分别是${reference.panels.joinToString("、") { it.label }}。"
            )
            text.contains("规格") || text.contains("衣长") || text.contains("袖长") ->
                answer("${specs}这次试穿使用固定规格，调整请求不会改变样衣。")
            else -> {
                val id = MeasureId.entries.firstOrNull { it.label in text && body[it] != null }
                answer(when {
                    id != null -> "这组量体数据里的${id.label}是 ${cm(id)} ${id.unit}。"
                    stage == FlowStage.MEASURE -> "目前用的是固定量体数据。你可以问我三围，或继续制作西装。"
                    stage == FlowStage.PATTERN -> "这次展示固定的西装款式。可以点开裁片和效果图查看细节，或继续试穿。"
                    else -> "这次试穿的是固定款式，可以切换视角查看上身效果，也可以问我成衣规格。"
                })
            }
        }
        emit(FlowEvent.Done)
    }

    companion object {
        const val OPENING = "我想定制一件西装，先帮我量体吧。"

        private fun suggestions(stage: FlowStage) = when (stage) {
            FlowStage.INFO -> listOf("确认，开始量体")
            FlowStage.MEASURE -> listOf("帮我制作西装", "我的三围是多少？")
            FlowStage.PATTERN -> listOf("试穿一下", "有哪些裁片？")
            FlowStage.TRYON -> listOf("完成演示", "看看成衣规格")
            FlowStage.DONE -> emptyList()
        }

        // 只接受当前环节的明确指令，问题、否定句和跳步请求不会触发下一步。
        fun advances(stage: FlowStage, text: String): Boolean {
            if (stage == FlowStage.DONE) return false
            val command = text.trim().trimEnd('。', '！', '!').replace(" ", "").lowercase()
            if (command == suggestions(stage).first() || command in listOf("下一步", "继续", "好的", "好", "ok")) return true
            return when (stage) {
                FlowStage.INFO -> command in listOf("确认", "确认资料", "开始量体", "量体", "采用这组数据")
                FlowStage.MEASURE -> command in listOf("制衣", "开始制衣", "去制衣", "制版", "去制版", "开始制版", "做西装", "帮我做一件西装", "做一件西装")
                FlowStage.PATTERN -> command in listOf("试穿", "去试穿", "开始试穿", "我想试穿", "我想试一下", "帮我试穿")
                FlowStage.TRYON -> command in listOf("完成", "结束", "结束演示")
                FlowStage.DONE -> false
            }
        }
    }
}
