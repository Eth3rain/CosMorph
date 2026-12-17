package com.eth3rain.customtailoring.render3d

import android.content.res.AssetManager
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class SomaSceneState(val glb: ByteArray? = null, val loading: Boolean = true, val error: Boolean = false)

private object SomaCache {
    private val lock = Mutex()
    private val fits = LruCache<SomaSize, Pair<FittedSoma, FloatArray>>(3)
    private val scenes = LruCache<Pair<SomaSize, SomaStyle?>, ByteArray>(3)
    private var template: SomaTemplate? = null

    suspend fun scene(assets: AssetManager, size: SomaSize, style: SomaStyle?): ByteArray = lock.withLock {
        val key = size to style
        scenes.get(key)?.let { return@withLock it }
        val mesh = template ?: withContext(Dispatchers.IO) {
            assets.open(SomaTemplate.ASSET).use { SomaTemplate.decode(it.readBytes()) }
        }.also { template = it }
        // 人体仅由量体尺寸决定，穿衣前后共用同一网格及法线。
        val (body, normals) = fits.get(size) ?: mesh.fit(size).let { fitted ->
            (fitted to fitted.surface.normals()).also { fits.put(size, it) }
        }
        somaGlb(somaParts(body, style, normals)).also { scenes.put(key, it) }
    }
}

@Composable
internal fun rememberSomaScene(size: SomaSize, style: SomaStyle?): State<SomaSceneState> {
    val assets = LocalContext.current.applicationContext.assets
    return produceState(initialValue = SomaSceneState(), size, style, assets) {
        value = value.copy(loading = true, error = false)
        try {
            value = SomaSceneState(withContext(Dispatchers.Default) { SomaCache.scene(assets, size, style) }, loading = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SomaScene", "Unable to prepare local try-on", e)
            value = value.copy(loading = false, error = true)
        }
    }
}
