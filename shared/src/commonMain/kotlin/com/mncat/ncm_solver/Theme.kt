package com.mncat.ncm_solver

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.font_kawaii
import org.jetbrains.compose.resources.Font

val MainPurple = Color(0xFF9575CD) // Deep Purple 300

/**
 * 计算当前生效的配色：遵循莫奈（Material You）取色原则，
 * 用种子色走 HCT 色调调色板派生整套亮/暗方案（TonalSpot 风格）。
 * 种子色只来自系统壁纸主色；读不到壁纸或主色太灰时回退默认紫。
 * 桌面端原生窗口也读这份结果保持同步。
 */
@Composable
fun ncmColorScheme(wallpaperPrimary: Color?): ColorScheme {
    val dark = isSystemInDarkTheme()
    val seed = wallpaperPrimary?.takeIf { colorToHsl(it).s >= 0.12f } ?: MainPurple
    return dynamicColorScheme(
        seedColor = seed,
        isDark = dark,
        style = PaletteStyle.TonalSpot,
    )
}

/** 统一的主题入口：跟随系统暗色模式 + 全局手写体排版，页面内不要再包 MaterialTheme */
@Composable
fun NcmTheme(
    wallpaperPrimary: Color? = null,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ncmColorScheme(wallpaperPrimary),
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
