package com.eth3rain.customtailoring.ui.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.eth3rain.customtailoring.domain.BodyMeasurements
import com.eth3rain.customtailoring.domain.FlowArtifacts
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.render3d.BodyProfile
import com.eth3rain.customtailoring.render3d.BodyProfiles
import com.eth3rain.customtailoring.render3d.GarmentShape
import com.eth3rain.customtailoring.render3d.GarmentShapes
import com.eth3rain.customtailoring.render3d.SomaScene
import com.eth3rain.customtailoring.render3d.SomaSize
import com.eth3rain.customtailoring.render3d.SomaStyle
import com.eth3rain.customtailoring.render3d.TryOnScene
import com.eth3rain.customtailoring.render3d.ViewPreset
import kotlin.math.min

/** 试穿卡里的模型：人体、穿在外面的衣服，以及这件衣服的尺寸（制版数据不合常理、算不出来时是 null）。 */
private data class TryOnFigure(val body: BodyProfile, val garment: GarmentShape?, val measures: GarmentMeasures?, val soma: SomaSize?)

/** 按制版数据摆出试穿的模型。制版数据不合常理时画不出衣服，就只放人体。 */
private fun tryOnFigure(pattern: FlowPattern, body: BodyMeasurements, sex: Sex): TryOnFigure {
    val profile = BodyProfiles.from(body, sex)
    val measures = runCatching { GarmentMeasures(pattern, body, sex) }.getOrNull()
    val garment = measures?.let { runCatching { GarmentShapes.from(profile, it) }.getOrNull() }
    return TryOnFigure(profile, garment, measures, if (body.fromHumanet) SomaSize.from(body, sex) else null)
}

/**
 * 三维试穿卡：用户穿着这件衣服的三维模型，可以转动、缩放。
 * 衣服按制版数据画（[GarmentShapes]），在对话里改了袖长、衣长、袖型、领型、版型或颜色，它跟着更新。
 * 试穿模块不摆制版数据卡，这件衣服的几个尺寸列在模型下面：点一枚就打开滚轮调（见 [WheelSheet](com.eth3rain.customtailoring.ui.components.WheelSheet)），和直接说话是一回事。
 * 版型是后端直接给的时（[FlowPattern.artifacts]）没有对应的模型，改为显示后端的渲染图，见 [TryOnRenders]。
 */
