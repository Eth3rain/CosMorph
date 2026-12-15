package com.eth3rain.customtailoring.ui.richtext

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import android.util.LruCache
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 视频的封面帧和尺寸：读一次文件记在内存里。这里读文件的几个方法都别在主线程上调。
 * 手机相机竖着拍的视频，画面是横着存的（比如 1920 × 1080），靠文件里的旋转标记转正；这里说的宽高都是转正之后的。
 */
object VideoFrames {

    /** 封面缓存的上限（字节）。 */
    private const val CACHE_BYTES = 24 * 1024 * 1024

    /** 封面最长的一边最多这么多像素：竖屏视频的封面比格子的宽度高，别让一张封面占太多内存。 */
    const val POSTER_EDGE = 2160

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** 文件里存的宽高，转正之前的。 */
    private val stored = ConcurrentHashMap<String, Pair<Int, Int>>()
    /** 看的时候的宽高，转正之后的。 */
    private val shown = ConcurrentHashMap<String, Pair<Int, Int>>()
    private val rotations = ConcurrentHashMap<String, Int>()

    /**
     * 取一帧当封面：最长的一边不超过 [edgePx]。横屏的视频宽度不超过它，竖屏的高度不超过它。读不出来返回空。
     */
    fun poster(path: String, edgePx: Int): Bitmap? {
        if (!File(path).isFile) return null
        val key = "$path@$edgePx"
        cache.get(key)?.let { return it }
        // 横屏的视频宽度有格子的宽度就清楚了；竖屏的（转正之后看）要让高度跟得上格子的高度，不然放到格子里会糊
        val (width, height) = size(path) ?: (0 to 0)
        val edge = posterEdge(edgePx, width, height, POSTER_EDGE)
        val frame = read(path) { retriever ->
            val raw = if (Build.VERSION.SDK_INT >= 29) {
                retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, edge, edge)
            } else {
                retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            raw?.let { runCatching { turn(path, it, edge) }.getOrNull() ?: it }
        } ?: return null
        cache.put(key, frame)
        return frame
    }

    /**
     * 把取出来的一帧转正，再把最长的一边缩到不超过 [edge]。
     * 取帧时有的系统已经按旋转标记转好了，有的没转：标记要转 90 度或 270 度、而这一帧的横竖和文件里存的一样，就是没转，替它转过来。
     * 转 180 度的分不出来转没转，就不动它。
     */
    private fun turn(path: String, frame: Bitmap, edge: Int): Bitmap {
        val degrees = rotation(path)
        val (width, height) = stored(path) ?: (0 to 0)
        var out = frame
        if (frameNeedsTurning(frame.width, frame.height, width, height, degrees)) {
            val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
            out = Bitmap.createBitmap(frame, 0, 0, frame.width, frame.height, matrix, true)
        }
        val longest = maxOf(out.width, out.height)
        if (longest > edge) {
            val scale = edge.toFloat() / longest
            out = Bitmap.createScaledBitmap(
                out,
                (out.width * scale).toInt().coerceAtLeast(1),
                (out.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        }
        if (out !== frame) frame.recycle()
        return out
    }

    /** 文件里存的宽高（像素）；读不出来返回空。 */
    private fun stored(path: String): Pair<Int, Int>? {
        stored[path]?.let { return it }
        val size = read(path) { retriever ->
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            if (width != null && height != null && width > 0 && height > 0) width to height else null
        }
        if (size != null) stored[path] = size
        return size
    }

    /** 转正要转的角度（0、90、180、270）；读不出来按 0。 */
    fun rotation(path: String): Int {
        rotations[path]?.let { return it }
        val degrees = read(path) { retriever ->
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
        } ?: 0
        rotations[path] = degrees
        return degrees
    }

    /**
     * [width]、[height] 是播放器报的宽高（文件里存的）时，返回看的时候的宽高。
     * 只认已经读过的东西、不读文件，所以可以在主线程上调；还没读过旋转标记的先按不用转算，之后 [size] 读出来会改过来。
     */
    fun upright(path: String, width: Int, height: Int): Pair<Int, Int> =
        shown[path] ?: uprightSize(width, height, rotations[path] ?: 0)

    /** 视频看的时候的宽高（像素，已经转正）；读不出来返回空。 */
    fun size(path: String): Pair<Int, Int>? {
        shown[path]?.let { return it }
        val size = stored(path)?.let { (w, h) -> upright(path, w, h) }
        if (size != null) shown[path] = size
        return size
    }

    /** 文件删掉之后把记着的东西忘掉。 */
    fun forget(path: String) {
        stored.remove(path)
        shown.remove(path)
        rotations.remove(path)
        cache.snapshot().keys.filter { it.startsWith("$path@") }.forEach(cache::remove)
    }

    @Suppress("DEPRECATION")
    private fun <T> read(path: String, block: (MediaMetadataRetriever) -> T): T? = try {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            block(retriever)
        } finally {
            retriever.release()
        }
    } catch (e: Exception) {
        null
    }
}

/** 视频的封面：取一帧当图片；读出来之前是深色的底。封面最长的一边按这块地方的大小取（见 [VideoFrames.poster]）。默认裁满；[contentScale] 给 Fit 就整个都在。 */
@Composable
fun VideoPoster(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    BoxWithConstraints(modifier.background(Color(0xFF1C1B1F))) {
        val width = with(LocalDensity.current) { maxWidth.toPx() }.toInt().coerceIn(64, 2160)
        val poster by produceState<Bitmap?>(null, path, width) {
            value = withContext(Dispatchers.IO) { VideoFrames.poster(path, width) }
        }
        poster?.let { Image(it.asImageBitmap(), contentDescription, Modifier.fillMaxSize(), contentScale = contentScale) }
    }
}

/** 播放键：半透明的圆圈里一个三角。 */
@Composable
fun PlayBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(CircleShape).background(Color(0x99000000)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(36.dp))
    }
}

