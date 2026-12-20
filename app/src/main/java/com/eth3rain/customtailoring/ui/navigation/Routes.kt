package com.eth3rain.customtailoring.ui.navigation

import com.eth3rain.customtailoring.domain.FlowModule

/** 全部页面路由。 */
object Routes {
    /** 承载底部标签页的外层页面。详情页在它之上进出。 */
    const val MAIN = "main"

    // 底部标签页：首页（社区）在左，「我的」在右，中间是加号菜单（PlusMenu），它不是标签页
    const val COMMUNITY = "community"
    const val ME = "me"

    // 「我的」下面的页面
    const val ACCOUNT = "account"
    const val PROFILE = "profile"
    const val RECORDS = "records"
    const val SETTINGS = "settings"
    /** 我的关注：已关注的社区作者。 */
    const val FOLLOWING = "following"

    const val DEMO = "demo/{module}"
    fun demo(module: FlowModule) = "demo/${module.name}"
    const val MEASURE = "measure?recordId={recordId}"
    /** 制版、试穿开始的第一步：上传衣服照片。sourceId 是从哪条记录接着去试穿（量体或制版），从头开始时为 null。 */
    const val GARMENT = "garment/{module}?sourceId={sourceId}&keepGarment={keepGarment}"
    /** 制版、试穿开始之前：选一个体型 / 版型。module 是 [FlowModule] 的名字（PATTERN、TRYON）。 */
    const val PICK = "pick/{module}"
    const val FLOW = "flow/{recordId}"
    /** 自己勾勒：从对话流程页进来，画完回到对话。 */
    const val SKETCH = "sketch/{recordId}"
    const val RECORD_DETAIL = "record/{recordId}"
    const val AGENT = "agent"
    const val MY_POSTS = "my_posts"
    const val COMPOSE = "compose?postId={postId}"

    // 社区的二级页面
    const val POST = "post/{postId}"
    const val USER = "user/{userId}"
    const val SEARCH = "search"
    const val TOPIC = "topic/{topic}"
    const val EVENT = "event/{eventId}"

    /** 底部标签页的路由。 */
    val topLevel = setOf(COMMUNITY, ME)

    /** 使用向导协议里写的页面名对应的路由；不是约定的页面名时返回 null。工作台已经删掉了，它原来的名字 home 也返回 null。 */
    fun fromGuide(target: String): String? = when (target) {
        COMMUNITY, ME, RECORDS, SETTINGS -> target
        "measure" -> measure()
        // 制版、试穿要先上传衣服照片，再选一个体型
        "pattern" -> garmentPhotos(FlowModule.PATTERN)
        "tryon" -> garmentPhotos(FlowModule.TRYON)
        "search" -> SEARCH
        else -> null
    }

    fun measure(recordId: String? = null): String =
        if (recordId == null) "measure" else "measure?recordId=$recordId"

    fun garmentPhotos(module: FlowModule, sourceId: String? = null, keepGarment: Boolean = false): String {
        val query = buildList {
            if (sourceId != null) add("sourceId=${encodeSegment(sourceId)}")
            if (keepGarment) add("keepGarment=true")
        }
        return "garment/${module.name}" + if (query.isEmpty()) "" else "?" + query.joinToString("&")
    }

    fun pick(module: FlowModule): String = "pick/${module.name}"

    /** 选择页路由里的模块名对应的模块。量体不用选，认不出的名字都是 null。 */
    fun pickModule(name: String?): FlowModule? = FlowModule.entries.firstOrNull { it != FlowModule.MEASURE && it.name == name }

    fun flow(recordId: String): String = "flow/$recordId"

    fun sketch(recordId: String): String = "sketch/$recordId"

    fun recordDetail(recordId: String): String = "record/$recordId"

    fun compose(postId: String? = null): String =
        if (postId == null) "compose" else "compose?postId=$postId"

    fun post(postId: String): String = "post/$postId"

    fun user(userId: String): String = "user/$userId"

    fun event(eventId: String): String = "event/$eventId"

    /** 话题里可能有斜杠、空格等字符，放进路径前要先编码。 */
    fun topic(topic: String): String = "topic/${encodeSegment(topic)}"

    /**
     * 把一段文字编码成路径里的一段：只保留 URI 里不用编码的字符，其余按 UTF-8 逐字节写成 %XX。
     * 画面上显示的是解码后的文字，所以只能用百分号编码，不能丢字符。
     */
    private fun encodeSegment(raw: String): String {
        val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-!.~'()*"
        val out = StringBuilder()
        for (byte in raw.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            if (code < 0x80 && ch in allowed) out.append(ch) else out.append("%%%02X".format(code))
        }
        return out.toString()
    }
}