@Composable
internal fun TryOnCard(pattern: FlowPattern, body: BodyMeasurements, context: CardContext) {
    pattern.artifacts?.takeIf { it.tryOnFront != null }?.let {
        TryOnRenders(pattern, it)
        return
    }
    val sex = context.profile.sex.takeIf { it != Sex.UNSPECIFIED } ?: Sex.MALE
    val figure = remember(pattern, body, sex) { tryOnFigure(pattern, body, sex) }
    var zoomed by remember { mutableStateOf(false) }
    val tunable = if (body.fromHumanet) null else tunable(pattern, context)

    DataCard(padding = 8.dp) {
        Text("三维试穿", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            // 卡片里不切换视角，所以不重新对相机（viewNonce 一直是 0）
            TryOnView(pattern, figure, ViewPreset.FRONT, viewNonce = 0, viewDistance = CARD_VIEW_DISTANCE, modifier = Modifier.fillMaxSize())
            RotateHint(Modifier.align(Alignment.BottomStart).padding(8.dp))
            IconButton(
                onClick = { zoomed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(40.dp),
            ) {
                Icon(Icons.Outlined.Fullscreen, contentDescription = "放大查看三维试穿")
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.padding(horizontal = 8.dp)) {
            GarmentHeadline(pattern)
            DesignAdjustments(pattern, measures = figure.measures, onTune = tunable)
            Spacer(Modifier.height(8.dp))
            Text(
                if (body.fromHumanet) {
                    "固定西装规格，使用本次量体的 SOMA 人体。拖动可旋转，双指可缩放。"
                } else if (tunable != null) {
                    "点上面的数字可以用滚轮调；直接说也行，比如「${pattern.exampleEdit()}」「换个颜色」，模型会跟着更新。"
                } else {
                    "想改哪里直接说，比如「${pattern.exampleEdit()}」「换个颜色」，模型会跟着更新。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (zoomed) {
        TryOnDialog(pattern, figure, onDismiss = { zoomed = false })
    }
}

@Composable
private fun TryOnView(
    pattern: FlowPattern,
    figure: TryOnFigure,
    preset: ViewPreset,
    viewNonce: Int,
    viewDistance: Float,
    modifier: Modifier = Modifier,
) {
    if (figure.soma != null) {
        val style = remember(figure) { SomaStyle.from(requireNotNull(figure.measures)) }
        SomaScene(figure.soma, style, preset = preset, viewNonce = viewNonce, viewDistance = viewDistance, modifier = modifier)
        return
    }
    TryOnScene(
        body = figure.body,
        garment = figure.garment,
        colorArgb = pattern.spec.colorArgb,
        preset = preset,
        viewNonce = viewNonce,
        viewDistance = viewDistance,
        modifier = modifier,
    )
}

/** 渲染图的两个面。 */
private enum class TryOnSide(val label: String) {
    FRONT("正面"),
    BACK("背面"),
}

private fun TryOnSide.image(artifacts: FlowArtifacts): String? = if (this == TryOnSide.FRONT) artifacts.tryOnFront else artifacts.tryOnBack

/** 后端渲染的试穿图：正面、背面各一张，可以放大。图是样例那一份，不随量体数据变化。 */
@Composable
internal fun TryOnRenders(pattern: FlowPattern, artifacts: FlowArtifacts, title: String = "试穿效果") {
    var side by remember { mutableStateOf(TryOnSide.FRONT) }
    var zoomed by remember { mutableStateOf(false) }

    DataCard(padding = 8.dp) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            RenderImage(side.image(artifacts), Modifier.fillMaxSize())
            IconButton(
                onClick = { zoomed = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(40.dp),
            ) {
                Icon(Icons.Outlined.Fullscreen, contentDescription = "放大查看试穿效果")
            }
        }
        Spacer(Modifier.height(8.dp))
        SideChips(side, onPick = { side = it })
        Spacer(Modifier.height(8.dp))
        Column(Modifier.padding(horizontal = 8.dp)) {
            GarmentHeadline(pattern)
            Spacer(Modifier.height(8.dp))
            Text(
                artifacts.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (zoomed) {
        RenderDialog(title, artifacts, side, onPick = { side = it }, onDismiss = { zoomed = false })
    }
}

@Composable
private fun SideChips(side: TryOnSide, onPick: (TryOnSide) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TryOnSide.entries.forEach { item ->
            FilterChip(
                selected = side == item,
                onClick = { onPick(item) },
                label = { Text(item.label) },
            )
        }
    }
}

@Composable
private fun RenderImage(model: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = model,
        contentDescription = "后端渲染的试穿效果",
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

/** 全屏看渲染图：双指缩放、拖动，双击在放大和还原之间切换，正面和背面可以切换。 */
@Composable
private fun RenderDialog(title: String, artifacts: FlowArtifacts, side: TryOnSide, onPick: (TryOnSide) -> Unit, onDismiss: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // 图是方的，按盒子短边放满；拖动范围限制在放大后多出来的那一部分里
    fun clamp(next: Offset, scale: Float, boxWidth: Float, boxHeight: Float): Offset {
        val limit = (scale - 1f) * min(boxWidth, boxHeight) / 2f
        return Offset(next.x.coerceIn(-limit, limit), next.y.coerceIn(-limit, limit))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DialogSystemBars()
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        // 换一面就从头开始，不在放大的状态下切图
                        .pointerInput(side) {
                            detectTransformGestures { _, pan, gesture, _ ->
                                val next = (zoom * gesture).coerceIn(1f, 5f)
                                offset = clamp(offset + pan, next, size.width.toFloat(), size.height.toFloat())
                                zoom = next
                            }
                        }
                        .pointerInput(side) {
                            detectTapGestures(onDoubleTap = { tap ->
                                val target = if (zoom > 1.5f) 1f else 2.5f
                                val boxWidth = size.width.toFloat()
                                val boxHeight = size.height.toFloat()
                                // 以点到的位置为中心放大
                                val toward = Offset(boxWidth / 2f - tap.x, boxHeight / 2f - tap.y) * (target - 1f)
                                zoom = target
                                offset = clamp(toward - offset, target, boxWidth, boxHeight)
                            })
                        },
                ) {
                    RenderImage(
                        side.image(artifacts),
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                }
                SideChips(side, onPick, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Text(
                    "双指或双击缩放 · ${artifacts.note}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** 全屏看三维试穿：模型更大，可以切换正面 / 侧面 / 背面，下面是这件衣服的款式和尺寸。 */
@Composable
private fun TryOnDialog(pattern: FlowPattern, figure: TryOnFigure, onDismiss: () -> Unit) {
    var preset by remember { mutableStateOf(ViewPreset.FRONT) }
    // 换一个视角就重新对一次相机
    var viewNonce by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DialogSystemBars()
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("三维试穿", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }
                }
                Box(
                    Modifier
                        .weight(1.3f)
                        .fillMaxWidth(),
                ) {
                    TryOnView(pattern, figure, preset, viewNonce, FULL_VIEW_DISTANCE, Modifier.fillMaxSize())
                    RotateHint(Modifier.align(Alignment.BottomStart).padding(12.dp))
                }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ViewPreset.entries.forEach { item ->
                        FilterChip(
                            selected = preset == item,
                            onClick = {
                                preset = item
                                viewNonce++
                            },
                            label = { Text(item.label) },
                        )
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                ) {
                    GarmentHeadline(pattern)
                    DesignAdjustments(pattern)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "在对话里说想怎么改，比如「${pattern.exampleEdit()}」「换个颜色」，模型会跟着更新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
