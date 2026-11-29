package io.heckel.ntfy.servers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test
    fun normalizesPlainHostToHttps() {
        assertEquals("https://push.example.net", ServerAddress.normalize("push.example.net"))
    }

    @Test
    fun stripsTrailingSlashAndLowercasesHost() {
        assertEquals("https://push.example.net", ServerAddress.normalize(" https://Push.Example.NET/ "))
    }

    @Test
    fun dropsDefaultPortAndKeepsCustomPort() {
        assertEquals("https://push.example.net", ServerAddress.normalize("https://push.example.net:443"))
        assertEquals("https://push.example.net:8443", ServerAddress.normalize("https://push.example.net:8443/"))
    }

    @Test
    fun acceptsPublicIpv4() {
        assertEquals("https://8.8.8.8", ServerAddress.normalize("https://8.8.8.8"))
    }

    @Test
    fun rejectsNonHttps() {
        assertNull(ServerAddress.normalize("http://push.example.net"))
    }

    @Test
    fun rejectsPathQueryFragmentAndUserInfo() {
        assertNull(ServerAddress.normalize("https://push.example.net/ntfy"))
        assertNull(ServerAddress.normalize("https://push.example.net?x=1"))
        assertNull(ServerAddress.normalize("https://push.example.net#frag"))
        assertNull(ServerAddress.normalize("https://user:pass@push.example.net"))
    }

    @Test
    fun rejectsLocalAndPrivateHosts() {
        assertNull(ServerAddress.normalize("https://localhost"))
        assertNull(ServerAddress.normalize("https://127.0.0.1"))
        assertNull(ServerAddress.normalize("https://10.0.0.5"))
        assertNull(ServerAddress.normalize("https://192.168.1.10"))
        assertNull(ServerAddress.normalize("https://172.16.0.1"))
        assertNull(ServerAddress.normalize("https://example"))
        assertNull(ServerAddress.normalize(""))
        assertNull(ServerAddress.normalize(null))
    }

    @Test
    fun publicHostChecks() {
        assertTrue(ServerAddress.isPublicHost("push.example.net"))
        assertTrue(ServerAddress.isPublicHost("8.8.8.8"))
        assertFalse(ServerAddress.isPublicHost("localhost"))
        assertFalse(ServerAddress.isPublicHost("printer.local"))
        assertFalse(ServerAddress.isPublicHost("192.168.1.1"))
        assertFalse(ServerAddress.isPublicHost("fe80::1"))
    }
}
