package com.mncat.ncm_solver

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val COVER_SIZE = 64.dp

/** 缩略图按显示尺寸的 2 倍采样：最终只做约 2x 缩小，各种密度下都不会出现锯齿。 */
private const val COVER_OVERSAMPLE = 2

/**
 * 解码封面到缩略图。
 * 直接把 1000+ px 的原图交给 GPU 缩到 64dp，在缺少 mipmap 的平台上会产生明显锯齿；
 * 这里先按目标尺寸降采样再交给 Image 绘制。
 */
expect fun ByteArray.decodeCoverBitmap(maxSizePx: Int): ImageBitmap?

/** 逐级减半缩放（类似 mipmap），每次最多缩小一半，避免大比例采样产生锯齿。 */
fun ImageBitmap.downscaleTo(maxSizePx: Int): ImageBitmap {
    if (maxSizePx <= 0) return this
    var current = this
    while (maxOf(current.width, current.height) / 2 >= maxSizePx) {
        current = current.scaled(current.width / 2, current.height / 2)
    }
    val maxSide = maxOf(current.width, current.height)
    if (maxSide > maxSizePx) {
        val scale = maxSizePx.toFloat() / maxSide
        current = current.scaled(
            (current.width * scale).roundToInt().coerceAtLeast(1),
            (current.height * scale).roundToInt().coerceAtLeast(1)
        )
    }
    return current
}

private fun ImageBitmap.scaled(width: Int, height: Int): ImageBitmap {
    val result = ImageBitmap(width, height)
    Canvas(result).drawImageRect(
        image = this,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(this.width, this.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(width, height),
        paint = Paint().apply { filterQuality = FilterQuality.High }
    )
    return result
}

@Composable
fun Cover(
    coverBytes: ByteArray?,
    modifier: Modifier = Modifier
) {
    val targetPx = with(LocalDensity.current) {
        (COVER_SIZE * COVER_OVERSAMPLE).roundToPx()
    }

    // 在后台线程解码，避免列表滚动时在主线程做图片解码
    val imageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = coverBytes,
        key2 = targetPx
    ) {
        value = if (coverBytes == null || coverBytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { coverBytes.decodeCoverBitmap(targetPx) }.getOrNull()
            }
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap!!,
            contentDescription = "封面",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = modifier
                .size(COVER_SIZE)
                .clip(RoundedCornerShape(8.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(COVER_SIZE)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFFEEEEEE)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color.Gray,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
