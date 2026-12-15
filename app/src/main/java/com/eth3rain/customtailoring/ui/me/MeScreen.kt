package com.eth3rain.customtailoring.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.AccountState
import com.eth3rain.customtailoring.domain.CommunityQueries
import com.eth3rain.customtailoring.domain.CommunityUser
import com.eth3rain.customtailoring.domain.Post
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.Avatar
import com.eth3rain.customtailoring.ui.components.InfoChip
import com.eth3rain.customtailoring.ui.navigation.Routes
import com.eth3rain.customtailoring.util.Formats
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MeViewModel(container: AppContainer) : ViewModel() {
    val records = container.records.records
    val profile: StateFlow<UserProfile> = container.profile.profile
    val account: StateFlow<AccountState> = container.account.state

    /** 本人发布过的动态。 */
    val myPosts: StateFlow<List<Post>> = container.community.posts
        .map { list -> list.filter { it.authorId == CommunityUser.ME } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 关注了多少位社区作者，和「我的关注」页列出的一样。 */
    val followedCount: StateFlow<Int> = combine(container.community.users, container.community.following) { users, following ->
        CommunityQueries.followedUsers(users, following).size
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        viewModelScope.launch {
            container.records.ensureLoaded()
            container.profile.ensureLoaded()
            container.account.ensureLoaded()
            container.community.ensureLoaded()
        }
    }
}

/** 图标网格里的一格。 */
private class GridEntry(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

/**
 * 「我的」标签页，版式参考 bilibili 的「我的」页（2026-12-14 对着手机上的 bilibili 9.22.0 量的）：
 * 整页是一种平整的底色，不套卡片。从上到下是右上角的设置图标、头像和昵称（点整块进账户页）、
 * 「动态 / 记录 / 关注」三个数字，最后一排四格图标入口：个人资料、我的动态、我的记录、使用向导。
 * 颜色都用应用自己的粉紫主题。
 */
@Composable
fun MeScreen(onOpen: (String) -> Unit) {
    val vm: MeViewModel = appViewModel { MeViewModel(it) }
    val records by vm.records.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val myPosts by vm.myPosts.collectAsStateWithLifecycle()
    val followedCount by vm.followedCount.collectAsStateWithLifecycle()

    val entries = listOf(
        GridEntry(Icons.Outlined.AccountBox, "个人资料") { onOpen(Routes.PROFILE) },
        GridEntry(Icons.Outlined.Edit, "我的动态") { onOpen(Routes.MY_POSTS) },
        GridEntry(Icons.Outlined.Straighten, "我的记录") { onOpen(Routes.RECORDS) },
        GridEntry(Icons.Outlined.AutoAwesome, "使用向导") { onOpen(Routes.AGENT) },
    )

    // 底色一直铺到状态栏后面，状态栏那一条在这里留白
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "bar") {
                MeTopBar(onOpenSettings = { onOpen(Routes.SETTINGS) })
            }

            item(key = "user") {
                MeHeader(
                    nickname = profile.displayName,
                    avatarPath = profile.avatarPath,
                    accountLabel = account.label,
                    isCloud = account.isCloud,
                    summary = profile.summary(),
                    onClick = { onOpen(Routes.ACCOUNT) },
                )
            }

            item(key = "counts") {
                MeCounts(
                    posts = myPosts.size,
                    records = records.size,
                    following = followedCount,
                    onPosts = { onOpen(Routes.MY_POSTS) },
                    onRecords = { onOpen(Routes.RECORDS) },
                    onFollowing = { onOpen(Routes.FOLLOWING) },
                )
            }

            item(key = "entries") {
                EntryGrid(entries = entries, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}

/** 顶栏 48dp 高，左边空着，右边是设置图标（图标中心离屏幕右边缘约 24dp）。 */
@Composable
private fun MeTopBar(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(48.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenSettings) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = "设置",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** 头像 68dp，离左边 13dp；右边是昵称、账户标签和一行资料摘要；最右边一个箭头。点整块进账户页。 */
@Composable
private fun MeHeader(
    nickname: String,
    avatarPath: String?,
    accountLabel: String,
    isCloud: Boolean,
    summary: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = "查看账户", onClick = onClick)
            .padding(start = 13.dp, top = 18.dp, end = 7.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatarPath = avatarPath, name = nickname, modifier = Modifier.size(68.dp))
        Spacer(Modifier.width(17.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = nickname,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                InfoChip(
                    text = accountLabel,
                    containerColor = if (isCloud) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    contentColor = if (isCloud) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
        )
    }
}

/** 三个数字一行，各占三分之一，中间两道 22dp 高的细竖线。数字 18sp 粗体，下面的名字 14sp。 */
@Composable
private fun MeCounts(
    posts: Int,
    records: Int,
    following: Int,
    onPosts: () -> Unit,
    onRecords: () -> Unit,
    onFollowing: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CountCell(value = posts, label = "动态", onClick = onPosts, modifier = Modifier.weight(1f))
        CountDivider()
        CountCell(value = records, label = "记录", onClick = onRecords, modifier = Modifier.weight(1f))
        CountDivider()
        CountCell(value = following, label = "关注", onClick = onFollowing, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CountCell(
    value: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClickLabel = "查看$label", onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = Formats.count(value),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CountDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** 四格一排的图标入口：图标 28dp，离格子顶边 13dp；名字在下面。格子至少 67dp 高，字体放大时跟着长高。多于四格时换行，行间隔 4dp。 */
@Composable
private fun EntryGrid(
    entries: List<GridEntry>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        entries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { entry ->
                    EntryCell(entry = entry, modifier = Modifier.weight(1f))
                }
                // 最后一行没满四格时补上空位，让已有的格子保持四分之一宽
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun EntryCell(
    entry: GridEntry,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 67.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = entry.label, onClick = entry.onClick)
            .padding(top = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
