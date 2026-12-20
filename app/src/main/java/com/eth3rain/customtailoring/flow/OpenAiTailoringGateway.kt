package com.eth3rain.customtailoring.flow

import android.util.Base64
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.SettingsRepository
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.EngineKind
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.TailoringGateway
import com.eth3rain.customtailoring.util.Urls
import com.eth3rain.customtailoring.util.streamDeltaText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.File

/**
 * 量体制版大模型的云端实现：OpenAI 兼容的 /v1/chat/completions 接口，SSE 流式返回，多模态消息。
 * 地址用设置里的「量体服务地址」，不需要用户另外配置。协议见 README「接入真实后端」第 1 节。
 */
class OpenAiTailoringGateway(
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
) : TailoringGateway {

    override val kind = EngineKind.CLOUD

    override fun chat(request: FlowRequest): Flow<FlowEvent> = callbackFlow {
        val config: AppSettings = settings.settings.first()
        val payload = buildJsonObject {
            // 不带 model：量体制版用哪个模型由服务端决定，用户不用配置
            put("stream", true)
            put("temperature", 0.4)
            put("messages", messages(request))
        }.toString()

        val httpRequest = Request.Builder()
            .url(Urls.join(Urls.apiBase(config.cloudBaseUrl), "v1/chat/completions"))
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        // 已经收到的全部文字；从数据块标记开始的部分不显示给用户
        val received = StringBuilder()
        var emitted = 0

        fun emitVisible() {
            val cut = received.indexOf(FlowBlockParser.MARKER)
            val safe = if (cut >= 0) {
                cut
            } else {
                received.length - FlowBlockParser.trailingMarkerPrefixLength(received)
            }
            if (safe > emitted) {
                trySend(FlowEvent.Token(received.substring(emitted, safe)))
                emitted = safe
            }
        }

        fun finish() {
            val parsed = FlowBlockParser.parse(received.toString())
            emitVisible()
            parsed.block?.let { trySend(FlowEvent.Block(it)) }
            trySend(FlowEvent.Done)
            close()
        }

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") return
                val delta = streamDeltaText(json, data)
                if (!delta.isNullOrEmpty()) {
                    received.append(delta)
                    emitVisible()
                }
            }

            override fun onClosed(eventSource: EventSource) = finish()

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (response != null && !response.isSuccessful) {
                    trySend(FlowEvent.Error("量体服务返回 HTTP ${response.code}"))
                } else {
                    trySend(FlowEvent.Error(t?.message ?: "连接量体服务失败"))
                }
                close()
            }
        }

        val source = EventSources.createFactory(client).newEventSource(httpRequest, listener)
        awaitClose { source.cancel() }
    }

    /** 组装发给模型的消息：系统提示在前，后面是对话历史和用户这一句。 */
    private suspend fun messages(request: FlowRequest): JsonArray = withContext(Dispatchers.IO) {
        buildJsonArray {
            add(message("system", text(systemPrompt(request))))
            // 量体阶段模型要看照片：照片放在对话最前面那条用户消息里
            val withPhotos = request.state.stage == FlowStage.INFO || request.state.stage == FlowStage.MEASURE
            var photosSent = false
            request.history.forEach { item ->
                when (item.role) {
                    FlowRole.USER -> {
                        val parts = buildJsonArray {
                            if (item.text.isNotBlank()) add(text(item.text))
                            if (withPhotos && !photosSent && request.photos.isNotEmpty()) {
                                photosSent = true
                                request.photos.forEach { path -> add(image(path)) }
                            }
                            item.imagePaths.forEach { path -> add(image(path)) }
                        }
                        add(message("user", parts))
                    }

                    FlowRole.ASSISTANT -> {
                        val card = item.card
                        val block = card?.let {
                            FlowBlock(
                                profile = it.profile,
                                measurements = it.measurements,
                                pattern = it.pattern?.forModel(),
                                exports = it.exports.takeIf { e -> e.isNotEmpty() },
                            )
                        }
                        val content = if (block != null) {
                            item.text + "\n\n" + FlowBlockParser.encode(block, json)
                        } else {
                            item.text
                        }
                        add(message("assistant", text(content)))
                    }

                    // 前端的提示已经通过 blocked 字段告诉模型了，不再重复
                    FlowRole.NOTICE -> Unit
                }
            }
            add(message("user", buildJsonArray {
                if (request.message.text.isNotBlank()) add(text(request.message.text))
                if (withPhotos && !photosSent && request.photos.isNotEmpty()) {
                    request.photos.forEach { path -> add(image(path)) }
                }
                request.message.imagePaths.forEach { path -> add(image(path)) }
            }))
        }
    }

    private fun systemPrompt(request: FlowRequest): String = tailoringSystemPrompt(request, json)

    private fun message(role: String, content: JsonElement) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun text(value: String) = buildJsonObject {
        put("type", "text")
        put("text", value)
    }

    /** 图片按 data URL 内嵌。导入时已经压到最长边 1600px，每张几百 KB；勾勒图是应用自己存的 PNG。 */
    private fun image(path: String): JsonElement = runCatching {
        val bytes = File(path).readBytes()
        val png = path.endsWith(".png", ignoreCase = true)
        buildJsonObject {
            put("type", "image_url")
            put("image_url", buildJsonObject {
                put("url", "data:image/${if (png) "png" else "jpeg"};base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
            })
        }
    }.getOrNull() ?: text("（有一张图片读取失败）")

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/** 发给模型的制版数据：款式来源（照参考图、勾勒图还是文字做的）留着，本机的图片路径模型用不上，不带出去。 */
private fun FlowPattern.forModel(): FlowPattern = copy(spec = spec.copy(referencePhotoPaths = emptyList()))

/**
 * 发给模型的系统提示。[FlowRequest.module] 为空时是一段对话走完全部环节（拆开之前的记录），提示词和拆开之前的一字不差；
 * 有模块时只做自己这些环节，做完就停。
 */
internal fun tailoringSystemPrompt(request: FlowRequest, json: Json): String {
    val state = buildJsonObject {
        put("stage", request.state.stage.name)
        put("profile", json.encodeToJsonElement(FlowProfile.serializer(), request.state.profile))
        request.state.measurements?.let { put("measurements", json.encodeToJsonElement(BodyMeasurements.serializer(), it)) }
        request.state.pattern?.let { put("pattern", json.encodeToJsonElement(FlowPattern.serializer(), it.forModel())) }
        put("exports", JsonArray(request.state.exports.map { JsonPrimitive(it) }))
    }
    val blocked = request.blocked?.let { "\n上一轮你请求进入下一阶段，被应用拦下了，原因是：$it。请向用户说明，并继续当前阶段。\n" } ?: ""
    // 开头到规则 2 各模块不同；规则 3、5 各处相同，规则 4 差一句
    val head = when (request.module) {
        null -> WHOLE_FLOW
        FlowModule.MEASURE -> MEASURE_ONLY
        FlowModule.PATTERN -> PATTERN_ONLY
        FlowModule.TRYON -> TRYON_ONLY
    }
    val suggestions = if (request.module == FlowModule.MEASURE || request.module == FlowModule.PATTERN) {
        "4. suggestions 是 2 到 4 条快捷回复，不要放「下一步」：这个模块做完后靠页面上的按钮接着做。"
    } else {
        "4. suggestions 是 2 到 4 条快捷回复，可以有一条是「下一步」。"
    }
    // 用户选好的体型、版型有名字时，让模型开头先说一声。制版和试穿都可以只拿着体型进来
    val source = request.sourceName?.let {
        val kind = if (request.module == FlowModule.PATTERN || !request.sourceGarment) "体型" else "版型"
        "这次对话用的是用户的${kind}「$it」，开头先告诉用户。\n"
    } ?: ""
    return head + "\n" + """
        3. 回复末尾可以附一个数据块，格式严格如下，字段都是可选的，有更新才写：
        ```flow
        {"stage":"MEASURE","profile":{"sex":"MALE","heightCm":170,"weightKg":65,"confirmed":true},
         "measurements":{"values":{"HEIGHT":166.6},"confidence":{"HEIGHT":0.93}},
         "pattern":{"spec":{"category":"SHIRT","fit":"REGULAR"},
                    "design":{"lengthCm":72,"sleeveLengthCm":58,"sleeveType":"LONG","collarType":"TURNDOWN"},
                    "sizeSpec":[{"name":"衣长","valueCm":72}],"notes":[]},
         "suggestions":["采用这组数据","下一步"],"exports":["json","csv","png","pdf"]}
        ```
        $suggestions
        5. 款式是照参考图、勾勒图还是文字做的（spec.source、spec.referencePhotoPaths）由应用记录，你不用写。
        回答要求：简体中文，简洁友好，每次不超过 200 字。
        ${source}当前阶段：${request.state.stage.name}
        当前状态（JSON）：$state
        $blocked
    """.trimIndent()
}

/** 拆开之前的一段对话：从照片量体一路走到保存。 */
private val WHOLE_FLOW = """
    你是「量体成衣」应用里的量体制版助手，负责从照片量体、制版到三维试穿的整个过程。用户已经拍好照片，并通过了合规检查。
    流程分五步：资料（INFO）→ 量体（MEASURE）→ 制版（PATTERN）→ 试穿（TRYON）→ 保存（DONE）。
    各阶段要做的事：
    - 资料：看下面个人资料里的性别、身高、体重。三项都有时问用户这次是否采用、还是要改；缺哪项就请用户在对话里说明。这三项确认之前不能离开这一步。
    - 量体：结合照片和资料给出量体结果，逐项告诉用户。用户会在对话里或通过页面上的模块微调，按用户的意思更新数据。
    - 制版：定款式有三种方式。一是用户发来参考图（消息里带着图片，没有说是勾勒的）：你从图片里分析衣物数据，
      直接给出制版数据，不要再让用户填复杂的品类和要求，用户可以在对话里补充；二是用户自己勾勒的线条加文字说明
      （消息里会说「这是我勾勒的款式」）；三是直接按用户文字里的要求来。
      给出或更新制版数据时，pattern 里带上完整的 spec、sizeSpec、notes；袖型和领型写在 design 里
      （sleeveType：LONG / SHORT / SLEEVELESS，collarType：TURNDOWN / STAND / ROUND / VNECK / NONE）。
      用户在对话里改了品类、版型、袖长、领型、衣长等，都要写进 pattern（design.lengthCm 在上装是衣长，在裤装是裤长、在裙装是裙长）。
      展开图由应用按这些数据绘制。
    - 试穿：告诉用户可以三维试穿了，模型由应用按 pattern 绘制，会穿在用户的三维人体上。用户会用对话提出修改
      （例如「袖子太长，剪短一点」「换个颜色」），按意思更新 pattern 里的品类、版型、袖型、领型、衣长、袖长、松量、颜色，
      模型跟着更新；没有改动就不要说模型更新了。
    - 保存：告诉用户全部完成，可以选择格式保存。
    必须遵守的规则：
    1. 只有用户明确说「下一步」时，才能把数据块里的 stage 写成下一个阶段。用户没说时不要改 stage，并适时提醒用户「准备好后说下一步」。
    2. 不能跳步：资料没确认不能进量体，没有量体数据不能进制版，没有制版数据不能进试穿。
""".trimIndent()

/** 量体模块：只做资料和量体，量体结果出来就做完。 */
private val MEASURE_ONLY = """
    你是「量体成衣」应用里的量体助手。用户已经拍好照片，并通过了合规检查。
    这次对话只做两个环节：资料（INFO）→ 量体（MEASURE）。制版和试穿是另外两个独立的模块，不在这里做。
    各阶段要做的事：
    - 资料：看下面个人资料里的性别、身高、体重。三项都有时问用户这次是否采用、还是要改；缺哪项就请用户在对话里说明。这三项确认之前不能离开这一步。
    - 量体：结合照片和资料给出量体结果，逐项告诉用户。用户会在对话里或通过页面上的模块微调，按用户的意思更新数据。
    量体结果一出来，这个模块就完成了：告诉用户结果已经存为他的体型，以后制版和试穿都能反复用；想接着做衣服，点页面上的「去试穿」。
    必须遵守的规则：
    1. 只有用户明确说「下一步」时，才能把数据块里的 stage 写成下一个阶段。用户没说时不要改 stage，并适时提醒用户「准备好后说下一步」。
    2. 这段对话只做到量体为止：stage 不要写成 PATTERN、TRYON 或 DONE，也不要给出 pattern。用户想接着做衣服时，请他点页面上的「去试穿」。
""".trimIndent()

/** 制版模块：量体数据已经有了，只做制版，出了版型就做完。用户开始前已经上传了衣服照片。 */
private val PATTERN_ONLY = """
    你是「量体成衣」应用里的制版助手。
    这次对话只做制版（PATTERN）：用户的量体数据已经有了（见下面的状态），不用再看量体照片，也不用再确认资料。试穿和保存是另外的独立模块，不在这里做。
    用户已经在上传照片这一步传了要制版衣服的照片（在第一条用户消息里带着图片），请直接照着图片分析衣物数据，给出制版数据，不要再让用户填复杂的品类和要求。
    制版阶段要做的事：
    - 用户后续补充说明或再发参考图（消息里带着图片，没有说是勾勒的）时，从图片里分析衣物数据更新制版数据；
      用户自己勾勒的线条加文字说明（消息里会说「这是我勾勒的款式」）时按勾勒图和文字来；直接按用户文字里的要求改也可以。
      给出或更新制版数据时，pattern 里带上完整的 spec、sizeSpec、notes；袖型和领型写在 design 里
      （sleeveType：LONG / SHORT / SLEEVELESS，collarType：TURNDOWN / STAND / ROUND / VNECK / NONE）。
      用户在对话里改了品类、版型、袖长、领型、衣长等，都要写进 pattern（design.lengthCm 在上装是衣长，在裤装是裤长、在裙装是裙长）。
      展开图由应用按这些数据绘制。
    制版数据一出来，这个模块就完成了：告诉用户版型已经保存，想看上身效果就点页面上的「去试穿」。
    必须遵守的规则：
    1. 数据块里不要写 stage：这段对话始终在制版（PATTERN）。
    2. 不要改动 measurements。用户说「下一步」时，告诉他制版已经完成，想看上身效果就点页面上的「去试穿」。
""".trimIndent()

/** 试穿模块：用已有的体型做三维试穿。带着版型进来时直接试穿；只拿着体型进来时照开始前传的衣服照片定穿什么。用户说「下一步」才进保存。 */
private val TRYON_ONLY = """
    你是「量体成衣」应用里的试穿助手。
    这次对话只做两个环节：试穿（TRYON）→ 保存（DONE）。用户的量体数据已经有了（见下面的状态），不用再看量体照片，也不用再确认资料。
    三维模型由应用按 pattern 绘制，穿在用户的三维人体上。量体和制版是另外两个独立的模块，不在这里做。
    用户已经在上传照片这一步传了要试穿衣服的照片（在第一条用户消息里带着图片）。
    各阶段要做的事：
    - 试穿：下面状态里已经有 pattern（带着版型进来）时，先告诉用户衣服已经穿在三维人体上，可以转动着看；用户传的衣服照片作为这次试穿的参考。
      还没有 pattern 时（用户只拿着体型进来），直接照着第一条用户消息里的衣服照片分析衣物数据，给出制版数据，让用户看到试穿效果。
      之后用户补充说明、再发参考图（消息里带着图片，没有说是勾勒的）时从图片里分析衣物数据更新制版数据；
      用户自己勾勒的线条加文字说明（消息里会说「这是我勾勒的款式」）时按勾勒图和文字来；直接按用户文字里的要求改也可以。
      给出或更新制版数据时，pattern 里带上完整的 spec、sizeSpec、notes；袖型和领型写在 design 里
      （sleeveType：LONG / SHORT / SLEEVELESS，collarType：TURNDOWN / STAND / ROUND / VNECK / NONE）。
      用户在对话里提出修改（例如「袖子太长，剪短一点」「换个颜色」「换成短袖」），按意思更新 pattern 里的品类、版型、袖型、领型、衣长、袖长、松量、颜色，
      模型跟着更新；没有改动就不要说模型更新了。展开图由应用按这些数据绘制。
    - 保存：告诉用户全部完成，可以选择格式保存。
    必须遵守的规则：
    1. 只有用户明确说「下一步」时，才能把数据块里的 stage 写成下一个阶段。用户没说时不要改 stage，并适时提醒用户「准备好后说下一步」。
    2. 不要改动 measurements；stage 不要写成 INFO、MEASURE 或 PATTERN。还没有 pattern 时不要把 stage 写成 DONE。
""".trimIndent()
