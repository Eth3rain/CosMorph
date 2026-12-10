package com.eth3rain.customtailoring.util

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamChunksTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `an answer chunk gives its text`() {
        val data = """{"id":"1","object":"chat.completion.chunk","model":"deepseek-chat","choices":[""" +
            """{"index":0,"delta":{"role":"assistant","content":"你好"},"logprobs":null,"finish_reason":null}]}"""

        assertEquals("你好", streamDeltaText(json, data))
    }

    @Test
    fun `chunks without text give nothing`() {
        // deepseek-reasoner 思考阶段：content 是 JSON 的 null，思考内容在 reasoning_content 里
        assertNull(streamDeltaText(json, chunk("""{"role":"assistant","content":null,"reasoning_content":"用户在打招呼"}""")))
        // 回答开头和结尾的空分片
        assertNull(streamDeltaText(json, chunk("""{"role":"assistant","content":""}""")))
        assertNull(streamDeltaText(json, chunk("{}", finish = "stop")))
        // 结尾带 usage 的分片没有 choices 里的内容
        assertNull(streamDeltaText(json, """{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30}}"""))
        // 不是 JSON 的数据
        assertNull(streamDeltaText(json, "[DONE]"))
        assertNull(streamDeltaText(json, "ping"))
    }

    @Test
    fun `content that is not a string is ignored`() {
        assertNull(streamDeltaText(json, chunk("""{"content":42}""")))
        assertNull(streamDeltaText(json, chunk("""{"content":true}""")))
    }

    @Test
    fun `a reasoning model's stream yields only the answer`() {
        val stream = listOf(
            chunk("""{"role":"assistant","content":null,"reasoning_content":"用户说你好，"}"""),
            chunk("""{"content":null,"reasoning_content":"我简短地打个招呼。"}"""),
            chunk("""{"content":null,"reasoning_content":"回答不超过 150 字。"}"""),
            chunk("""{"content":null,"reasoning_content":""}"""),
            chunk("""{"content":"你好！"}"""),
            chunk("""{"content":"我是使用向导。"}"""),
            chunk("{}", finish = "stop"),
        )

        val text = stream.mapNotNull { streamDeltaText(json, it) }.joinToString("")

        assertEquals("你好！我是使用向导。", text)
    }

    /** 拼一个分片：delta 是给定的对象，finish 是 finish_reason（null 表示还没结束）。 */
    private fun chunk(delta: String, finish: String? = null): String =
        """{"id":"1","object":"chat.completion.chunk","choices":[{""" +
            """"index":0,"delta":$delta,"logprobs":null,"finish_reason":${finish?.let { "\"$it\"" } ?: "null"}}]}"""
}
