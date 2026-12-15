package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.BackendSample
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowArtifacts
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlin.math.round

/** 每一段处理停多久（毫秒）。真实的一次任务要五分半，这里只是把过程演出来。 */
internal const val STAGE_DELAY_MS = 1_200L

private const val ADVANCE = "下一步"

/** 回复的速度和演示实现一样：每次四个字。 */
private const val SAY_CHUNK = 4
private const val SAY_DELAY_MS = 25L

/** 样例里这份结果是什么、哪些不随输入变。卡片和导出的文件里都写这一句。 */
internal const val BACKEND_NOTE = "量体数据、版型和试穿图来自后端的一次真实任务样例（男西装，身高 180 cm），不随这次对话里的数字变化。"

/** 展开图左上角的标题。 */
internal const val BACKEND_DRAFT_TITLE = "男西装 · 后端版型"

/** 版型裁片和渲染图里的西装是同一个色调。 */
private const val SUIT_COLOR_ARGB = 0xFFE29B74L

/** 一段处理的序号。 */
private const val MARKERS = "①②③④⑤⑥⑦⑧⑨⑩"

/**
 * 固定流程的对话实现：不连服务，按内置的后端样例（[BackendSample]）把流程演一遍。
 *
 * 资料阶段沿用 [DemoFlow] 的剧本和把关。资料确认后用户说「下一步」，等于向后端提交一次任务：
 * 回复里逐段显示后端的处理顺序，然后给出量体结果；之后每说一次「下一步」前进一个环节，
 * 制版数据卡画后端的裁片，试穿卡显示后端的渲染图。
 *
 * 结果永远是那份样例的，不随输入变化：对话里不能改数据、改款式，参考图和勾勒也不起作用，回复里会说明。
 *
 * 三个独立的模块（[FlowModule]）也走这里：量体模块照旧提交任务、给出量体结果就停；制版模块进来直接给样例里的版型；
 * 试穿模块进来直接给渲染图（只拿着体型进来时，先把样例的版型给出来，试穿卡才有东西可画）。不传模块时是一段对话走完全部环节。
 */
