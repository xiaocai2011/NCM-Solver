package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import java.io.FileInputStream
import java.io.InputStream

actual fun PlatformFile.toInputStream(): InputStream? {
    val currentPath = this.path
    return FileInputStream(currentPath)
}