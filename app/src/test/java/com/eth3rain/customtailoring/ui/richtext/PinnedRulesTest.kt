package com.eth3rain.customtailoring.ui.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 置顶的图和视频按自己的比例定高度，不裁、不变形。 */
class PinnedRulesTest {

    @Test
    fun `a picture between the limits keeps its own ratio and one outside is fitted inside`() {
        // 横图、方图、竖图、正好 9 : 16 的：都是自己的比例
        assertEquals(16f / 9f, pinnedRatio(16f / 9f), 0f)
        assertEquals(1f, pinnedRatio(1f), 0f)
        assertEquals(3f / 4f, pinnedRatio(3f / 4f), 0f)
        assertEquals(9f / 16f, pinnedRatio(9f / 16f), 0f)
        // 更宽的横图、更长的竖图（长截图）：夹在范围里，整个放得下、不裁
        assertEquals(PINNED_WIDEST, pinnedRatio(4f), 0f)
        assertEquals(PINNED_TALLEST, pinnedRatio(1f / 5f), 0f)
        // 比例还不知道、或者读不出来：按 16 : 9
        assertEquals(16f / 9f, pinnedRatio(null), 0f)
        assertEquals(16f / 9f, pinnedRatio(0f), 0f)
        assertEquals(16f / 9f, pinnedRatio(Float.NaN), 0f)

        // 发布页里的预览最高到正方形：横图还是自己的比例，竖图（比正方形还高）夹成正方形那么高
        assertEquals(16f / 9f, pinnedRatio(16f / 9f, PREVIEW_TALLEST), 0f)
        assertEquals(PREVIEW_TALLEST, pinnedRatio(3f / 4f, PREVIEW_TALLEST), 0f)
        assertEquals(PREVIEW_TALLEST, pinnedRatio(9f / 16f, PREVIEW_TALLEST), 0f)
    }

    @Test
    fun `the height follows the width and the ratio`() {
        // 铺满 1080 像素宽：16 : 9 的高 607.5，9 : 16 的高 1920
        assertEquals(607.5f, 1080f / pinnedRatio(16f / 9f), 0.01f)
        assertEquals(1920f, 1080f / pinnedRatio(9f / 16f), 0.01f)
        // 发布页里 9 : 16 的竖图预览是正方形那么高
        assertEquals(1080f, 1080f / pinnedRatio(9f / 16f, PREVIEW_TALLEST), 0.01f)
    }

    @Test
    fun `a video in a box of another ratio is squeezed back so that the whole picture shows undistorted`() {
        fun shown(boxWide: Float, boxTall: Float, video: Float): Pair<Float, Float> {
            val (wide, tall) = letterbox(video, boxWide / boxTall)
            return (boxWide * wide) to (boxTall * tall)
        }
        listOf(3f, 16f / 9f, 1f, 9f / 16f).forEach { video ->
            listOf(1080f to 608f, 1080f to 1080f, 1080f to 1920f).forEach { (boxWide, boxTall) ->
                val (wide, tall) = shown(boxWide, boxTall, video)
                // 不变形：看到的还是画面自己的比例
                assertEquals("ratio for video $video in ${boxWide}x$boxTall", video, wide / tall, 1e-3f)
                // 整个画面都在框里，并且有一边正好贴着框
                assertTrue(wide <= boxWide + 0.01f && tall <= boxTall + 0.01f)
                assertTrue(wide > boxWide - 0.01f || tall > boxTall - 0.01f)
            }
        }
        // 比例一样：什么都不缩
        assertEquals(1f to 1f, letterbox(16f / 9f, 16f / 9f))
        // 读不出来：不动
        assertEquals(1f to 1f, letterbox(0f, 1f))
        assertEquals(1f to 1f, letterbox(1f, Float.NaN))
    }

    @Test
    fun `a video shot upright is tall once its rotation marker is applied`() {
        // 手机相机竖着拍的视频：存的画面是横的，标记要转 90 度或 270 度，看的时候宽高对调
        assertEquals(1080 to 1920, uprightSize(1920, 1080, 90))
        assertEquals(1080 to 1920, uprightSize(1920, 1080, 270))
        // 不用转、或者转 180 度的宽高不变
        assertEquals(1920 to 1080, uprightSize(1920, 1080, 0))
        assertEquals(1920 to 1080, uprightSize(1920, 1080, 180))
        assertEquals(1080 to 1920, uprightSize(1080, 1920, 0))
        // 负的角度、超过一圈的也算得出同一个结果
        assertEquals(1080 to 1920, uprightSize(1920, 1080, -90))
        assertEquals(1080 to 1920, uprightSize(1920, 1080, 450))
        assertEquals(1920 to 1080, uprightSize(1920, 1080, 540))
    }

    @Test
    fun `a frame is turned by us only when the system that extracted it did not`() {
        // 存的是 1920 x 1080、要转 90 度：取出来的帧还是横的，就是系统没转
        assertTrue(frameNeedsTurning(640, 360, 1920, 1080, 90))
        assertTrue(frameNeedsTurning(640, 360, 1920, 1080, 270))
        // 取出来的已经是竖的了：系统转过了，不能再转
        assertTrue(!frameNeedsTurning(360, 640, 1920, 1080, 90))
        // 不用转的、转 180 度的分不出来，都不转
        assertTrue(!frameNeedsTurning(640, 360, 1920, 1080, 0))
        assertTrue(!frameNeedsTurning(640, 360, 1920, 1080, 180))
        // 尺寸不知道时不转
        assertTrue(!frameNeedsTurning(640, 360, 0, 0, 90))
        assertTrue(!frameNeedsTurning(0, 0, 1920, 1080, 90))
    }

    @Test
    fun `the poster of a tall video is as tall as the box needs and never huge`() {
        // 横屏的视频：宽度就是格子的宽度
        assertEquals(1080, posterEdge(1080, 1920, 1080, 2160))
        // 竖屏的 9 : 16：高度跟到格子的高度（1080 x 1920 的格子）
        assertEquals(1920, posterEdge(1080, 1080, 1920, 2160))
        // 更长的视频：最多到上限，不跟着涨
        assertEquals(2160, posterEdge(1080, 720, 2400, 2160))
        // 尺寸不知道：按横屏算
        assertEquals(1080, posterEdge(1080, 0, 0, 2160))
        // 格子很小的时候也不小于 64
        assertEquals(64, posterEdge(10, 1920, 1080, 2160))
    }
}
