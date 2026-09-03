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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * 🌟 跨端通用的 ByteArray 转 ImageBitmap 扩展方法
 */
fun ByteArray.toImageBitmap(): ImageBitmap {
    return this.decodeToImageBitmap()
}

@Composable
fun Cover(
    coverBytes: ByteArray?,
    modifier: Modifier = Modifier
) {
    // 使用 Skia 引擎解码，双端（Android / Desktop）完全通用！
    val imageBitmap = remember(coverBytes) {
        if (coverBytes != null && coverBytes.isNotEmpty()) {
            runCatching { coverBytes.toImageBitmap() }.getOrNull()
        } else {
            null
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = "封面",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(64.dp)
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