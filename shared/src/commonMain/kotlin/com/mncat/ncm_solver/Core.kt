package com.mncat.ncm_solver

import kotlinx.serialization.json.Json
import javax.crypto.Cipher
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.StandardArtwork
import org.jaudiotagger.tag.reference.PictureTypes
import java.io.File
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import org.jaudiotagger.tag.flac.FlacTag
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.InputStream

data class NcmResult(
    val audioData: File,
    val audioFormat: String,
    val metaData: MetaData,
    val coverData: ByteArray,
    val coverFormat: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as NcmResult

        if (audioData != other.audioData) return false
        if (audioFormat != other.audioFormat) return false
        if (metaData != other.metaData) return false
        if (!coverData.contentEquals(other.coverData)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = audioData.hashCode()
        result = 31 * result + audioFormat.hashCode()
        result = 31 * result + metaData.hashCode()
        result = 31 * result + coverData.contentHashCode()
        result = 31 * result + coverFormat.hashCode()
        return result
    }
}

object Core {
    private val CORE_KEY = "687A4852416D736F356B496E62617857".hexToByteArray()
    private val META_KEY = "2331346C6A6B5F215C5D2630553C2728".hexToByteArray()

    // SecretKeySpec 与 Json 实例不可变、可并发复用；Cipher 才是需要每次新建的对象
    private val CORE_KEY_SPEC = SecretKeySpec(CORE_KEY, "AES")
    private val META_KEY_SPEC = SecretKeySpec(META_KEY, "AES")
    private val META_JSON = Json {
        coerceInputValues = true
        ignoreUnknownKeys = true
    }
    private val NCM_HEADER = "CTENFDAM".toByteArray(Charsets.US_ASCII)

    // NCM 音频每 0x8000 字节重置一次密钥流，I/O 缓冲实测保持 32 KiB 最快：
    // 更大的缓冲会让逐字节 XOR 的工作集超出 CPU 缓存，吞吐反而下降
    // （本机实测 128 KiB 约慢 3.5 倍、64 KiB 不稳定），故与算法块大小一致
    private const val NCM_BLOCK_SIZE = 0x8000
    private const val AUDIO_IO_BUFFER_SIZE = NCM_BLOCK_SIZE

    /**
     * NCM 的 XOR 密钥流每 256 字节重复一次，且每个 0x8000 块都从头开始。
     * 预先把 256 字节密钥流算好，逐字节解密时只做一次查表和 XOR，
     * 避免原来每字节 4 次查表 + 位运算（大文件下差异明显）。
     * internal 仅为单元测试可见。
     */
    internal fun buildKeyStream(keyBox: ByteArray): IntArray {
        val stream = IntArray(256)
        for (idx in 0..255) {
            val j = (idx + 1) and 0xFF
            val kbJ = keyBox[j].toInt() and 0xFF
            val innerIdx = (kbJ + j) and 0xFF
            val innerVal = keyBox[innerIdx].toInt() and 0xFF
            val finalIdx = (kbJ + innerVal) and 0xFF
            stream[idx] = keyBox[finalIdx].toInt() and 0xFF
        }
        return stream
    }

    internal fun decryptChunk(chunk: ByteArray, keyStream: IntArray, start: Int = 0, end: Int = chunk.size) {
        for (i in start until end) {
            chunk[i] = (chunk[i].toInt() xor keyStream[(i - start) and 0xFF]).toByte()
        }
    }

    private fun xorBytes(data: ByteArray, key: Int) {
        for (i in data.indices) {
            data[i] = (data[i].toInt() xor key).toByte()
        }
    }

    private fun InputStream.readIntLe(): Int {
        val buffer = readNBytesCompat(4)
        if (buffer.size != 4) throw EOFException("NCM 文件不完整")
        return (buffer[0].toInt() and 0xFF) or
                ((buffer[1].toInt() and 0xFF) shl 8) or
                ((buffer[2].toInt() and 0xFF) shl 16) or
                ((buffer[3].toInt() and 0xFF) shl 24)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (this.size < prefix.size) return false
        for (i in prefix.indices) {
            if (this[i] != prefix[i]) return false
        }
        return true
    }

