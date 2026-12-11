package com.eth3rain.customtailoring.data.mock

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 给社区里的演示内容准备配图：把随 App 打包的插画拷到社区目录下的 demo 文件夹，
 * 返回「图片键 → 文件路径」。图片键就是 assets 里的文件名（不带扩展名）。
 * 拷完后，这个文件夹里不在打包清单上的旧文件会被删掉（比如以前现场画的那些示意图）。
 * 画面的出处和约款见 README。
 */
object CommunityDemoAssets {

    /** assets 里放插画的文件夹。 */
    const val ASSET_DIR = "community"

    suspend fun install(context: Context, dir: File): Map<String, String> = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val names = context.assets.list(ASSET_DIR).orEmpty().filter { it.endsWith(".jpg") }.sorted()
        // 旧版留下的、已经不再打包的图片
        val stale = dir.list().orEmpty().filter { it !in names }
        stale.forEach { File(dir, it).delete() }
        names.associate { name ->
            val target = File(dir, name)
            context.assets.open("$ASSET_DIR/$name").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            name.removeSuffix(".jpg") to target.path
        }
    }
}
