package com.mncat.ncm_solver

import androidx.compose.ui.graphics.Color

/** 与 Theme.kt 的回退阈值保持一致；低于它的颜色不作为壁纸种子。 */
internal const val MIN_WALLPAPER_SEED_SATURATION = 0.12f

/** 平台 actual 返回前的最后一道共享过滤，避免设置页显示“已取到壁纸色”但主题已回退。 */
internal fun Color.asWallpaperSeedOrNull(): Color? =
    takeIf { colorToHsl(it).s >= MIN_WALLPAPER_SEED_SATURATION }

/**
 * 读取当前系统壁纸并提取主题种子色。
 * 只读系统壁纸；后台线程解码；失败返回 null；不抛异常（CancellationException 除外）；不新增权限。
 */
expect suspend fun extractWallpaperPrimaryColor(): Color?
