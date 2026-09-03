package com.mncat.ncm_solver

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.context
import kotlinx.serialization.json.Json
import java.io.File

actual fun saveSettings(settings: Settings) {
    val context = FileKit.context
    val configFile = File(context.filesDir, "config.json")
    if (!configFile.exists()) configFile.createNewFile()
    val jsonString = Json.encodeToString(settings)
    configFile.writeText(jsonString)
}

actual fun getSettings(): Settings {
    try {
        val context = FileKit.context
        val configFile = File(context.filesDir, "config.json")
        return Json.decodeFromString(configFile.readText())
    } catch (_: Exception) {
        return Settings(threadCount = 4)
    }
}