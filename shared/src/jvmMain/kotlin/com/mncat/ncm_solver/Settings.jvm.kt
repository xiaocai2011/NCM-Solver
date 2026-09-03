package com.mncat.ncm_solver

import kotlinx.serialization.json.Json
import java.io.File

actual fun saveSettings(settings: Settings) {
    val configFile = File("./config.json")
    val jsonString = Json.encodeToString(settings)
    configFile.writeText(jsonString)
}

actual fun getSettings(): Settings {
    try {
        val configFile = File("./config.json")
        val jsonString = configFile.readText()
        return Json.decodeFromString(jsonString)
    } catch (_: Exception) {
        return Settings(threadCount = 4)
    }
}