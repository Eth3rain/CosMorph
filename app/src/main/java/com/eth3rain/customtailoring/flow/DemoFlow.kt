package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.Fit
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.PatternMath
import com.eth3rain.customtailoring.util.Formats
import kotlin.math.round

/**
 * 演示对话的剧本：没有接真实大模型时，按阶段把流程演一遍。
 * 只认几种固定的说法（「下一步」「采用」「肩宽 44」「袖子剪短 2 厘米」……），
 * 数据是按经验公式算的演示数据，不代表任何测量精度。
 * 一段对话可以走完全部环节（拆开之前的记录），也可以只做一个模块（量体、制版、试穿）自己的环节。
 */
object DemoFlow {

    class Reply(val text: String, val block: FlowBlock?, val suggestions: List<String> = emptyList())

    /** 完成后可供保存的格式。 */
    val EXPORTS = listOf("json", "csv", "png", "pdf")

    private const val ADVANCE = "下一步"

    /**
     * [images] 是这一句带了几张图（参考图或勾勒图）。
     * [advanceHint] 是资料确认那句的结尾：说完「下一步」之后做什么。演示实现在下一步分析照片；固定流程是向后端提交任务。
     * [module] 是这段对话属于哪个模块：只做自己这些环节，做完就停（见 [FlowModule]）。
     * 不传时是一段对话走完全部环节（拆开之前的记录）。
     * [sourceName] 是制版、试穿用的那条记录的名字（体型、版型的名字），开头那句话说出来。
     * [sourceGarment] 是那条记录是不是一个版型（从制版接着去试穿）。
     */
    fun reply(
        state: FlowState,
        text: String,
        blocked: String? = null,
        images: Int = 0,
        advanceHint: String = "我开始分析照片",
        module: FlowModule? = null,
        sourceName: String? = null,
        sourceGarment: Boolean = false,
    ): Reply {
        if (blocked != null) {
            return Reply(
                "好的，我们还在「${state.stage.label}」这一步。先把这一步的事情做完，准备好了对我说「$ADVANCE」。",
                null,
                listOf(ADVANCE),
            )
        }
        val wantsAdvance = FlowRules.isAdvanceRequest(text)
        return when (state.stage) {
            FlowStage.INFO -> info(state.profile, text, wantsAdvance, advanceHint, module)
            FlowStage.MEASURE -> measure(state, text, wantsAdvance, module)
            FlowStage.PATTERN -> pattern(state, text, wantsAdvance, images, module, sourceName)
            FlowStage.TRYON -> tryOn(state, text, wantsAdvance, images, module, sourceName, sourceGarment)
            FlowStage.DONE -> Reply(
                if (wantsAdvance) "已经是最后一步了。选一种格式保存吧。" else "全部完成。可以保存为 JSON、CSV、PNG 或 PDF。",
                null,
            )
        }
    }

    // ─────────────────────────────── 资料 ───────────────────────────────

