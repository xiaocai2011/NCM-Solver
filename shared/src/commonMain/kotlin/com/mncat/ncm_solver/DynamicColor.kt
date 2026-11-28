package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.math.pow

/** HSL 颜色：h∈[0,360)，s/l∈[0,1] */
data class Hsl(val h: Float, val s: Float, val l: Float)

/** RGB → HSL。 */
fun colorToHsl(color: Color): Hsl {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val l = (max + min) / 2f
    // 分母只在 delta==0（灰阶）时才可能为 0，此时 s 直接取 0
    val s = if (delta <= 0f) 0f else delta / (1f - kotlin.math.abs(2f * l - 1f)).coerceAtLeast(1e-6f)
    val h = when {
        delta <= 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f).let { if (it < 0f) it + 6f else it }
        max == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }
    return Hsl(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

/** HSL → RGB。 */
fun hslToColor(hsl: Hsl, alpha: Float = 1f): Color {
    val (h, s, l) = hsl
    if (s <= 0f) {
        val v = l.coerceIn(0f, 1f)
        return Color(v, v, v, alpha.coerceIn(0f, 1f))
    }
    val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
    val p = 2f * l - q
    val t = (((h % 360f) + 360f) % 360f) / 360f
    fun channel(offset: Float): Float {
        var v = t + offset
        if (v < 0f) v += 1f
        if (v > 1f) v -= 1f
        return when {
            v < 1f / 6f -> p + (q - p) * 6f * v
            v < 1f / 2f -> q
            v < 2f / 3f -> p + (q - p) * (2f / 3f - v) * 6f
            else -> p
        }
    }
    // 注意：channel 里已做 v = t + offset，这里只传纯偏移量，别把 t 再加进去
    return Color(channel(1f / 3f), channel(0f), channel(-1f / 3f), alpha.coerceIn(0f, 1f))
}

/**
 * 从像素采样里挑出"出现次数多且够鲜艳"的主色。
 * 近白/近黑/近灰的像素先剔除：封面的大片留白不应该把整个主题带成灰白。
 * 颜色按 RGB 每通道 4bit 量化分桶，得分 = 数量 × 饱和度²，兼顾出现频率与视觉冲击力。
 * 返回 null 表示没有合格像素（如纯灰/纯白封面），调用方回退默认主题色。
 */
fun dominantColorFromPixels(
    width: Int,
    height: Int,
    pixelAt: (x: Int, y: Int) -> Color
): Color? {
    if (width <= 0 || height <= 0) return null
    // value = [count, rSum, gSum, bSum]；桶最多 4096 个，开销可忽略
    val buckets = HashMap<Int, LongArray>()
    var valid = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            val c = pixelAt(x, y)
            if (c.alpha < 0.5f) continue
            val hsl = colorToHsl(c)
            if (hsl.l < 0.10f || hsl.l > 0.90f || hsl.s < 0.15f) continue
            val key = ((c.red * 15f).toInt() shl 8) or
                ((c.green * 15f).toInt() shl 4) or
                (c.blue * 15f).toInt()
            val bucket = buckets.getOrPut(key) { LongArray(4) }
            bucket[0] += 1
            bucket[1] += (c.red * 255f).toLong()
            bucket[2] += (c.green * 255f).toLong()
            bucket[3] += (c.blue * 255f).toLong()
            valid += 1
        }
    }
    if (valid == 0) return null
    var best: LongArray? = null
    var bestScore = -1.0
    for (bucket in buckets.values) {
        val count = bucket[0].toFloat()
        val r = (bucket[1] / count) / 255f
        val g = (bucket[2] / count) / 255f
        val b = (bucket[3] / count) / 255f
        val score = count * colorToHsl(Color(r, g, b)).s.toDouble().pow(2)
        if (score > bestScore) {
            bestScore = score
            best = bucket
        }
    }
    best ?: return null
    val count = best[0].toFloat()
    return Color(
        red = ((best[1] / count) / 255f).coerceIn(0f, 1f),
        green = ((best[2] / count) / 255f).coerceIn(0f, 1f),
        blue = ((best[3] / count) / 255f).coerceIn(0f, 1f),
        alpha = 1f
    )
}

/** 把封面缩略图交给取色器。缩略图本身就很小，直接全量采样即可。 */
fun ImageBitmap.extractDominantColor(): Color? {
    val pixels = toPixelMap()
    return dominantColorFromPixels(pixels.width, pixels.height) { x, y -> pixels[x, y] }
}