    private val PNG_HEADER = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
    private val GIF_HEADER = "GIF8".toByteArray(Charsets.US_ASCII)

    fun InputStream.readNBytesCompat(n: Int): ByteArray {
        val buffer = ByteArray(n)
        var totalRead = 0
        while (totalRead < n) {
            val read = this.read(buffer, totalRead, n - totalRead)
            if (read == -1) break // 读到流末尾
            totalRead += read
        }
        // 如果实际读到的字节数少于 n，裁剪数组
        return if (totalRead == n) buffer else buffer.copyOf(totalRead)
    }

    /** 复用同一个缓冲区读满数据，避免每个 32KB 块都分配新数组。 */
    private fun InputStream.readFully(buffer: ByteArray): Int {
        var totalRead = 0
        while (totalRead < buffer.size) {
            val read = this.read(buffer, totalRead, buffer.size - totalRead)
            if (read == -1) break
            totalRead += read
        }
        return totalRead
    }

    @Suppress("GetInstance")
    fun dump(fileInputStream: InputStream, threadId: Int): NcmResult? {
        val header = fileInputStream.readNBytesCompat(NCM_HEADER.size)
        if (!header.contentEquals(NCM_HEADER)) {
            return null
        }

        // 用 readNBytesCompat 代替 skip：网络/ContentProvider 流可能只跳过部分字节
        fileInputStream.readNBytesCompat(2)
        val rawKeyLength = fileInputStream.readIntLe()
        val rawKeyData = fileInputStream.readNBytesCompat(rawKeyLength)

        xorBytes(rawKeyData, 0x64)

        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, CORE_KEY_SPEC)
        val decryptedData = cipher.doFinal(rawKeyData)
        val keyData = decryptedData.copyOfRange(17, decryptedData.size)
        val keyLength = keyData.size

        val keyBox = ByteArray(256) { it.toByte() }
        var c: Int
        var lastByte = 0
        var keyOffset = 0
        for (i in 0 until 256) {
            val swap = keyBox[i]
            c = (swap + lastByte + (keyData[keyOffset].toInt() and 0xFF)) and 0xFF
            keyOffset += 1
            if (keyOffset >= keyLength) {
                keyOffset = 0
            }
            keyBox[i] = keyBox[c]
            keyBox[c] = swap
            lastByte = c
        }

        val metaLength = fileInputStream.readIntLe()
        val metaData = fileInputStream.readNBytesCompat(metaLength)

        xorBytes(metaData, 0x63)

        val b64MetaData = metaData.copyOfRange(22, metaData.size)
        val encryptedMeta = Base64.decode(b64MetaData)
        cipher.init(Cipher.DECRYPT_MODE, META_KEY_SPEC)
        val decryptedBytes = cipher.doFinal(encryptedMeta)
        // 明文前面带一个变长的标识前缀（如 "music:"），从第一个 { 开始解析更稳，
        // 不依赖具体前缀长度
        val decryptedString = decryptedBytes.decodeToString()
        val jsonStart = decryptedString.indexOf('{')
        check(jsonStart >= 0) { "元数据格式异常" }
        val jsonString = decryptedString.substring(jsonStart)
        val jsonMetaData: MetaData = META_JSON.decodeFromString(jsonString)

        fileInputStream.readNBytesCompat(9)
        val imageSize = fileInputStream.readIntLe()
        val imageData = fileInputStream.readNBytesCompat(imageSize)