    private fun info(profile: FlowProfile, text: String, wantsAdvance: Boolean, advanceHint: String, module: FlowModule?): Reply {
        val said = ProfileReply.parse(text)
        val merged = said?.let { FlowRules.mergeProfile(profile, it.toFlowProfile()) } ?: profile
        val adopts = listOf("采用", "就用", "可以", "好的", "没问题", "确认").any { it in text }
        return when {
            // 已经确认过资料，用户说下一步：进入量体。量体模块到这里就给出结果、做完为止
            profile.confirmed && profile.complete && wantsAdvance -> {
                val body = measureText(merged)
                if (module == FlowModule.MEASURE) {
                    Reply(
                        body + "\n\n量体结果已经存为你的体型，以后制版和试穿都能反复用。哪一项想调整，直接告诉我，比如「肩宽 44」或「胸围加大 2 厘米」。" +
                            "想接着做衣服，点下面的「去试穿」。",
                        FlowBlock(stage = FlowStage.MEASURE, measurements = demoMeasurements(merged)),
                        listOf("肩宽调大 1 厘米", "腰围减小 2 厘米"),
                    )
                } else {
                    Reply(
                        body + "\n\n哪一项想调整，直接告诉我，比如「肩宽 44」或「胸围加大 2 厘米」。确认数据没问题就说「$ADVANCE」。",
                        FlowBlock(stage = FlowStage.MEASURE, measurements = demoMeasurements(merged)),
                        listOf("肩宽调大 1 厘米", "腰围减小 2 厘米", ADVANCE),
                    )
                }
            }

            // 用户说采用，或者直接报了完整的三项：算作确认
            merged.complete && (adopts || said != null) -> Reply(
                "好的，这次就用这组数据：${merged.summary()}。想改哪一项直接告诉我；准备好了就说「$ADVANCE」，$advanceHint。",
                FlowBlock(profile = merged.copy(confirmed = true)),
                listOf(ADVANCE),
            )

            wantsAdvance -> Reply(
                "还差一点：需要先确认性别、身高和体重（现在缺${merged.missing.ifEmpty { "你的确认" }}），这一步过了才能往下走。",
                null,
                listOf("采用这组数据"),
            )

            // 用户要自己改：请他直接报新的数字
            "改" in text -> Reply(
                "好的。想改哪一项直接告诉我，例如「175 厘米，70 公斤」，只说一项也行。",
                null,
                listOf(ADVANCE),
            )

            profile.complete -> Reply(
                "我读到你之前填过的资料：${profile.summary()}。这次量体用这组数据吗？想改的话直接告诉我新的数字。",
                FlowBlock(profile = profile),
                listOf("采用这组数据", "我来改"),
            )

            else -> Reply(
                "量体之前要先知道性别、身高和体重，这三项缺一不可（现在缺${merged.missing}）。" +
                    "请直接告诉我，例如「男，170 厘米，65 公斤」；也可以在下面的卡片里直接填写。",
                // 资料卡带上目前知道的全部内容，包括用户刚报上的那几项
                FlowBlock(profile = merged),
                listOf("男，175 厘米，70 公斤", "女，162 厘米，52 公斤"),
            )
        }
    }

    // ─────────────────────────────── 量体 ───────────────────────────────

    private fun measure(state: FlowState, text: String, wantsAdvance: Boolean, module: FlowModule?): Reply {
        // 量体模块到量体为止：只按用户的话调数据，不出制版数据
        if (module == FlowModule.MEASURE) return measureOnly(state, text)
        if (wantsAdvance) {
            val measurements = state.measurements ?: demoMeasurements(state.profile)
            val demo = demoPattern(measurements, sexOf(state.profile))
            return Reply(
                "接下来是制版。有两种方式：发一张参考图，告诉我「就照图片上的效果来」，我会从图里分析衣物数据；" +
                    "或者点「自己勾勒」，画个大概再说要什么。直接用文字告诉我也可以。\n\n" +
                    "我先按${demo.spec.category.label}出了一版（演示数据），制版数据在下面的卡片里，" +
                    "展开图是按你的量体数据画的基础版型示意。想改哪里告诉我，满意就说「$ADVANCE」去试穿。",
                FlowBlock(stage = FlowStage.PATTERN, pattern = demo),
                listOf("换成西装外套", "衣长加长 3 厘米", ADVANCE),
            )
        }
        val current = state.measurements ?: demoMeasurements(state.profile)
        val changes = measureEdits(current, text)
        if (changes.isEmpty()) {
            return Reply(
                "现在在量体这一步。想改哪一项就告诉我，比如「肩宽 44」或「胸围加大 2 厘米」。确认数据没问题就说「$ADVANCE」。",
                null,
                listOf("肩宽调大 1 厘米", ADVANCE),
            )
        }
        val updated = changes.fold(current) { acc, (id, _, after) -> acc.set(id, after) }
        // 只说了一项、数值又没变时不再追问
        val changed = changes.singleOrNull()?.let { (_, before, after) -> before != after } == true
        return Reply(
            editReport(changes) + if (changed) "还有要调整的吗？确认数据没问题就说「$ADVANCE」。" else "",
            FlowBlock(measurements = updated),
            listOf(ADVANCE),
        )
    }

