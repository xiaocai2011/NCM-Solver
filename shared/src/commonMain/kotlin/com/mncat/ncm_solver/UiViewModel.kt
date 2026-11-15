package com.mncat.ncm_solver

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.io.File

data class SongUiState(
    val id: String,                 // 唯一ID（可用文件路径或 UUID）
    val title: String,              // 歌名
    val artist: String,             // 歌手
    val album: String,              // 专辑（保存时写入标签）
    val format: String,             // "MP3" 或 "FLAC"
    val sizeStr: String,            // 大小，如 "32.5 MB"
    val audioTempFile: File,      // 音频数据
    val coverBytes: ByteArray, // 封面图片数据
    var isSelected: Boolean = false // 是否被勾选
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as SongUiState

        if (isSelected != other.isSelected) return false
        if (id != other.id) return false
        if (title != other.title) return false
        if (artist != other.artist) return false
        if (album != other.album) return false
        if (format != other.format) return false
        if (sizeStr != other.sizeStr) return false
        if (audioTempFile != other.audioTempFile) return false
        if (!coverBytes.contentEquals(other.coverBytes)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = isSelected.hashCode()
        result = 31 * result + id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + sizeStr.hashCode()
        result = 31 * result + audioTempFile.hashCode()
        result = 31 * result + coverBytes.contentHashCode()
        return result
    }
}

object Page {
    const val HOME = "home"
    const val SETTINGS = "settings"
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
    var isSaving by mutableStateOf(false)
    var page by mutableStateOf(Page.HOME)
    var settingsIsUnsaved by mutableStateOf(false)

    fun toggleSelect(id: String) {
        val index = songs.indexOfFirst { it.id == id }
        if (index != -1) {
            songs[index] = songs[index].copy(isSelected = !songs[index].isSelected)
        }
    }

    fun cleanFileName(input: String): String {
        // 将所有不合法的路径/文件名字符替换为下划线 "_"
        val illegalChars = Regex("[\\\\/:*?\"<>|]")
        return illegalChars.replace(input, "_")
    }

}