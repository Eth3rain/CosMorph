package com.eth3rain.customtailoring.render3d

import android.graphics.Color as AndroidColor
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.MeasureId
import com.google.android.filament.MaterialInstance
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.SceneScope
import io.github.sceneview.SurfaceType
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** 相机的预设视角。 */
enum class ViewPreset(val label: String) {
    FRONT("正面"),
    SIDE("侧面"),
    BACK("背面"),
}

/** 一条测量标注：在人体某一高度画一条横线，旁边写上数值。[depth] 是线离身体中轴朝向相机的距离。 */
data class MarkLabel(
    val y: Float,
    val halfWidth: Float,
    val depth: Float,
    val text: String,
)

/**
 * 三维画布：参数化人体、穿在外面的服装（参数化的外壳，或后端给的 GLB 模型）、测量标注和展台。
 * 不带衣服时就是量体阶段看的三维人体，见 [BodyScene]。
 * 用户可以用手指旋转和缩放；数据变化时各部位就地重建，[preset] 和 [viewNonce] 变化时相机回到预设视角。
 * [viewDistance] 是相机到身体的距离，用身高的倍数表示：越小人体在画面里越大。
 */
@Composable
internal fun TryOnScene(
    size: SomaSize,
    style: SomaStyle? = null,
    garmentModelPath: String? = null,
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

    val render by rememberSomaScene(size, style.takeIf { garmentModelPath == null })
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
                if (size.sex == com.eth3rain.customtailoring.domain.Sex.FEMALE && style != null && garmentModelPath == null) {
                    when(val head = rememberModelLoadState(modelLoader, "studio_head.glb")) {
                        is ModelLoadState.Ready -> {
                            val ratio = size.height / 167f
                            ModelNode(modelInstance = head.instance, scale = io.github.sceneview.math.Scale(ratio,ratio,ratio))
                        }
                        else -> Unit
                    }
                }
                CylinderNode(
                    radius = heightM * 0.27f,
                    height = 0.012f,
                    materialInstance = pedestal,
                    position = Position(x = 0f, y = -0.006f, z = 0f),
                )
                if (garmentModelPath != null) GarmentModel(garmentModelPath, modelLoader)
                if (showMarks) MarkNodes(labels, mark, azimuth.floatValue) { cameraNode.position }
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
 * 量体阶段的三维人体：只有身体和测量标注，不穿衣服。
 * 和 [TryOnScene] 是同一个画布，转动、缩放、数据变化后就地重建的做法都一样。
 */
@Composable
internal fun BodyScene(
    size: SomaSize,
    labels: List<MarkLabel>,
    preset: ViewPreset,
    viewNonce: Int,
    viewDistance: Float = 1.7f,
    modifier: Modifier = Modifier,
) {
    TryOnScene(
        size = size,
        showMarks = true,
        labels = labels,
        preset = preset,
        viewNonce = viewNonce,
        viewDistance = viewDistance,
        modifier = modifier,
    )
}

/** 相机方位角变化超过这个数（弧度，约 1.7°）才重新摆放标注，免得转动时每帧都重组。 */
private const val AZIMUTH_STEP = 0.03f

/** 创建一个纯色材质，并在离开组合时释放。 */
@Composable
private fun rememberMaterial(
    loader: MaterialLoader,
    color: Color,
    roughness: Float = 0.8f,
    unlit: Boolean = false,
): MaterialInstance {
    val instance = remember(loader, color, roughness, unlit) {
        if (unlit) loader.createUnlitColorInstance(color)
        else loader.createColorInstance(color, metallic = 0f, roughness = roughness)
    }
    DisposableEffect(instance) {
        onDispose { loader.destroyMaterialInstance(instance) }
    }
    return instance
}

/** 后端返回的服装模型，按米制、y 轴向上、原点在脚底来摆放。 */
@Composable
private fun SceneScope.GarmentModel(path: String, modelLoader: ModelLoader) {
    when (val state = rememberModelLoadState(modelLoader, path)) {
        is ModelLoadState.Ready -> ModelNode(modelInstance = state.instance)
        else -> Unit
    }
}

/** 一条测量标注在场景里的三个点：横线的两端和文字的位置。 */
data class MarkPlacement(val start: Position, val end: Position, val text: Position)

/**
 * 按相机的方位角摆放标注：横线跨过身体在这一高度的位置，文字排在画面的右手边，
 * 两者都朝相机方向挪出身体表面。[azimuth] 是相机相对身体正前方的水平角度，正面是 0，侧面是 ±90°，背面是 180°。
 * 这样转到侧面时标注排在人体旁边，不会盖在人体上。
 */
fun placeMark(label: MarkLabel, azimuth: Float): MarkPlacement {
    // 相机的右方：正面看是 +x，从侧面看是 ∓z
    val rightX = cos(azimuth)
    val rightZ = -sin(azimuth)
    // 从身体中轴指向相机
    val towardX = sin(azimuth)
    val towardZ = cos(azimuth)

    fun point(right: Float) = Position(
        x = right * rightX + label.depth * towardX,
        y = label.y,
        z = right * rightZ + label.depth * towardZ,
    )

    return MarkPlacement(
        start = point(-label.halfWidth),
        end = point(label.halfWidth),
        text = point(label.halfWidth + TEXT_OFFSET),
    )
}

/** 标注文字离横线右端的距离，单位米。 */
private const val TEXT_OFFSET = 0.32f

/** 标注文字始终朝向相机，从侧面看也不会变成一条线；摆放位置见 [placeMark]。 */
@Composable
private fun SceneScope.MarkNodes(labels: List<MarkLabel>, mark: MaterialInstance, azimuth: Float, cameraPosition: () -> Position) {
    labels.forEach { label ->
        val placement = placeMark(label, azimuth)
        LineNode(start = placement.start, end = placement.end, materialInstance = mark)
        TextNode(
            text = label.text,
            fontSize = 44f,
            textColor = AndroidColor.WHITE,
            backgroundColor = 0xB3202430.toInt(),
            widthMeters = 0.48f,
            heightMeters = 0.11f,
            position = placement.text,
            cameraPositionProvider = cameraPosition,
        )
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
        MarkLabel(height * level, halfWidth, halfWidth * .85f + .05f, "${id.label} ${trim(measured)}")
    }
}

private fun trim(value: Double): String =
    if (value == value.toLong().toDouble()) "${value.toLong()}" else String.format(Locale.US, "%.1f", value)
