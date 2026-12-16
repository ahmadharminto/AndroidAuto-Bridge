package dev.caraalink.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotCarTest {
    @Test
    fun hotspotIsAWifiInterfaceNoNetworkUses() {
        assertTrue(HotspotCar.isHotspotInterface("ap0", setOf("ccmni0")))
        assertTrue(HotspotCar.isHotspotInterface("swlan0", setOf("wlan0")))
        assertTrue(HotspotCar.isHotspotInterface("wlan1", setOf("wlan0")))
        assertFalse(HotspotCar.isHotspotInterface("wlan0", setOf("wlan0")))
        assertFalse(HotspotCar.isHotspotInterface("ccmni1", emptySet()))
        assertFalse(HotspotCar.isHotspotInterface("p2p-wlan0-0", emptySet()))
    }

    @Test
    fun neighboursAreTheRestOfTheSubnet() {
        val hosts = HotspotCar.neighbours("10.1.2.201")
        assertEquals(253, hosts.size)
        assertEquals("10.1.2.1", hosts.first())
        assertEquals("10.1.2.254", hosts.last())
        assertFalse("10.1.2.201" in hosts)
    }
}
