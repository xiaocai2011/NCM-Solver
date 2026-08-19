import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "com.mncat.ncm_solver.MainKt"

        nativeDistributions {
            // 指定打包格式为 Exe 或 Msi
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)

            // 设置软件基本信息
            packageName = "NCM Solver"
            packageVersion = "1.5.0"
            description = "NCM Music Converter"
            copyright = "© 2026 MNCAT. All rights reserved."
            vendor = "MNCAT"

            windows {
                iconFile.set(project.file("src/main/resources/icon.ico"))
                menu = true
                shortcut = true
                dirChooser = true
            }
        }
        buildTypes.release {
            proguard {
                configurationFiles.from(project.file("proguard-rules.pro"))
            }
        }
    }
}