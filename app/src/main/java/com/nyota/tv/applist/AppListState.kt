package com.nyota.tv.applist

import java.util.Locale

data class AppListState(
    val filter: AppFilter = AppFilter.ALL,
    val sort: AppSort = AppSort.AZ,
    val query: String = ""
) {
    fun <T> apply(
        items: List<T>,
        favourites: Set<String>,
        packageName: (T) -> String,
        label: (T) -> String
    ): List<T> {
        val needle = query.trim().lowercase(Locale.ROOT)
        val visible = items.filter { item ->
            val pkg = packageName(item)
            val matchesFilter = when (filter) {
                AppFilter.ALL -> true
                AppFilter.FAVOURITES -> pkg in favourites
                AppFilter.OTHER -> pkg !in favourites
            }
            val matchesQuery = needle.isEmpty() ||
                label(item).lowercase(Locale.ROOT).contains(needle) ||
                pkg.lowercase(Locale.ROOT).contains(needle)
            matchesFilter && matchesQuery
        }

        val comparator = compareBy<T> { label(it).lowercase(Locale.ROOT) }
            .thenBy { packageName(it) }

        return when (sort) {
            AppSort.AZ -> visible.sortedWith(comparator)
            AppSort.ZA -> visible.sortedWith(comparator.reversed())
        }
    }
}