    /** 量体模块的量体这一步：结果出来就做完了，之后只按用户的话调数据。 */
    private fun measureOnly(state: FlowState, text: String): Reply {
        val measurements = state.measurements ?: demoMeasurements(state.profile)
        if (state.measurements == null) {
            return Reply(
                measureText(state.profile) + "\n\n量体结果已经存为你的体型，以后制版和试穿都能反复用。哪一项想调整，直接告诉我。" +
                    "想接着做衣服，点下面的「去试穿」。",
                FlowBlock(measurements = measurements),
                listOf("肩宽调大 1 厘米", "腰围减小 2 厘米"),
            )
        }
        val changes = measureEdits(measurements, text)
        if (changes.isEmpty()) {
            return Reply(
                "量体结果已经存为你的体型。想改哪一项就告诉我，比如「肩宽 44」或「胸围加大 2 厘米」。想接着做衣服，点下面的「去试穿」。",
                null,
                listOf("肩宽调大 1 厘米", "腰围减小 2 厘米"),
            )
        }
        val updated = changes.fold(measurements) { acc, (id, _, after) -> acc.set(id, after) }
        // 只说了一项、数值又没变时不再追问
        val changed = changes.singleOrNull()?.let { (_, before, after) -> before != after } == true
        return Reply(
            editReport(changes) + if (changed) "还有要调整的吗？没问题的话，点下面的「去试穿」接着做衣服。" else "",
            FlowBlock(measurements = updated),
            emptyList(),
        )
    }

    /** 一句话里改了哪些量体项目，每项是（项目，原来的值，新的值）。比如「肩宽 44，腰围 78」。 */
    private fun measureEdits(current: BodyMeasurements, text: String): List<Triple<MeasureId, Double?, Double>> =
        ValueEdit.parseAll(text, MEASURE_NAMES).map { edit ->
            val id = MeasureId.valueOf(edit.key)
            val before = current[id]
            Triple(id, before, round1(edit.applyTo(before)))
        }

    // ─────────────────────────────── 制版 ───────────────────────────────

    private fun pattern(
        state: FlowState,
        text: String,
        wantsAdvance: Boolean,
        images: Int,
        module: FlowModule?,
        sourceName: String?,
    ): Reply {
        val measurements = state.measurements ?: demoMeasurements(state.profile)
        val sex = sexOf(state.profile)
        // 制版模块进来时还没有版型：先问想要什么衣服，或者按这一句出第一版
        if (module == FlowModule.PATTERN && state.pattern == null) {
            return firstPattern(state, measurements, sex, text, wantsAdvance, images, sourceName)
        }
        val current = state.pattern ?: return Reply("还没有制版数据，对我说「$ADVANCE」之前我们先完成量体。", null, listOf(ADVANCE))
        // 制版模块出了版型就做完了，不去试穿；整段对话里说完「下一步」才去
        val alone = module == FlowModule.PATTERN
        if (wantsAdvance) {
            if (alone) {
                return Reply("版型已经保存了。想看上身效果，点下面的「去试穿」；想改哪里直接告诉我。", null, listOf("宽松一点", "换个颜色"))
            }
            return Reply(
                "制版数据定了，接下来是三维试穿。这是你穿着这件${current.spec.category.label}的三维模型，可以转动着看。" +
                    "觉得哪里不合适直接说，比如「${current.exampleEdit()}」，模型会跟着更新。满意就说「$ADVANCE」。",
                FlowBlock(stage = FlowStage.TRYON),
                listOf(current.exampleEdit(), "换个颜色", ADVANCE),
            )
        }
        // 这一步之后怎么接着走
        val goOn = if (alone) "想看上身效果，点下面的「去试穿」。" else "满意就说「$ADVANCE」。"
        val goOnAfterImage = if (alone) "点下面的「去试穿」" else "满意就说「$ADVANCE」去试穿"
        if (images > 0) {
            // 带了参考图或勾勒图。演示模式下不会真的看图：品类和要求从文字里认，认不出就沿用现在的
            val sketch = "勾勒" in text
            val next = restyle(current, measurements, sex, text) ?: current
            return Reply(
                (if (sketch) "收到你的勾勒。演示模式下我不会真的识别线条，" else "收到参考图。演示模式下我不会真的分析图片，") +
                    "先按${next.spec.category.label}出了一版（演示数据），制版数据在下面的卡片里。" +
                    "想改哪里直接说，$goOnAfterImage。",
                FlowBlock(pattern = next),
                if (alone) listOf("宽松一点", "换个颜色") else listOf("宽松一点", "换个颜色", ADVANCE),
            )
        }
        val category = categoryIn(text)
        val recolored = "颜色" in text
        val edited = if (recolored) {
            current.copy(spec = current.spec.copy(colorArgb = nextColor(current.spec.colorArgb)))
        } else {
            restyle(current, measurements, sex, text)
        }
        return if (edited == null || edited == current) {
            Reply(
                "现在在制版这一步。可以发参考图、自己勾勒，或者直接告诉我要求，比如「换成西装外套」「短袖」「宽松一点」「袖长改成 58」。$goOn",
                null,
                if (alone) listOf("换成大衣", "换个颜色") else listOf("换成大衣", "换个颜色", ADVANCE),
            )
        } else {
            Reply(
                when {
                    category != null -> "已经换成${category.label}，制版数据更新了。还要调整吗？$goOn"
                    recolored -> "换了一个颜色。喜欢吗？还想改哪里？$goOn"
                    else -> "制版数据更新了，展开图和试穿也会按新的来。还要调整吗？$goOn"
                },
                FlowBlock(pattern = edited),
                if (alone) emptyList() else listOf(ADVANCE),
            )
        }
    }

