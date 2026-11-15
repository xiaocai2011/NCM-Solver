package com.mncat.ncm_solver

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

actual fun ByteArray.decodeCoverBitmap(maxSizePx: Int): ImageBitmap? {
    if (isEmpty()) return null

    // 先只读尺寸，用 inSampleSize 在解码阶段就大幅缩小，避免把原图完整解码进内存
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(this, 0, size, bounds)
    val srcWidth = bounds.outWidth
    val srcHeight = bounds.outHeight
    if (srcWidth <= 0 || srcHeight <= 0) return null

    var sampleSize = 1
    while (maxOf(srcWidth, srcHeight) / (sampleSize * 2) >= maxSizePx) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(this, 0, size, options) ?: return null

    val scale = maxSizePx.toFloat() / maxOf(decoded.width, decoded.height)
    val bitmap = if (scale < 1f) {
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).roundToInt().coerceAtLeast(1),
            (decoded.height * scale).roundToInt().coerceAtLeast(1),
            true
        )
        if (scaled !== decoded) decoded.recycle()
        scaled
    } else {
        decoded
    }
    return bitmap.asImageBitmap()
}
