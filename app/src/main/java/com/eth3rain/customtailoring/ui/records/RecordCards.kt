package com.eth3rain.customtailoring.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.flowPattern
import com.eth3rain.customtailoring.domain.holdsGarment
import com.eth3rain.customtailoring.ui.components.CardAction
import com.eth3rain.customtailoring.ui.components.CardMenu
import com.eth3rain.customtailoring.ui.components.PageTabs
import com.eth3rain.customtailoring.ui.components.PhotoThumb
import com.eth3rain.customtailoring.ui.components.displayName
import com.eth3rain.customtailoring.ui.components.isFinished
import com.eth3rain.customtailoring.ui.components.sourceSummary
import com.eth3rain.customtailoring.ui.components.statusLabel
import com.eth3rain.customtailoring.ui.theme.OnPrimaryContainerLight
import com.eth3rain.customtailoring.ui.theme.OnSecondaryContainerLight
import com.eth3rain.customtailoring.ui.theme.OnTertiaryContainerLight
import com.eth3rain.customtailoring.ui.theme.OnSurfaceVariantLight
import com.eth3rain.customtailoring.ui.theme.Motion
import com.eth3rain.customtailoring.ui.theme.pressScale
import com.eth3rain.customtailoring.util.Formats
import java.io.File

/**
 * 记录属于哪一类：决定封面左上角的标签，以及没有图时封面的渐变和图标（用户 2026-12-14 选的，有图时见 [coverPicture]）。
 * 拆开之前的旧记录没有模块，按它存了什么归到版型或体型；什么都没有的叫「记录」。
 */
enum class RecordKind(val label: String) {
    BODY("体型"),
    PATTERN("版型"),
    TRYON("试穿"),
    PLAIN("记录"),
}

internal fun TailoringRecord.coverKind(): RecordKind = when (module) {
    FlowModule.MEASURE -> RecordKind.BODY
    FlowModule.PATTERN -> RecordKind.PATTERN
    FlowModule.TRYON -> RecordKind.TRYON
    null -> when {
        holdsGarment() -> RecordKind.PATTERN
        hasMeasurements -> RecordKind.BODY
        else -> RecordKind.PLAIN
    }
}

/** 封面上的图怎么摆：量体照片从头开始裁成正方形（才看得到人）；参考图居中裁；勾勒图整张放进来，不切掉画的线。 */
internal enum class CoverFit { PHOTO, PICTURE, SKETCH }

/** 记录卡片的封面图，和它该怎么摆。 */
internal class CoverPicture(
    val path: String,
    val fit: CoverFit,
)

/**
 * 记录卡片的封面用哪张图（用户 2026-12-14 定的：先用户选的图或自己勾勒的图，都没有才用渐变底加图标）。
 * 量体记录和体型先用量体时选的照片；制版、试穿记录先用衣服的图——版型上记下的参考图或勾勒图，还没出版型时是对话里发的那张——没有才用量体照片。
 * 勾勒图整张放（[CoverFit.SKETCH]）：版型上记的按来源认，对话里发的按文件名认（应用存勾勒图时文件名固定带 sketch_ 前缀，见 [PhotoStore.isSketch]）。
 * 一张图都没有时是空。
 */
internal fun TailoringRecord.coverPicture(): CoverPicture? {
    val photos = photoPaths.map { CoverPicture(it, CoverFit.PHOTO) }
    val spec = flowPattern()?.spec
    val garment = spec?.referencePhotoPaths.orEmpty().map {
        CoverPicture(it, if (spec?.source == PatternSource.SKETCH || PhotoStore.isSketch(it)) CoverFit.SKETCH else CoverFit.PICTURE)
    } + flow?.messages.orEmpty().filter { it.role == FlowRole.USER }.flatMap { it.imagePaths }.map {
        CoverPicture(it, if (PhotoStore.isSketch(it)) CoverFit.SKETCH else CoverFit.PICTURE)
    }
    return when (coverKind()) {
        RecordKind.BODY, RecordKind.PLAIN -> (photos + garment).firstOrNull()
        else -> (garment + photos).firstOrNull()
    }
}

/** 这条记录是不是做完了：做完了的状态用主题色写，没做完的用灰色。拆开之前的旧记录没有模块，按状态文字认。 */
internal fun TailoringRecord.isDone(): Boolean =
    isFinished() || (module == null && statusLabel().let { it == "已完成" || it == "已制版" || it == "已量体" })

/** 分类下面那一行的计数：全部时是「N 条记录」，其余按类的叫法。 */
internal fun recordCountLabel(filter: FlowModule?, count: Int): String = when (filter) {
    null -> "$count 条记录"
    FlowModule.MEASURE -> "$count 个体型"
    FlowModule.PATTERN -> "$count 个版型"
    FlowModule.TRYON -> "$count 条试穿"
}

/** 空状态和封面上的图标。 */
internal fun RecordKind.icon(): ImageVector = when (this) {
    RecordKind.BODY -> Icons.Outlined.Straighten
    RecordKind.PATTERN -> Icons.Outlined.ContentCut
    RecordKind.TRYON -> Icons.Outlined.ViewInAr
    RecordKind.PLAIN -> Icons.Outlined.History
}

private val TABS: List<Pair<FlowModule?, String>> = listOf(
    null to "全部",
    FlowModule.MEASURE to "体型",
    FlowModule.PATTERN to "版型",
    FlowModule.TRYON to "试穿",
)