/** 一个正在用的播放器，和它现在的进度。 */
private class Session(val path: String) {
    var player: MediaPlayer? = null
    var surface: Surface? = null
    var bound by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)

    /** 播完了告诉界面；界面每次重组都会换上最新的一份。 */
    var onEnded: () -> Unit = {}

    private var view: TextureView? = null
    private var box: Pair<Int, Int>? = null
    var video: Pair<Int, Int>? = null

    /** 视频画面出来了：建播放器、准备。 */
    fun onSurface(texture: SurfaceTexture, width: Int, height: Int, view: TextureView) {
        this.view = view
        box = width to height
        val surface = Surface(texture)
        this.surface = surface
        val player = MediaPlayer()
        this.player = player
        try {
            player.setDataSource(path)
            player.setSurface(surface)
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            player.setOnPreparedListener { bound = true }
            player.setOnCompletionListener { onEnded() }
            player.setOnVideoSizeChangedListener { _, w, h ->
                // 播放器报的是文件里存的宽高，竖着拍的视频要转正之后再算
                video = VideoFrames.upright(path, w, h)
                fit()
            }
            player.setOnErrorListener { _, _, _ ->
                failed = true
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            failed = true
        }
        fit()
    }

        /** 纹理视图默认把画面拉满整个框，比例不同就变形了；这里把多出来的那一边缩回去，整个画面都在、不裁。 */
    fun fit() {
        val view = view ?: return
        val box = box ?: return
        val video = video ?: return
        if (box.first <= 0 || box.second <= 0 || video.first <= 0 || video.second <= 0) return
        val (wide, tall) = letterbox(video.first.toFloat() / video.second, box.first.toFloat() / box.second)
        view.setTransform(Matrix().apply { setScale(wide, tall, box.first / 2f, box.second / 2f) })
    }

    /** 框的大小变了。 */
    fun onResized(width: Int, height: Int) {
        box = width to height
        fit()
    }

    fun release() {
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        surface?.release()
        surface = null
    }
}

/**
 * 视频放在正文里：先是封面和播放键，点了就地播放；可以暂停、拖进度、静音。
 * 外框按视频自己的比例，不裁；给了 [limit]（宽高比的范围）就把比例夹在里面，夹住了的时候画面整个在、边上留黑边。
 * 播放器在这个视频离开页面（滚远了也算）或者应用退到后台的时候停。
 */
