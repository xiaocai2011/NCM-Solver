package com.mncat.ncm_solver

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.font_kawaii
import org.jetbrains.compose.resources.Font
import kotlin.math.roundToInt

@Serializable
data class Settings(
    var threadCount: Int,
)

@Composable
fun Settings(
    viewModel: UiViewModel
) {
    val customTypography = Typography(
        bodyLarge = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = FontFamily(
                Font(
                    resource = Res.font.font_kawaii
                )
            )
        )
    )
    MaterialTheme (
        typography = customTypography
    ) {
        Scaffold(
            topBar = {
                TopBar(viewModel)
            },
            floatingActionButton = {
                if (viewModel.settingsIsUnsaved) {
                    FloatingActionButton(
                        onClick = {
                            saveSettings(
                                Settings(
                                    threadCount = viewModel.threadCount,
                                )
                            )
                            viewModel.page = Page.HOME
                        },
                        content = {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = "保存设置",
                            )
                        }
                    )
                }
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
                            // 2. 标题与输入框
                            Text(
                                text = "解码线程数",
                            )

                            Slider(
                                value = viewModel.threadCount.toFloat(),
                                onValueChange = { value ->
                                    viewModel.settingsIsUnsaved = true
                                    viewModel.threadCount = value.roundToInt()
                                },
                                valueRange = 1f..16f,
                                steps = 14
                            )

                            // 3. 下方的小字提醒
                            Text(
                                text = "设置过高可能导致应用崩溃，可按需设置",
                                color = Color.DarkGray,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        )
    }
}

expect fun saveSettings(settings: Settings)
expect fun getSettings(): Settings