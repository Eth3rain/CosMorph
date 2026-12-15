package com.eth3rain.customtailoring.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地图片的宽高比（宽 ÷ 高）。只在 IO 线程上读文件头，不解码整张图；读不到时用 [fallback]。
 * 列表里的图片靠它先占好位置，加载出来之后不会跳动。
 */
@Composable
fun rememberImageRatio(path: String?, fallback: Float = 0.75f): Float {
    val ratio by produceState(fallback, path) {
        if (path == null) return@produceState
        value = withContext(Dispatchers.IO) { imageRatio(path) ?: fallback }
    }
    return ratio
}

/** 图片自己的宽高比（宽 ÷ 高）：只读文件头，不解码整张图；读不出来返回空。要读文件，别在主线程上调。 */
fun imageRatio(path: String): Float? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    return if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else null
}

/** 卡片里的一张本地图片：给了 [ratio] 就先按它占位；图片裁满整个区域，加载之前显示底色。 */
@Composable
fun LocalImage(
    path: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    ratio: Float? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(
        modifier
            .let { if (ratio != null) it.aspectRatio(ratio) else it }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        if (path != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}

/** 缩放后图片还能拖动的范围：放大出来的那一部分的一半。 */
private fun panLimit(scale: Float, size: Float): Float = (scale - 1f) * size / 2f

/**
 * 全屏看一张图：双指缩放、拖动。没放大时点一下关闭；放大以后点一下或双击回到原样。
 */
@Composable
fun ZoomableImageDialog(path: String, contentDescription: String?, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()

            fun reset() {
                scale = 1f
                offset = Offset.Zero
            }

            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(path)).build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { if (scale > 1f) reset() else onDismiss() },
                            onDoubleTap = { tap ->
                                if (scale > 1f) {
                                    reset()
                                } else {
                                    scale = DOUBLE_TAP_SCALE
                                    // 双击的地方尽量留在原处：图片中心朝反方向挪
                                    val maxX = panLimit(DOUBLE_TAP_SCALE, width)
                                    val maxY = panLimit(DOUBLE_TAP_SCALE, height)
                                    offset = Offset(
                                        (width / 2f - tap.x).coerceIn(-maxX, maxX),
                                        (height / 2f - tap.y).coerceIn(-maxY, maxY),
                                    )
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, MAX_SCALE)
                            if (next <= 1f) {
                                reset()
                                return@detectTransformGestures
                            }
                            scale = next
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-panLimit(next, width), panLimit(next, width)),
                                (offset.y + pan.y).coerceIn(-panLimit(next, height), panLimit(next, height)),
                            )
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            Text(
                text = "双指缩放 · 点一下关闭",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp),
            )
        }
    }
}

private const val DOUBLE_TAP_SCALE = 2.5f

private const val MAX_SCALE = 5f
