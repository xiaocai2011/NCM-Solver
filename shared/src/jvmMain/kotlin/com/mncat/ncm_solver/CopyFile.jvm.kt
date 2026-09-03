package com.mncat.ncm_solver

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

actual fun copyFile(src: File, dst: PlatformFile) {
    Files.copy(
        src.toPath(),
        Paths.get(dst.path),
        StandardCopyOption.REPLACE_EXISTING
    )
}