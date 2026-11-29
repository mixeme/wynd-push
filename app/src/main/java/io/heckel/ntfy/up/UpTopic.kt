package io.heckel.ntfy.up

import java.security.SecureRandom

/** Topic names for UnifiedPush subscriptions created by this deliverer. */
object UpTopic {
    private const val PREFIX = "up"
    private const val LENGTH = 12
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    fun new(): String {
        val random = SecureRandom()
        return PREFIX + (1..LENGTH)
            .map { ALPHABET[random.nextInt(ALPHABET.length)] }
            .joinToString("")
    }
}
