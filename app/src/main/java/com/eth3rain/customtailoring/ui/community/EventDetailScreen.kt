package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.CommunityEvent
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.LocalImage
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EventDetailViewModel(
    container: AppContainer,
    private val eventId: String,
) : ViewModel() {
    private val community = container.community

    val event: StateFlow<CommunityEvent?> = community.events
        .map { list -> list.firstOrNull { it.id == eventId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _missing = MutableStateFlow(false)

    /** 这场活动已经不在列表里了（结束了，或者被取消）。 */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    init {
        viewModelScope.launch {
            community.ensureLoaded()
            _missing.value = community.events.value.none { it.id == eventId }
        }
    }
}

/**
 * 活动详情，整屏的一页（参考 B 站会员购的活动页）：顶上是整幅海报，返回键浮在图上；
 * 下面压着一块圆角的面板，写类型、名称、想去的人数、时间、场馆和标签，再往下是活动介绍；
 * 最底下固定一个按钮。活动只是演示内容，只展示，没有报名。
 */
@Composable
fun EventDetailScreen(eventId: String, onBack: () -> Unit) {
    val vm: EventDetailViewModel = appViewModel(key = "event/$eventId") { EventDetailViewModel(it, eventId) }
    val event by vm.event.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when {
            // 还没读到数据
            event == null && !missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.Storefront,
                    title = "活动不存在",
                    subtitle = "它可能已经结束，或者被主办方取消了",
                    actionLabel = "返回",
                    onAction = onBack,
                )
            }

            else -> event?.let { EventPage(it) }
        }
        // 返回键浮在最上面，图还没加载出来时也在
        FloatingBackButton(
            onBack = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 8.dp, top = 4.dp)
                .align(Alignment.TopStart),
        )
    }
    // 顶部是深色的图，状态栏的图标要用浅色的
    LightStatusBarIcons()
}

@Composable
private fun EventPage(event: CommunityEvent) {
    val sheet = MaterialTheme.colorScheme.surfaceContainerLow
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            EventHero(event)
            // 信息面板压在海报的下沿上
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-20).dp)
                    .background(sheet, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .padding(start = 16.dp, top = 18.dp, end = 16.dp, bottom = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = event.kind.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = onBrandColor(),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .brandSurface()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "${Formats.count(event.going)} 人想去",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(event.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(16.dp))
                DetailLine(Icons.Outlined.CalendarMonth, Formats.eventDates(event.startAt, event.endAt))
                Spacer(Modifier.height(12.dp))
                DetailLine(
                    Icons.Outlined.Place,
                    event.venue.ifBlank { event.city },
                    // 场馆的名字里已经带着城市时不再重复写一遍
                    if (event.city.isNotBlank() && event.venue.isNotBlank() && event.city !in event.venue) event.city else null,
                )
                if (event.tags.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    EventTags(event.tags)
                }
            }
            // 分节的间隔
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(sheet)
                    .padding(start = 16.dp, top = 18.dp, end = 16.dp, bottom = 20.dp),
            ) {
                Text("活动介绍", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = event.summary.ifBlank { "主办方还没有写介绍。" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "这是演示活动，只用来展示界面，不提供报名。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 给底下的按钮留出位置
            Spacer(Modifier.height(110.dp))
        }
        // 底下固定的按钮。活动只是演示内容，按钮是灰的，点了没有反应
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(sheet)
                .navigationBarsPadding()
                .padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 10.dp),
        ) {
            Button(
                onClick = {},
                enabled = false,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("演示活动 · 不提供报名", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/**
 * 顶上的整幅图：有海报的活动用海报的场景图和人物图，人物站在右边；其余的活动用封面。
 * 顶上压暗一条，状态栏的图标和返回键才看得清。
 */
@Composable
private fun EventHero(event: CommunityEvent) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        LocalImage(path = event.bannerPath ?: event.coverPath, contentDescription = "活动海报", modifier = Modifier.fillMaxSize())
        if (event.bannerFigurePath != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxHeight()
                    .aspectRatio(3f / 4f),
            ) {
                LocalImage(path = event.bannerFigurePath, contentDescription = null, modifier = Modifier.fillMaxSize())
                // 人物图左缘的一道阴影，和左边的背景接上
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(28.dp)
                        .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent)),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent)),
        )
    }
}

/** 详情里的一行信息：图标，后面是主要文字，可以再带一行小字。 */
@Composable
private fun DetailLine(icon: ImageVector, text: String, note: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) {
                Spacer(Modifier.height(2.dp))
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
