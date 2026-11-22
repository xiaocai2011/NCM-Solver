package com.mncat.ncm_solver

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoreTest {

    @Test
    fun `恒等 keyBox 生成确定性密钥流`() {
        // identity keyBox（第 i 位是 i）时，算法可推出 stream[idx] = 3*(idx+1) mod 256
        val keyBox = ByteArray(256) { it.toByte() }
        val stream = Core.buildKeyStream(keyBox)
        for (idx in 0..255) {
            assertEquals(((idx + 1) * 3) and 0xFF, stream[idx], "idx=$idx")
        }
    }

    @Test
    fun `decryptChunk 各种长度与参考实现一致`() {
        val keyBox = ByteArray(256) { it.toByte() }
        val keyStream = Core.buildKeyStream(keyBox)
        // 覆盖空数据、密钥流周期边界（255/256/257）和 0x8000 算法块边界
        val sizes = listOf(0, 1, 255, 256, 257, 0x7FFF, 0x8000, 0x8001)
        for (size in sizes) {
            val original = ByteArray(size) { (it * 37 + 11).toByte() }
            val expected = ByteArray(size) { i ->
                (original[i].toInt() xor keyStream[i and 0xFF]).toByte()
            }
            val chunk = original.copyOf()
            Core.decryptChunk(chunk, keyStream)
            assertTrue(expected.contentEquals(chunk), "size=$size 解密结果与参考实现不一致")
        }
    }

    @Test
    fun `大缓冲按 0x8000 分段解密与逐块解密一致`() {
        val keyBox = ByteArray(256) { it.toByte() }
        val keyStream = Core.buildKeyStream(keyBox)
        // 覆盖多个完整 0x8000 块加非对齐尾部
        val size = 0x30000 + 12345
        val original = ByteArray(size) { (it * 13 + 7).toByte() }

        // 参考：逐 0x8000 块解密，每块密钥流从头开始
        val expected = original.copyOf()
        var offset = 0
        while (offset < expected.size) {
            val end = minOf(offset + 0x8000, expected.size)
            for (i in offset until end) {
                expected[i] = (expected[i].toInt() xor keyStream[(i - offset) and 0xFF]).toByte()
            }
            offset = end
        }

        // 实现：大缓冲整体读入后按 0x8000 分段调用（dump 的实际解密路径）
        val chunk = original.copyOf()
        offset = 0
        while (offset < chunk.size) {
            val end = minOf(offset + 0x8000, chunk.size)
            Core.decryptChunk(chunk, keyStream, offset, end)
            offset = end
        }
        assertTrue(expected.contentEquals(chunk), "分段解密结果与逐块参考不一致")
    }

    /** 取环境变量指定的真实 NCM 文件；未设置时返回 null（跳过），设置但不存在时直接失败。 */
    private fun realTestFileOrNull(): File? {
        val path = System.getenv("NCM_TEST_FILE")
        if (path.isNullOrBlank()) {
            println("SKIP: 未设置 NCM_TEST_FILE，跳过真实文件验证")
            return null
        }
        val file = File(path)
        assertTrue(file.isFile, "NCM_TEST_FILE 指向的文件不存在：$path")
        return file
    }

    /**
     * 端到端解密验证：必须用真实 NCM 文件，不要合成数据。
     *
     * 本地跑法：设置环境变量 NCM_TEST_FILE 指向真实 ncm 文件，例如
     *   NCM_TEST_FILE=D:\CloudMusic\VipSongsDownload\xxx.ncm  ./gradlew :shared:jvmTest
     * CI 上没有该变量时直接返回（等效跳过）。
     */
    @Test
    fun `解密真实 NCM 文件`() {
        val file = realTestFileOrNull() ?: return

        val result = file.inputStream().use { Core.dump(it, 0) }
        assertNotNull(result, "合法 NCM 文件应能解出音频")
        assertTrue(result.audioFormat.uppercase() in setOf("MP3", "FLAC"), "格式=${result.audioFormat}")
        assertTrue(result.audioData.length() > 0)

        // 解出的音频头应与声明的格式一致：FLAC 是 "fLaC"，MP3 是 ID3 或帧同步 0xFF
        val head = result.audioData.inputStream().use { it.readNBytes(4) }
        when (result.audioFormat.uppercase()) {
            "FLAC" -> assertEquals("fLaC", head.decodeToString(), "FLAC 文件头不符")
            "MP3" -> assertTrue(
                (head[0].toInt() and 0xFF) == 0xFF || head.decodeToString().startsWith("ID3"),
                "MP3 文件头不符: ${head.decodeToString()}"
            )
        }

        assertTrue(result.metaData.musicName.isNotBlank())
        assertTrue(result.metaData.format.isNotBlank())

        // 封面若存在，应带常见图片头（JPEG / PNG / GIF）
        if (result.coverData.size >= 4) {
            val isJpg = result.coverData[0] == 0xFF.toByte() && result.coverData[1] == 0xD8.toByte()
            val isPng = result.coverData[0] == 0x89.toByte()
            val isGif = result.coverData[0] == 'G'.code.toByte()
            assertTrue(isJpg || isPng || isGif, "未知的封面格式")
        }

        // 测试产生的临时文件用完即删
        assertTrue(result.audioData.delete(), "临时音频文件应可删除")
    }

    /** 模拟网络/ContentProvider 短读：每次 read 最多返回 maxBytes 字节。 */
    private class ChunkyInputStream(
        private val source: InputStream,
        private val maxBytes: Int,
    ) : InputStream() {
        override fun read(): Int {
            val single = ByteArray(1)
            val read = read(single, 0, 1)
            return if (read == -1) -1 else single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            return source.read(b, off, minOf(len, maxBytes))
        }

        override fun close() {
            source.close()
        }
    }

    /**
     * 短读一致性：同一个真实 NCM 文件，每次只给少量字节的流与直接读取的解码结果必须完全一致。
     * 这保护了 readFully 的攒读逻辑和每个 0x8000 块的密钥流重置语义。
     */
    @Test
    fun `短读流解码结果与直接读取一致`() {
        val file = realTestFileOrNull() ?: return

        val direct = file.inputStream().use { Core.dump(it, 0) }
            ?: error("合法 NCM 文件应能解出音频")
        val chunky = ChunkyInputStream(file.inputStream(), 997).use { Core.dump(it, 1) }
            ?: error("短读流应能解出音频")

        assertEquals(direct.audioFormat, chunky.audioFormat)
        assertEquals(direct.metaData, chunky.metaData)
        assertTrue(direct.coverData.contentEquals(chunky.coverData), "封面数据不一致")
        assertEquals(direct.audioData.length(), chunky.audioData.length(), "音频长度不一致")
        assertEquals(sha256(direct.audioData), sha256(chunky.audioData), "音频内容不一致")

        assertTrue(direct.audioData.delete(), "临时音频文件应可删除")
        assertTrue(chunky.audioData.delete(), "短读流临时音频文件应可删除")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