    /**
     * 制版模块的开头，这时还没有版型。认出了品类、改了款式，或者带了图，就先按衬衫出一版再按这句话改；
     * 否则问用户想要什么衣服。
     */
    private fun firstPattern(
        state: FlowState,
        measurements: BodyMeasurements,
        sex: Sex,
        text: String,
        wantsAdvance: Boolean,
        images: Int,
        sourceName: String?,
    ): Reply {
        val base = demoPattern(measurements, sex)
        val next = restyle(base, measurements, sex, text)
        val sketch = "勾勒" in text
        if (images > 0 || categoryIn(text) != null || (next != null && next != base)) {
            val garment = next ?: base
            return Reply(
                (when {
                    images == 0 -> "好的，"
                    sketch -> "收到你的勾勒。演示模式下我不会真的识别线条，"
                    else -> "收到参考图。演示模式下我不会真的分析图片，"
                }) + "先按${garment.spec.category.label}出了一版（演示数据），制版数据在下面的卡片里。" +
                    "想改哪里直接说；想看上身效果，点下面的「去试穿」。",
                FlowBlock(pattern = garment),
                listOf("宽松一点", "换个颜色"),
            )
        }
        if (wantsAdvance) {
            return Reply(
                "还没有版型。先告诉我想要什么衣服，比如「做一件衬衫」或「换成西装外套」；也可以发参考图，或者自己勾勒。",
                null,
                listOf("做一件衬衫", "换成西装外套"),
            )
        }
        // 用的是哪个体型：有名字就说名字，再说资料
        val body = bodyLine(state, sourceName)
        return Reply(
            "好的，${body}想做一件什么样的衣服？可以发一张参考图，或者在输入栏左边的「+」里点「自己勾勒」画个大概；" +
                "直接告诉我也可以，比如「做一件衬衫」。",
            null,
            listOf("做一件衬衫", "换成西装外套", "换成裤装"),
        )
    }

    // ─────────────────────────────── 试穿 ───────────────────────────────

    private fun tryOn(
        state: FlowState,
        text: String,
        wantsAdvance: Boolean,
        images: Int,
        module: FlowModule?,
        sourceName: String?,
        sourceGarment: Boolean,
    ): Reply {
        // 试穿模块只拿着体型进来时还没有衣服：先问想试什么，或者按这一句穿上一件
        if (module == FlowModule.TRYON && state.pattern == null) {
            val measurements = state.measurements ?: demoMeasurements(state.profile)
            return firstTryOn(state, measurements, sexOf(state.profile), text, wantsAdvance, images, sourceName)
        }
        if (wantsAdvance) {
            return Reply(
                "全部完成！量体数据、制版数据和设计说明都整理好了，可以选择下面的格式保存。",
                FlowBlock(stage = FlowStage.DONE, exports = EXPORTS),
            )
        }
        val current = state.pattern ?: return Reply("还没有制版数据。", null, listOf(ADVANCE))
        val edited = when {
            "颜色" in text -> current.copy(spec = current.spec.copy(colorArgb = nextColor(current.spec.colorArgb)))
            else -> restyle(current, state.measurements ?: demoMeasurements(state.profile), sexOf(state.profile), text)
        }
        return if (edited == null || edited == current) {
            Reply(
                // 试穿模块一进来就在试穿：直接介绍身上的这件衣服。带着版型来的说的是哪个版型
                if (module == FlowModule.TRYON) {
                    val what = if (sourceGarment && sourceName != null) "版型「$sourceName」的三维试穿" else "这件${current.spec.category.label}的三维试穿"
                    "这是$what，衣服穿在你的三维人体上，可以转动着看。想改哪里直接说，比如「${current.exampleEdit()}」「换个颜色」。" +
                        "满意就说「$ADVANCE」去保存。"
                } else {
                    "现在在试穿这一步。想改哪里直接说，比如「${current.exampleEdit()}」「换个颜色」。满意就说「$ADVANCE」。"
                },
                null,
                listOf(current.exampleEdit(), ADVANCE),
            )
        } else {
            Reply("改好了，三维试穿模型已经更新。还要再调整吗？满意就说「$ADVANCE」。", FlowBlock(pattern = edited), listOf(ADVANCE))
        }
    }

