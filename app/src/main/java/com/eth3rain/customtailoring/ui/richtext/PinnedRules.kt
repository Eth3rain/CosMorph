package com.eth3rain.customtailoring.ui.richtext

/** 置顶的图或视频最宽多宽（宽 ÷ 高）：比它更宽的横图不再往扁里压。 */
const val PINNED_WIDEST = 2.2f

/** 帖子页上置顶的图或视频最高多高（宽 ÷ 高）：9 : 16 的竖图、竖视频整个放得下。 */
const val PINNED_TALLEST = 9f / 16f

/** 发布页里的预览最高到正方形：格子不跟着竖图长到一屏那么高。 */
const val PREVIEW_TALLEST = 1f

/**
 * 置顶的图或视频按自己的宽高比定高度：铺满宽度，高度 = 宽度 ÷ 比例。比例夹在 [tallest] 和 [PINNED_WIDEST] 之间，
 * 夹住了就整个放进这块地方、空出来的边上是底色，不裁。[ratio] 是文件自己的宽高比，还不知道（或者读不出来）时按 16 : 9。
 */
fun pinnedRatio(ratio: Float?, tallest: Float = PINNED_TALLEST): Float =
    if (ratio == null || ratio <= 0f || ratio.isNaN()) 16f / 9f else ratio.coerceIn(tallest, PINNED_WIDEST)

/**
 * 视频放进比例不同的框里，不裁也不变形：纹理视图默认把画面拉满整个框（变形了），这里算出横、竖各缩到多少，把多出来的那一边缩回去。
 * [video] 是画面的宽高比，[box] 是框的宽高比；返回「横向缩放 to 纵向缩放」。
 */
fun letterbox(video: Float, box: Float): Pair<Float, Float> {
    if (video <= 0f || box <= 0f || video.isNaN() || box.isNaN()) return 1f to 1f
    // 画面比框宽：宽度正好，高度缩到按宽度等比；比框高就反过来
    return if (video > box) 1f to (box / video) else (video / box) to 1f
}

/**
 * 视频看的时候的宽高。手机相机竖着拍的视频，文件里存的画面是横的（[width] × [height]），靠转 [degrees] 度的标记转正：
 * 转 90 度或 270 度的宽高对调，其余不动。
 */
fun uprightSize(width: Int, height: Int, degrees: Int): Pair<Int, Int> =
    if (Math.floorMod(degrees, 360) % 180 == 90) height to width else width to height

/**
 * 取出来的一帧要不要替它转。取帧时有的系统已经按旋转标记转好了，有的没转：
 * 标记要转 90 度或 270 度，而这一帧的横竖（[frameWidth] × [frameHeight]）和文件里存的一样，就是没转。
 * 转 180 度的帧横竖不变，分不出来，当作已经转了。
 */
fun frameNeedsTurning(frameWidth: Int, frameHeight: Int, storedWidth: Int, storedHeight: Int, degrees: Int): Boolean {
    if (Math.floorMod(degrees, 360) % 180 != 90) return false
    if (frameWidth <= 0 || frameHeight <= 0 || storedWidth <= 0 || storedHeight <= 0) return false
    return (frameWidth >= frameHeight) == (storedWidth >= storedHeight)
}

/**
 * 封面最长的一边取多少像素。格子的宽度是 [edge]：横屏的视频（看的时候 [width] 不小于 [height]）宽度有 [edge] 就清楚了；
 * 竖屏的高度要按比例跟着涨，不然放到格子里会糊。夹在 64 和 [cap] 之间。尺寸不知道时用 [edge]。
 */
fun posterEdge(edge: Int, width: Int, height: Int, cap: Int): Int {
    val wanted = if (width > 0 && height > 0 && height > width) edge.toLong() * height / width else edge.toLong()
    return wanted.coerceIn(64, cap.toLong().coerceAtLeast(64)).toInt()
}
