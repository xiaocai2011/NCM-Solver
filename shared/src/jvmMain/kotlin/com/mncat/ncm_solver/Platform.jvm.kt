package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import java.io.File

class JVMPlatform : Platform {
    override val name: String = "Java ${System.getProperty("java.version")}"
}

actual fun getPlatform(): Platform = JVMPlatform()

actual fun PlatformFile.fileSizeOrNull(): Long? =
    runCatching { File(path).length() }.getOrNull()?.takeIf { it > 0 }