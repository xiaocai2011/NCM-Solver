package com.mncat.ncm_solver

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MetaDataTest {
    private val json = Json {
        coerceInputValues = true
        ignoreUnknownKeys = true
    }

    @Test
    fun `完整元数据解析`() {
        val raw = """
            {"album":"专辑","alias":["别名"],"artist":[["歌手A","A"],["歌手B"]],
             "format":"FLAC","musicId":12345,"musicName":"歌名","bitrate":999,"duration":1}
        """.trimIndent()
        val meta = json.decodeFromString<MetaData>(raw)
        assertEquals("歌名", meta.musicName)
        assertEquals("专辑", meta.album)
        assertEquals("FLAC", meta.format)
        assertEquals(2, meta.artist.size)
        assertEquals("歌手A, 歌手B", artistsToString(meta.artist))
    }

    @Test
    fun `artist 列表里的非字符串项会被过滤`() {
        val raw = """
            {"album":"","alias":[],"artist":[["歌手A",null],["歌手B"]],
             "format":"MP3","musicName":"歌名"}
        """.trimIndent()
        val meta = json.decodeFromString<MetaData>(raw)
        assertEquals("歌手A, 歌手B", artistsToString(meta.artist))
    }

    @Test
    fun `缺失的非关键字段使用默认值`() {
        val raw = """{"format":"MP3","musicName":"只有歌名"}"""
        val meta = json.decodeFromString<MetaData>(raw)
        assertEquals("只有歌名", meta.musicName)
        assertEquals("", meta.album)
        assertTrue(meta.artist.isEmpty())
        assertTrue(meta.alias.isEmpty())
    }
}
