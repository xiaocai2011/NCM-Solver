package com.mncat.ncm_solver

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher

@Composable
fun App(
    viewModel: UiViewModel = viewModel()
) {
    NcmTheme(viewModel.wallpaperPrimary) {
        when (viewModel.page) {
            Page.HOME -> Home(viewModel)
            Page.SETTINGS -> Settings(viewModel)
        }
        // 解码进行中弹出模态进度窗（文字+进度条），完成后自动消失
        if (viewModel.isLoading) {
            DecodeProgressDialog(
                loaded = viewModel.loaded,
                all = viewModel.all,
                progress = viewModel.decodeProgress
            )
        }
    }
}

@Composable
fun Home(
    viewModel: UiViewModel
) {
    val selectedCount = viewModel.songs.count { it.isSelected }
    // 待保存的单曲。用状态保存并消费一次，避免列表里残留旧数据导致保存错文件
    var pendingSong by remember { mutableStateOf<SongUiState?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 保存结果提示
    LaunchedEffect(viewModel.saveMessage) {
        viewModel.saveMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSaveMessage()
        }
    }

    val filePickerLauncher = rememberFilePickerLauncher(
        mode = FileKitMode.Multiple(),
        type = FileKitType.File(extension = "ncm"),
        onResult = { files ->
            // 用户取消选择时 files 为 null，此时不能清空已有列表
            if (!files.isNullOrEmpty()) {
                viewModel.decodeFiles(files)
            }
        }
    )

    val fileSaver = rememberFileSaverLauncher(
        dialogSettings = FileKitDialogSettings.createDefault(),
        onResult = { file ->
            val song = pendingSong
            pendingSong = null
            if (file != null && song != null) {
                viewModel.saveSingle(song, file)
            }
        }
    )

    val dictionaryPicker = rememberDirectoryPickerLauncher(
        dialogSettings = FileKitDialogSettings.createDefault(),
        onResult = { directory ->
            if (directory != null) {
                viewModel.saveSelected(directory)
            }
        }
    )

    Scaffold(
        topBar = {
            Column {
                TopBar(viewModel)
                // 解码/保存等耗时任务的进度条，无任务时不占空间
                WorkProgressBar(viewModel)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // 右下角悬浮按钮（仅在未选择任何歌曲时显示）
        floatingActionButton = {
            if (viewModel.isSaving) {
                FloatingActionButton(
                    onClick = {},
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                }
            } else if (selectedCount == 0) {
                FloatingActionButton(
                    onClick = {
                        // 解码进行中再选一批会先取消上一批（decodeJob.cancel），不会并发跑两批
                        filePickerLauncher.launch()
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "选择 NCM 文件"
                    )
                }
            } else {
                FloatingActionButton(
                    onClick = {
                        dictionaryPicker.launch()
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = "批量保存"
                    )
                }
            }
        }
    ) { innerPadding ->
        // 中间主体内容区域（占用 innerPadding）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (viewModel.songs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = if (viewModel.isLoading) "${viewModel.loaded}/${viewModel.all}解码中，请稍候" else "暂无歌曲",
                        fontSize = 22.sp,
                        textAlign = TextAlign.Center,
                        color = Color.Gray
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)
                ) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(400.dp)) {
                        // key 用歌曲唯一 ID，增删/滚动时复用更稳
                        items(
                            count = viewModel.songs.size,
                            key = { index -> viewModel.songs[index].id }
                        ) { index ->
                            val song = viewModel.songs[index]
                            SongCard(
                                coverBytes = song.coverBytes,
                                title = song.title,
                                artist = song.artist,
                                audioFmt = song.format,
                                sizeStr = song.sizeStr,
                                isSelected = song.isSelected,
                                onToggleSelect = { viewModel.toggleSelect(song.id) },
                                onDelete = { viewModel.removeSong(song.id) },
                                onSave = {
                                    pendingSong = song
                                    fileSaver.launch(
                                        suggestedName = "${song.artist} - ${song.title}",
                                        defaultExtension = song.format,
                                        allowedExtensions = setOf(song.format)
                                    )
                                },
                                modifier = Modifier.padding(8.dp, 8.dp)
                            )
                        }
                    }
                }
            }

            // 解码失败的文件列表弹窗
            if (viewModel.failedFiles.isNotEmpty()) {
                FailedFilesDialog(
                    failedFiles = viewModel.failedFiles,
                    onDismiss = { viewModel.failedFiles = emptyList() }
                )
            }
        }
    }
}

@Composable
private fun FailedFilesDialog(
    failedFiles: List<String>,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        content = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .padding(16.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.align(Alignment.CenterHorizontally).size(40.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "以下 ${failedFiles.size} 个文件无法解码",
                        modifier = Modifier.padding(vertical = 8.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 16.sp
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(280.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(failedFiles) { name ->
                            Text(
                                text = name,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("知道了")
                    }
                }
            }
        }
    )
}
