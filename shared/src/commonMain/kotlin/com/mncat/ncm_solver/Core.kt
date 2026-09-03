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

    private fun decryptChunk(chunk: ByteArray, keyBox: ByteArray) {
        for (i in 1..chunk.size) {
            val j = i and 0xFF

            val kbJ = keyBox[j].toInt() and 0xFF
            val innerIdx = (kbJ + j) and 0xFF
            val innerVal = keyBox[innerIdx].toInt() and 0xFF
            val finalIdx = (kbJ + innerVal) and 0xFF

            // 异或运算并回写
            chunk[i - 1] = (chunk[i - 1].toInt() xor keyBox[finalIdx].toInt()).toByte()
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

        fileInputStream.skip(2)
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

        fileInputStream.skip(9)
        val imageSize = fileInputStream.readIntLe()
        val imageData = fileInputStream.readNBytesCompat(imageSize)

        val tempFile = File.createTempFile("ncm_${threadId}", ".${jsonMetaData.format.lowercase()}")
        val audioData = tempFile.outputStream()
        while (true) {
            val chunk = fileInputStream.readNBytesCompat(0x8000)
            decryptChunk(chunk, keyBox)
            audioData.write(chunk)
            if (chunk.size < 0x8000) break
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

    fun embedCover(audioTempFile: File, coverData: ByteArray): File {
        if (coverData.isEmpty()) {
            return audioTempFile
        }

        try {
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

            val audio = AudioFileIO.read(audioTempFile)
            val tag = audio.tag ?: audio.createDefaultTag()

            // 3. 区分 FLAC 与其他格式 (MP3 等)，避开 ImageIO 解析图片宽高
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

            // 4. 写入并返回新字节
            AudioFileIO.write(audio)
            return audioTempFile
        } catch (e: Exception) {
            e.printStackTrace()
            return audioTempFile
        }
    }

    fun embedMetaData(audioTempFile: File, metaData: MetaData): File {
        try {
            val audio = AudioFileIO.read(audioTempFile)
            val tag = audio.tag ?: audio.createDefaultTag()

            tag.setField(FieldKey.TITLE, metaData.musicName)
            tag.setField(FieldKey.ARTIST, artistsToString(metaData.artist))
            tag.setField(FieldKey.ALBUM, metaData.album)

            AudioFileIO.write(audio)
            return audioTempFile
        } catch (e: Exception) {
            e.printStackTrace()
            return audioTempFile
        }
    }

    fun dumpWithCover(fileInputStream: InputStream, threadId: Int): NcmResult? {
        val ncmResult = dump(fileInputStream, threadId) ?: return null
        val audioData = embedCover(ncmResult.audioData, ncmResult.coverData)

        return NcmResult(
            audioData = embedMetaData(audioData, ncmResult.metaData),
            audioFormat = ncmResult.audioFormat,
            metaData = ncmResult.metaData,
            coverData = ncmResult.coverData,
            coverFormat = ncmResult.coverFormat,
            filename = ncmResult.filename
        )
    }
}