@Composable
fun InlineVideo(path: String, modifier: Modifier = Modifier, limit: ClosedFloatingPointRange<Float>? = null) {
    var started by remember(path) { mutableStateOf(false) }
    var playing by remember(path) { mutableStateOf(false) }
    var muted by remember(path) { mutableStateOf(false) }
    val size by produceState<Pair<Int, Int>?>(null, path) {
        value = withContext(Dispatchers.IO) { VideoFrames.size(path) }
    }
    val own = (size?.let { (w, h) -> if (h > 0) w.toFloat() / h else 0f }?.takeIf { it > 0f } ?: (16f / 9f))
        .let { if (limit != null) it.coerceIn(limit.start, limit.endInclusive) else it }
    val session = remember(path) { Session(path) }
    val stage by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

    // 应用退到后台就停
    LaunchedEffect(stage) {
        if (!stage.isAtLeast(Lifecycle.State.RESUMED)) playing = false
    }
    // 播完了停在封面上
    SideEffect { session.onEnded = { playing = false } }
    // 离开页面：放掉播放器
    DisposableEffect(path) {
        onDispose { session.release() }
    }
    // 知道了视频的尺寸，裁剪才知道怎么算
    LaunchedEffect(size) {
        size?.let {
            session.video = it
            session.fit()
        }
    }
    // 播放、暂停、静音
    LaunchedEffect(session.bound, playing, muted) {
        val player = session.player ?: return@LaunchedEffect
        if (!session.bound) return@LaunchedEffect
        player.setVolume(if (muted) 0f else 1f, if (muted) 0f else 1f)
        if (playing) player.start() else player.pause()
    }
    // 播放的时候每半秒记一次进度
    LaunchedEffect(session.bound, playing) {
        val player = session.player ?: return@LaunchedEffect
        session.duration = try { player.duration.toLong().coerceAtLeast(0L) } catch (e: IllegalStateException) { 0L }
        while (playing) {
            session.position = try { player.currentPosition.toLong() } catch (e: IllegalStateException) { 0L }
            delay(500)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(own)
            .clip(RoundedCornerShape(if (limit != null) 0.dp else 4.dp))
            .background(Color(0xFF141318))
            .clickable {
                when {
                    // 系统播放器放不了（格式不支持、文件坏了）：点一下再试一次
                    session.failed -> {
                        session.release()
                        session.failed = false
                        started = true
                        playing = true
                    }
                    // 点第一下：建播放器开始播
                    !started -> {
                        started = true
                        playing = true
                    }
                    else -> playing = !playing
                }
            },
    ) {
        if (started && !session.failed) {
            VideoSurface(session, Modifier.fillMaxSize())
        } else {
            VideoPoster(path, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        when {
            // 放不了：封面留着，说一声；不留一个点了没反应的播放键
            session.failed -> Text(
                text = "这个视频放不了，点一下再试",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )

            !playing -> PlayBadge(Modifier.align(Alignment.Center))
        }
        if (started && !session.failed) {
            VideoBar(
                position = session.position,
                duration = session.duration,
                muted = muted,
                onSeek = { session.player?.seekTo(it.toInt()); session.position = it },
                onMute = { muted = !muted },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** 画面：一块纹理视图，纹理一出来就告诉播放器。 */
@Composable
private fun VideoSurface(session: Session, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        session.onSurface(texture, width, height, this@apply)
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture) = true

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        session.onResized(width, height)
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
    )
}

/** 底下的进度条、时间和静音键。 */
@Composable
private fun VideoBar(
    position: Long,
    duration: Long,
    muted: Boolean,
    onSeek: (Long) -> Unit,
    onMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Color(0x66000000))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(clock(position), color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
        // 进度跟着播放走；手指拖着的时候以手指为准
        val slider = rememberSliderState(value = 0f)
        LaunchedEffect(position, duration) {
            if (!slider.isDragging) slider.value = if (duration > 0) position.toFloat() / duration else 0f
        }
        Slider(
            state = slider,
            onValueChange = { if (duration > 0) onSeek((it * duration).toLong()) },
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        Text(clock(duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
        Icon(
            if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = if (muted) "打开声音" else "静音",
            tint = Color.White,
            modifier = Modifier.clickable(onClick = onMute).width(48.dp).padding(10.dp),
        )
    }
}

/** 毫秒写成「分:秒」。 */
internal fun clock(millis: Long): String {
    val seconds = (millis / 1000).coerceAtLeast(0L)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
