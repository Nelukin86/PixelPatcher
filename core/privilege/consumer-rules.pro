# Keep Shizuku UserService implementation & AIDL IPC classes intact for remote instantiation
-keep class com.pixelpatcher.core.privilege.shizuku.PixelShellUserService {
    public <init>(...);
    *;
}
-keep class com.pixelpatcher.core.privilege.IPixelShellService { *; }
-keep class com.pixelpatcher.core.privilege.IPixelShellService$** { *; }
-keep class com.pixelpatcher.core.privilege.ShellExecResult { *; }
-keep class rikka.shizuku.** { *; }
-keep class rikka.sui.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
