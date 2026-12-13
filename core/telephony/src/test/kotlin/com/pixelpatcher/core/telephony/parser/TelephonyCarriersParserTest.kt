package com.pixelpatcher.core.telephony.parser

import com.pixelpatcher.core.telephony.BearerBitmask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelephonyCarriersParserTest {

    @Test
    fun `parses real Pixel 10 MegaFon content query rows including comma-separated types`() {
        val raw = """
            Row: 0 _id=1, name=Megafon Internet, apn=internet, type=default,supl, protocol=IPV4V6, roaming_protocol=IPV4V6, bearer_bitmask=550663, mtu_v4=0, mtu_v6=0, user_editable=1, edited=1, numeric=25002, carrier_enabled=1
            Row: 1 _id=2, name=Megafon MMS, apn=mms, type=mms, protocol=IP, roaming_protocol=IP, bearer_bitmask=550663, mtu_v4=0, mtu_v6=0, user_editable=1, edited=1, numeric=25002, carrier_enabled=1
            Row: 2 _id=3, name=Megafon IMS, apn=ims, type=ims, protocol=IPV4V6, roaming_protocol=IPV4V6, bearer_bitmask=663552, mtu_v4=0, mtu_v6=0, user_editable=1, edited=1, numeric=25002, carrier_enabled=1
            Row: 3 _id=4, name=Megafon XCAP, apn=hos, type=xcap, protocol=IPV4V6, roaming_protocol=IPV4V6, bearer_bitmask=550663, mtu_v4=0, mtu_v6=0, user_editable=1, edited=1, numeric=25002, carrier_enabled=1
        """.trimIndent()

        val apns = TelephonyCarriersParser.parseRows(raw, subId = 2)

        assertEquals(4, apns.size)
        assertEquals(setOf("default", "supl"), apns[0].types)
        assertEquals("internet", apns[0].apn)

        val ims = apns[2]
        assertEquals(3L, ims.id)
        assertEquals("ims", ims.apn)
        assertEquals(BearerBitmask.LTE_IWLAN_NR, ims.bearerBitmask)
        assertEquals("LTE | IWLAN | NR", BearerBitmask.format(ims.bearerBitmask))
        assertEquals("IPV4V6", ims.protocol)

        val xcap = apns[3]
        assertEquals("hos", xcap.apn)
        assertTrue("xcap" in xcap.types)
    }
}
