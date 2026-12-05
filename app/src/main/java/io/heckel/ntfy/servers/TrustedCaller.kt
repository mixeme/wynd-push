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
 * Проверка — пакет из списка Wynd и подпись, байт в байт равная публичному
 * сертификату Wynd Android (`res/raw/wynd_android_cert.pem`, копия
 * `android/wynd-android.cert.pem` основного репозитория; при смене ключа
 * подписи файл обновляется вместе с ним).
 */
class TrustedCaller(private val pinnedCertificate: ByteArray) {

    /**
     * True, когда [callingPackage] — пакет Wynd с подписью Wynd.
     * [signatureOf] возвращает байты подписей пакета или null, если пакета нет.
     */
    fun isTrusted(callingPackage: String?, signatureOf: (String) -> Array<ByteArray>?): Boolean {
        if (callingPackage !in WYND_PACKAGES) return false
        val signatures = signatureOf(callingPackage ?: return false) ?: return false
        return signatures.any { MessageDigest.isEqual(pinnedCertificate, it) }
    }

    companion object {
        /** Release и debug-оболочка Wynd (суффикс `.debug`). */
        val WYND_PACKAGES = setOf("mixeme.wynd", "mixeme.wynd.debug")

        @Volatile
        private var cached: ByteArray? = null

        /** DER-байты публичного сертификата Wynd Android; читается один раз. */
        fun pinnedCertificate(context: Context): ByteArray {
            cached?.let { return it }
            synchronized(this) {
                cached?.let { return it }
                context.resources.openRawResource(R.raw.wynd_android_cert).use { stream ->
                    val encoded = decode(stream)
                    cached = encoded
                    return encoded
                }
            }
        }

        /** PEM или DER из [stream] → DER-байты сертификата. */
        internal fun decode(stream: InputStream): ByteArray =
            CertificateFactory.getInstance("X.509").generateCertificate(stream).encoded
    }
}
