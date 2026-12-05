package io.heckel.ntfy.servers

import android.content.Context
import io.heckel.ntfy.R
import java.io.InputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory

/**
 * Доверенный вызывающий экрана подтверждения (план 76, этап B).
 *
 * Вызов из Wynd применяет ensure/activate без экрана подтверждения; чужие
 * приложения проходят подтверждение, как раньше. Идентичность берётся из
 * `getCallingPackage()`: её ставит система по UID вызывающего (через
 * startActivityForResult), поэтому подменить её extra нельзя. Подделать
 * `EXTRA_REFERRER` можно, поэтому в решении о доверии он не участвует.
 *
 * Проверка — пакет из списка Wynd и подпись, байт в байт равная одному из
 * публичных сертификатов Wynd Android: выпуску (`res/raw/wynd_android_cert.pem`,
 * копия `android/wynd-android.cert.pem` основного репозитория) и отладочному
 * ключу (`wynd_android_debug_cert.pem` из `keys/wynd-debug.keystore`, им
 * подписаны debug-оболочки живых прогонов). Файлы обновляются вместе с
 * ключами.
 */
class TrustedCaller(private val pinnedCertificates: List<ByteArray>) {

    /**
     * True, когда [callingPackage] — пакет Wynd с подписью Wynd.
     * [signatureOf] возвращает байты подписей пакета или null, если пакета нет.
     */
    fun isTrusted(callingPackage: String?, signatureOf: (String) -> Array<ByteArray>?): Boolean {
        if (callingPackage !in WYND_PACKAGES) return false
        val signatures = signatureOf(callingPackage ?: return false) ?: return false
        return signatures.any { signature ->
            pinnedCertificates.any { MessageDigest.isEqual(it, signature) }
        }
    }

    companion object {
        /** Release и debug-оболочка Wynd (суффикс `.debug`). */
        val WYND_PACKAGES = setOf("mixeme.wynd", "mixeme.wynd.debug")

        private val CERT_RESOURCES = listOf(R.raw.wynd_android_cert, R.raw.wynd_android_debug_cert)

        @Volatile
        private var cached: List<ByteArray>? = null

        /** DER-байты публичных сертификатов Wynd Android; читаются один раз. */
        fun pinnedCertificates(context: Context): List<ByteArray> {
            cached?.let { return it }
            synchronized(this) {
                cached?.let { return it }
                val decoded = CERT_RESOURCES.map { resource ->
                    context.resources.openRawResource(resource).use { stream -> decode(stream) }
                }
                cached = decoded
                return decoded
            }
        }

        /** PEM или DER из [stream] → DER-байты сертификата. */
        internal fun decode(stream: InputStream): ByteArray =
            CertificateFactory.getInstance("X.509").generateCertificate(stream).encoded
    }
}
