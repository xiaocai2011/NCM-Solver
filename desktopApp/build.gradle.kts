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
    // UiViewModel 继承自 androidx.lifecycle.ViewModel，桌面模块需要显式依赖
    implementation(libs.androidx.lifecycle.viewmodelCompose)
    // 拖拽落盘的文件名/构造 PlatformFile 需要 FileKit 的公共 API
    implementation(libs.filekit.core)
    implementation(libs.androidx.lifecycle.runtimeCompose)
    // 自绘窗口顶栏（最小化/最大化/关闭按钮）直接用了 material3 组件
    implementation(libs.compose.material3)
    // 自绘标题栏的窗口按钮图标（Remove/CropSquare/FilterNone/Close）
    implementation(compose.materialIconsExtended)

    implementation(libs.compose.uiToolingPreview)
    implementation(libs.compose.components.resources)
}

compose.desktop {
    application {
        mainClass = "com.mncat.ncm_solver.MainKt"

        nativeDistributions {
            // 指定打包格式为 Exe 或 Msi
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Deb)

            // 设置软件基本信息
            packageName = "NCM Solver"
            packageVersion = "2.1.0"
            description = "NCM 文件解密器"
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