package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 发给大模型的系统提示：不带模块时是走完全部流程的说法，带模块时只做自己这些环节。真实效果要连上服务才看得到，这里只查提示词写对了。 */
class TailoringSystemPromptTest {

    private fun prompt(
        module: FlowModule?,
        stage: FlowStage = FlowStage.INFO,
        blocked: String? = null,
        source: String? = null,
        sourceGarment: Boolean = false,
    ): String =
        tailoringSystemPrompt(
            FlowRequest(
                state = FlowState(stage = stage),
                photos = emptyList(),
                history = emptyList(),
                message = FlowMessage(0, FlowRole.USER, "下一步"),
                blocked = blocked,
                module = module,
                sourceName = source,
                sourceGarment = sourceGarment,
            ),
            AppJson,
        )

    @Test
    fun `without a module the prompt describes the whole flow`() {
        val prompt = prompt(module = null)

        assertTrue(prompt.startsWith("你是「智形幻裁」应用里的量体制版助手"))
        assertTrue(prompt.contains("流程分五步：资料（INFO）→ 量体（MEASURE）→ 制版（PATTERN）→ 试穿（TRYON）→ 保存（DONE）。"))
        assertTrue(prompt.contains("4. suggestions 是 2 到 4 条快捷回复，可以有一条是「下一步」。"))
        // 结尾是当前状态；没有被拦下的原因时，后面只多一个换行
        assertTrue(prompt, prompt.endsWith("\"exports\":[]}\n"))
    }

    @Test
    fun `each module is told to stay inside its own stages`() {
        val measuring = prompt(FlowModule.MEASURE)

        assertTrue(measuring.contains("这次对话只做两个环节：资料（INFO）→ 量体（MEASURE）"))
        assertTrue(measuring.contains("stage 不要写成 PATTERN、TRYON 或 DONE"))
        assertFalse(measuring.contains("流程分五步"))

        val patterning = prompt(FlowModule.PATTERN, stage = FlowStage.PATTERN)

        assertTrue(patterning.contains("这次对话只做制版（PATTERN）"))
        assertTrue(patterning.contains("数据块里不要写 stage"))
        assertTrue(patterning.contains("不要改动 measurements"))
        // 开始前已经传了衣服照片，直接照着图片分析
        assertTrue(patterning.contains("直接照着图片分析衣物数据"))

        val trying = prompt(FlowModule.TRYON, stage = FlowStage.TRYON)

        assertTrue(trying.contains("这次对话只做两个环节：试穿（TRYON）→ 保存（DONE）"))
        assertTrue(trying.contains("把数据块里的 stage 写成下一个阶段"))
        assertTrue(trying.contains("stage 不要写成 INFO、MEASURE 或 PATTERN"))
    }

    @Test
    fun `trying on does not depend on patterning`() {
        // 量体做完指向的是试穿，不是制版
        val measuring = prompt(FlowModule.MEASURE, stage = FlowStage.MEASURE)

        assertTrue(measuring.contains("点页面上的「去试穿」"))
        assertFalse(measuring.contains("去制版"))

        // 试穿可以只拿着体型进来：没有 pattern 时照着开始前传的衣服照片给出制版数据；没有衣服不能进保存
        val trying = prompt(FlowModule.TRYON, stage = FlowStage.TRYON)

        assertTrue(trying.contains("还没有 pattern 时（用户只拿着体型进来），直接照着第一条用户消息里的衣服照片分析衣物数据"))
        assertTrue(trying.contains("（消息里会说「这是我勾勒的款式」）"))
        assertTrue(trying.contains("还没有 pattern 时不要把 stage 写成 DONE"))
    }

    @Test
    fun `the format of the data block is spelled out in every prompt`() {
        FlowModule.entries.forEach { module ->
            val prompt = prompt(module, stage = module.start)

            assertTrue(module.name, prompt.contains("```flow"))
            assertTrue(module.name, prompt.contains("\"suggestions\":[\"采用这组数据\",\"下一步\"]"))
            assertTrue(module.name, prompt.contains("由应用记录，你不用写。"))
            assertTrue(module.name, prompt.contains("回答要求：简体中文，简洁友好，每次不超过 200 字。"))
            assertTrue(module.name, prompt.contains("当前阶段：${module.start.name}"))
            assertTrue(module.name, prompt.contains("\"stage\":\"${module.start.name}\""))
            // 量体和制版做完后靠页面上的按钮接着做，快捷回复里不放「下一步」；试穿说「下一步」才进保存
            assertEquals(module == FlowModule.TRYON, prompt.contains("可以有一条是「下一步」"))
        }
    }

    @Test
    fun `the record the user picked is named so the model can mention it first`() {
        val body = prompt(FlowModule.PATTERN, stage = FlowStage.PATTERN, source = "爸爸")

        assertTrue(body.contains("这次对话用的是用户的体型「爸爸」，开头先告诉用户。\n当前阶段：PATTERN"))

        val garment = prompt(FlowModule.TRYON, stage = FlowStage.TRYON, source = "爸爸的西装", sourceGarment = true)

        assertTrue(garment.contains("这次对话用的是用户的版型「爸爸的西装」，开头先告诉用户。"))
        // 试穿也可以只拿着体型进来，这时说的是体型
        val tryFromBody = prompt(FlowModule.TRYON, stage = FlowStage.TRYON, source = "爸爸")

        assertTrue(tryFromBody.contains("这次对话用的是用户的体型「爸爸」，开头先告诉用户。"))
        assertFalse(tryFromBody.contains("版型「爸爸」"))
        // 没有名字时不多出这一行
        assertFalse(prompt(FlowModule.TRYON, stage = FlowStage.TRYON).contains("开头先告诉用户"))
    }

    @Test
    fun `a turn that was blocked is explained to the model at the end`() {
        val prompt = prompt(FlowModule.MEASURE, blocked = "这段对话只做到「量体」为止")

        assertTrue(prompt.endsWith("这段对话只做到「量体」为止。请向用户说明，并继续当前阶段。\n"))
        assertTrue(prompt.contains("当前状态（JSON）："))
    }
}
