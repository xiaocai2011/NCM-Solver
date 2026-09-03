package com.mncat.ncm_solver

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import kotlinx.coroutines.*
import ncm_solver.shared.generated.resources.Res
import ncm_solver.shared.generated.resources.font_kawaii
import org.jetbrains.compose.resources.Font

val MainPurple = Color(0xFF9575CD) // Deep Purple 300

@Composable
fun App(
    viewModel: UiViewModel = viewModel()
) {
    if (viewModel.page == Page.HOME) {
        Home(viewModel)
    } else if (viewModel.page == Page.SETTINGS) {
        Settings(viewModel)
    }
}

@Composable
fun Home(
    viewModel: UiViewModel
) {
    val customTypography = Typography(
        bodyLarge = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = FontFamily(Font(
                resource = Res.font.font_kawaii
            ))
        )
    )
    MaterialTheme (
        typography = customTypography
    ) {
        var showDialog by remember { mutableStateOf(false) }
        val selectedCount = viewModel.songs.count { it.isSelected }
        val scope = rememberCoroutineScope()
        val pendingSong = remember { mutableListOf<SongUiState>() }
        val filePickerLauncher = rememberFilePickerLauncher(
            mode = FileKitMode.Multiple(),
            type = FileKitType.File(extension = "ncm"),
            onResult = {
                files ->
                viewModel.songs.clear()
                if (!files.isNullOrEmpty()) {
                    viewModel.isLoading = true
                    viewModel.loaded = 0
                    viewModel.all = files.size
                    scope.launch {
                        val results = files.chunked(viewModel.threadCount).flatMap { chunk ->
                            chunk.map { file ->
                                async(Dispatchers.IO) {
                                    val inputStream = file.toInputStream()
                                    var result: NcmResult? = null
                                    if (inputStream != null) {
                                        result = Core.dumpWithCover(inputStream, viewModel.loaded)
//                                        val result = Core.dumpWithCover(file.readBytes())
                                        viewModel.loaded += 1
                                    }
                                    result
                                }
                            }.awaitAll()
                        }
                        for (result in results) {
                            viewModel.songs.add(
                                if (result != null) {
                                    SongUiState(
                                        id = result.metaData.musicId,
                                        title = result.metaData.musicName,
                                        artist = artistsToString(result.metaData.artist),
                                        format = result.audioFormat,
                                        sizeStr = showSize(result.audioData.length()),
                                        audioTempFile = result.audioData,
                                        coverBytes = result.coverData
                                    )
                                } else {
                                    showDialog = true
                                    continue
                                }
                            )
                        }
                        viewModel.isLoading = false
                    }
                }
            }
        )
        
        val fileSaver = rememberFileSaverLauncher(
            dialogSettings = FileKitDialogSettings.createDefault(),
            onResult = {
                file ->
                file?.let {
                    copyFile(
                        src = pendingSong[0].audioTempFile,
                        dst = it
                    )
                }
            }
        )

        val dictionaryPicker = rememberDirectoryPickerLauncher(
            dialogSettings = FileKitDialogSettings.createDefault(),
            onResult = { directory ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        viewModel.songs.forEach { songUiState ->
                            if (songUiState.isSelected) {
                                val fileName = viewModel.cleanFileName(
                                    "${songUiState.artist} - ${songUiState.title}.${songUiState.format}"
                                )
                                // ✅ 使用 PlatformFile(parent, childName) 构造子文件
                                val targetFile = directory?.let { PlatformFile(it, fileName) }
                                targetFile?.let { copyFile(songUiState.audioTempFile, it) }
                            }
                        }
                    }
                }
            }
        )

        Scaffold(
            topBar = {
                TopBar(viewModel)
            },
            // 2. 右下角悬浮按钮（仅在未选择任何歌曲时显示）
            floatingActionButton = {
                if (selectedCount == 0) {
                    FloatingActionButton(
                        onClick = {
                            filePickerLauncher.launch()
                        },
                        containerColor = MainPurple,
                        contentColor = Color.White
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
                        containerColor = MainPurple,
                        contentColor = Color.White
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = "批量保存"
                        )
                    }
                }
            }
        ) { innerPadding ->
            // 3. 中间主体内容区域（占用 innerPadding）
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
                            items(viewModel.songs.size) {
                                index ->
                                SongCard(
                                    coverBytes = viewModel.songs[index].coverBytes,
                                    title = viewModel.songs[index].title,
                                    artist = viewModel.songs[index].artist,
                                    audioFmt = viewModel.songs[index].format,
                                    sizeStr = viewModel.songs[index].sizeStr,
                                    isSelected = viewModel.songs[index].isSelected,
                                    onToggleSelect = {
                                        viewModel.toggleSelect(viewModel.songs[index].id)
                                    },
                                    onSave = {
                                        scope.launch {
                                            val index = viewModel.songs.indexOfFirst { it.id == viewModel.songs[index].id }
                                            if (index != -1) {
                                                pendingSong.add(viewModel.songs[index])
                                                fileSaver.launch(
                                                    suggestedName = "${viewModel.songs[index].artist} - ${viewModel.songs[index].title}",
                                                    defaultExtension = viewModel.songs[index].format,
                                                    allowedExtensions = setOf(viewModel.songs[index].format)
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.padding(8.dp, 8.dp)
                                )
                            }
                        }
                    }
                }
                if (showDialog) {
                    Dialog(
                        onDismissRequest = { showDialog = false },
                        content = {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                                    .padding(16.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp).size(48.dp),
                                    tint = MainPurple
                                )
                                Text(
                                    text = "不要往里面塞奇怪的东西QwQ",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .wrapContentSize(Alignment.Center),
                                    textAlign = TextAlign.Center,
                                    fontSize = 24.sp
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}