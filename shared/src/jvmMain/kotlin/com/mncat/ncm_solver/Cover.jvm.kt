package com.mncat.ncm_solver

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

actual fun ByteArray.decodeCoverBitmap(maxSizePx: Int): ImageBitmap? {
    if (isEmpty()) return null
    // Skia 的 makeFromEncoded 在数据损坏时会抛异常
    val fullSize = try {
        Image.makeFromEncoded(this).toComposeImageBitmap()
    } catch (_: Exception) {
        return null
    }
    return if (maxOf(fullSize.width, fullSize.height) > maxSizePx) {
        fullSize.downscaleTo(maxSizePx)
    } else {
        fullSize
    }
}
