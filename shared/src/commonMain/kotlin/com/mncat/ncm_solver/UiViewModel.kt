package com.mncat.ncm_solver

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

data class SongUiState(
    val id: String,                 // 唯一 ID（UUID），同一首歌导入两次也能分别勾选
    val title: String,              // 歌名
    val artist: String,             // 歌手
    val album: String,              // 专辑（保存时写入标签）
    val format: String,             // "MP3" 或 "FLAC"
    val sizeStr: String,            // 大小，如 "32.5 MB"
    val audioTempFile: File,      // 音频数据
    val coverBytes: ByteArray, // 封面图片数据
    val isSelected: Boolean = false // 是否被勾选
)

enum class Page {
    HOME,
    SETTINGS
}

class UiViewModel: ViewModel() {
    var settings by mutableStateOf(getSettings())
    // 防止配置文件被手动改坏（0 或负数会导致 chunked 抛异常）
    var threadCount by mutableIntStateOf(settings.threadCount.coerceIn(1, 16))

    val songs = mutableStateListOf<SongUiState>()

    // 是否正在解码中（必须是 Compose 状态，否则界面不会刷新进度）
    var isLoading by mutableStateOf(false)

    var loaded by mutableIntStateOf(0)
    var all by mutableIntStateOf(0)
    // 解码的字节级进度（文件大小差异大，按字节比按个数更贴近实际耗时）
    var decodedBytes by mutableLongStateOf(0L)
    var decodeTotalBytes by mutableLongStateOf(0L)

    // 封面动态取色：本批第一张成功解码的封面主色（null = 用默认主题色）
    var dynamicPrimary by mutableStateOf<Color?>(null)
    // 每个批次只发起一次取色；取色失败时复位允许下一张封面重试
    private var colorExtractionStarted = false
    private var colorBatchId = 0

    var isSaving by mutableStateOf(false)
    // 批量保存进度（按首计数）
    var savedCount by mutableIntStateOf(0)
    var saveTotal by mutableIntStateOf(0)
    // 单曲保存中显示的歌名（null = 空闲）；单曲只有写标签+复制两步，用不定进度条
    var savingSongTitle by mutableStateOf<String?>(null)
    var page by mutableStateOf(Page.HOME)

    // 无法解码的文件名列表（供界面弹窗提示）；保存结果消息（供 snackbar 提示）
    var failedFiles by mutableStateOf<List<String>>(emptyList())
    var saveMessage by mutableStateOf<String?>(null)

    private var decodeJob: Job? = null

    init {
        // 上次会话可能因进程被杀等留下临时文件，启动时统一清理
        runCatching { Core.cleanStaleTempFiles() }
    }

    override fun onCleared() {
        super.onCleared()
        // ViewModel 销毁（如 Activity 结束）时把没保存的临时文件一并删掉
        for (song in songs) {
            runCatching { song.audioTempFile.delete() }
        }
    }

    fun toggleSelect(id: String) {
        val index = songs.indexOfFirst { it.id == id }
        if (index != -1) {
            songs[index] = songs[index].copy(isSelected = !songs[index].isSelected)
        }
    }

    fun selectAll(targetState: Boolean) {
        for (index in songs.indices) {
            songs[index] = songs[index].copy(isSelected = targetState)
        }
    }

    fun removeSong(id: String) {
        val index = songs.indexOfFirst { it.id == id }
        if (index != -1) {
            val song = songs[index]
            songs.removeAt(index)
            // 移除后音频临时文件不再有用，同步删除防止堆积
            runCatching { song.audioTempFile.delete() }
        }
    }

    /** 字节级解码进度 0..1；总大小未知时为 null（进度条退化为不定进度） */
    val decodeProgress: Float?
        get() {
            if (decodeTotalBytes <= 0) return null
            val fraction = (decodedBytes.toFloat() / decodeTotalBytes).coerceIn(0f, 1f)
            // 已解完文件数不足时封顶 99%，防止个别平台虚报大小导致进度条提前走满
            return if (loaded < all) fraction.coerceAtMost(0.99f) else fraction
        }

