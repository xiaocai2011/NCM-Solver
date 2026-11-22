package com.mncat.ncm_solver

import kotlin.test.Test
import kotlin.test.assertEquals

class UtilTest {

    @Test
    fun `文件大小格式化`() {
        assertEquals("500 B", showSize(500))
        assertEquals("1.00 KB", showSize(1024))
        assertEquals("1.00 MB", showSize(1024L * 1024))
    }

    @Test
    fun `非法文件名字符被替换为下划线`() {
        assertEquals("歌手_歌名.flac", cleanFileName("歌手:歌名.flac"))
        assertEquals("a_b_c", cleanFileName("a/b\\c"))
        assertEquals("普通名字", cleanFileName("普通名字"))
    }
}