        val tempFile = File.createTempFile("ncm_${threadId}", ".${jsonMetaData.format.lowercase()}", tempDir())
        val keyStream = buildKeyStream(keyBox)
        // use{} 确保解码结束后关闭文件流；BufferedOutputStream + 复用缓冲区降低 I/O 与 GC 开销
        BufferedOutputStream(tempFile.outputStream()).use { audioData ->
            val buffer = ByteArray(AUDIO_IO_BUFFER_SIZE)
            while (true) {
                val read = fileInputStream.readFully(buffer)
                if (read <= 0) break
                // 一次读入多个算法块时，仍按每个 0x8000 边界重置密钥流
                var offset = 0
                while (offset < read) {
                    val blockEnd = minOf(offset + NCM_BLOCK_SIZE, read)
                    decryptChunk(buffer, keyStream, offset, blockEnd)
                    offset = blockEnd
                }
                audioData.write(buffer, 0, read)
                if (read < buffer.size) break
            }
        }

        val imgExt = when {
            imageData.startsWith(PNG_HEADER) -> "png"
            imageData.startsWith(GIF_HEADER) -> "gif"
            else -> "jpg"
        }

        return NcmResult(
            audioData = tempFile,
            audioFormat = jsonMetaData.format,
            metaData = jsonMetaData,
            coverData = imageData,
            coverFormat = imgExt,
        )
    }

    /**
     * 解码音频用的临时文件统一放在系统临时目录下的专用子目录里，
     * 这样启动时可以整目录清理掉上次会话遗留的文件（进程被杀、中途退出时来不及删的）。
     */
    private fun tempDir(): File {
        val base = System.getProperty("java.io.tmpdir")?.let { File(it) } ?: File(".")
        val dir = File(base, "ncm-solver")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 清理本应用遗留的解码临时文件，在应用启动时调用。 */
    fun cleanStaleTempFiles() {
        val files = tempDir().listFiles() ?: return
        for (file in files) {
            file.delete()
        }
    }

    /**
     * 一次 read/write 同时写入封面和元数据。
     * 原来封面、元数据各调用一次 AudioFileIO.read + write，整个音频文件会被完整重写两遍。
     * 现在只在保存时调用一次，解码列表阶段不再做标签读写。
     *
     * @return 标签是否写入成功（失败已打印日志，调用方仍可继续复制纯音频文件）
     */
    fun embedTags(
        audioTempFile: File,
        title: String,
        artist: String,
        album: String,
        coverData: ByteArray,
    ): Boolean {
        try {
            val audio = AudioFileIO.read(audioTempFile)
            val tag = audio.tag ?: audio.createDefaultTag()

            if (coverData.isNotEmpty()) {
                // 1. 判断图片 MIME 类型 (PNG / GIF / JPEG)
                val mimeType = when {
                    coverData.size >= 4 &&
                            coverData[0] == 0x89.toByte() &&
                            coverData[1] == 0x50.toByte() &&
                            coverData[2] == 0x4E.toByte() &&
                            coverData[3] == 0x47.toByte() -> "image/png"
                    coverData.size >= 3 &&
                            coverData[0] == 'G'.code.toByte() &&
                            coverData[1] == 'I'.code.toByte() &&
                            coverData[2] == 'F'.code.toByte() -> "image/gif"
                    else -> "image/jpeg"
                }

                // 2. 区分 FLAC 与其他格式 (MP3 等)，避开 ImageIO 解析图片宽高
                if (tag is FlacTag) {
                    val pictureBlock = MetadataBlockDataPicture(
                        coverData,
                        PictureTypes.DEFAULT_ID,
                        mimeType,
                        "",
                        0, 0, 0, 0 // 宽高和颜色深度填 0，避开 ImageIO
                    )
                    tag.setField(pictureBlock)
                } else {
                    val artwork = StandardArtwork().apply {
                        binaryData = coverData
                        this.mimeType = mimeType
                        pictureType = PictureTypes.DEFAULT_ID
                    }
                    tag.setField(artwork)
                }
            }

            tag.setField(FieldKey.TITLE, title)
            tag.setField(FieldKey.ARTIST, artist)
            tag.setField(FieldKey.ALBUM, album)

            AudioFileIO.write(audio)
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }
}