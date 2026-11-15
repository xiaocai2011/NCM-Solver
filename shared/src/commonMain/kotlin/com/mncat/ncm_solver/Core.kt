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
import java.io.InputStream

data class NcmResult(
    val audioData: File,
    val audioFormat: String,
    val metaData: MetaData,
    val coverData: ByteArray,
    val coverFormat: String,
    val filename: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as NcmResult

        if (audioData != other.audioData) return false
        if (audioFormat != other.audioFormat) return false
        if (metaData != other.metaData) return false
        if (!coverData.contentEquals(other.coverData)) return false
        if (coverFormat != other.coverFormat) return false
        if (filename != other.filename) return false

        return true
    }

    override fun hashCode(): Int {
        var result = audioData.hashCode()
        result = 31 * result + audioFormat.hashCode()
        result = 31 * result + metaData.hashCode()
        result = 31 * result + coverData.contentHashCode()
        result = 31 * result + coverFormat.hashCode()
        result = 31 * result + filename.hashCode()
        return result
    }
}

object Core {
    private val CORE_KEY = "687A4852416D736F356B496E62617857".hexToByteArray()
    private val META_KEY = "2331346C6A6B5F215C5D2630553C2728".hexToByteArray()

    /**
     * NCM 的 XOR 密钥流每 256 字节重复一次，且每个 0x8000 块都从头开始。
     * 预先把 256 字节密钥流算好，逐字节解密时只做一次查表和 XOR，
     * 避免原来每字节 4 次查表 + 位运算（大文件下差异明显）。
     */
    private fun buildKeyStream(keyBox: ByteArray): IntArray {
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

    private fun decryptChunk(chunk: ByteArray, keyStream: IntArray, length: Int = chunk.size) {
        for (i in 0 until length) {
            chunk[i] = (chunk[i].toInt() xor keyStream[i and 0xFF]).toByte()
        }
    }

    private fun xorBytes(data: ByteArray, key: Int) {
        for (i in data.indices) {
            data[i] = (data[i].toInt() xor key).toByte()
        }
    }

    private fun InputStream.readIntLe(): Int {
        return (this.readNBytesCompat(1)[0].toInt() and 0xFF) or
                ((this.readNBytesCompat(1)[0].toInt() and 0xFF) shl 8) or
                ((this.readNBytesCompat(1)[0].toInt() and 0xFF) shl 16) or
                ((this.readNBytesCompat(1)[0].toInt() and 0xFF) shl 24)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        return this.size >= prefix.size && this.copyOfRange(0, prefix.size).contentEquals(prefix)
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
        val header = fileInputStream.readNBytesCompat(8)
        try {
            check(
                header.contentEquals(
                    byteArrayOf(0x43, 0x54, 0x45, 0x4e, 0x46, 0x44, 0x41, 0x4d)
                )
            ) {
                "非法的NCM文件头"
            }
        } catch (_: Exception) {
            return null
        }

        // 用 readNBytesCompat 代替 skip：网络/ContentProvider 流可能只跳过部分字节
        fileInputStream.readNBytesCompat(2)
        val rawKeyLength = fileInputStream.readIntLe()
        val rawKeyData = fileInputStream.readNBytesCompat(rawKeyLength)

        xorBytes(rawKeyData, 0x64)

        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = SecretKeySpec(CORE_KEY, "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec)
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
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(META_KEY, "AES"))
        val decryptedBytes = cipher.doFinal(encryptedMeta)
        val jsonString = decryptedBytes.decodeToString().substring(6)
        val json = Json {
            coerceInputValues = true
            ignoreUnknownKeys = true
        }
        val jsonMetaData: MetaData = json.decodeFromString(jsonString)

        fileInputStream.readNBytesCompat(9)
        val imageSize = fileInputStream.readIntLe()
        val imageData = fileInputStream.readNBytesCompat(imageSize)

        val tempFile = File.createTempFile("ncm_${threadId}", ".${jsonMetaData.format.lowercase()}")
        val keyStream = buildKeyStream(keyBox)
        // use{} 确保解码结束后关闭文件流；BufferedOutputStream + 复用缓冲区降低 I/O 与 GC 开销
        BufferedOutputStream(tempFile.outputStream()).use { audioData ->
            val buffer = ByteArray(0x8000)
            while (true) {
                val read = fileInputStream.readFully(buffer)
                if (read <= 0) break
                decryptChunk(buffer, keyStream, read)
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
            filename = "${jsonMetaData.artist} - ${jsonMetaData.musicName}.${jsonMetaData.format}",
        )
    }

    /**
     * 一次 read/write 同时写入封面和元数据。
     * 原来封面、元数据各调用一次 AudioFileIO.read + write，整个音频文件会被完整重写两遍。
     * 现在只在保存时调用一次，解码列表阶段不再做标签读写。
     */
    fun embedTags(
        audioTempFile: File,
        title: String,
        artist: String,
        album: String,
        coverData: ByteArray,
    ): File {
        try {
            val audio = AudioFileIO.read(audioTempFile)
            val tag = audio.tag ?: audio.createDefaultTag()

            if (coverData.isNotEmpty()) {
                // 1. 判断图片 MIME 类型 (PNG / JPEG)
                val mimeType = if (coverData.size >= 4 &&
                    coverData[0] == 0x89.toByte() &&
                    coverData[1] == 0x50.toByte() &&
                    coverData[2] == 0x4E.toByte() &&
                    coverData[3] == 0x47.toByte()
                ) {
                    "image/png"
                } else {
                    "image/jpeg"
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
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return audioTempFile
    }
}