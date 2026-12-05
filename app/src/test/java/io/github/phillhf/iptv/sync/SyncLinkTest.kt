package io.github.phillhf.iptv.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ein Abgleich-Code darf nur auf Geräte im eigenen Netz zeigen, sonst könnten Zugangsdaten ins Internet gehen. */
class SyncLinkTest {
    private val token = "0123456789abcdef0123456789abcdef"
    private val key = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

    private fun link(hosts: String) = "klartv://sync?h=$hosts&p=4711&t=$token&k=$key&n=Wohnzimmer"

    @Test
    fun homeNetworkAccepted() {
        assertEquals(listOf("192.168.178.20", "10.0.0.5"), SyncLink.parse(link("192.168.178.20,10.0.0.5"))?.hosts)
        assertEquals(listOf("172.16.1.2"), SyncLink.parse(link("172.16.1.2"))?.hosts)
    }

    @Test
    fun internetRejected() {
        for (h in listOf("203.0.113.9", "evil.example.com", "192.168.1.2,8.8.8.8", "172.32.0.1", "192.168.1.256", "192.168.01.2", "")) {
            assertNull(h, SyncLink.parse(link(h)))
        }
    }

    @Test
    fun roundTrip() {
        val l = SyncLink(listOf("192.168.0.7"), 5000, token, ByteArray(32) { it.toByte() }, "Küche")
        assertEquals(l, SyncLink.parse(l.toUri()))
    }
}
