package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 壁纸取色的共享逻辑测试：全部使用合成像素，不依赖机器壁纸。
 * 平台差异（JNA/ImageIO、WallpaperManager）由各自的平台测试覆盖。
 */
class WallpaperSeedTest {

    @Test
    fun `128px 采样图里大片鲜艳色胜出`() {
        // 左侧 3/4 橙色，右侧 1/4 白底：模拟壁纸里的大色块 + 高光
        val color = dominantColorFromPixels(128, 128) { x, _ ->
            if (x < 96) Color(0xFFF4511E) else Color.White
        }
        assertNotNull(color)
        assertTrue(abs(color.red - 0xF4 / 255f) < 0.08f, "应提取到橙色: $color")
        assertTrue(color.red > color.blue, "应提取到暖色: $color")
    }

    @Test
    fun `壁纸采样里的灰阶不会产生种子色`() {
        // 从左到右 0 → 255 的灰阶渐变，饱和度始终为 0
        val color = dominantColorFromPixels(128, 128) { x, _ ->
            val v = x / 127f
            Color(v, v, v)
        }
        assertNull(color)
    }

    @Test
    fun `透明像素不参与壁纸取色`() {
        val color = dominantColorFromPixels(32, 32) { _, _ ->
            Color(0xFFF4511E).copy(alpha = 0.2f)
        }
        assertNull(color)
    }

    @Test
    fun `低饱和壁纸色被共享过滤`() {
        assertNull(Color(0xFF9A8F86).asWallpaperSeedOrNull())
        assertNull(Color(0xFF808080).asWallpaperSeedOrNull())
        assertNotNull(Color(0xFF1976D2).asWallpaperSeedOrNull())
    }
}
