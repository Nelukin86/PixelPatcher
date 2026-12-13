package com.pixelpatcher.core.privilege

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Executes a real live smoke test through the active [PrivilegeBridge]:
 * 1. `getprop ro.build.fingerprint`
 * 2. `dumpsys isub`
 * 3. `dumpsys carrier_config`
 */
@Singleton
class PrivilegeSmokeTestRunner @Inject constructor(
    private val privilegeBridge: PrivilegeBridge
) {
    suspend fun run(sanitizer: (String) -> String = { it }): SmokeTestReport {
        val backend = privilegeBridge.activeBackend.value
        val uid = (privilegeBridge.status.value as? PrivilegeStatus.Ready)?.uid

        val probes = listOf(
            runShellProbe(
                id = "build_fingerprint",
                commandLabel = "getprop ro.build.fingerprint",
                command = "getprop ro.build.fingerprint",
                sanitizer = sanitizer
            ),
            runDumpsysProbe(
                id = "dumpsys_isub",
                commandLabel = "dumpsys isub",
                service = "isub",
                sanitizer = sanitizer
            ),
            runDumpsysProbe(
                id = "dumpsys_carrier_config",
                commandLabel = "dumpsys carrier_config",
                service = "carrier_config",
                sanitizer = sanitizer
            )
        )

        return SmokeTestReport(
            backend = backend,
            uid = uid,
            timestampMs = System.currentTimeMillis(),
            probes = probes
        )
    }

    private suspend fun runShellProbe(
        id: String,
        commandLabel: String,
        command: String,
        sanitizer: (String) -> String
    ): SmokeProbeResult {
        val startNs = System.nanoTime()
        val result = privilegeBridge.executeShell(command, timeoutMs = 6_000L)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        return result.fold(
            onSuccess = { out ->
                val clean = sanitizer(formatPreview(out.stdout, maxLines = 3))
                val ok = out.isSuccess && out.stdout.isNotBlank()
                SmokeProbeResult(
                    id = id,
                    commandLabel = commandLabel,
                    passed = ok,
                    exitCode = out.exitCode,
                    durationMs = out.durationMs.takeIf { it > 0L } ?: elapsedMs,
                    preview = clean.ifBlank { sanitizer(out.stderr.take(200)).ifBlank { "(empty output)" } }
                )
            },
            onFailure = { err ->
                SmokeProbeResult(
                    id = id,
                    commandLabel = commandLabel,
                    passed = false,
                    exitCode = -1,
                    durationMs = elapsedMs,
                    preview = sanitizer(err.message ?: err.javaClass.simpleName)
                )
            }
        )
    }

    private suspend fun runDumpsysProbe(
        id: String,
        commandLabel: String,
        service: String,
        sanitizer: (String) -> String
    ): SmokeProbeResult {
        val startNs = System.nanoTime()
        val result = privilegeBridge.readDumpsys(service, timeoutMs = 8_000L)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        return result.fold(
            onSuccess = { stdout ->
                val ok = stdout.isNotBlank() && !stdout.contains("Can't find service:", ignoreCase = true)
                val lineCount = stdout.lineSequence().count()
                val snippet = sanitizer(formatPreview(stdout, maxLines = 4))
                val preview = if (ok) "$snippet\n($lineCount lines read)" else snippet
                SmokeProbeResult(
                    id = id,
                    commandLabel = commandLabel,
                    passed = ok,
                    exitCode = if (ok) 0 else -1,
                    durationMs = elapsedMs,
                    preview = preview
                )
            },
            onFailure = { err ->
                SmokeProbeResult(
                    id = id,
                    commandLabel = commandLabel,
                    passed = false,
                    exitCode = -1,
                    durationMs = elapsedMs,
                    preview = sanitizer(err.message ?: err.javaClass.simpleName)
                )
            }
        )
    }

    private fun formatPreview(raw: String, maxLines: Int): String {
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(maxLines)
            .joinToString("\n")
            .take(360)
    }
}