    /**
     * 试穿模块只拿着体型进来时的开头，这时还没有衣服。认出了品类、改了款式，或者带了图，就先按衬衫穿上一件再按这句话改；
     * 否则问用户想试穿什么。
     */
    private fun firstTryOn(
        state: FlowState,
        measurements: BodyMeasurements,
        sex: Sex,
        text: String,
        wantsAdvance: Boolean,
        images: Int,
        sourceName: String?,
    ): Reply {
        val base = demoPattern(measurements, sex)
        val next = restyle(base, measurements, sex, text)
        val sketch = "勾勒" in text
        if (images > 0 || categoryIn(text) != null || (next != null && next != base)) {
            val garment = next ?: base
            return Reply(
                (when {
                    images == 0 -> "好的，"
                    sketch -> "收到你的勾勒。演示模式下我不会真的识别线条，"
                    else -> "收到参考图。演示模式下我不会真的分析图片，"
                }) + "给你穿上一件${garment.spec.category.label}（演示数据），衣服已经穿在你的三维人体上，可以转动着看。" +
                    "想改哪里直接说；满意就说「$ADVANCE」去保存。",
                FlowBlock(pattern = garment),
                listOf(garment.exampleEdit(), "换个颜色"),
            )
        }
        if (wantsAdvance) {
            return Reply(
                "还没有衣服，没有可以保存的。先说说想试穿什么，比如「试穿一件衬衫」或「试穿西装外套」；也可以发参考图，或者自己勾勒。",
                null,
                listOf("试穿一件衬衫", "试穿西装外套"),
            )
        }
        return Reply(
            "好的，${bodyLine(state, sourceName)}想试穿一件什么样的衣服？可以发一张参考图，或者在输入栏左边的「+」里点「自己勾勒」画个大概；" +
                "直接告诉我也可以，比如「试穿一件衬衫」。",
            null,
            listOf("试穿一件衬衫", "试穿西装外套", "试穿一条裤子"),
        )
    }

    // ─────────────────────────────── 共用 ───────────────────────────────

    /** 用的是哪个体型：有名字就说名字，再说资料。制版和试穿拿着体型进来时的开头都用它。 */
    private fun bodyLine(state: FlowState, sourceName: String?): String = when {
        sourceName != null && state.profile.complete -> "这次用的是体型「$sourceName」（${state.profile.summary()}）。"
        sourceName != null -> "这次用的是体型「$sourceName」。"
        state.profile.complete -> "这次用的是这个体型：${state.profile.summary()}。"
        else -> ""
    }

    private fun sexOf(profile: FlowProfile): Sex = profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE

    private fun round1(value: Double): Double = round(value * 10.0) / 10.0

    /** 告诉用户改了什么，每项是（项目，原来的值，新的值）。用户说的数值和原来一样时，只需要确认。 */
    private fun editReport(changes: List<Triple<MeasureId, Double?, Double>>): String = when {
        changes.size == 1 -> {
            val (id, before, after) = changes[0]
            if (before == after) {
                "好的，${id.label}就按 ${Formats.value(after, id.unit)}。"
            } else {
                "已把${id.label}从 ${before?.let { Formats.value(it, id.unit) } ?: "未测出"} 调到 ${Formats.value(after, id.unit)}。"
            }
        }

        else -> "已更新：" + changes.joinToString("、") { (id, _, after) -> "${id.label} ${Formats.value(after, id.unit)}" } + "。"
    }

    private fun measureText(profile: FlowProfile): String {
        val m = demoMeasurements(profile)
        val lines = listOf(MeasureId.HEIGHT, MeasureId.CHEST, MeasureId.WAIST, MeasureId.HIP, MeasureId.SHOULDER).map { id ->
            "${id.label} ${m[id]?.let { Formats.value(it, id.unit) } ?: "—"}"
        }
        return "照片看过了，量体结果如下（演示数据）：\n" + lines.joinToString("\n") + "\n\n其余各项在下面的卡片里。"
    }