    /** 解码一批 NCM 文件。若上一次解码还在进行中会先取消它，避免两批任务并发写状态。 */
    fun decodeFiles(files: List<PlatformFile>) {
        decodeJob?.cancel()
        decodeJob = viewModelScope.launch {
            // 换一批文件前清掉上一批的临时文件
            val oldSongs = songs.toList()
            songs.clear()
            withContext(Dispatchers.IO) {
                oldSongs.forEach { runCatching { it.audioTempFile.delete() } }
            }
            isLoading = true
            loaded = 0
            all = files.size
            failedFiles = emptyList()
            // 新批次重新取色：由本批第一张带封面的歌决定主题色
            dynamicPrimary = null
            colorExtractionStarted = false
            colorBatchId += 1
            // 字节级进度：先统计文件总大小；拿不到大小时进度条退化为不定进度
            decodedBytes = 0
            decodeTotalBytes = withContext(Dispatchers.IO) {
                files.sumOf { it.fileSizeOrNull() ?: 0L }
            }
            val readBytes = AtomicLong(0)
            // 解码线程只累加 AtomicLong，这里定期把计数刷进 Compose 状态，
            // 避免每读 32KB 都触发一次界面重组
            val progressJob = launch {
                while (true) {
                    decodedBytes = readBytes.get()
                    delay(PROGRESS_REFRESH_MS)
                }
            }
            try {
                // 用信号量保持固定并发：任一文件完成就立即补位，
                // 不再像 chunked 那样等一批里最慢的文件结束后才开始下一批
                val semaphore = Semaphore(threadCount.coerceAtLeast(1))
                files.withIndex().map { (index, file) ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val result = try {
                                // use{} 保证输入流关闭，批量处理时不会泄漏文件句柄
                                // 这里只解密音频；封面/标签在保存时再写入，列表出现更快
                                file.toInputStream()?.use {
                                    Core.dump(CountingInputStream(it, readBytes), index)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // 损坏或非 NCM 文件只返回 null，不让整个批次崩溃
                                null
                            }
                            // 进度与列表只在主线程修改，避免多线程自增丢失；
                            // 每个文件解完立刻上屏，不用等整批结束
                            withContext(Dispatchers.Main.immediate) {
                                loaded += 1
                                if (result != null) {
                                    songs.add(
                                        SongUiState(
                                            id = newSongId(),
                                            title = result.metaData.musicName,
                                            artist = artistsToString(result.metaData.artist),
                                            album = result.metaData.album,
                                            format = result.audioFormat,
                                            sizeStr = showSize(result.audioData.length()),
                                            audioTempFile = result.audioData,
                                            coverBytes = result.coverData
                                        )
                                    )
                                    // 批次第一张带封面的歌决定本批主题色
                                    if (dynamicPrimary == null &&
                                        !colorExtractionStarted &&
                                        result.coverData.isNotEmpty()
                                    ) {
                                        colorExtractionStarted = true
                                        extractDynamicPrimary(result.coverData)
                                    }
                                } else {
                                    failedFiles += file.name
                                }
                            }
                            result
                        }
                    }
                }.awaitAll()
            } finally {
                progressJob.cancel()
                decodedBytes = readBytes.get()
                isLoading = false
            }
        }
    }

    /** 保存单曲到用户选择的文件，期间显示进度条，结束后通过 saveMessage 反馈结果。 */
    fun saveSingle(song: SongUiState, target: PlatformFile) {
        viewModelScope.launch {
            savingSongTitle = song.title
            try {
                withContext(Dispatchers.IO) {
                    // 解码阶段没有写标签，保存前补上（覆盖 + 标题/歌手/专辑）
                    val tagsOk = Core.embedTags(
                        audioTempFile = song.audioTempFile,
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        coverData = song.coverBytes
                    )
                    val copyOk = runCatching {
                        copyFile(song.audioTempFile, target)
                    }.onFailure { it.printStackTrace() }.isSuccess
                    when {
                        !copyOk -> saveMessage = "保存失败：${song.title}"
                        !tagsOk -> saveMessage = "已保存，但标签写入失败：${song.title}"
                        else -> saveMessage = "已保存：${song.title}"
                    }
                }
            } finally {
                savingSongTitle = null
            }
        }
    }

    /** 把勾选的歌曲保存到目标目录，期间显示进度条，结束后通过 saveMessage 反馈结果。 */
    fun saveSelected(directory: PlatformFile) {
        val selected = songs.filter { it.isSelected }
        if (selected.isEmpty()) return
        isSaving = true
        savedCount = 0
        saveTotal = selected.size
        viewModelScope.launch {
            val tagFailed = mutableListOf<String>()
            val saveFailed = mutableListOf<String>()
            try {
                withContext(Dispatchers.IO) {
                    val semaphore = Semaphore(threadCount.coerceAtLeast(1))
                    selected.map { songUiState ->
                        async {
                            semaphore.withPermit {
                                val fileName = cleanFileName(
                                    "${songUiState.artist} - ${songUiState.title}.${songUiState.format}"
                                )
                                val targetFile = PlatformFile(directory, fileName)
                                // 先写入封面/标签，再复制到目标目录
                                val tagsOk = Core.embedTags(
                                    audioTempFile = songUiState.audioTempFile,
                                    title = songUiState.title,
                                    artist = songUiState.artist,
                                    album = songUiState.album,
                                    coverData = songUiState.coverBytes
                                )
                                val copyOk = runCatching {
                                    copyFile(songUiState.audioTempFile, targetFile)
                                }.onFailure { it.printStackTrace() }.isSuccess
                                // 音频已成功落盘才算保存成功；只缺标签单独归类提示
                                if (copyOk) {
                                    if (!tagsOk) tagFailed += songUiState.title
                                } else {
                                    saveFailed += songUiState.title
                                }
                                // 进度只在主线程自增，与解码保持同一套约定
                                withContext(Dispatchers.Main.immediate) {
                                    savedCount += 1
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                isSaving = false
            }
            saveMessage = buildString {
                val saved = selected.size - saveFailed.size
                append("已保存 $saved 首")
                if (saveFailed.isNotEmpty()) {
                    append("，${saveFailed.size} 首保存失败：${saveFailed.take(3).joinToString("、")}")
                } else if (tagFailed.isNotEmpty()) {
                    append("，${tagFailed.size} 首标签写入失败：${tagFailed.take(3).joinToString("、")}")
                }
            }
        }
    }

    /**
     * 后台解码一张小尺寸封面并提取主色。取色结果只服务最新批次，
     * 期间换了批次或已有颜色则丢弃；取色失败时允许下一张封面重试。
     */
    private fun extractDynamicPrimary(coverBytes: ByteArray) {
        val batchId = colorBatchId
        viewModelScope.launch {
            val color = withContext(Dispatchers.Default) {
                runCatching {
                    coverBytes.decodeCoverBitmap(EXTRACT_SAMPLE_PX)?.extractDominantColor()
                }.getOrNull()
            }
            withContext(Dispatchers.Main.immediate) {
                if (batchId == colorBatchId && dynamicPrimary == null) {
                    if (color != null) {
                        dynamicPrimary = color
                    } else {
                        colorExtractionStarted = false
                    }
                }
            }
        }
    }

    fun consumeSaveMessage() {
        saveMessage = null
    }
}

/** 用 UUID 生成歌曲的唯一 ID，避免同一首歌（相同 musicId）导入两次后勾选错乱 */
private fun newSongId(): String = java.util.UUID.randomUUID().toString()

/** 字节级解码进度刷新间隔（毫秒）：足够流畅又不至于高频重组界面 */
private const val PROGRESS_REFRESH_MS = 100L

/** 动态取色用的封面采样尺寸（px）：足够小使取色近乎零开销，又保留主色细节 */
private const val EXTRACT_SAMPLE_PX = 48

fun cleanFileName(input: String): String {
    // 将所有不合法的路径/文件名字符替换为下划线 "_"
    val illegalChars = Regex("[\\\\/:*?\"<>|]")
    return illegalChars.replace(input, "_")
}
