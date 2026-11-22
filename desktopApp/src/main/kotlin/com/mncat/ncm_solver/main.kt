package com.mncat.ncm_solver

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.vinceglb.filekit.PlatformFile
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.app_icon
import org.jetbrains.compose.resources.painterResource
import java.io.File
import java.net.URI

fun main() {
    // 必须在任何 JNA / FileKit 类加载之前设置，否则不生效
    System.setProperty("jna.nosys", "true")

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "NCM Solver",
            icon = painterResource(Res.drawable.app_icon),
        ) {
            val viewModel = remember { UiViewModel() }
            // 支持从资源管理器直接把 .ncm 文件拖进窗口解码
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dragAndDropTarget(
                        shouldStartDragAndDrop = { event -> event.isNcmFileDrag() },
                        target = object : DragAndDropTarget {
                            override fun onDrop(event: DragAndDropEvent): Boolean {
                                val files = event.droppedNcmFiles()
                                if (files.isEmpty()) return false
                                viewModel.decodeFiles(files)
                                return true
                            }
                        }
                    )
            ) {
                App(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun DragAndDropEvent.isNcmFileDrag(): Boolean {
    return runCatching { dragData() }.getOrNull() is DragData.FilesList
}

@OptIn(ExperimentalComposeUiApi::class)
private fun DragAndDropEvent.droppedNcmFiles(): List<PlatformFile> {
    val dragData = runCatching { dragData() }.getOrNull() ?: return emptyList()
    if (dragData !is DragData.FilesList) return emptyList()

    // readFiles() 返回 file:// URI 形式的路径
    val droppedFiles = runCatching { dragData.readFiles() }.getOrDefault(emptyList())
    return droppedFiles
        .mapNotNull { uri -> runCatching { File(URI(uri)) }.getOrNull() }
        .filter { it.extension.equals("ncm", ignoreCase = true) }
        .map { PlatformFile(it.absolutePath) }
}
