package com.nyota.tv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentsStoreTest {
    private class MemoryStore : RecentPackagesStore {
        var value: String? = null
        override fun read(): String? = value
        override fun write(value: String?) {
            this.value = value
        }
    }

    @Test
    fun recordsMostRecentFirstWithoutDuplicates() {
        val store = RecentsStore(MemoryStore(), maxEntries = 3)
        store.record("a")
        store.record("b")
        store.record("a")
        assertEquals(listOf("a", "b"), store.packages())
        store.record("c")
        store.record("d")
        assertEquals(listOf("d", "c", "a"), store.packages())
    }
}