class FixedFlowGateway(
    private val sample: suspend () -> BackendSample,
    private val stageDelayMs: Long = STAGE_DELAY_MS,
) : TailoringGateway {

    override val kind = EngineKind.SAMPLE

    override fun chat(request: FlowRequest): Flow<FlowEvent> = flow {
        val state = request.state
        val text = request.message.text
        val images = request.message.imagePaths.size
        val advance = FlowRules.isAdvanceRequest(text)
        when {
            // 上一轮想前进、被前端拦下了：照演示实现的说法，请用户先把这一步做完
            request.blocked != null -> say(DemoFlow.reply(state, text, blocked = request.blocked))

            state.stage == FlowStage.INFO -> {
                val ready = state.profile.confirmed && state.profile.complete
                if (ready && advance) {
                    submitJob(state.profile, request.module)
                } else {
                    say(DemoFlow.reply(state, text, images = images, advanceHint = "我把它作为任务交给后端处理", module = request.module))
                }
            }

            // 三个独立的模块：量体到量体为止，制版进来就给样例里的版型，试穿进来就给渲染图
            request.module == FlowModule.MEASURE && state.stage == FlowStage.MEASURE ->
                say(DemoFlow.Reply("现在在量体这一步。固定流程不支持在对话里改数据：量体结果、版型和试穿图都是后端样例那一份。想接着做衣服，点下面的「去试穿」。", null))
            request.module == FlowModule.PATTERN && state.stage == FlowStage.PATTERN ->
                say(if (state.pattern == null) modulePattern(sample()) else DemoFlow.Reply(withImageNote(images, PATTERN_FINISHED), null))
            // 试穿模块只拿着体型进来，手里还没有版型：试穿图只有样例那一份，直接给出来穿上
            request.module == FlowModule.TRYON && state.stage == FlowStage.TRYON && state.pattern == null ->
                say(moduleTryOn(sample()))
            // 带着版型进来时的第一句不是「下一步」，模型也还没说过话
            request.module == FlowModule.TRYON && state.stage == FlowStage.TRYON && !advance &&
                request.history.none { it.role == FlowRole.ASSISTANT } -> say(moduleTryOnReady(state.pattern?.fromBackend == true))

            // 之后的每个环节只认「下一步」
            advance && state.stage == FlowStage.MEASURE -> say(patternReady(sample()))
            advance && state.stage == FlowStage.PATTERN -> say(tryOnReady(state.pattern?.fromBackend == true))
            advance && state.stage == FlowStage.TRYON -> say(allDone())

            else -> say(waitAt(state.stage, images))
        }
    }

    /**
     * 资料确认后的「下一步」：提交任务，把后端的处理过程一段一段演出来，最后给量体结果。
     * 量体模块到这里就做完了，不再提醒说「下一步」。
     */
    private suspend fun FlowCollector<FlowEvent>.submitJob(profile: FlowProfile, module: FlowModule?) {
        val data = sample()
        emit(FlowEvent.Token("收到，任务已提交给后端：${profile.summary()}。\n"))
        emit(FlowEvent.Token("后端开始处理。真实的一次任务要跑 ${duration(data.job.durationSeconds)}，这里几秒钟走完：\n"))
        data.job.stages.forEachIndexed { index, stage ->
            emit(FlowEvent.Token("${MARKERS.getOrNull(index) ?: "${index + 1}."} ${stage.label}（${stage.detail}）…"))
            delay(stageDelayMs)
            emit(FlowEvent.Token(" 完成\n"))
        }
        emit(FlowEvent.Token(measureReport(profile, data, module)))
        emit(
            FlowEvent.Block(
                FlowBlock(
                    stage = FlowStage.MEASURE,
                    measurements = fixedMeasurements(profile, data),
                    suggestions = if (module == FlowModule.MEASURE) emptyList() else listOf(ADVANCE),
                ),
            ),
        )
        emit(FlowEvent.Done)
    }

    private suspend fun FlowCollector<FlowEvent>.say(reply: DemoFlow.Reply) {
        reply.text.chunked(SAY_CHUNK).forEach {
            emit(FlowEvent.Token(it))
            delay(SAY_DELAY_MS)
        }
        // 快捷回复跟着数据块一起交给界面；这一轮没有数据时也要送出去
        emit(FlowEvent.Block((reply.block ?: FlowBlock()).copy(suggestions = reply.suggestions)))
        emit(FlowEvent.Done)
    }
}

private fun patternReady(data: BackendSample) = DemoFlow.Reply(
    "接下来是制版。版型是后端样例里的那份：男西装，6 片裁片，展开图在下面的卡片里，可以放大看。\n\n" +
        "这份版型不随量体数据变化，也不能在对话里修改。想继续就说「$ADVANCE」去试穿。",
    FlowBlock(stage = FlowStage.PATTERN, pattern = fixedPattern(data)),
    listOf(ADVANCE),
)

/** 制版模块进来时还没有版型：直接给样例里的那份，出了版型这个模块就做完了。 */
private fun modulePattern(data: BackendSample) = DemoFlow.Reply(
    "好的，版型出来了。这是后端样例里的那份男西装，6 片裁片，展开图在下面的卡片里，可以放大看。\n\n" +
        "这份版型不随体型变化，固定流程也不支持在对话里改款式。版型已经保存了，想看上身效果，点下面的「去试穿」。",
    FlowBlock(stage = FlowStage.PATTERN, pattern = fixedPattern(data)),
)

/** 制版模块里版型出来之后：固定流程不能改款式，也不去试穿。 */
private const val PATTERN_FINISHED = "版型已经保存了。固定流程不支持在对话里改款式，参考图、勾勒和文字都不起作用。想看上身效果，点下面的「去试穿」。"

