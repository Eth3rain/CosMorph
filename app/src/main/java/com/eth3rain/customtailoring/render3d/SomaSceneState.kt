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
    private val fits = LruCache<Pair<SomaSize,Boolean>, Pair<FittedSoma, FloatArray>>(3)
    private val scenes = LruCache<Pair<SomaSize, SomaStyle?>, ByteArray>(3)
    private var template: SomaTemplate? = null

    private var ab:ABTemplate?=null
    suspend fun scene(assets: AssetManager, size: SomaSize, style: SomaStyle?): ByteArray = lock.withLock {
        val key = size to style
        scenes.get(key)?.let { return@withLock it }
        val mesh = template ?: withContext(Dispatchers.IO) {
            assets.open(SomaTemplate.ASSET).use { SomaTemplate.decode(it.readBytes()) }
        }.also { template = it }
        val (body, normals) = fits.get(size to (style!=null)) ?: (if(size.sex==com.eth3rain.customtailoring.domain.Sex.FEMALE && style!=null){
            val model=ab?:withContext(Dispatchers.IO){assets.open("ab-body.bin").use{ABTemplate(it.readBytes())}}.also{ab=it}
            model.fit(size)
        }else mesh.fit(size)).let { it to it.surface.normals() }.also { fits.put(size to (style!=null), it) }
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
