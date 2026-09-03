package com.mncat.ncm_solver

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import io.github.vinceglb.filekit.dialogs.toAndroidUri
import java.io.InputStream

actual fun PlatformFile.toInputStream(): InputStream? {
    val context = FileKit.context
    return context.contentResolver.openInputStream(this.toAndroidUri())
}