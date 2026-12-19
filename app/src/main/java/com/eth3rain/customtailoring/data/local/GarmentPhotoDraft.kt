package com.eth3rain.customtailoring.data.local

import java.util.concurrent.ConcurrentHashMap

/**
 * 传好、等着开制版/试穿对话的衣服照片。
 * 从「上传衣服照片」页去「选一个体型」页时暂存在这里，开出对话时取走。
 * 只在内存里：应用进程被系统回收后要重新传一次照片。
 */
class GarmentPhotoDraft {
    private val pending = ConcurrentHashMap<String, List<String>>()

    fun put(key: String, paths: List<String>) {
        pending[key] = paths
    }

    fun peek(key: String): List<String> = pending[key].orEmpty()

    fun clear(key: String) {
        pending.remove(key)
    }
}