/** 「我的记录」的分类标签：全部 / 体型 / 版型 / 试穿。样子见 [PageTabs]。 */
@Composable
internal fun RecordTabs(selected: FlowModule?, onSelect: (FlowModule?) -> Unit) {
    PageTabs(tabs = TABS, selected = selected, onSelect = onSelect)
}

/** 封面的淡色渐变：体型是玫粉到紫，版型是蓝紫到紫，试穿是玫粉到蓝紫；「记录」是两种灰色。 */
@Composable
private fun RecordKind.coverBrush(): Brush {
    val scheme = MaterialTheme.colorScheme
    val colors = when (this) {
        RecordKind.BODY -> listOf(scheme.secondaryContainer, scheme.primaryContainer)
        RecordKind.PATTERN -> listOf(scheme.tertiaryContainer, scheme.primaryContainer)
        RecordKind.TRYON -> listOf(scheme.secondaryContainer, scheme.tertiaryContainer)
        RecordKind.PLAIN -> listOf(scheme.surfaceContainerHigh, scheme.surfaceContainer)
    }
    return Brush.linearGradient(colors)
}

/** 封面中间的图标用的颜色（暗色主题下封面深、图标浅），取渐变其中一头的「上面写字的颜色」。 */
@Composable
private fun RecordKind.coverInk(): Color = when (this) {
    RecordKind.BODY -> MaterialTheme.colorScheme.onSecondaryContainer
    RecordKind.PATTERN -> MaterialTheme.colorScheme.onTertiaryContainer
    RecordKind.TRYON -> MaterialTheme.colorScheme.onPrimaryContainer
    RecordKind.PLAIN -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** 封面左上角类别标签上的字。标签底是白的，所以暗色主题下也用深色：取亮色主题里各容器色上面的字色。 */
private fun RecordKind.chipInk(): Color = when (this) {
    RecordKind.BODY -> OnSecondaryContainerLight
    RecordKind.PATTERN -> OnTertiaryContainerLight
    RecordKind.TRYON -> OnPrimaryContainerLight
    RecordKind.PLAIN -> OnSurfaceVariantLight
}

/**
 * 「我的记录」里的一条记录，两列卡片里的一张。封面（见 [coverPicture]）有图时是那张图，怎么摆见 [CoverFit]；
 * 没有图、或者图文件读不出来时是渐变底加图标。封面左上角写着类别，封面不是量体照片而记录里又有照片时，右下角带一张小缩略图；
 * 下面是名称、一句话摘要、进度和时间。封面右上角的「⋯」里是删除。卡片的样子和社区信息流的卡片是一套。
 * 点卡片是 [onOpen]（进详情页）。
 */
@Composable
internal fun RecordCard(
    record: TailoringRecord,
    now: Long,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val kind = record.coverKind()
    val ink = kind.coverInk()
    val summary = record.sourceSummary()

    Column(
        modifier
            .fillMaxWidth()
            .pressScale(source, Motion.CARD_PRESSED)
            .shadow(1.dp, shape)
            .clip(shape)
            .background(scheme.surfaceContainerLow)
            .clickable(interactionSource = source, onClick = onOpen),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        ) {
            // 渐变底和图标一直画在最下面：没有图、或者图读不出来时看到的就是它
            Box(Modifier.fillMaxSize().background(kind.coverBrush()))
            Icon(
                imageVector = kind.icon(),
                contentDescription = null,
                tint = ink,
                modifier = Modifier
                    .size(56.dp)
                    .align(Alignment.Center),
            )
            val cover = record.coverPicture()
            if (cover != null) {
                CoverImage(cover = cover, modifier = Modifier.fillMaxSize())
            }
            Text(
                text = kind.label,
                style = MaterialTheme.typography.labelSmall,
                color = kind.chipInk(),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            // 封面不是量体照片、记录里又有照片时，右下角留一张小的
            record.photoPaths.firstOrNull()?.takeIf { it != cover?.path }?.let { path ->
                PhotoThumb(
                    path = path,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(44.dp),
                )
            }
            CardMenu(listOf(CardAction("删除记录", Icons.Outlined.DeleteOutline, onDelete)))
        }

        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)) {
            Text(
                text = record.displayName(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            // 做完了的用主题色，没做完的用灰色，一眼看得出哪些还差着
            Text(
                text = record.statusLabel(),
                style = MaterialTheme.typography.labelMedium,
                color = if (record.isDone()) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = Formats.relativeTime(record.updatedAt, now),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * 封面上的那张图，铺满正方形的封面，怎么裁见 [CoverFit]。
 * 读不出来时（文件已经不在了）自己退掉，露出下面的渐变底和图标。
 */
@Composable
private fun CoverImage(cover: CoverPicture, modifier: Modifier = Modifier) {
    var failed by remember(cover.path) { mutableStateOf(false) }
    if (failed) return
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(File(cover.path)).build(),
        contentDescription = when (cover.fit) {
            CoverFit.PHOTO -> "量体照片"
            CoverFit.SKETCH -> "我的勾勒"
            CoverFit.PICTURE -> "衣服的参考图"
        },
        modifier = modifier,
        contentScale = if (cover.fit == CoverFit.SKETCH) ContentScale.Fit else ContentScale.Crop,
        alignment = if (cover.fit == CoverFit.PHOTO) Alignment.TopCenter else Alignment.Center,
        onError = { failed = true },
    )
}
