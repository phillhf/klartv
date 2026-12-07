package io.github.phillhf.iptv.data

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress

/** Nur Desktop: Android-Unit-Tests haben kein echtes org.json. Anbieter, die eine https-Adresse ausgeben, deren Server aber nur http spricht. */
class XtreamHttpsTest {
    private fun server(code: Int = 200, body: String) = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 5).apply {
        createContext("/") { ex ->
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        start()
    }

    @Test
    fun httpsAddressFallsBackToHttp() {
        val s = server(body = """{"user_info":{"auth":1,"status":"Active"},"server_info":{"timezone":"Europe/Berlin"}}""")
        try {
            val client = XtreamClient("https://127.0.0.1:${s.address.port}", "max", "geheim")
            assertEquals("Active", client.login().status)
            assertTrue(client.base, client.base.startsWith("http://"))
        } finally {
            s.stop(0)
        }
    }

    @Test
    fun wrongCredentialsStayAnError() {
        // So meldet der Server des Kollegen falsche Zugangsdaten
        val s = server(512, "")
        try {
            val e = runCatching { XtreamClient("http://127.0.0.1:${s.address.port}", "max", "falsch").login() }.exceptionOrNull()
            assertTrue(e.toString(), e is IOException && e.message!!.contains("Zugangsdaten"))
        } finally {
            s.stop(0)
        }
    }
}
