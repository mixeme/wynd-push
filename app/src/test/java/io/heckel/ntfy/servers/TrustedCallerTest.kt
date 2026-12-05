package io.heckel.ntfy.servers

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrustedCallerTest {
    private val pinned = "pinned-certificate-bytes".toByteArray()
    private val trusted = TrustedCaller(pinned)

    private val signatures = mutableMapOf(
        "mixeme.wynd" to arrayOf(pinned),
        "mixeme.wynd.debug" to arrayOf(pinned),
        "org.unifiedpush.example" to arrayOf("foreign-key".toByteArray())
    )

    private fun lookup(pkg: String): Array<ByteArray>? = signatures[pkg]

    @Test
    fun wyndReleaseAndDebugPackagesAreTrusted() {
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
    fun realWyndCertificateDecodesAndMatchesItself() {
        val pem = File("src/main/res/raw/wynd_android_cert.pem")
        assertTrue("Сертификат Wynd должен лежать в res/raw", pem.isFile)
        val der = TrustedCaller.decode(pem.inputStream())
        assertTrue(der.isNotEmpty())

        val real = TrustedCaller(der)
        assertTrue(real.isTrusted("mixeme.wynd") { arrayOf(der) })
        // DER, полученный из PEM второй раз, совпадает байт в байт.
        assertArrayEquals(der, TrustedCaller.decode(pem.inputStream()))
    }
}
