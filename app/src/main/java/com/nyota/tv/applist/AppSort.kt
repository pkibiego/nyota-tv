package com.nyota.tv.applist

enum class AppSort(val label: String) {
    AZ("A–Z"),
    ZA("Z–A");

    fun toggled(): AppSort = if (this == AZ) ZA else AZ
}
