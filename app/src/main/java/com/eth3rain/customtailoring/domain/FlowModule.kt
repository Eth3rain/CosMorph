package com.eth3rain.customtailoring.domain

import kotlinx.serialization.Serializable

/**
 * 三个独立的模块：量体、制版、试穿。每个模块是一段对话，只走自己这些环节——
 * [start] 是进来时所在的阶段，[end] 是最后一个，再往后的环节归别的模块管。
 *
 * 量体做完可以去制版，也可以直接去试穿。制版和试穿都只用到体型，互相不依赖；
 * 从制版接着去试穿时，会把做好的版型一起带过去。
 *
 * 拆开之前的记录没有模块（[TailoringRecord.module] 为空）：一段对话从资料走到保存，照原样接着聊。
 */
@Serializable
enum class FlowModule(val label: String, val start: FlowStage, val end: FlowStage) {

    /** 拍照或选照片，确认资料，得出量体数据。 */
    MEASURE("量体", FlowStage.INFO, FlowStage.MEASURE),

    /** 用已有的体型定款式、出制版数据。 */
    PATTERN("制版", FlowStage.PATTERN, FlowStage.PATTERN),

    /** 用已有的体型做三维试穿：先定穿什么，再在对话里改衣服，最后保存。 */
    TRYON("试穿", FlowStage.TRYON, FlowStage.DONE);

    /**
     * 进模块时说的第一句话。里面不能有「下一步」「开始制版」这类会被当成要前进的词。
     * 试穿带着版型进来时是试这件衣服；只拿着体型进来时还没有衣服，说想试穿一件。
     */
    fun opening(withGarment: Boolean = true): String = when (this) {
        MEASURE -> FlowRequest.OPENING
        PATTERN -> "我想做一件衣服，帮我制版"
        TRYON -> if (withGarment) "帮我试试这件衣服" else "我想试穿一件衣服"
    }

    /** 模块做完了没有。[state] 是这段对话现在的状态。 */
    fun isFinished(state: FlowState): Boolean = when (this) {
        MEASURE -> state.measurements?.isEmpty == false
        PATTERN -> state.pattern != null
        TRYON -> state.stage == FlowStage.DONE
    }

    /** 做完之后接着做的是哪个模块：量体、制版做完都是去试穿；试穿是最后一个，没有了。 */
    val next: FlowModule?
        get() = when (this) {
            MEASURE, PATTERN -> TRYON
            TRYON -> null
        }

    /** 这个模块的环节，从 [start] 到 [end]。页面上方的阶段条只列这些。 */
    val stages: List<FlowStage>
        get() = FlowStage.entries.subList(start.ordinal, end.ordinal + 1)

    /** 这段对话没聊完时缺的是什么结果（「还没量完」「还没出版型」「还没保存」）。点入口时的询问框用它。 */
    val unfinishedText: String
        get() = when (this) {
            MEASURE -> "还没量完"
            PATTERN -> "还没出版型"
            TRYON -> "还没保存"
        }

    /**
     * 做完之后用户又说「下一步」时，页面直接给的一句提示，不去问模型。
     * 试穿里说「下一步」是真的去保存，用不着提示。
     */
    fun finishedNotice(): String = when (this) {
        MEASURE -> "量体到这里就完成了，结果已经存为你的体型。想看衣服穿在身上的效果，点「去试穿」。"
        PATTERN -> "制版到这里就完成了，版型已经保存。想看上身效果，点「去试穿」。"
        TRYON -> ""
    }

    /**
     * 模块已经做完，用户这句话又是要前进时，页面直接给的那句提示；别的情况（没做完、不是要前进、试穿）是空。
     * 试穿里说「下一步」是真的去保存，照常交给模型。
     */
    fun noticeWhenDone(text: String, state: FlowState): String? =
        if (this != TRYON && isFinished(state) && FlowRules.isAdvanceRequest(text)) finishedNotice() else null

    companion object {
        /** 旧的一段对话停在这个阶段时，算哪个模块没聊完。已经走到保存的不算。 */
        fun ofStage(stage: FlowStage): FlowModule? = when (stage) {
            FlowStage.INFO, FlowStage.MEASURE -> MEASURE
            FlowStage.PATTERN -> PATTERN
            FlowStage.TRYON -> TRYON
            FlowStage.DONE -> null
        }
    }
}

