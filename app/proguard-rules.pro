# PixelPatcher ProGuard / R8 rules

# Keep PixelPatcher AIDL services, Instrumentation runner, BroadcastReceivers, and data models
-keep class com.pixelpatcher.core.privilege.IPixelShellService** { *; }
-keep class com.pixelpatcher.core.privilege.ShellExecResult { *; }
-keep class com.pixelpatcher.core.privilege.shizuku.PixelShellUserService { *; }
-keep class com.pixelpatcher.core.telephony.ims.PixelInstrumentation { *; }
-keep class com.pixelpatcher.app.watchdog.BootWatchdogReceiver { *; }
-keep class com.pixelpatcher.core.telephony.ApnProfile { *; }
-keep class com.pixelpatcher.core.telephony.ApnBackupSnapshot { *; }
-keep class com.pixelpatcher.core.telephony.preset.** { *; }

# Keep Shizuku / Sui & HiddenApiBypass classes accessed via reflection / AIDL
-keep class rikka.shizuku.** { *; }
-keep class rikka.sui.** { *; }
-keep class moe.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }

# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pixelpatcher.**$$serializer { *; }
-keepclassmembers class com.pixelpatcher.** {
    *** Companion;
}
-keepclasseswithmembers class com.pixelpatcher.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# System hidden APIs called reflectively via HiddenApiBypass / ServiceManager
-dontwarn android.os.ServiceManager
-dontwarn android.os.SystemProperties
-dontwarn android.app.ActivityManagerNative
-dontwarn android.app.IActivityManager
-dontwarn com.android.internal.telephony.**
