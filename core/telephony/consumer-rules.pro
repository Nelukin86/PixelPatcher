# Keep PixelInstrumentation intact for Android 16 QPR2+ / 17 INSTR_FLAG_NO_RESTART delegation
-keep class com.pixelpatcher.core.telephony.ims.PixelInstrumentation { *; }
-keep class com.pixelpatcher.core.telephony.preset.** { *; }
