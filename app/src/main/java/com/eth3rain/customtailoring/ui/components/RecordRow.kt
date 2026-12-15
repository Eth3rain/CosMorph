package com.eth3rain.customtailoring.ui.components

import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.domain.body
import com.eth3rain.customtailoring.domain.flowPattern

/** 这条记录做完了没有：按它所属的模块看（见 [FlowModule.isFinished]）。没有对话的记录不算做完。 */
fun TailoringRecord.isFinished(): Boolean = flow?.let { module?.isFinished(it) } == true

/**
 * 记录的进度文字。拆开之后的记录按模块写（「体型 · 已完成」）；拆开之前的整段对话照原来的说法。
 */
fun TailoringRecord.statusLabel(): String = when (module) {
    FlowModule.MEASURE -> when {
        isFinished() -> "体型 · 已完成"
        flow != null -> "量体 · 还没量完"
        else -> "量体 · 待开始"
    }

    FlowModule.PATTERN -> if (isFinished()) "版型 · 已完成" else "制版 · 还没出版型"
    FlowModule.TRYON -> if (isFinished()) "试穿 · 已完成" else "试穿 · 进行中"
    null -> when {
        flow?.stage == FlowStage.DONE -> "已完成"
        flow != null -> "对话到「${flow.stage.label}」"
        hasPattern -> "已制版"
        hasMeasurements -> "已量体"
        else -> "待量体"
    }
}

/** 记录的显示名称。没起名字时按它属于哪一类叫；还没做完的不算有了结果（没量完的不是体型，没出版型的不是版型）。 */
fun TailoringRecord.displayName(): String = name.ifBlank {
    when (module) {
        FlowModule.MEASURE -> if (isFinished()) "未命名体型" else "未命名的量体"
        FlowModule.PATTERN -> if (isFinished()) "未命名版型" else "未命名的制版"
        FlowModule.TRYON -> "未命名试穿"
        null -> "未命名记录"
    }
}

/** 一句话说这条记录里是什么：版型是品类，体型是资料。列表和选择页用；什么都没有时是空串。 */
fun TailoringRecord.sourceSummary(): String {
    flowPattern()?.let { return it.spec.category.label }
    val body = body() ?: return ""
    val profile = flow?.profile ?: FlowProfile.from(hints, UserProfile())
    return if (profile.complete) profile.summary() else "${body.values.size} 项量体数据"
}

/**
 * 「我的记录」里按类筛选：[module] 为空是全部。
 * 旧版本（0.1.x）只存了结果、没有对话的记录，按它有的数据归类，和选择页里能选到的一致；
 * 拆开之前的整段对话没有模块，只出现在「全部」里。
 */
fun List<TailoringRecord>.inModule(module: FlowModule?): List<TailoringRecord> = when (module) {
    null -> this
    FlowModule.MEASURE -> filter { it.module == module || (it.module == null && it.flow == null && it.hasMeasurements) }
    FlowModule.PATTERN -> filter { it.module == module || (it.module == null && it.flow == null && it.hasPattern) }
    FlowModule.TRYON -> filter { it.module == module }
}
