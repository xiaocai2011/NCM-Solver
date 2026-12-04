package com.mncat.ncm_solver

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 采样后的最长边上限；只画小图，不整图进 Compose 像素表。 */
private const val MAX_SAMPLE_EDGE = 128

actual suspend fun extractWallpaperPrimaryColor(): Color? = withContext(Dispatchers.IO) {
    try {
        val context = FileKit.context
        val manager = WallpaperManager.getInstance(context)

        // Android 13+ 无权限时 getDrawable 可能返回系统默认壁纸，优先用系统主色；
        // 主色拿不到就返回 null，不再回退到 drawable。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return@withContext fallbackWallpaperColor(manager)?.asWallpaperSeedOrNull()
        }

        val bitmap = try {
            readWallpaperBitmap(manager)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Throwable) {
            null
        }

        if (bitmap != null) {
            // 读到了图：灰阶/纯色时 extractDominantColor 返回 null，此时不回退，
            // 否则系统主色可能把灰阶壁纸重新带出颜色。
            return@withContext try {
                sampleBitmap(bitmap)?.asWallpaperSeedOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                fallbackWallpaperColor(manager)?.asWallpaperSeedOrNull()
            }
        }

        // <33 读图失败（无权限、OOM、无壁纸）才走 API 27+ 的系统主色兜底。
        fallbackWallpaperColor(manager)?.asWallpaperSeedOrNull()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}

private fun readWallpaperBitmap(manager: WallpaperManager): Bitmap? =
    manager.getDrawable(WallpaperManager.FLAG_SYSTEM)?.let(::drawableToBitmap)

/** 直接在 ≤128px 的 ARGB_8888 画布上绘制，不先创建全尺寸副本。 */
private fun drawableToBitmap(drawable: Drawable): Bitmap? {
    // WallpaperManager 返回的通常是 BitmapDrawable；intrinsic 尺寸缺失时退回位图尺寸。
    val width = drawable.intrinsicWidth.takeIf { it > 0 }
        ?: (drawable as? BitmapDrawable)?.bitmap?.width
        ?: return null
    val height = drawable.intrinsicHeight.takeIf { it > 0 }
        ?: (drawable as? BitmapDrawable)?.bitmap?.height
        ?: return null
    val (targetWidth, targetHeight) = targetSize(width, height)
    val out = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val source = (drawable as? BitmapDrawable)?.bitmap
    if (source != null) {
        canvas.drawBitmap(
            source,
            null,
            Rect(0, 0, targetWidth, targetHeight),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
    } else {
        drawable.setBounds(0, 0, targetWidth, targetHeight)
        drawable.draw(canvas)
    }
    return out
}

/** drawableToBitmap 已直接画到 ≤128px 的 ARGB_8888，这里不再复制整图。 */
private fun sampleBitmap(source: Bitmap): Color? =
    try {
        source.asImageBitmap().extractDominantColor()
    } finally {
        source.recycle()
    }

private fun targetSize(width: Int, height: Int): Pair<Int, Int> {
    val longest = maxOf(width, height)
    if (longest <= MAX_SAMPLE_EDGE) return width to height
    val scale = MAX_SAMPLE_EDGE.toFloat() / longest
    return maxOf(1, (width * scale).roundToInt()) to
        maxOf(1, (height * scale).roundToInt())
}

private fun fallbackWallpaperColor(manager: WallpaperManager): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return try {
        val colors = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: return null
        // 新 SDK 的 getPrimaryColor() 返回 android.graphics.Color 对象，
        // 旧版本仍是 @ColorInt int。反射调用可同时兼容两种运行时，避免新版 stub 绑死描述符。
        val primary = colors.javaClass.getMethod("getPrimaryColor").invoke(colors) ?: return null
        val argb = when (primary) {
            is Int -> primary
            is Long -> primary.toInt()
            else -> primary.javaClass.getMethod("toArgb").invoke(primary) as? Int
        } ?: return null
        Color(argb)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}
