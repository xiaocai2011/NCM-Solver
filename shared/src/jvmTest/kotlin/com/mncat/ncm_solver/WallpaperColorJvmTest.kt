package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WallpaperColorJvmTest {

    @Test
    fun `合成壁纸按最长边降采样并取到主色`() {
        withTempDir { dir ->
            val file = File(dir, "synthetic.png")
            writeImage(file, 512, 256) { x, _ ->
                if (x < 384) 0xFF1976D2.toInt() else 0xFFFFFFFF.toInt()
            }

            val sample = assertNotNull(sampleWallpaper(file))
            assertEquals(512, sample.sourceWidth)
            assertEquals(256, sample.sourceHeight)
            assertEquals(128, sample.sampleWidth)
            assertEquals(64, sample.sampleHeight)
            assertEquals(128, max(sample.sampleWidth, sample.sampleHeight))

            val color = assertNotNull(sample.color)
            assertTrue(color.blue > color.red, "应提取到蓝色主色: $color")
            assertTrue(color.blue > color.green, "应提取到蓝色主色: $color")
        }
    }

    @Test
    fun `纯灰壁纸没有合格种子色`() {
        withTempDir { dir ->
            val file = File(dir, "gray.png")
            writeImage(file, 64, 64) { _, _ -> 0xFF808080.toInt() }

            val sample = assertNotNull(sampleWallpaper(file))
            assertEquals(64, sample.sampleWidth)
            assertEquals(64, sample.sampleHeight)
            assertNull(sample.color, "灰阶壁纸应返回 null 颜色")
        }
    }

    @Test
    fun `不存在或损坏的壁纸文件返回 null`() {
        withTempDir { dir ->
            assertNull(sampleWallpaper(File(dir, "missing.png")))

            val broken = File(dir, "broken.png")
            broken.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            assertNull(sampleWallpaper(broken))
        }
    }

    @Test
    fun `UNC 设备与相对路径被拒绝`() {
        val absolute = File(System.getProperty("user.home"), "wall.png").absolutePath
        assertTrue(isSafeWallpaperPath(absolute))
        assertTrue(isSafeWallpaperPath("\"$absolute\""))

        assertFalse(isSafeWallpaperPath("\\\\server\\share\\wall.png"))
        assertFalse(isSafeWallpaperPath("//server/share/wall.png"))
        assertFalse(isSafeWallpaperPath("\\\\.\\C:\\wall.png"))
        assertFalse(isSafeWallpaperPath("//./C:/wall.png"))
        assertFalse(isSafeWallpaperPath("relative\\wall.png"))
        assertFalse(isSafeWallpaperPath("..\\wall.png"))
        assertFalse(isSafeWallpaperPath("\\wall.png"))
        assertFalse(isSafeWallpaperPath("/wall.png"))
        assertFalse(isSafeWallpaperPath("C:wall.png"))
        assertFalse(isSafeWallpaperPath(""))
    }

    @Test
    fun `文件大小与像素上限判定`() {
        assertTrue(isWallpaperFileSizeAllowed(0))
        assertTrue(isWallpaperFileSizeAllowed(MAX_WALLPAPER_FILE_BYTES))
        assertFalse(isWallpaperFileSizeAllowed(MAX_WALLPAPER_FILE_BYTES + 1))
        assertFalse(isWallpaperFileSizeAllowed(-1))

        assertTrue(isWallpaperPixelCountAllowed(8000, 10000))
        assertFalse(isWallpaperPixelCountAllowed(8000, 10001))
        assertFalse(isWallpaperPixelCountAllowed(0, 100))
        assertFalse(isWallpaperPixelCountAllowed(-1, 100))
    }

    @Test
    fun `超过 64MB 的壁纸文件不解码`() {
        withTempDir { dir ->
            val file = File(dir, "oversized.png")
            RandomAccessFile(file, "rw").use { it.setLength(MAX_WALLPAPER_FILE_BYTES + 1) }
            assertNull(sampleWallpaper(file))
        }
    }

    @Test
    fun `真实系统壁纸取色并打印诊断`() = runBlocking {
        val file = resolveWallpaperFile()
        println("[wallpaper] path=${file?.name ?: "(none)"}")
        if (file == null) {
            println("[wallpaper] 未解析到系统壁纸，无法验证真实取色")
            return@runBlocking
        }

        val decodeStart = System.nanoTime()
        val sample = sampleWallpaper(file)
        val decodeMs = (System.nanoTime() - decodeStart) / 1_000_000
        println(
            "[wallpaper] source=${sample?.sourceWidth}x${sample?.sourceHeight} " +
                "sample=${sample?.sampleWidth}x${sample?.sampleHeight} " +
                "color=${sample?.color?.toHex() ?: "null"} decode=${decodeMs}ms"
        )

        val providerStart = System.nanoTime()
        val actual = extractWallpaperPrimaryColor()
        val providerMs = (System.nanoTime() - providerStart) / 1_000_000
        println("[wallpaper] provider=${actual?.toHex() ?: "null"} elapsed=${providerMs}ms")

        if (sample?.color != null) {
            assertEquals(sample.color, actual, "provider 与直接采样的颜色应一致")
        } else {
            assertNull(actual, "采样不到合格颜色时 provider 应返回 null")
        }
        actual?.let { assertTrue(HEX_PATTERN.matches(it.toHex()), "hex 格式应可读: ${it.toHex()}") }
        Unit
    }

    private fun Color.toHex(): String = "#%08X".format(toArgb())

    private fun writeImage(file: File, width: Int, height: Int, argb: (Int, Int) -> Int) {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) {
            for (x in 0 until width) {
                image.setRGB(x, y, argb(x, y))
            }
        }
        assertTrue(ImageIO.write(image, "png", file), "测试图片写入失败: ${file.name}")
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("ncm-wallpaper-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private companion object {
        val HEX_PATTERN = Regex("^#[0-9A-F]{8}$")
    }
}
