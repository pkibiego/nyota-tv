package com.nyota.tv.data

import android.content.Context

interface RecentPackagesStore {
    fun read(): String?
    fun write(value: String?)
}

class SharedPreferencesRecentPackagesStore(context: Context) : RecentPackagesStore {
    private val prefs = context.getSharedPreferences("nyota_recents", Context.MODE_PRIVATE)
    override fun read(): String? = prefs.getString("packages", null)
    override fun write(value: String?) {
        prefs.edit().apply {
            if (value == null) remove("packages") else putString("packages", value)
        }.apply()
    }
}

class RecentsStore(
    private val store: RecentPackagesStore,
    private val maxEntries: Int = 12
) {
    constructor(context: Context) : this(SharedPreferencesRecentPackagesStore(context))

    fun packages(): List<String> =
        store.read().orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(maxEntries)

    fun record(packageName: String) {
        if (packageName.isBlank()) return
        val updated = (listOf(packageName) + packages())
            .distinct()
            .take(maxEntries)
        store.write(updated.joinToString("\n"))
    }

    fun clear() {
        store.write(null)
    }
}