    /** 按经验公式生成一套演示数据。同一组资料每次结果一样，方便对照。 */
    fun demoMeasurements(profile: FlowProfile): BodyMeasurements {
        val height = profile.heightCm ?: 168.0
        val weight = profile.weightKg ?: 62.0
        val values = MeasureId.entries.associateWith { id ->
            when (id) {
                MeasureId.HEIGHT -> height
                MeasureId.WEIGHT -> weight
                else -> Anthropometry.reference(id, height, sexOf(profile))
            }
        }.mapValues { round1(it.value) }
        val confidence = MeasureId.entries.associateWith { id ->
            if (id == MeasureId.HEIGHT || id == MeasureId.WEIGHT) 0.99 else 0.92
        }
        return BodyMeasurements(values = values, confidence = confidence)
    }

    /**
     * 按量体数据出一版衬衫（演示），款式算作用文字定的。设计参数一开始是空的，用户在对话里调整后才记下来。
     */
    fun demoPattern(measurements: BodyMeasurements, sex: Sex, category: GarmentCategory = GarmentCategory.SHIRT): FlowPattern {
        val spec = PatternSpec(category = category)
        return FlowPattern(
            spec = spec,
            sizeSpec = PatternMath.sizeSpec(measurements, sex, spec),
            suggestedSize = PatternMath.suggestedSize(measurements, sex, category),
            notes = PatternMath.notes(measurements, sex, spec),
        )
    }

    private val COLORS = listOf(0xFF2F5D8A, 0xFF8A5A44, 0xFF4F7A5B, 0xFF6B5B8A, 0xFFB08A3E, 0xFF37474F)

    private fun nextColor(current: Long): Long = COLORS[(COLORS.indexOf(current) + 1).mod(COLORS.size)]

    private fun categoryIn(text: String): GarmentCategory? = when {
        "西装" in text || "外套" in text -> GarmentCategory.JACKET
        "大衣" in text -> GarmentCategory.COAT
        "连衣裙" in text -> GarmentCategory.DRESS
        "裤" in text -> GarmentCategory.TROUSER
        "裙" in text -> GarmentCategory.SKIRT
        "衬衫" in text -> GarmentCategory.SHIRT
        "上衣" in text -> GarmentCategory.BLOUSE
        else -> null
    }

    private fun fitIn(text: String): Fit? = when {
        "宽松" in text -> Fit.LOOSE
        "修身" in text || "紧身" in text -> Fit.SLIM
        "标准" in text || "合身" in text -> Fit.REGULAR
        else -> null
    }

    private fun sleeveIn(text: String): SleeveType? = when {
        "无袖" in text -> SleeveType.SLEEVELESS
        "短袖" in text -> SleeveType.SHORT
        "长袖" in text -> SleeveType.LONG
        else -> null
    }

    private fun collarIn(text: String): CollarType? = when {
        "立领" in text -> CollarType.STAND
        "翻领" in text || "衬衫领" in text -> CollarType.TURNDOWN
        "圆领" in text -> CollarType.ROUND
        "v领" in text.lowercase() -> CollarType.VNECK
        "无领" in text -> CollarType.NONE
        else -> null
    }

    /**
     * 按一句话改款式：品类、版型、袖型、领型，以及带数字的设计参数（「袖长改成 58」）。改不了时返回 null。
     * 换了品类或版型，成品规格表按新的重算，对话里调过的数字再写回去。
     */
    private fun restyle(pattern: FlowPattern, measurements: BodyMeasurements, sex: Sex, text: String): FlowPattern? {
        val category = categoryIn(text)
        val fit = fitIn(text)
        val sleeveType = sleeveIn(text)
        val collarType = collarIn(text)
        val edited = editDesign(pattern, text)
        if (category == null && fit == null && sleeveType == null && collarType == null) return edited
        val base = edited ?: pattern
        val spec = base.spec.copy(category = category ?: base.spec.category, fit = fit ?: base.spec.fit)
        val design = base.design.copy(sleeveType = sleeveType ?: base.design.sleeveType, collarType = collarType ?: base.design.collarType)
        val resized = category != null || fit != null
        return base.copy(
            spec = spec,
            design = design,
            sizeSpec = if (resized) withDesignRows(PatternMath.sizeSpec(measurements, sex, spec), design) else base.sizeSpec,
            suggestedSize = if (category != null) PatternMath.suggestedSize(measurements, sex, spec.category) else base.suggestedSize,
            notes = if (resized) PatternMath.notes(measurements, sex, spec) else base.notes,
        )
    }