/** 这条记录的体型：对话里的量体数据，没有对话的旧记录用记录上的那一份。 */
fun TailoringRecord.body(): BodyMeasurements? = flow?.measurements ?: measurements

/** 这条记录的版型：对话里那份最全（带设计参数和后端给的裁片），旧记录才有只存在记录上的那一份。 */
fun TailoringRecord.flowPattern(): FlowPattern? = flow?.pattern ?: pattern?.let(FlowPattern::from)

/** 这条记录算不算「一个版型」：制版记录和有制版数据的旧记录算，量体记录不算（它们是体型）。 */
fun TailoringRecord.holdsGarment(): Boolean = module != FlowModule.MEASURE && flowPattern() != null

/**
 * 这个模块没聊完的那段对话。记录按从新到旧排，取最新的那条。
 * 旧的整段对话按它停下的那一步算：停在制版的，点「制版」时问要不要接着聊。
 */
fun unfinishedConversation(records: List<TailoringRecord>, module: FlowModule): TailoringRecord? =
    records.firstOrNull { record ->
        val conversation = record.flow ?: return@firstOrNull false
        when (val owner = record.module) {
            module -> !module.isFinished(conversation)
            // 旧的整段对话
            null -> conversation.stage != FlowStage.DONE && FlowModule.ofStage(conversation.stage) == module
            else -> false
        }
    }

/**
 * 能当体型用的记录：量完的量体记录和有量体数据的旧记录。
 * 制版、试穿记录里的量体数据是从体型拷过来的，不重复列。
 */
fun List<TailoringRecord>.bodies(): List<TailoringRecord> =
    filter { (it.module == null || it.module == FlowModule.MEASURE) && it.body()?.isEmpty == false }

/**
 * 开 [module] 的新对话要用的记录。制版和试穿都从体型开始，所以列的都是体型：
 * 试穿不依赖制版，衣服在试穿的对话里定。量体从拍照开始，不用挑。
 */
fun List<TailoringRecord>.sourcesFor(module: FlowModule): List<TailoringRecord> = when (module) {
    FlowModule.PATTERN, FlowModule.TRYON -> bodies()
    FlowModule.MEASURE -> emptyList()
}

/**
 * 用这条记录开出 [module] 的新对话，用的是它的体型。
 * 资料、量体数据（带版型时连同版型）都拷过来，原来那条以后被删掉也不影响这一条。
 * 对话从模块的第一个阶段开始，还没有消息，页面打开时说第一句话。
 * 这条记录里没有量体数据时返回 null。
 *
 * [keepGarment] 只对试穿有意义：从制版接着去试穿时为真，把做好的版型一起带过去，一进来就穿着这件衣服。
 * 选体型进来时为假，衣服在试穿的对话里定。制版总是从体型重新定款式，不带旧版型。
 * [garmentPhotos] 是开始前用户传的衣服照片，进对话后作为第一条消息的参考图发给模型。
 */
fun TailoringRecord.startModule(
    module: FlowModule,
    id: String,
    now: Long,
    userProfile: UserProfile,
    keepGarment: Boolean = false,
    garmentPhotos: List<String> = emptyList(),
): TailoringRecord? {
    require(module != FlowModule.MEASURE) { "量体总是从选照片开始，不从别的记录开" }
    val measurements = body()
    if (measurements?.isEmpty != false) return null
    val garment = flowPattern().takeIf { module == FlowModule.TRYON && keepGarment }
    // 体型是量出来的，它的资料当作确认过。旧记录没有对话时，资料从辅助信息和个人资料里取
    val profile = (flow?.profile?.takeIf { it != FlowProfile() } ?: FlowProfile.from(hints, userProfile)).let {
        it.copy(
            heightCm = it.heightCm ?: measurements.heightCm,
            weightKg = it.weightKg ?: measurements.weightKg,
            confirmed = true,
        )
    }
    return TailoringRecord(
        id = id,
        createdAt = now,
        module = module,
        sourceId = this.id,
        humanetOwner = humanetOwner,
        hints = profile.toHints(),
        measurements = measurements,
        // 记录上的制版结果也写一份，详情页照常能看
        pattern = garment?.toPatternResult(),
        flow = FlowState(
            stage = module.start,
            profile = profile,
            measurements = measurements,
            pattern = garment,
        ),
        // 体型是演示数据时，从这里做出来的版型和导出的文件也要标明
        demoData = demoData,
        garmentPhotoPaths = garmentPhotos,
    )
}
