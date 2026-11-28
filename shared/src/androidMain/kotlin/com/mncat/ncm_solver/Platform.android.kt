package com.mncat.ncm_solver

import android.os.Build
import android.provider.OpenableColumns
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import io.github.vinceglb.filekit.dialogs.toAndroidUri
import java.io.File

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"
}

actual fun getPlatform(): Platform = AndroidPlatform()

actual fun PlatformFile.fileSizeOrNull(): Long? = runCatching {
    // SAF（content://）场景下通过 ContentResolver 查询 SIZE；file:// 直接取文件长度
    val uri = toAndroidUri()
    if (uri.scheme == "content") {
        val context = FileKit.context
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) {
                cursor.getLong(index).takeIf { it > 0 }
            } else {
                null
            }
        }
    } else {
        uri.path?.let { path -> File(path).length().takeIf { it > 0 } }
    }
}.getOrNull()