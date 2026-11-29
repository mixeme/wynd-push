package io.heckel.ntfy.up

import kotlinx.coroutines.sync.Mutex

/**
 * Serializes UnifiedPush registration, unregistration and server switching.
 * All three read or change the active server and the subscription rows, so
 * they must not interleave (see ntfy-android issue #230).
 */
object UpSync {
    val mutex = Mutex()
}
