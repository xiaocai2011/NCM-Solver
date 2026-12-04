package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.imageio.ImageIO

/** SPI_GETDESKWALLPAPER */
private const val SPI_GETDESKWALLPAPER = 0x0073

/** 采样后的最长边上限；4K 壁纸只解到约 128px，避免整图进内存。 */
private const val MAX_SAMPLE_EDGE = 128

/** 壁纸文件大小上限；超过 64MB 不读取。 */
internal const val MAX_WALLPAPER_FILE_BYTES = 64L * 1024 * 1024

/** 壁纸像素总数上限；读完 header、解码前判断。 */
internal const val MAX_WALLPAPER_PIXELS = 80_000_000L

/** 壁纸解码单飞，避免窗口反复失焦时并发 ImageIO 解码叠加。 */
private val wallpaperDecodeMutex = Mutex()

/** SystemParametersInfoW 的输出缓冲区长度（宽字符数）。 */
private const val WALLPAPER_PATH_CHARS = 4096

private interface User32 : Library {
    fun SystemParametersInfoW(uiAction: Int, uiParam: Int, pvParam: Pointer, fWinIni: Int): Boolean

    companion object {
        val INSTANCE: User32 by lazy { Native.load("user32", User32::class.java) }
    }
}

/** 一次壁纸采样结果，仅用于内部诊断与测试。 */
internal data class WallpaperSample(
    val path: String,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sampleWidth: Int,
    val sampleHeight: Int,
    val color: Color?,
)

/**
 * 按 Windows 的读取顺序找到当前壁纸文件：
 * SystemParametersInfoW → 注册表 → TranscodedWallpaper。
 * 只接受存在的普通文件；每一步失败都静默跳过。
 */
internal fun resolveWallpaperFile(): File? {
    runCatching { systemWallpaperPath() }.getOrNull()?.toWallpaperFile()?.let { return it }
    runCatching { registryWallpaperPath() }.getOrNull()?.toWallpaperFile()?.let { return it }
    runCatching { transcodedWallpaperPath() }.getOrNull()?.toWallpaperFile()?.let { return it }
    return null
}

/** 只接受本地绝对路径；拒绝 UNC、// 共享、\\.\ 设备路径和相对路径。 */
internal fun isSafeWallpaperPath(path: String): Boolean {
    val normalized = path.trim().trim('"').trim()
    if (normalized.isEmpty()) return false
    if (normalized.startsWith("\\") || normalized.startsWith("/")) return false
    if (normalized.startsWith("\\\\") || normalized.startsWith("//")) return false
    if (normalized.startsWith("\\\\.\\") || normalized.startsWith("//./")) return false
    return runCatching { File(normalized).isAbsolute }.getOrDefault(false)
}

internal fun isWallpaperFileSizeAllowed(bytes: Long): Boolean =
    bytes in 0..MAX_WALLPAPER_FILE_BYTES

internal fun isWallpaperPixelCountAllowed(width: Int, height: Int): Boolean =
    width > 0 && height > 0 && width.toLong() * height <= MAX_WALLPAPER_PIXELS

private fun String?.toWallpaperFile(): File? {
    val path = this?.trim()?.trim('"')?.trim() ?: return null
    if (!isSafeWallpaperPath(path)) return null
    return File(path).takeIf { it.isFile }
}

private fun systemWallpaperPath(): String? {
    val buffer = Memory(WALLPAPER_PATH_CHARS.toLong() * 2)
    buffer.clear()
    val ok = User32.INSTANCE.SystemParametersInfoW(
        SPI_GETDESKWALLPAPER,
        WALLPAPER_PATH_CHARS,
        buffer,
        0,
    )
    if (!ok) return null
    return buffer.getWideString(0).takeIf { it.isNotBlank() }
}

private fun registryWallpaperPath(): String? = runCatching {
    Advapi32Util.registryGetStringValue(
        WinReg.HKEY_CURRENT_USER,
        "Control Panel\\Desktop",
        "WallPaper",
    )
}.getOrNull()

private fun transcodedWallpaperPath(): String? {
    val appData = System.getenv("APPDATA") ?: return null
    val file = File(appData, "Microsoft\\Windows\\Themes\\TranscodedWallpaper")
    return if (file.isFile) file.absolutePath else null
}

/**
 * 只做降采样解码：先读图片头拿原始尺寸，再让 ImageReader 按步长抽样，
 * 最后在不超过 128px 的采样图上取主色。解码失败或壁纸无合格颜色时 color 为 null。
 */
internal fun sampleWallpaper(file: File, maxEdge: Int = MAX_SAMPLE_EDGE): WallpaperSample? {
    if (!file.isFile || maxEdge <= 0) return null
    if (!isWallpaperFileSizeAllowed(file.length())) return null
    return try {
        ImageIO.createImageInputStream(file)?.use { input ->
            val readers = ImageIO.getImageReaders(input)
            if (!readers.hasNext()) return null
            val reader = readers.next()
            try {
                reader.input = input
                val sourceWidth = reader.getWidth(0)
                val sourceHeight = reader.getHeight(0)
                if (!isWallpaperPixelCountAllowed(sourceWidth, sourceHeight)) return null
                val longestEdge = maxOf(sourceWidth, sourceHeight).toLong()
                val decodeStep = ((longestEdge + maxEdge - 1) / maxEdge).toInt().coerceAtLeast(1)
                val decodeParam = reader.defaultReadParam
                decodeParam.setSourceSubsampling(decodeStep, decodeStep, 0, 0)
                val image = reader.read(0, decodeParam) ?: return null

                // reader 理论上已按 decodeStep 抽样；这里再兜一层，防止某些插件忽略 subsampling。
                val pixelStep = (maxOf(image.width, image.height) + maxEdge - 1) / maxEdge
                val sampleWidth = (image.width + pixelStep - 1) / pixelStep
                val sampleHeight = (image.height + pixelStep - 1) / pixelStep
                val color = dominantColorFromPixels(sampleWidth, sampleHeight) { x, y ->
                    val px = (x * pixelStep).coerceAtMost(image.width - 1)
                    val py = (y * pixelStep).coerceAtMost(image.height - 1)
                    Color(image.getRGB(px, py))
                }
                WallpaperSample(
                    path = file.absolutePath,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    sampleWidth = sampleWidth,
                    sampleHeight = sampleHeight,
                    color = color,
                )
            } finally {
                reader.dispose()
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}

actual suspend fun extractWallpaperPrimaryColor(): Color? = withContext(Dispatchers.IO) {
    try {
        wallpaperDecodeMutex.withLock {
            resolveWallpaperFile()?.let { file -> sampleWallpaper(file)?.color }
                ?.asWallpaperSeedOrNull()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}
