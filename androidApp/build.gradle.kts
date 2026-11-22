import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}

// 签名信息不再硬编码在构建脚本中：优先读取 keystore.properties（已被 .gitignore 忽略），
// 其次读取环境变量，方便本地和 CI 使用；都没有时回退到 debug 签名，
// 保证 release 构建不会因为缺少密钥库而直接失败。
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun signingValue(envName: String, propertyName: String): String? =
    System.getenv(envName) ?: keystoreProperties.getProperty(propertyName)

val releaseStoreFile = signingValue("NCM_KEYSTORE", "storeFile")?.let { rootProject.file(it) }
val releaseStorePassword = signingValue("NCM_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("NCM_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("NCM_KEY_PASSWORD", "keyPassword")

val hasReleaseSigning = releaseStoreFile?.exists() == true &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

if (!hasReleaseSigning) {
    logger.warn(
        "未找到可用的 release 签名配置（keystore.properties 或 NCM_* 环境变量），" +
                "release 构建将使用 debug 签名，产物不能用于正式发布。"
    )
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    // MainActivity 里用 viewModel() 获取共享 UiViewModel
    implementation(libs.androidx.lifecycle.viewmodelCompose)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "com.mncat.ncm_solver"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.mncat.ncm_solver"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "2.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // 没有正式签名时回退到 debug 签名，保证 assembleRelease 仍可成功执行
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}