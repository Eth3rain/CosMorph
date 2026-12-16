package com.eth3rain.customtailoring.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.eth3rain.customtailoring.R

enum class MascotPose(val drawable: Int) {
    WAVE(R.drawable.mascot_wave),
    MEASURE(R.drawable.mascot_measure),
    TRYON(R.drawable.mascot_tryon),
    PATTERN(R.drawable.mascot_pattern),
    AVATAR(R.drawable.mascot_avatar),
    BOOK(R.drawable.mascot_book),
    CHEER(R.drawable.mascot_cheer),
}

@Composable
internal fun Mascot(pose: MascotPose, size: Dp) {
    Image(
        painter = painterResource(pose.drawable),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}
