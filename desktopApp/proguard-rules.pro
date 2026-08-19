# 保护 JNA 核心底层逻辑与反射方法
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn com.sun.jna.**

# 专门保护 FileKit 的 Windows 弹窗绑定类
-keep class io.github.vinceglb.filekit.** { *; }
