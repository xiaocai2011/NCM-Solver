package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform

/** 返回文件大小（字节）；拿不到大小（含空文件）时返回 null，进度条退化为不定进度 */
expect fun PlatformFile.fileSizeOrNull(): Long?