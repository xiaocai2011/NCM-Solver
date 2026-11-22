package com.mncat.ncm_solver

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class Settings(
    var threadCount: Int,
)

@Composable
fun Settings(
    viewModel: UiViewModel
) {
    Scaffold(
        topBar = {
            TopBar(viewModel)
        },
        content = { innerPadding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "解码线程数",
                        )

                        Slider(
                            value = viewModel.threadCount.toFloat(),
                            onValueChange = { value ->
                                viewModel.threadCount = value.roundToInt()
                            },
                            // 拖动结束立即写盘，避免"改了没保存"或离开页面丢失设置
                            onValueChangeFinished = {
                                saveSettings(Settings(threadCount = viewModel.threadCount))
                            },
                            valueRange = 1f..16f,
                            steps = 14
                        )

                        // 下方的小字提醒
                        Text(
                            text = "设置过高可能导致应用崩溃，可按需设置（松手即自动保存）",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    )
}

expect fun saveSettings(settings: Settings)
expect fun getSettings(): Settings
