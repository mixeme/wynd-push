package io.heckel.ntfy.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateStoreTest {
    @Test
    fun bannerOnlyForVersionNewerThanInstalled() {
        // Следующая версия — баннер нужен; установленная и старая — нет.
        assertTrue(UpdateStore.shouldShow(1002, 1001))
        assertFalse(UpdateStore.shouldShow(1001, 1001))
        assertFalse(UpdateStore.shouldShow(1000, 1001))
    }
}
