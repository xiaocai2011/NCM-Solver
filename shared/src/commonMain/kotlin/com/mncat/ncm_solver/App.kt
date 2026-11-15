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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
        // 待保存的单曲。用状态保存并消费一次，避免列表里残留旧数据导致保存错文件
        var pendingSong by remember { mutableStateOf<SongUiState?>(null) }
        val filePickerLauncher = rememberFilePickerLauncher(
            mode = FileKitMode.Multiple(),
            type = FileKitType.File(extension = "ncm"),
            onResult = {
                files ->
                // 用户取消选择时 files 为 null，此时不能清空已有列表
                if (!files.isNullOrEmpty()) {
                    viewModel.songs.clear()
                    viewModel.isLoading = true
                    viewModel.loaded = 0
                    viewModel.all = files.size
                    scope.launch {
                        try {
                            // 用信号量保持固定并发：任一文件完成就立即补位，
                            // 不再像 chunked 那样等一批里最慢的文件结束后才开始下一批
                            val semaphore = Semaphore(viewModel.threadCount.coerceAtLeast(1))
                            val results = files.withIndex().map { (index, file) ->
                                async(Dispatchers.IO) {
                                    semaphore.withPermit {
                                        val result = try {
                                            // use{} 保证输入流关闭，批量处理时不会泄漏文件句柄
                                            // 这里只解密音频；封面/标签在保存时再写入，列表出现更快
                                            file.toInputStream()?.use { Core.dump(it, index) }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            // 损坏或非 NCM 文件只返回 null，不让整个批次崩溃
                                            null
                                        }
                                        // 进度状态只在主线程修改，避免多线程自增丢失
                                        withContext(Dispatchers.Main.immediate) {
                                            viewModel.loaded += 1
                                        }
                                        result
                                    }
                                }
                            }.awaitAll()
                            for (result in results) {
                                if (result != null) {
                                    viewModel.songs.add(
                                        SongUiState(
                                            id = result.metaData.musicId,
                                            title = result.metaData.musicName,
                                            artist = artistsToString(result.metaData.artist),
                                            album = result.metaData.album,
                                            format = result.audioFormat,
                                            sizeStr = showSize(result.audioData.length()),
                                            audioTempFile = result.audioData,
                                            coverBytes = result.coverData
                                        )
                                    )
                                } else {
                                    showDialog = true
                                }
                            }
                        } finally {
                            viewModel.isLoading = false
                        }
                    }
                }
            }
        )
        
        val fileSaver = rememberFileSaverLauncher(
            dialogSettings = FileKitDialogSettings.createDefault(),
            onResult = {
                file ->
                val song = pendingSong
                pendingSong = null
                if (file != null && song != null) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                // 解码阶段没有写标签，保存前补上（覆盖 + 标题/歌手/专辑）
                                Core.embedTags(
                                    audioTempFile = song.audioTempFile,
                                    title = song.title,
                                    artist = song.artist,
                                    album = song.album,
                                    coverData = song.coverBytes
                                )
                                copyFile(song.audioTempFile, file)
                            }.onFailure { it.printStackTrace() }
                        }
                    }
                }
            }
        )

        val dictionaryPicker = rememberDirectoryPickerLauncher(
            dialogSettings = FileKitDialogSettings.createDefault(),
            onResult = { directory ->
                if (directory != null) {
                    val selected = viewModel.songs.filter { it.isSelected }
                    if (selected.isNotEmpty()) {
                        viewModel.isSaving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val semaphore = Semaphore(viewModel.threadCount.coerceAtLeast(1))
                                    selected.map { songUiState ->
                                        async {
                                            semaphore.withPermit {
                                                val fileName = viewModel.cleanFileName(
                                                    "${songUiState.artist} - ${songUiState.title}.${songUiState.format}"
                                                )
                                                val targetFile = PlatformFile(directory, fileName)
                                                runCatching {
                                                    // 先写入封面/标签，再复制到目标目录
                                                    Core.embedTags(
                                                        audioTempFile = songUiState.audioTempFile,
                                                        title = songUiState.title,
                                                        artist = songUiState.artist,
                                                        album = songUiState.album,
                                                        coverData = songUiState.coverBytes
                                                    )
                                                    copyFile(songUiState.audioTempFile, targetFile)
                                                }.onFailure { it.printStackTrace() }
                                            }
                                        }
                                    }.awaitAll()
                                }
                            } finally {
                                viewModel.isSaving = false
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
                if (viewModel.isSaving) {
                    FloatingActionButton(
                        onClick = {},
                        containerColor = MainPurple,
                        contentColor = Color.White
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    }
                } else if (selectedCount == 0) {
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
                                        val song = viewModel.songs[index]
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