    /** 成品规格表里和设计参数同名的行，写成对话里调过的值，卡片上两处数字才对得上。 */
    private fun withDesignRows(sizeSpec: List<SizeSpecItem>, design: GarmentDesign): List<SizeSpecItem> =
        sizeSpec.map { item -> ROW_KEYS[item.name]?.let { design.value(it) }?.let { item.copy(valueCm = it) } ?: item }

    /** 量体项目在对话里的叫法：叫法 → 项目名。 */
    val MEASURE_NAMES: Map<String, String> = MeasureId.entries.associate { it.label to it.name }

    /** 设计参数在对话里的叫法：叫法 → 参数名。长度在上装叫衣长，在裤装叫裤长、在裙装叫裙长。 */
    val DESIGN_NAMES: Map<String, String> = mapOf(
        "袖子" to "SLEEVE", "袖长" to "SLEEVE",
        "衣长" to "LENGTH", "身长" to "LENGTH", "裤长" to "LENGTH", "裙长" to "LENGTH",
        "领围" to "COLLAR", "领子" to "COLLAR",
        "下摆" to "HEM",
        "松量" to "EASE",
    )

    /** 直接改规格表某一行的参数名前缀，后面跟着行名。 */
    private const val ROW = "ROW:"

    /**
     * 「袖子剪短 2 厘米」「袖口改为 24」这类对成品尺寸的修改，一句话里说了几处就改几处。改不了时返回 null。
     * 规格表里的行都能按行名直接改；衣长、袖长、领围、下摆、松量另外记进设计参数，换了品类重算规格表时它们还在。
     */
    private fun editDesign(pattern: FlowPattern, text: String): FlowPattern? {
        // 有设计参数的那几行以设计参数的叫法为准（「袖子」也认），其余的行按行名来认
        val names = pattern.sizeSpec.associate { it.name to ROW + it.name } + DESIGN_NAMES
        var next = pattern
        var edited = false
        ValueEdit.parseAll(text, names).forEach { edit ->
            applyEdit(next, edit)?.let {
                next = it
                edited = true
            }
        }
        return if (edited) next else null
    }

    /** 在 [pattern] 上应用一处修改；这一句说的行这件衣服没有时返回 null。 */
    private fun applyEdit(pattern: FlowPattern, edit: ValueEdit): FlowPattern? {
        val value = round1(edit.applyTo(base(pattern, edit.key) ?: return null))
        if (edit.key.startsWith(ROW)) {
            val name = edit.key.removePrefix(ROW)
            return pattern.copy(sizeSpec = pattern.sizeSpec.map { if (it.name == name) it.copy(valueCm = value) else it })
        }
        val specName = specNameOf(edit.key, pattern.spec.category)
        return pattern.copy(
            // 规格表里同名的行跟着改，卡片上两处数字才对得上
            sizeSpec = if (specName == null) {
                pattern.sizeSpec
            } else {
                pattern.sizeSpec.map { if (it.name == specName) it.copy(valueCm = value) else it }
            },
            design = pattern.design.with(edit.key, value) ?: return null,
        )
    }

    /** 改之前的基数：直接改的行是那一行；设计参数以调过的值为准，没调过就从规格表里取，松量没调过就是版型自带的。 */
    private fun base(pattern: FlowPattern, key: String): Double? {
        if (key.startsWith(ROW)) return pattern.sizeSpec.firstOrNull { it.name == key.removePrefix(ROW) }?.valueCm
        return pattern.design.value(key)
            ?: specNameOf(key, pattern.spec.category)?.let { name -> pattern.sizeSpec.firstOrNull { it.name == name }?.valueCm }
            ?: if (key == "EASE") pattern.spec.fit.easeCm else null
    }

    /** 成品规格表里和设计参数同名的那一行。 */
    private val ROW_KEYS = mapOf(
        "袖长" to "SLEEVE", "衣长" to "LENGTH", "裤长" to "LENGTH", "裙长" to "LENGTH", "领围" to "COLLAR", "下摆" to "HEM",
    )

    /** 某个设计参数在这个品类的规格表里对应哪一行；这个品类没有这一行时返回 null。 */
    private fun specNameOf(key: String, category: GarmentCategory): String? =
        if (key == "LENGTH") category.lengthLabel else ROW_KEYS.entries.firstOrNull { it.value == key }?.key

    private fun GarmentDesign.value(key: String): Double? = when (key) {
        "SLEEVE" -> sleeveLengthCm
        "LENGTH" -> lengthCm
        "COLLAR" -> collarCm
        "HEM" -> hemCm
        "EASE" -> easeCm
        else -> null
    }

