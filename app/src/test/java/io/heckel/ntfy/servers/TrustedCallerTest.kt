package io.heckel.ntfy.servers

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrustedCallerTest {
    private val pinned = "pinned-certificate-bytes".toByteArray()
    private val pinnedDebug = "pinned-debug-certificate-bytes".toByteArray()
    private val trusted = TrustedCaller(listOf(pinned, pinnedDebug))

    private val signatures = mutableMapOf(
        "mixeme.wynd" to arrayOf(pinned),
        "mixeme.wynd.debug" to arrayOf(pinnedDebug),
        "org.unifiedpush.example" to arrayOf("foreign-key".toByteArray())
    )

    private fun lookup(pkg: String): Array<ByteArray>? = signatures[pkg]

    @Test
    fun wyndReleaseAndDebugPackagesAreTrusted() {
        // Release-оболочка подписана выпуском, debug — отладочным ключом.
        assertTrue(trusted.isTrusted("mixeme.wynd", ::lookup))
        assertTrue(trusted.isTrusted("mixeme.wynd.debug", ::lookup))
    }

    @Test
    fun foreignPackageIsNotTrustedEvenWithForeignSignature() {
        assertFalse(trusted.isTrusted("org.unifiedpush.example", ::lookup))
    }

    @Test
    fun spoofedPackageWithoutWyndSignatureIsNotTrusted() {
        // Пакет из списка, но подпись чужая: доверия нет.
        signatures["mixeme.wynd"] = arrayOf("re-signed-apk".toByteArray())
        assertFalse(trusted.isTrusted("mixeme.wynd", ::lookup))
    }

    @Test
    fun unknownPackageIsNotTrusted() {
        assertFalse(trusted.isTrusted("ru.mixeme.wynd", ::lookup))
        assertFalse(trusted.isTrusted("unknown.app", ::lookup))
    }

    @Test
    fun missingOrAnonymousCallerIsNotTrusted() {
        assertFalse(trusted.isTrusted(null, ::lookup))
        assertFalse(trusted.isTrusted("mixeme.wynd") { null })
    }

    @Test
    fun referrerExtraAloneCannotGrantTrust() {
        // Решение принимается только по getCallingPackage() и подписи;
        // реферер-строка в нём не участвует.
        assertFalse(trusted.isTrusted(null) { arrayOf(pinned) })
    }

    @Test
    fun realWyndCertificatesDecodeAndMatchThemselves() {
        val release = File("src/main/res/raw/wynd_android_cert.pem")
        val debug = File("src/main/res/raw/wynd_android_debug_cert.pem")
        assertTrue("Сертификаты Wynd должны лежать в res/raw", release.isFile && debug.isFile)

        val releaseDer = TrustedCaller.decode(release.inputStream())
        val debugDer = TrustedCaller.decode(debug.inputStream())
        assertTrue(releaseDer.isNotEmpty() && debugDer.isNotEmpty())

        val real = TrustedCaller(listOf(releaseDer, debugDer))
        assertTrue(real.isTrusted("mixeme.wynd") { arrayOf(releaseDer) })
        assertTrue(real.isTrusted("mixeme.wynd.debug") { arrayOf(debugDer) })
        // DER, полученный из PEM второй раз, совпадает байт в байт.
        assertArrayEquals(releaseDer, TrustedCaller.decode(release.inputStream()))
        assertArrayEquals(debugDer, TrustedCaller.decode(debug.inputStream()))
    }
}
