package io.github.phillhf.iptv.server

import io.github.phillhf.iptv.platform.AppContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AuthTest {
    @Test
    fun manyFailuresLockOutsidersButNotHomeNetwork() {
        val auth = Auth(AppContext(Files.createTempDirectory("auth").toFile()))
        val now = System.currentTimeMillis()
        // Verteilter Angriff: viele Adressen, je ein Fehlversuch
        repeat(30) { auth.failed("203.0.113.$it", now) }
        assertTrue("Von außen gesperrt", auth.waitSeconds("198.51.100.1", local = false, now = now) > 0)
        assertEquals("Zu Hause weiter anmelden", 0L, auth.waitSeconds("192.168.1.20", local = true, now = now))
    }
}
