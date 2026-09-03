package com.mncat.ncm_solver

import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import io.github.vinceglb.filekit.dialogs.toAndroidUri
import java.io.File

actual fun copyFile(src: File, dst: PlatformFile) {
    val targetUri = dst.toAndroidUri()
    val context = FileKit.context

    try {
        // 优先尝试直接打开输出流
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            src.inputStream().use { ins ->
                ins.copyTo(out)
            }
        }
    } catch (e: Exception) {
        // 降级：通过 DocumentFile 处理特殊字符路径
        val parentUri = targetUri.toString().substringBeforeLast("/").toUri()
        val displayName = targetUri.lastPathSegment
            ?.substringAfterLast("/")
            ?: throw e

        val parentDoc = DocumentFile.fromTreeUri(context, parentUri)
            ?: throw e

        val mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(displayName.substringAfterLast("."))
            ?: "application/octet-stream"

        val targetDoc = parentDoc.createFile(mimeType, displayName)
            ?: throw IllegalStateException("Failed to create file: $displayName")

        context.contentResolver.openOutputStream(targetDoc.uri)?.use { out ->
            src.inputStream().use { ins ->
                ins.copyTo(out)
            }
        }
    }
}