/** 带的图片照常留在对话里，只是不会有任何作用：带了图片时先说一声。 */
private fun withImageNote(images: Int, text: String): String =
    if (images > 0) "收到你的图片。固定流程不会按图片改结果。\n\n$text" else text

/**
 * 进入试穿。[fromBackend] 是这条记录手里的制版数据是不是后端给的：是就说下面是渲染图。
 * 不是的情况出现在半路切到固定流程的记录上：制版数据是之前的大模型或演示实现给的，试穿卡照旧显示三维模型。
 */
private fun tryOnReady(fromBackend: Boolean) = DemoFlow.Reply(
    if (fromBackend) {
        "制版数据定了，接下来是试穿。下面是后端渲染的试穿效果，正面和背面各一张，可以放大看。\n\n" +
            "渲染图也是样例那一份，不随量体数据变化。想继续就说「$ADVANCE」去保存。"
    } else {
        "制版数据定了，接下来是试穿。这条记录的制版数据不是固定流程给的，试穿卡照旧显示三维模型，固定流程不会改它。" +
            "想继续就说「$ADVANCE」去保存。"
    },
    FlowBlock(stage = FlowStage.TRYON),
    listOf(ADVANCE),
)

/**
 * 试穿模块只拿着体型进来时的回复。固定流程只有样例那一份试穿图，和选哪个体型、想试穿什么都没有关系：
 * 把样例的版型给出来，试穿卡按它显示渲染图。阶段本来就是试穿，不用改。
 */
private fun moduleTryOn(data: BackendSample) = DemoFlow.Reply(
    "固定流程只有一份试穿图，是后端样例里的那套男西装，和选哪个体型、想试穿什么都没有关系。\n\n" +
        "下面是后端渲染的试穿图，正面和背面各一张，可以放大看。固定流程也不支持在对话里改衣服，想继续就说「$ADVANCE」去保存。",
    FlowBlock(pattern = fixedPattern(data)),
    listOf(ADVANCE),
)

/** 带着版型进试穿模块时的第一句：版型已经有了，直接说试穿效果。阶段本来就是试穿，不用改。 */
private fun moduleTryOnReady(fromBackend: Boolean) = DemoFlow.Reply(
    if (fromBackend) {
        "好的，这是穿上这件衣服的效果。下面是后端渲染的试穿图，正面和背面各一张，可以放大看。\n\n" +
            "渲染图也是样例那一份，不随体型变化；固定流程也不支持在对话里改衣服。想继续就说「$ADVANCE」去保存。"
    } else {
        "好的，这是穿上这件衣服的效果。这条记录的版型不是固定流程给的，试穿卡照旧显示三维模型，固定流程不会改它。" +
            "想继续就说「$ADVANCE」去保存。"
    },
    null,
    listOf(ADVANCE),
)

private fun allDone() = DemoFlow.Reply(
    "全部完成！量体数据、制版数据和版型展开图都整理好了，可以选择下面的格式保存。",
    FlowBlock(stage = FlowStage.DONE, exports = DemoFlow.EXPORTS),
)

/** 说了「下一步」以外的话：告诉他现在在哪一步，以及这份结果改不了。 */
private fun waitAt(stage: FlowStage, images: Int): DemoFlow.Reply {
    val body = when (stage) {
        FlowStage.MEASURE -> "现在在量体这一步。固定流程不支持在对话里改数据：量体结果、版型和试穿图都是后端样例那一份。确认没问题就说「$ADVANCE」。"
        FlowStage.PATTERN -> "现在在制版这一步。固定流程不会按参考图、勾勒或文字改款式。想继续就说「$ADVANCE」去试穿。"
        FlowStage.TRYON -> "现在在试穿这一步。固定流程不支持在对话里改衣服。想继续就说「$ADVANCE」去保存。"
        else -> "已经是最后一步了。选一种格式保存吧。"
    }
    return DemoFlow.Reply(withImageNote(images, body), null, listOf(ADVANCE))
}

