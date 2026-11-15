This is a Kotlin Multiplatform project targeting Android, Desktop (JVM).

* [/shared](./shared/src) is for code that will be shared across your Compose Multiplatform applications. It contains
  several subfolders:
    - [commonMain](./shared/src/commonMain/kotlin) is for code that’s common for all targets.
    - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name. For
      example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
      the [iosMain](./shared/src/iosMain/kotlin) folder would be the right place for such calls. Similarly, if you want
      to edit the Desktop (JVM) specific part, the [jvmMain](./shared/src/jvmMain/kotlin)
      folder is the appropriate location.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and
options:

- Android app: `./gradlew :androidApp:assembleDebug`
- Desktop app:
    - Hot reload: `./gradlew :desktopApp:hotRun --auto`
    - Standard run: `./gradlew :desktopApp:run`

### Android 发布构建

签名信息不再硬编码在构建脚本中。在项目根目录创建 `keystore.properties`（已在 `.gitignore` 中，参考
`keystore.properties.example`），或在 CI 中设置 `NCM_KEYSTORE`、`NCM_STORE_PASSWORD`、`NCM_KEY_ALIAS`、
`NCM_KEY_PASSWORD` 环境变量：

```properties
storeFile=NCM-Solver.jks
storePassword=your-store-password
keyAlias=ncmsolver
keyPassword=your-key-password
```

然后执行：

- APK: `./gradlew :androidApp:assembleRelease`
- AAB: `./gradlew :androidApp:bundleRelease`

未提供签名配置时，release 构建会回退到 debug 签名并输出警告，产物只能用于本地验证，不能发布。

桌面安装包：

- EXE: `./gradlew :desktopApp:packageExe`
- MSI: `./gradlew :desktopApp:packageMsi`

---

Learn more
about [Kotlin Multiplatform](https://www.jetbrains.com.cn/en-us/help/kotlin-multiplatform-dev/get-started.html)…