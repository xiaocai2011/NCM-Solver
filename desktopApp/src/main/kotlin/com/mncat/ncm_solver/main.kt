package com.mncat.ncm_solver

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.app_icon
import org.jetbrains.compose.resources.painterResource

fun main() {
    // 必须在任何 JNA / FileKit 类加载之前设置，否则不生效
    System.setProperty("jna.nosys", "true")

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "NCM Solver",
            icon = painterResource(Res.drawable.app_icon),
        ) {
            App(UiViewModel())
        }
    }
}
