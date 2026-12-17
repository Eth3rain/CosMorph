package com.eth3rain.customtailoring.render3d

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.util.Formats
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.atan2

@Composable
internal fun SomaScene(
    size: SomaSize,
    style: SomaStyle? = null,
    showMarks: Boolean = false,
    labels: List<MarkLabel> = emptyList(),
    preset: ViewPreset = ViewPreset.FRONT,
    viewNonce: Int = 0,
    viewDistance: Float = 1.7f,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    val render by rememberSomaScene(size, style)
    val instance = remember(modelLoader, render.glb) {
        render.glb?.let { bytes ->
            runCatching { modelLoader.createModelInstance(ByteBuffer.wrap(bytes)) }
                .onFailure { Log.e("SomaScene", "Unable to load the try-on GLB", it) }
                .getOrNull()
        }
    }
    val mark = rememberMaterial(materialLoader, MaterialTheme.colorScheme.secondary, unlit = true)
    val pedestal = rememberMaterial(materialLoader, MaterialTheme.colorScheme.surfaceContainerHigh, roughness = 0.9f)

    val heightM = size.height * .01f
    val midY = heightM * .52f
    val target = Position(x = 0f, y = midY, z = 0f)
    val distance = heightM * viewDistance
    val eye = when (preset) {
        ViewPreset.FRONT -> Position(x = 0f, y = midY, z = distance)
        ViewPreset.SIDE -> Position(x = distance, y = midY, z = 0f)
        ViewPreset.BACK -> Position(x = 0f, y = midY, z = -distance)
    }
    val manipulator = rememberCameraManipulator(
        orbitHomePosition = eye,
        targetPosition = target,
        key = viewNonce,
    )
    val cameraNode = rememberCameraNode(engine)

    // 相机的方位角，正前方是 0。每帧读一次，转过了才更新，标注据此排在人体朝向相机那一侧的右手边
    val azimuth = remember { mutableFloatStateOf(0f) }

    // disallowParentIntercept：按下时通知外层「这次手势归三维视图」。视图放在能滚动的列表（对话）里时，
    // 不然列表会抢在模型转起来之前开始滚动；开了之后手指在视图上拖动只转模型，列表不动
    Box(modifier) {
        SceneView(
            modifier = Modifier.matchParentSize(),
            disallowParentIntercept = true,
            surfaceType = SurfaceType.TextureSurface,
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            isOpaque = false,
            autoCenterContent = false,
            autoFitContent = false,
            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
            cameraNode = cameraNode,
            cameraManipulator = manipulator,
            onFrame = {
                if (showMarks) {
                    val position = cameraNode.position
                    val angle = atan2(position.x, position.z)
                    if (abs(angle - azimuth.floatValue) > AZIMUTH_STEP) azimuth.floatValue = angle
                }
            },
        ) {
            if (instance != null) {
                DisposableEffect(modelLoader, instance) {
                    onDispose { modelLoader.destroyModel(instance.asset) }
                }
                ModelNode(modelInstance = instance)
                CylinderNode(
                    radius = heightM * 0.27f,
                    height = 0.012f,
                    materialInstance = pedestal,
                    position = Position(x = 0f, y = -0.006f, z = 0f),
                )
                if (showMarks) MarkNodes(labels, mark, azimuth.floatValue, labelOffset = .20f) { cameraNode.position }
            }
        }
        if (render.loading && instance == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(28.dp))
        } else if (render.error || instance == null) {
            Text("三维试穿加载失败", modifier = Modifier.align(Alignment.Center))
        }
    }
}

/**
 * 给有实测值的部位生成标注；没有实测值的部位不标。
 * 横线离身体中轴朝向相机一段距离，在衣服外面，这样穿着衣服也能看到整条线。
 */
internal fun measurementMarks(size: SomaSize, measurements: BodyMeasurements): List<MarkLabel> {
    val height = size.height / 100f
    val sections = listOf(
        Triple(MeasureId.CHEST, .735f, size.chest),
        Triple(MeasureId.WAIST, .602f, size.waist),
        Triple(MeasureId.HIP, .525f, size.hip),
    )
    return sections.mapNotNull { (id, level, girth) ->
        val measured = measurements[id] ?: return@mapNotNull null
        val halfWidth = girth / 550f
        MarkLabel(height * level, halfWidth, halfWidth * .85f + .05f, "${id.label} ${Formats.plain(measured)}")
    }
}
