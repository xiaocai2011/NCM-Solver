package com.mncat.ncm_solver

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 桌面端自绘窗口顶栏的挂载点：
 * - dragArea：包装整条顶栏，负责拖动窗口移动、双击最大化/还原；
 * - trailingButtons：顶栏右侧的最小化/最大化/关闭按钮；
 * - roundedWindow：窗口本体是透明+圆角（顶栏据此把上侧两角裁圆）；
 * - maximized：是否处于最大化（顶栏据此去掉全部圆角，贴边铺满）。
 * Android 等没有桌面窗口概念的平台使用 [None]，顶栏布局与原先完全一致。
 */
class WindowChrome(
    val roundedWindow: Boolean,
    val maximized: Boolean,
    val dragArea: @Composable (content: @Composable () -> Unit) -> Unit,
    val trailingButtons: @Composable () -> Unit,
) {
    companion object {
        /** 桌面端圆角窗口的四角半径，顶栏与根容器共用，保证两处对齐 */
        val WindowRadius: Dp = 16.dp

        val None = WindowChrome(
            roundedWindow = false,
            maximized = false,
            dragArea = { content -> content() },
            trailingButtons = {},
        )
    }
}

val LocalWindowChrome = staticCompositionLocalOf { WindowChrome.None }
