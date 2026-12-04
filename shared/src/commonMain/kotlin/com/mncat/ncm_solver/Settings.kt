package com.mncat.ncm_solver

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
            // 小屏/矮窗口时整页可滚动，两张卡片不会互相挤爆
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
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

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "主题色")
                        Text(
                            text = "主题色来源：系统壁纸",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // 当前色块：没有取到壁纸色时用默认紫
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(viewModel.wallpaperPrimary ?: MainPurple)
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (viewModel.wallpaperPrimary == null) "默认紫色" else "壁纸主色",
                                    fontSize = 15.sp
                                )
                                // 方便人工核对 provider 的取值；null 时不显示
                                viewModel.wallpaperPrimary?.let { color ->
                                    Text(
                                        text = color.toHexRgb(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                }
                                if (viewModel.wallpaperColorLoading) {
                                    // 取色是秒级以内的后台任务，这里只做轻量提示，不挡操作
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = "取色中…",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "启动、窗口重新获得焦点或点击下方按钮时会重新读取；歌曲封面不会影响主题色。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )

                        OutlinedButton(
                            onClick = { viewModel.refreshWallpaperColor() },
                            enabled = !viewModel.wallpaperColorLoading
                        ) {
                            Text("重新取色")
                        }
                    }
                }
            }
        }
    )
}

expect fun saveSettings(settings: Settings)
expect fun getSettings(): Settings

/** #RRGGBB（忽略 alpha），仅供设置页人工核对。 */
private fun Color.toHexRgb(): String {
    val rgb = toArgb() and 0xFFFFFF
    return "#" + rgb.toString(16).uppercase().padStart(6, '0')
}
