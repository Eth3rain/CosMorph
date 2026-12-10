package com.eth3rain.customtailoring.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * 从 OpenAI 兼容的流式对话接口（/chat/completions，stream 为 true）的一个分片里取出增量文字。
 * [data] 是 SSE 事件里 `data:` 后面的那段 JSON；这个分片没有文字（content 缺失、为 null 或是空串）时返回 null。
 *
 * 只认字符串。推理模型（例如 deepseek-reasoner）在思考阶段每个分片的 content 都是 JSON 的 null，
 * 思考内容放在 reasoning_content 里；JsonNull 也是 JsonPrimitive，直接取 content 会得到字符串 "null"，
 * 一段回复前面就会多出一长串 null。
 */
internal fun streamDeltaText(json: Json, data: String): String? {
    val content = runCatching {
        json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.first()?.jsonObject
            ?.get("delta")?.jsonObject?.get("content")
    }.getOrNull()
    val primitive = content as? JsonPrimitive ?: return null
    return primitive.content.takeIf { primitive.isString && primitive.content.isNotEmpty() }
}
