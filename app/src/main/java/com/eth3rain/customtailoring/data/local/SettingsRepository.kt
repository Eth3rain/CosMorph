package com.eth3rain.customtailoring.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * 主题深浅。应用现在固定用浅色（暗色模式去掉了，见 `MainActivity`），这个设置存着但不起作用；留着是为了以后恢复时不用迁移。
 */
@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** 量体与制衣的对话由谁来回答：云端的大模型，还是内置的后端样例（固定流程，不联网）。 */
@Serializable
enum class FlowBackend(val label: String) {
    CHAT("大模型对话"),
    FIXED("固定流程"),
}

/** 全部用户设置。地址类字段为空表示尚未配置。 */
data class AppSettings(
    /** 存着但不起作用，见 [ThemeMode]。 */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    /** 没有填写服务地址时是否回落到演示实现。 */
    val useHumanet: Boolean = false,
    val demoMode: Boolean = true,
    val cloudBaseUrl: String = "",
    val agentBaseUrl: String = "",
    val agentApiKey: String = "",
    val agentModel: String = "",
    val flowBackend: FlowBackend = FlowBackend.CHAT,
    /** 大模型在对话里显示的名字；没改过时是 [DEFAULT_MODEL_NAME]。 */
    val modelName: String = DEFAULT_MODEL_NAME,
    /** 大模型的头像图片在应用私有目录里的路径；空串表示没选过，用默认的涂鸦头像。 */
    val modelAvatarPath: String = "",
) {
    val cloudConfigured: Boolean get() = cloudBaseUrl.isNotBlank()

    val agentConfigured: Boolean get() = agentBaseUrl.isNotBlank() && agentModel.isNotBlank()

    /** 固定流程：不看量体服务地址和演示模式，结果都来自内置的后端样例。 */
    val fixedFlow: Boolean get() = flowBackend == FlowBackend.FIXED

    /** 大模型头像的路径；没选过是 null。 */
    val modelAvatar: String? get() = modelAvatarPath.takeIf { it.isNotBlank() }

    companion object {
        /** 模型名字最多几个字。 */
        const val MAX_MODEL_NAME = 12

        const val DEFAULT_MODEL_NAME = "AI 助手"

        /** 把输入的名字整理成存得下的样子：换行换成空格、去掉首尾的空白、最多 [MAX_MODEL_NAME] 个字；什么都没剩下时用默认名。 */
        fun cleanModelName(raw: String): String {
            // Windows 式的换行占两个字符（\r\n），先把它当成一个，不然会变成两个空格
            val name = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim().take(MAX_MODEL_NAME)
            // 截断的地方正好在一个表情中间（它占两个字符）时，把剩下的半个也去掉
            val whole = if (name.isNotEmpty() && name.last().isHighSurrogate()) name.dropLast(1) else name
            return whole.ifBlank { DEFAULT_MODEL_NAME }
        }
    }
}

class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val HUMANET = booleanPreferencesKey("use_humanet")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val CLOUD_BASE_URL = stringPreferencesKey("cloud_base_url")
        val AGENT_BASE_URL = stringPreferencesKey("agent_base_url")
        val AGENT_API_KEY = stringPreferencesKey("agent_api_key")
        val AGENT_MODEL = stringPreferencesKey("agent_model")
        val FLOW_BACKEND = stringPreferencesKey("flow_backend")
        val MODEL_NAME = stringPreferencesKey("model_name")
        val MODEL_AVATAR_PATH = stringPreferencesKey("model_avatar_path")
    }

    /** 读取出错时回落到默认值，避免界面卡死。 */
    val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.DYNAMIC_COLOR] = next.dynamicColor
            prefs[Keys.HUMANET] = next.useHumanet
            prefs[Keys.DEMO_MODE] = next.demoMode
            prefs[Keys.CLOUD_BASE_URL] = next.cloudBaseUrl.trim()
            prefs[Keys.AGENT_BASE_URL] = next.agentBaseUrl.trim()
            prefs[Keys.AGENT_API_KEY] = next.agentApiKey.trim()
            prefs[Keys.AGENT_MODEL] = next.agentModel.trim()
            prefs[Keys.FLOW_BACKEND] = next.flowBackend.name
            prefs[Keys.MODEL_NAME] = AppSettings.cleanModelName(next.modelName)
            prefs[Keys.MODEL_AVATAR_PATH] = next.modelAvatarPath
        }
    }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        themeMode = this[Keys.THEME_MODE].toEnumOrDefault(ThemeMode.SYSTEM),
        dynamicColor = this[Keys.DYNAMIC_COLOR] ?: false,
        useHumanet = this[Keys.HUMANET] ?: false,
        demoMode = this[Keys.DEMO_MODE] ?: true,
        cloudBaseUrl = this[Keys.CLOUD_BASE_URL] ?: "",
        agentBaseUrl = this[Keys.AGENT_BASE_URL] ?: "",
        agentApiKey = this[Keys.AGENT_API_KEY] ?: "",
        agentModel = this[Keys.AGENT_MODEL] ?: "",
        flowBackend = this[Keys.FLOW_BACKEND].toEnumOrDefault(FlowBackend.CHAT),
        modelName = AppSettings.cleanModelName(this[Keys.MODEL_NAME] ?: ""),
        modelAvatarPath = this[Keys.MODEL_AVATAR_PATH] ?: "",
    )

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T =
        this?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
}
