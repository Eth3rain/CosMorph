package com.eth3rain.customtailoring.data.local

import android.net.Uri
import kotlinx.coroutines.flow.first

/**
 * 大模型在对话里的头像。选中的图片导入到应用的照片目录（和个人资料的头像放在一起），路径记在设置里；
 * 换一张或恢复默认时，换下来的旧文件删掉。
 * [import] 把相册里选中的图片转存进应用，返回新文件的路径（读不出来时是 null）；[delete] 删掉没有人用的旧文件。
 */
class ModelAvatarStore(
    private val settings: SettingsRepository,
    private val import: suspend (Uri) -> String?,
    private val delete: (String) -> Unit,
) {
    /** 换成相册里选的这一张。图片读不出来时什么都不改。 */
    suspend fun set(uri: Uri) {
        val imported = import(uri) ?: return
        replaceWith(imported)
    }

    /** 恢复默认的涂鸦头像。 */
    suspend fun clear() = replaceWith("")

    private suspend fun replaceWith(path: String) {
        val previous = settings.settings.first().modelAvatarPath
        settings.update { it.copy(modelAvatarPath = path) }
        // 换下来的旧头像没有人用了
        previous.takeIf { it.isNotBlank() && it != path }?.let(delete)
    }
}
