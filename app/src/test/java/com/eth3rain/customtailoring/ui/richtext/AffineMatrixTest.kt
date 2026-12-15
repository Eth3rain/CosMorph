package com.eth3rain.customtailoring.ui.richtext

import androidx.compose.ui.geometry.Offset
import com.eth3rain.customtailoring.markdown.Affine
import org.junit.Assert.assertEquals
import org.junit.Test

/** 我的仿射变换交给 Compose 的矩阵之后，点还落在原来的地方（2026-12-14 第一版写错了行列，公式里的笔画全跑没影了）。 */
class AffineMatrixTest {

    @Test
    fun `our affine becomes a compose matrix that moves points the same way`() {
        val affine = Affine(2f, 0.5f, 0.25f, 3f, 10f, 20f)
        val matrix = affine.toMatrix()

        for ((x, y) in listOf(0f to 0f, 1f to 1f, 5f to -2f, 1000f to 800f)) {
            val expected = Offset(affine.x(x, y), affine.y(x, y))
            assertEquals("x for ($x, $y)", expected.x, matrix.map(Offset(x, y)).x, 1e-3f)
            assertEquals("y for ($x, $y)", expected.y, matrix.map(Offset(x, y)).y, 1e-3f)
        }
    }
}
