package com.mncat.ncm_solver

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "NCM Solver",
    ) {
        App()
    }
}