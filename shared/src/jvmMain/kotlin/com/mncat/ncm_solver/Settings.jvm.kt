package com.mncat.ncm_solver

import kotlinx.serialization.json.Json
import java.io.File

// 不要写当前工作目录：打包后的桌面程序可能从只读目录（如 Program Files）启动
private fun settingsFile(): File {
    val dir = File(System.getProperty("user.home"), ".ncm-solver")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "config.json")
}

actual fun saveSettings(settings: Settings) {
    val configFile = settingsFile()
    val jsonString = Json.encodeToString(settings)
    configFile.writeText(jsonString)
}

actual fun getSettings(): Settings {
    try {
        val jsonString = settingsFile().readText()
        return Json.decodeFromString(jsonString)
    } catch (_: Exception) {
        return Settings(threadCount = 4)
    }
}