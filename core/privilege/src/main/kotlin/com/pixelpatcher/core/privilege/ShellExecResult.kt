package com.pixelpatcher.core.privilege

import android.os.Parcel
import android.os.Parcelable

/**
 * Parcelable IPC payload returned by [IPixelShellService] over Shizuku Binder.
 */
data class ShellExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val timedOut: Boolean = false
) : Parcelable {

    private constructor(parcel: Parcel) : this(
        exitCode = parcel.readInt(),
        stdout = parcel.readString().orEmpty(),
        stderr = parcel.readString().orEmpty(),
        durationMs = parcel.readLong(),
        timedOut = parcel.readByte() != 0.toByte()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeInt(exitCode)
        parcel.writeString(stdout)
        parcel.writeString(stderr)
        parcel.writeLong(durationMs)
        parcel.writeByte(if (timedOut) 1 else 0)
    }

    override fun describeContents(): Int = 0

    fun toCommandOutput(): CommandOutput = CommandOutput(
        exitCode = exitCode,
        stdout = stdout,
        stderr = stderr,
        durationMs = durationMs
    )

    companion object CREATOR : Parcelable.Creator<ShellExecResult> {
        override fun createFromParcel(parcel: Parcel): ShellExecResult = ShellExecResult(parcel)
        override fun newArray(size: Int): Array<ShellExecResult?> = arrayOfNulls(size)
    }
}
