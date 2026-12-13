package com.pixelpatcher.core.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PiiRedactorTest {

    @Test
    fun `redact masks IMEI IMSI ICCID phone numbers IPv4 and IPv6 while keeping loopback and SIP codes`() {
        val raw = """
            12-09 20:15:01.102 Local ADB: 127.0.0.1:5555
            imei=358240051111110 imsi:250010123456789 iccid=89701011234567890123
            From: <sip:+79161234567@ims.mnc001.mcc250.3gppnetwork.org>
            Caller: +7 (916) 555-44-33
            PDN ip=10.42.8.15 pcscf=2001:db8:85a3::8a2e:370:7334 link=fe80::1a2b:3c4d
            SIP/2.0 403 Forbidden
        """.trimIndent()

        val redacted = PiiRedactor.redact(raw)

        assertTrue(redacted.contains("20:15:01.102"))
        assertTrue(redacted.contains("127.0.0.1"))
        assertTrue(redacted.contains("SIP/2.0 403 Forbidden"))
        assertFalse(redacted.contains("358240051111110"))
        assertFalse(redacted.contains("250010123456789"))
        assertFalse(redacted.contains("89701011234567890123"))
        assertFalse(redacted.contains("79161234567"))
        assertFalse(redacted.contains("555-44-33"))
        assertFalse(redacted.contains("10.42.8.15"))
        assertFalse(redacted.contains("2001:db8:85a3"))
        assertFalse(redacted.contains("8a2e:370:7334"))
        assertFalse(redacted.contains("fe80::1a2b:3c4d"))
    }
}