    private fun GarmentDesign.with(key: String, value: Double): GarmentDesign? = when (key) {
        "SLEEVE" -> copy(sleeveLengthCm = value)
        "LENGTH" -> copy(lengthCm = value)
        "COLLAR" -> copy(collarCm = value)
        "HEM" -> copy(hemCm = value)
        "EASE" -> copy(easeCm = value)
        else -> null
    }
}

/** 用户在对话里报的资料。 */
data class ProfileReply(val sex: Sex?, val heightCm: Double?, val weightKg: Double?) {
    /** 换成流程里的资料；没说的项留空，并入时不会覆盖已有的值。 */
    fun toFlowProfile(): FlowProfile = FlowProfile(
        sex = sex ?: Sex.UNSPECIFIED,
        heightCm = heightCm,
        weightKg = weightKg,
    )

    companion object {
        private val number = Regex("(\\d+(?:\\.\\d+)?)")
        private val withHeightUnit = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:厘米|公分|cm)")
        private val withWeightUnit = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:公斤|千克|kg)")

        /**
         * 从一句话里找性别、身高、体重：带「厘米」的是身高，带「公斤」的是体重；
         * 没写单位的数字，100~250 之间当作身高，20~300 之间当作体重。
         * 什么都没有时返回 null。
         */
        fun parse(text: String): ProfileReply? {
            val lower = text.lowercase()
            val sex = when {
                "女" in lower -> Sex.FEMALE
                "男" in lower -> Sex.MALE
                else -> null
            }
            var height = withHeightUnit.find(lower)?.groupValues?.get(1)?.toDouble()
            var weight = withWeightUnit.find(lower)?.groupValues?.get(1)?.toDouble()
            number.findAll(lower).map { it.groupValues[1].toDouble() }
                .filter { it != height && it != weight }
                .sortedDescending()
                .forEach { value ->
                    when {
                        height == null && value in 100.0..250.0 -> height = value
                        weight == null && value in 20.0..300.0 -> weight = value
                    }
                }
            if (sex == null && height == null && weight == null) return null
            return ProfileReply(sex = sex, heightCm = height, weightKg = weight)
        }
    }
}

/**
 * 对话里对一个数值的修改：「肩宽 44」是设成 44，「胸围加大 2 厘米」是在原来的基础上加 2。
 * [key] 是被改的是哪一项，由调用方给出叫法和名字的对应关系。
 */
class ValueEdit(val key: String, private val change: Change, private val amount: Double) {

    enum class Change { SET, ADD, SUBTRACT }

    /** 在原来的数值上应用这次修改；原来没有数值时，加减的修改就当作直接设成这个数。 */
    fun applyTo(current: Double?): Double {
        val base = current ?: return amount
        return when (change) {
            Change.SET -> amount
            Change.ADD -> base + amount
            Change.SUBTRACT -> (base - amount).coerceAtLeast(0.0)
        }
    }

    companion object {
        private fun pattern(names: Map<String, String>): Regex {
            // 长的叫法排在前面，先匹配「袖长」这类更具体的叫法
            val alternatives = names.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
            return Regex("($alternatives)\\s*(调大|加大|增加|加长|改长|放宽|调小|减小|减少|减短|剪短|改短|缩短|收窄|改成|改为|设为|调整为|是|为|=|：|:)?\\s*(\\d+(?:\\.\\d+)?)")
        }

        /** 一句话里提到的第一处修改；没有时返回 null。 */
        fun parse(text: String, names: Map<String, String>): ValueEdit? = parseAll(text, names).firstOrNull()

        /** 一句话里可能改了好几项（「肩宽 44，腰围 78」），按出现的顺序全部找出来。 */
        fun parseAll(text: String, names: Map<String, String>): List<ValueEdit> {
            if (names.isEmpty()) return emptyList()
            return pattern(names).findAll(text).map { match ->
                val change = when (match.groupValues[2]) {
                    "调大", "加大", "增加", "加长", "改长", "放宽" -> Change.ADD
                    "调小", "减小", "减少", "减短", "剪短", "改短", "缩短", "收窄" -> Change.SUBTRACT
                    else -> Change.SET
                }
                ValueEdit(key = names.getValue(match.groupValues[1]), change = change, amount = match.groupValues[3].toDouble())
            }.toList()
        }
    }
}
