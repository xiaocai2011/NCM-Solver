package com.mncat.ncm_solver

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 顶栏下方的耗时任务进度条，只覆盖保存类任务：
 * 批量保存（按首计数）、单曲保存（不定进度）。
 * 解码进度已改为独立弹窗，不再走这里。无任务时不渲染、不占空间。
 */
@Composable
fun WorkProgressBar(
    viewModel: UiViewModel
) {
    when {
        viewModel.isSaving -> {
            val fraction = if (viewModel.saveTotal > 0) {
                (viewModel.savedCount.toFloat() / viewModel.saveTotal).coerceIn(0f, 1f)
            } else {
                null
            }
            ProgressStrip(
                text = "保存中 ${viewModel.savedCount}/${viewModel.saveTotal}",
                progress = fraction
            )
        }
        viewModel.savingSongTitle != null -> {
            // 单曲只有写标签+复制两步，不定进度条比假刻度更诚实
            ProgressStrip(
                text = "正在保存：${viewModel.savingSongTitle}",
                progress = null
            )
        }
    }
}

@Composable
private fun ProgressStrip(
    text: String,
    progress: Float?
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val indicatorModifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
            val color = MaterialTheme.colorScheme.primary
            val trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = indicatorModifier,
                    color = color,
                    trackColor = trackColor,
                )
            } else {
                LinearProgressIndicator(
                    modifier = indicatorModifier,
                    color = color,
                    trackColor = trackColor,
                )
            }
            Text(
                text = text,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
