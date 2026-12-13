package com.pixelpatcher.core.diagnostics.parser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test reproducing the Android ART ICU4C (`com.android.icu.util.regex.PatternNative`)
 * crash where unescaped literal `}` or `]` outside character classes / quantifiers throws
 * `PatternSyntaxException` on device even though desktop OpenJDK `java.util.regex.Pattern` allows it.
 */
class AndroidIcuRegexCompatibilityTest {

    @Test
    fun detectorCatchesPreFixUnescapedBraceAndBracketBug() {
        val brokenPattern =
            """\[ImsServiceController:\s*componentName=ComponentInfo\{([^}]+)}.*?isBound=(true|false).*?]"""
        val violations = findAndroidIcuViolations(brokenPattern)
        assertTrue("Expected ICU violation for pre-fix pattern", violations.isNotEmpty())
    }

    @Test
    fun allDiagnosticParserRegexPatternsAreAndroidIcuSafe() {
        val allNamedPatterns = buildList {
            ImsStackDumpParser.allPatterns().forEachIndexed { idx, p ->
                add("ImsStackDumpParser[$idx]" to p)
            }
            PdnRegistryParser.allPatterns().forEachIndexed { idx, p ->
                add("PdnRegistryParser[$idx]" to p)
            }
            RadioLogSipParser.allPatterns().forEachIndexed { idx, p ->
                add("RadioLogSipParser[$idx]" to p)
            }
            WifiConnectionParser.allPatterns().forEachIndexed { idx, p ->
                add("WifiConnectionParser[$idx]" to p)
            }
            TelephonyDebugDumpParser.allPatterns().forEachIndexed { idx, p ->
                add("TelephonyDebugDumpParser[$idx]" to p)
            }
        }

        assertTrue(allNamedPatterns.isNotEmpty())
        for ((name, pattern) in allNamedPatterns) {
            // 1. Must compile on JVM
            Regex(pattern)
            // 2. Must have zero unescaped literal '}' or ']' that ICU4C rejects
            val violations = findAndroidIcuViolations(pattern)
            assertFalse(
                "Android ICU regex violation in $name: $violations\nPattern: $pattern",
                violations.isNotEmpty()
            )
        }
    }

    /**
     * Scans a regex pattern for unescaped literal `}` (not closing a `{m}` / `{m,n}` quantifier)
     * or unescaped literal `]` (not closing a `[...]` character class), both of which cause
     * `PatternSyntaxException` in Android's native ICU4C regex engine.
     */
    private fun findAndroidIcuViolations(pattern: String): List<String> {
        val violations = mutableListOf<String>()
        var inCharClass = false
        var i = 0
        while (i < pattern.length) {
            val ch = pattern[i]
            if (ch == '\\') {
                // Skip escaped character
                i += 2
                continue
            }
            if (inCharClass) {
                if (ch == ']') {
                    inCharClass = false
                }
                i++
                continue
            }
            when (ch) {
                '[' -> {
                    inCharClass = true
                    i++
                    // In char class, ']' immediately after '[' or '[^' is literal
                    if (i < pattern.length && pattern[i] == '^') i++
                    if (i < pattern.length && pattern[i] == ']') i++
                }
                ']' -> {
                    violations.add("Unescaped ']' at index $i")
                    i++
                }
                '{' -> {
                    // Valid quantifier: {n}, {n,}, {n,m}
                    val closeIdx = pattern.indexOf('}', i + 1)
                    if (closeIdx != -1) {
                        val body = pattern.substring(i + 1, closeIdx)
                        if (QUANTIFIER_BODY_REGEX.matches(body)) {
                            i = closeIdx + 1
                            continue
                        }
                    }
                    violations.add("Unescaped '{' at index $i")
                    i++
                }
                '}' -> {
                    violations.add("Unescaped '}' at index $i")
                    i++
                }
                else -> i++
            }
        }
        return violations
    }

    companion object {
        private val QUANTIFIER_BODY_REGEX = Regex("""^\d+(?:,\d*)?$""")
    }
}