/**
 * 处理完成后的量体说明：8 项各是多少、分别从哪里来。
 * 量体模块到量体为止，结尾不说版型和试穿图，也不提醒说「下一步」。
 */
internal fun measureReport(profile: FlowProfile, data: BackendSample, module: FlowModule? = null): String {
    val measurements = fixedMeasurements(profile, data)
    val lines = MeasureId.entries.mapNotNull { id -> measurements[id]?.let { "${id.label} ${Formats.trim(it)} ${id.unit}" } }
    return buildString {
        append("处理完成，量体结果如下（来自后端样例）：\n")
        append(lines.joinToString("\n"))
        append("\n\n身高、体重用的是你确认的资料；胸围、腰围、臀围这次没有输入，用的是样例里的默认值；肩宽、臂长、大腿围是样例的数值。")
        if (profile.sex == Sex.FEMALE) append("\n\n这次资料是女，样例只有男西装，下面按男装的结果展示。")
        if (module == FlowModule.MEASURE) {
            append("\n\n量体结果已经存为你的体型。固定流程不支持在对话里改数据。想接着做衣服，点下面的「去试穿」。")
        } else {
            append("\n\n版型和试穿图也都是这份样例的，不随这里的数字变化。确认没问题就说「$ADVANCE」。")
        }
    }
}

/**
 * 量体数据卡上的 8 项。身高、体重取自确认的资料；其余是后端样例里的数值，保留一位小数。
 * 颈围、上臂围、腿长不列：后端没有其中两项，颈围在后端是颈宽（neck_w），口径不同。
 */
internal fun fixedMeasurements(profile: FlowProfile, data: BackendSample): BodyMeasurements {
    fun fromSample(key: String): Double? = data.measurement(key)?.let { round(it * 10.0) / 10.0 }
    val values = buildMap {
        profile.heightCm?.let { put(MeasureId.HEIGHT, it) }
        profile.weightKg?.let { put(MeasureId.WEIGHT, it) }
        fromSample("bust")?.let { put(MeasureId.CHEST, it) }
        fromSample("waist")?.let { put(MeasureId.WAIST, it) }
        fromSample("hips")?.let { put(MeasureId.HIP, it) }
        fromSample("shoulder_w")?.let { put(MeasureId.SHOULDER, it) }
        fromSample("arm_length")?.let { put(MeasureId.ARM_LENGTH, it) }
        fromSample("leg_circ")?.let { put(MeasureId.THIGH, it) }
    }
    return BodyMeasurements(values = values)
}

/**
 * 制版数据：版型和试穿图都是后端给的，放在 [FlowArtifacts] 里。
 * 成品规格表留空，那是 App 按量体数据推算的，和后端的版型对不上。
 */
internal fun fixedPattern(data: BackendSample): FlowPattern = FlowPattern(
    spec = PatternSpec(
        category = GarmentCategory.JACKET,
        colorArgb = SUIT_COLOR_ARGB,
        description = data.source,
    ),
    notes = listOf(BACKEND_NOTE),
    design = GarmentDesign(sleeveType = SleeveType.LONG, collarType = CollarType.TURNDOWN),
    artifacts = FlowArtifacts(
        title = BACKEND_DRAFT_TITLE,
        designSummary = data.garment.summary,
        backendDesign = data.garment.design,
        panels = data.pattern.panels,
        tryOnFront = data.tryOn.front.takeIf { it.isNotBlank() }?.let(BackendSample::assetUri),
        tryOnBack = data.tryOn.back.takeIf { it.isNotBlank() }?.let(BackendSample::assetUri),
        note = BACKEND_NOTE,
    ),
)

private fun duration(seconds: Int): String =
    if (seconds <= 0) "几分钟" else "${seconds / 60} 分 ${seconds % 60} 秒"
