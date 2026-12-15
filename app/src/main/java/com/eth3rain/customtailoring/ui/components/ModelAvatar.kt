package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.ui.theme.brandSurface
import com.eth3rain.customtailoring.ui.theme.onBrandColor
import java.io.File

/**
 * 大模型在对话里的头像：设置里选了图片就用图片；没选过（或者那张图已经不在了）就是一个涂鸦风的人台，站在粉紫渐变的圆上。
 * 用了图片时外面加一圈细白边，放在顶栏的渐变上也能和背景分开。
 */
@Composable
fun ModelAvatar(
    avatarPath: String?,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val context = LocalContext.current
    // 选过的图片被删掉时退回默认的头像
    val picture = remember(avatarPath) { avatarPath?.let(::File)?.takeIf { it.isFile } }
    Box(
        modifier
            .size(size)
            .let { if (picture != null) it.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape) else it }
            .clip(CircleShape)
            .brandSurface(),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(picture).build(),
                contentDescription = "模型头像",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                Doodles.dressForm,
                contentDescription = null,
                tint = onBrandColor(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size * 0.14f),
            )
        }
    }
}
