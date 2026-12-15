package com.eth3rain.customtailoring.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.eth3rain.customtailoring.domain.MAX_VIDEO_BYTES
import java.io.File
import java.util.UUID

/**
 * 动态里的视频文件：相册里选来的复制进应用自己的目录（和配图同一个目录，删法也一样）。
 * 不做现场拍视频，也不转码：相册里的格式直接存，播放不了的系统播放器会报错，界面把封面留着。
 */
class VideoStore(private val context: Context, private val directory: File) {

    /**
     * 把相册里的 [uri] 复制进来，返回文件的路径。比 [MAX_VIDEO_BYTES] 大的、读不了的返回空，半截的文件顺手删掉。
     */
    fun import(uri: Uri): String? {
        val target = File(directory, "${UUID.randomUUID()}.${extensionOf(uri)}")
        return try {
            directory.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        // 一边复制一边数，超过就不往下读了
                        if (total > MAX_VIDEO_BYTES) {
                            target.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: run {
                target.delete()
                return null
            }
            target.absolutePath
        } catch (e: Exception) {
            target.delete()
            null
        }
    }

    /** 扩展名按系统认出来的类型来；认不出来就看文件名；再看不出来当 mp4。 */
    private fun extensionOf(uri: Uri): String {
        val mime = context.contentResolver.getType(uri)
        MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { return it }
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        return name?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() && it.length <= 5 } ?: "mp4"
    }
}
