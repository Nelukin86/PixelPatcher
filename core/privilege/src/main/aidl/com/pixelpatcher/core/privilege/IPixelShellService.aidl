package com.pixelpatcher.core.privilege;

import android.os.ParcelFileDescriptor;
import android.os.PersistableBundle;
import com.pixelpatcher.core.privilege.ShellExecResult;

interface IPixelShellService {
    // Shizuku reserved destroy transaction code (16777114 -> FIRST_CALL_TRANSACTION + 16777114 = 16777115)
    void destroy() = 16777114;

    int getUid() = 1;
    int getPid() = 2;
    String getSeLinuxContext() = 3;

    ShellExecResult executeCommand(in String[] argv, long timeoutMs) = 4;
    ShellExecResult readDumpsys(String service, in String[] args, long timeoutMs) = 5;
    ShellExecResult captureRadioLog(long durationMs, int maxLines) = 6;

    boolean probeHiddenApiMethod(String className, String methodName) = 7;
    boolean probeContentQuery(String uriString) = 8;

    // Android 16 QPR2+ / 17 shell permission delegation via IActivityManager
    boolean startShellPermissionDelegation(int targetUid, in String[] permissions) = 9;
    boolean stopShellPermissionDelegation() = 10;

    // Stage 3 Telephony IPC hooks executing inside UID 2000 / shell (or UID 0 / root)
    ShellExecResult overrideCarrierConfig(int subId, in PersistableBundle values, boolean persistent) = 11;
    ShellExecResult setSubscriptionProperty(int subId, String propKey, String propValue) = 12;
    ShellExecResult startInstrumentationNoRestart(String packageName, String runnerClass) = 13;

    // Zero-Binder-buffer streaming pipes for large dumpsys / logcat -b radio payloads (prevents TransactionTooLargeException)
    ParcelFileDescriptor openDumpsysStream(String service, in String[] args, long timeoutMs) = 14;
    ParcelFileDescriptor openRadioLogStream(long durationMs, int maxLines) = 15;
    ParcelFileDescriptor openRadioLogStreamSince(String sinceTimestamp, int maxLines) = 16;
}
