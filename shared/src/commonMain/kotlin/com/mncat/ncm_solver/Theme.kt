package com.mncat.ncm_solver

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.font_kawaii
import org.jetbrains.compose.resources.Font

val MainPurple = Color(0xFF9575CD) // Deep Purple 300

// 暗色下用更亮的紫做主色；onPrimary 保持默认的深色，浅紫底上依然可读
private val LightColors = lightColorScheme(primary = MainPurple)
private val DarkColors = darkColorScheme(primary = Color(0xFFB39DDB)) // Deep Purple 200

/** 统一的主题入口：跟随系统暗色模式 + 全局手写体排版，页面内不要再包 MaterialTheme */
@Composable
fun NcmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = Typography(
            bodyLarge = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily(Font(
                    resource = Res.font.font_kawaii
                ))
            )
        ),
        content = content
    )
}
