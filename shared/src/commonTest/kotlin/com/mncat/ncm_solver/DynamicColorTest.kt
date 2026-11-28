package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DynamicColorTest {

    @Test
    fun `HSL 换算往返无损`() {
        val samples = listOf(
            Color(0xFF9575CD), // 默认主题紫
            Color(0xFFE53935), // 红
            Color(0xFF43A047), // 绿
            Color(0xFF1565C0), // 蓝
            Color(0xFFFDD835), // 黄
            Color(0xFF000000), // 黑
            Color(0xFFFFFFFF), // 白
        )
        for (c in samples) {
            val back = hslToColor(colorToHsl(c))
            assertEquals(c.red, back.red, 0.01f, "red 不一致: $c")
            assertEquals(c.green, back.green, 0.01f, "green 不一致: $c")
            assertEquals(c.blue, back.blue, 0.01f, "blue 不一致: $c")
        }
    }

    @Test
    fun `主色提取优先选大片鲜艳色`() {
        // 大片蓝 + 左上角一个红点：应选蓝而不是被孤立的噪声带偏
        val color = dominantColorFromPixels(16, 16) { x, y ->
            if (x == 0 && y == 0) Color(0xFFE53935) else Color(0xFF1976D2)
        }
        assertNotNull(color)
        assertTrue(abs(color.blue - 0xD2 / 255f) < 0.08f, "应提取到蓝色主色: $color")
        assertTrue(abs(color.red - 0x19 / 255f) < 0.08f, "应提取到蓝色主色: $color")
    }

    @Test
    fun `主色提取忽略纯白背景`() {
        // 白底中央一个紫色圆：应选紫色
        val color = dominantColorFromPixels(16, 16) { x, y ->
            val dx = x - 8
            val dy = y - 8
            if (dx * dx + dy * dy <= 9) Color(0xFF7B1FA2) else Color.White
        }
        assertNotNull(color)
        assertTrue(color.green < 0.5f, "应提取到紫色而不是白底: $color")
        assertTrue(color.blue > color.green, "应提取到紫色而不是白底: $color")
    }

    @Test
    fun `纯灰与纯白封面提取不出主色`() {
        assertNull(dominantColorFromPixels(8, 8) { _, _ -> Color(0xFF808080) })
        assertNull(dominantColorFromPixels(8, 8) { _, _ -> Color.White })
        assertNull(dominantColorFromPixels(8, 8) { _, _ -> Color.Black })
    }

    @Test
    fun `空尺寸直接返回 null`() {
        assertNull(dominantColorFromPixels(0, 0) { _, _ -> Color.Red })
    }
}
