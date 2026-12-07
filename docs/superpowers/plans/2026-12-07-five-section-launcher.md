# Five-Section Launcher Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the Stage 1 single-screen launcher with a D-pad-first five-section Android TV launcher (Home, All Apps, Protection, Quick Settings, System Settings), including search, responsive layout, status bar, and a truthful protection-state seam.

**Architecture:** One `MainActivity` hosts a status bar, a left `NavRailView`, and a content host. Each section is a focused custom view implementing `LauncherSectionView`. Pure logic lives in `applist`, `protection`, and `ui/LauncherLayout` so it can be unit-tested without Android views. No new app dependencies.

**Tech Stack:** Kotlin, Android SDK 28 minimum, target/compile SDK 35, Java 17, Gradle wrapper 8.12, AGP 8.7.3, Kotlin 2.0.21, JUnit 4, AndroidX Test (already present), platform Android views.

## Global Constraints

- `minSdk = 28` (Android 9), `compileSdk = 35`, `targetSdk = 35`.
- JDK 17 and the existing Gradle wrapper 8.12; do not change Gradle, AGP, or Kotlin versions.
- No new runtime dependencies. AndroidX Test dependencies already exist in `app/build.gradle.kts`.
- D-pad-first: every interactive control must be reachable and visibly focused.
- Protection must never show a fake `CONNECTED` or “protected” state. Sub-project 1 uses `NOT_CONFIGURED` only.
- Server-side work is out of scope for this plan. Future server hostname is `nyota.tands.co.ke`; the existing `production server` server must not be interfered with.
- Existing palette: `nyota_background`, `nyota_surface`, `nyota_surface_elevated`, `nyota_accent`, `nyota_text_primary`, `nyota_text_secondary`, `nyota_text_muted`, `nyota_success`.
- Existing app tile treatment (70 dp rounded icon well, 132 dp tile height) must be reused.
- Run `./gradlew :app:testDebugUnitTest` after every task. Run `./gradlew :app:connectedDebugAndroidTest` when a device is attached.
- Commit after each task. Do not amend earlier commits.

## File Structure

```text
app/src/main/java/com/nyota/tv/
├── MainActivity.kt                     shell: status bar, rail, content host,
│                                       section creation, Back handling
├── applist/
│   ├── AppFilter.kt                    ALL / FAVOURITES / OTHER
│   ├── AppSort.kt                      AZ / ZA
│   └── AppListState.kt                 pure filter + sort + search
├── protection/
│   ├── ProtectionState.kt              user-facing state labels
│   ├── ProtectionSnapshot.kt           tunnel / DNS / backend snapshot
│   └── ProtectionStatusProvider.kt     interface + NOT_CONFIGURED provider
├── system/
│   ├── ConnectivityMonitor.kt          Wi-Fi / Ethernet / Offline callbacks
│   └── SettingsLauncher.kt             native Settings intents + fallback
├── ui/
│   ├── AppTileView.kt                  existing tile, unchanged
│   ├── AppTileGrid.kt                  reusable GridLayout of AppTileView
│   ├── LauncherLayout.kt               pure responsive calculations
│   ├── LauncherSectionView.kt          section contract
│   ├── NavRailView.kt                  five-item rail
│   ├── StatusBarView.kt                brand, network, clock, protection chip
│   ├── Section.kt                      enum of five sections
│   └── screens/
│       ├── AllAppsScreenView.kt
│       ├── HomeScreenView.kt
│       ├── ProtectionScreenView.kt
│       ├── QuickSettingsScreenView.kt
│       └── SystemSettingsScreenView.kt
└── data/                               existing AppInfo / AppRepository / FavoritesStore
```

Test files:

```text
app/src/test/java/com/nyota/tv/applist/AppListStateTest.kt
app/src/test/java/com/nyota/tv/protection/ProtectionSnapshotTest.kt
app/src/test/java/com/nyota/tv/ui/LauncherLayoutTest.kt
app/src/androidTest/java/com/nyota/tv/MainActivityTest.kt          (updated)
app/src/androidTest/java/com/nyota/tv/NavRailTest.kt
app/src/androidTest/java/com/nyota/tv/AllAppsScreenTest.kt
app/src/androidTest/java/com/nyota/tv/SettingsLauncherTest.kt
```

---

### Task 1: Pure app-list filter, sort and search

**Files:**
- Create: `app/src/main/java/com/nyota/tv/applist/AppFilter.kt`
- Create: `app/src/main/java/com/nyota/tv/applist/AppSort.kt`
- Create: `app/src/main/java/com/nyota/tv/applist/AppListState.kt`
- Test: `app/src/test/java/com/nyota/tv/applist/AppListStateTest.kt`

**Interfaces:**
- Produces:
  - `enum class AppFilter(val label: String) { ALL, FAVOURITES, OTHER }`
  - `enum class AppSort(val label: String) { AZ, ZA; fun toggled(): AppSort }`
  - `data class AppListState(filter: AppFilter = ALL, sort: AppSort = AZ, query: String = "")`
  - `fun <T> AppListState.apply(items: List<T>, favourites: Set<String>, packageName: (T) -> String, label: (T) -> String): List<T>`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/java/com/nyota/tv/applist/AppListStateTest.kt`:

```kotlin
package com.nyota.tv.applist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppListStateTest {

    private data class TestApp(val packageName: String, val label: String)

    private val apps = listOf(
        TestApp("com.zeta", "Zeta"),
        TestApp("com.alpha", "alpha"),
        TestApp("com.beta", "Beta")
    )
    private val favourites = setOf("com.beta")

    private fun AppListState.resolve() =
        apply(apps, favourites, { it.packageName }, { it.label })

    @Test
    fun allFilterSortsByLabelCaseInsensitively() {
        val result = AppListState(filter = AppFilter.ALL, sort = AppSort.AZ).resolve()
        assertEquals(listOf("alpha", "Beta", "Zeta"), result.map { it.label })
    }

    @Test
    fun favouritesFilterKeepsOnlyFavourites() {
        val result = AppListState(filter = AppFilter.FAVOURITES).resolve()
        assertEquals(listOf("Beta"), result.map { it.label })
    }

    @Test
    fun otherFilterExcludesFavourites() {
        val result = AppListState(filter = AppFilter.OTHER).resolve()
        assertEquals(listOf("alpha", "Zeta"), result.map { it.label })
    }

    @Test
    fun zaSortReversesLabelOrder() {
        val result = AppListState(sort = AppSort.ZA).resolve()
        assertEquals(listOf("Zeta", "Beta", "alpha"), result.map { it.label })
    }

    @Test
    fun queryMatchesLabelAndPackageIgnoringCase() {
        assertEquals(listOf("alpha"), AppListState(query = "ALP").resolve().map { it.label })
        assertEquals(listOf("Zeta"), AppListState(query = "com.ze").resolve().map { it.label })
    }

    @Test
    fun queryIsTrimmedAndCombinesWithFilter() {
        val result = AppListState(filter = AppFilter.OTHER, query = "  a  ").resolve()
        assertEquals(listOf("alpha", "Zeta"), result.map { it.label })
    }

    @Test
    fun sortTogglesBetweenBothDirections() {
        assertEquals(AppSort.ZA, AppSort.AZ.toggled())
        assertEquals(AppSort.AZ, AppSort.ZA.toggled())
    }

    @Test
    fun unmatchedQueryReturnsEmptyList() {
        assertTrue(AppListState(query = "no-such-app").resolve().isEmpty())
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.applist.AppListStateTest' --no-daemon --console=plain
```

Expected: compilation failure because `AppFilter`, `AppSort` and `AppListState` do not exist.

- [ ] **Step 3: Write the minimal implementation**

Create `app/src/main/java/com/nyota/tv/applist/AppFilter.kt`:

```kotlin
package com.nyota.tv.applist

enum class AppFilter(val label: String) {
    ALL("All"),
    FAVOURITES("Favourites"),
    OTHER("Other")
}
```

Create `app/src/main/java/com/nyota/tv/applist/AppSort.kt`:

```kotlin
package com.nyota.tv.applist

enum class AppSort(val label: String) {
    AZ("A–Z"),
    ZA("Z–A");

    fun toggled(): AppSort = if (this == AZ) ZA else AZ
}
```

Create `app/src/main/java/com/nyota/tv/applist/AppListState.kt`:

```kotlin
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
```

- [ ] **Step 4: Run the test to verify it passes**

Run:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.applist.AppListStateTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nyota/tv/applist app/src/test/java/com/nyota/tv/applist
git commit -m "feat: add pure app list filter, sort and search"
```

---

### Task 2: Protection state model and not-configured provider

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/ProtectionState.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/ProtectionSnapshot.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/ProtectionStatusProvider.kt`
- Test: `app/src/test/java/com/nyota/tv/protection/ProtectionSnapshotTest.kt`

**Interfaces:**
- Produces:
  - `enum class ProtectionState(val label: String) { NOT_CONFIGURED, PERMISSION_REQUIRED, DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, ERROR, VPN_CONFLICT }`
  - `data class ProtectionSnapshot(tunnel, dns, backend, detail: String?, lastUpdatedMillis: Long?)`
  - `interface ProtectionStatusProvider { fun snapshot(): ProtectionSnapshot }`
  - `class NotConfiguredProtectionStatus : ProtectionStatusProvider`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/java/com/nyota/tv/protection/ProtectionSnapshotTest.kt`:

```kotlin
package com.nyota.tv.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtectionSnapshotTest {

    @Test
    fun defaultSnapshotIsNotConfiguredEverywhere() {
        val snapshot = NotConfiguredProtectionStatus().snapshot()
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.tunnel)
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.dns)
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.backend)
        assertNull(snapshot.detail)
        assertNull(snapshot.lastUpdatedMillis)
    }

    @Test
    fun statesExposeUserFacingLabels() {
        assertEquals("Not configured", ProtectionState.NOT_CONFIGURED.label)
        assertEquals("Permission required", ProtectionState.PERMISSION_REQUIRED.label)
        assertEquals("VPN conflict", ProtectionState.VPN_CONFLICT.label)
        assertEquals("Connected", ProtectionState.CONNECTED.label)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.protection.ProtectionSnapshotTest' --no-daemon --console=plain
```

Expected: compilation failure because the protection classes do not exist.

- [ ] **Step 3: Write the minimal implementation**

Create `app/src/main/java/com/nyota/tv/protection/ProtectionState.kt`:

```kotlin
package com.nyota.tv.protection

enum class ProtectionState(val label: String) {
    NOT_CONFIGURED("Not configured"),
    PERMISSION_REQUIRED("Permission required"),
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting"),
    ERROR("Error"),
    VPN_CONFLICT("VPN conflict")
}
```

Create `app/src/main/java/com/nyota/tv/protection/ProtectionSnapshot.kt`:

```kotlin
package com.nyota.tv.protection

data class ProtectionSnapshot(
    val tunnel: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val dns: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val backend: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val detail: String? = null,
    val lastUpdatedMillis: Long? = null
)
```

Create `app/src/main/java/com/nyota/tv/protection/ProtectionStatusProvider.kt`:

```kotlin
package com.nyota.tv.protection

interface ProtectionStatusProvider {
    fun snapshot(): ProtectionSnapshot
}

class NotConfiguredProtectionStatus : ProtectionStatusProvider {
    override fun snapshot(): ProtectionSnapshot = ProtectionSnapshot()
}
```

- [ ] **Step 4: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.protection.ProtectionSnapshotTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nyota/tv/protection app/src/test/java/com/nyota/tv/protection
git commit -m "feat: add protection snapshot model and not-configured provider"
```

---

### Task 3: Responsive layout calculations

**Files:**
- Create: `app/src/main/java/com/nyota/tv/ui/LauncherLayout.kt`
- Test: `app/src/test/java/com/nyota/tv/ui/LauncherLayoutTest.kt`

**Interfaces:**
- Produces:
  - `object LauncherLayout`
  - `fun railWidthDp(screenWidthDp: Int): Int`
  - `fun contentWidthDp(screenWidthDp: Int): Int`
  - `fun columnsFor(contentWidthDp: Int): Int`
  - `fun columnsForScreen(screenWidthDp: Int): Int`
  - `fun contentWidthPx(screenWidthPx: Int, screenWidthDp: Int, density: Float, horizontalPaddingDp: Int = 32): Int`
  - `fun tileWidthPx(contentWidthPx: Int, columns: Int, tileMarginPx: Int): Int`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/java/com/nyota/tv/ui/LauncherLayoutTest.kt`:

```kotlin
package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun railWidthUsesScreenWidthBreakpoints() {
        assertEquals(160, LauncherLayout.railWidthDp(640))
        assertEquals(180, LauncherLayout.railWidthDp(960))
        assertEquals(220, LauncherLayout.railWidthDp(1920))
    }

    @Test
    fun columnsUseContentWidthBreakpoints() {
        assertEquals(3, LauncherLayout.columnsFor(480))
        assertEquals(3, LauncherLayout.columnsFor(699))
        assertEquals(5, LauncherLayout.columnsFor(700))
        assertEquals(5, LauncherLayout.columnsFor(1399))
        assertEquals(7, LauncherLayout.columnsFor(1400))
    }

    @Test
    fun contentWidthSubtractsRail() {
        assertEquals(780, LauncherLayout.contentWidthDp(960))
        assertEquals(480, LauncherLayout.contentWidthDp(640))
        assertEquals(1700, LauncherLayout.contentWidthDp(1920))
    }

    @Test
    fun screenColumnsMatchCommonTvWidths() {
        assertEquals(3, LauncherLayout.columnsForScreen(640))
        assertEquals(5, LauncherLayout.columnsForScreen(960))
        assertEquals(7, LauncherLayout.columnsForScreen(1920))
    }

    @Test
    fun contentWidthPxSubtractsRailAndPadding() {
        // 1920 px at density 2: rail 180 dp = 360 px, padding 32 dp each side = 128 px.
        assertEquals(1432, LauncherLayout.contentWidthPx(1920, 960, 2f))
    }

    @Test
    fun tileWidthRemovesMarginsAndNeverGoesBelowOne() {
        assertEquals(246, LauncherLayout.tileWidthPx(1432, 5, 20))
        assertEquals(1, LauncherLayout.tileWidthPx(10, 5, 20))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.ui.LauncherLayoutTest' --no-daemon --console=plain
```

Expected: compilation failure because `LauncherLayout` does not exist.

- [ ] **Step 3: Write the minimal implementation**

Create `app/src/main/java/com/nyota/tv/ui/LauncherLayout.kt`:

```kotlin
package com.nyota.tv.ui

object LauncherLayout {

    fun railWidthDp(screenWidthDp: Int): Int = when {
        screenWidthDp >= 1400 -> 220
        screenWidthDp < 700 -> 160
        else -> 180
    }

    fun contentWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp - railWidthDp(screenWidthDp)).coerceAtLeast(0)

    fun columnsFor(contentWidthDp: Int): Int = when {
        contentWidthDp >= 1400 -> 7
        contentWidthDp >= 700 -> 5
        else -> 3
    }

    fun columnsForScreen(screenWidthDp: Int): Int =
        columnsFor(contentWidthDp(screenWidthDp))

    fun contentWidthPx(
        screenWidthPx: Int,
        screenWidthDp: Int,
        density: Float,
        horizontalPaddingDp: Int = 32
    ): Int {
        val railPx = (railWidthDp(screenWidthDp) * density).toInt()
        val paddingPx = (horizontalPaddingDp * 2 * density).toInt()
        return (screenWidthPx - railPx - paddingPx).coerceAtLeast(1)
    }

    fun tileWidthPx(contentWidthPx: Int, columns: Int, tileMarginPx: Int): Int =
        ((contentWidthPx - tileMarginPx * 2 * columns) / columns).coerceAtLeast(1)
}
```

- [ ] **Step 4: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests 'com.nyota.tv.ui.LauncherLayoutTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nyota/tv/ui/LauncherLayout.kt app/src/test/java/com/nyota/tv/ui/LauncherLayoutTest.kt
git commit -m "feat: add responsive launcher layout calculations"
```

---

### Task 4: Shell, nav rail, status bar and connectivity

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Modify: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/nyota/tv/ui/Section.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/LauncherSectionView.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/NavRailView.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/StatusBarView.kt`
- Create: `app/src/main/java/com/nyota/tv/system/ConnectivityMonitor.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/PlaceholderSectionView.kt` (temporary)
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/NavRailTest.kt`

**Interfaces:**
- Produces:
  - `enum class Section(val label: String, val id: Int)` with HOME, ALL_APPS, PROTECTION, QUICK_SETTINGS, SYSTEM_SETTINGS.
  - `interface LauncherSectionView { val root: View; fun onShown(); fun focusFirst() }`
  - `class NavRailView(context: Context)` with `onSectionSelected`, `onSectionEntered`, `setSelected(Section)`, `focusItem(Section)`.
  - `class StatusBarView(context: Context)` with `setNetwork(ConnectivityMonitor.NetworkType)`, `setProtection(ProtectionSnapshot)`, `startClock()`, `stopClock()`.
  - `class ConnectivityMonitor(context: Context)` with `start(onChanged)`, `stop()`.
  - `MainActivity` with `section_content`, nav and status IDs.

- [ ] **Step 1: Add resource IDs**

Modify `app/src/main/res/values/ids.xml` to:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <item name="favorites_grid" type="id" />
    <item name="apps_grid" type="id" />
    <item name="app_count" type="id" />
    <item name="refresh_button" type="id" />
    <item name="section_content" type="id" />
    <item name="section_placeholder_title" type="id" />
    <item name="nav_home" type="id" />
    <item name="nav_all_apps" type="id" />
    <item name="nav_protection" type="id" />
    <item name="nav_quick_settings" type="id" />
    <item name="nav_system_settings" type="id" />
    <item name="status_network" type="id" />
    <item name="status_clock" type="id" />
    <item name="status_protection" type="id" />
</resources>
```

- [ ] **Step 2: Add the network-state permission**

Add this line to `app/src/main/AndroidManifest.xml` immediately after the opening `<manifest ...>` tag:

```xml
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

- [ ] **Step 3: Create the section contract and enum**

Create `app/src/main/java/com/nyota/tv/ui/Section.kt`:

```kotlin
package com.nyota.tv.ui

import com.nyota.tv.R

enum class Section(val label: String, val id: Int) {
    HOME("Home", R.id.nav_home),
    ALL_APPS("All Apps", R.id.nav_all_apps),
    PROTECTION("Protection", R.id.nav_protection),
    QUICK_SETTINGS("Quick Settings", R.id.nav_quick_settings),
    SYSTEM_SETTINGS("System Settings", R.id.nav_system_settings)
}
```

Create `app/src/main/java/com/nyota/tv/ui/LauncherSectionView.kt`:

```kotlin
package com.nyota.tv.ui

import android.view.View

interface LauncherSectionView {
    val root: View
    fun onShown() {}
    fun focusFirst()
}
```

- [ ] **Step 4: Create the nav rail**

Create `app/src/main/java/com/nyota/tv/ui/NavRailView.kt`:

```kotlin
package com.nyota.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R

class NavRailView(context: Context) : LinearLayout(context) {

    var onSectionSelected: (Section) -> Unit = {}
    var onSectionEntered: (Section) -> Unit = {}

    private val items = linkedMapOf<Section, NavItemView>()

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(R.color.nyota_surface))
        setPadding(dp(12), dp(16), dp(12), dp(16))

        Section.entries.forEach { section ->
            val item = NavItemView(context, section)
            items[section] = item
            addView(item, LayoutParams(LayoutParams.MATCH_PARENT, dp(56)).apply {
                bottomMargin = dp(6)
            })
        }
        setSelected(Section.HOME)
    }

    fun setSelected(section: Section) {
        items.forEach { (candidate, item) -> item.setSectionSelected(candidate == section) }
    }

    fun focusItem(section: Section) {
        items[section]?.requestFocus()
    }

    private inner class NavItemView(context: Context, private val section: Section) :
        LinearLayout(context) {

        private val marker = TextView(context)
        private val label = TextView(context)

        init {
            id = section.id
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = section.label

            marker.text = "✦"
            marker.textSize = 16f
            marker.gravity = Gravity.CENTER
            addView(marker, LayoutParams(dp(28), LayoutParams.MATCH_PARENT))

            label.text = section.label
            label.textSize = 16f
            label.gravity = Gravity.CENTER_VERTICAL
            label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            addView(label, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

            setOnClickListener {
                onSectionSelected(section)
                onSectionEntered(section)
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) onSectionSelected(section)
                refresh()
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_UP &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)
                ) {
                    onSectionEntered(section)
                    true
                } else {
                    false
                }
            }
            refresh()
        }

        fun setSectionSelected(selected: Boolean) {
            isSelected = selected
            refresh()
        }

        private fun refresh() {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(
                    if (isSelected) context.getColor(R.color.nyota_surface_elevated)
                    else Color.TRANSPARENT
                )
                if (isFocused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
            }
            val active = isSelected || isFocused
            marker.setTextColor(
                context.getColor(if (active) R.color.nyota_accent else R.color.nyota_text_muted)
            )
            label.setTextColor(
                context.getColor(
                    if (active) R.color.nyota_text_primary else R.color.nyota_text_secondary
                )
            )
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 5: Create the status bar and connectivity monitor**

Create `app/src/main/java/com/nyota/tv/system/ConnectivityMonitor.kt`:

```kotlin
package com.nyota.tv.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

class ConnectivityMonitor(context: Context) {

    enum class NetworkType(val label: String) {
        WIFI("Wi-Fi"),
        ETHERNET("Ethernet"),
        OFFLINE("Offline")
    }

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start(onChanged: (NetworkType) -> Unit) {
        stop()
        onChanged(currentType())
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onChanged(typeFor(connectivityManager.getNetworkCapabilities(network)))
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                onChanged(typeFor(networkCapabilities))
            }

            override fun onLost(network: Network) {
                onChanged(currentType())
            }
        }
        callback = networkCallback
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
    }

    fun stop() {
        callback?.let { networkCallback ->
            runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        }
        callback = null
    }

    private fun currentType(): NetworkType {
        val network = connectivityManager.activeNetwork ?: return NetworkType.OFFLINE
        return typeFor(connectivityManager.getNetworkCapabilities(network))
    }

    private fun typeFor(capabilities: NetworkCapabilities?): NetworkType = when {
        capabilities == null -> NetworkType.OFFLINE
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
        else -> NetworkType.OFFLINE
    }
}
```

Create `app/src/main/java/com/nyota/tv/ui/StatusBarView.kt`:

```kotlin
package com.nyota.tv.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.system.ConnectivityMonitor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StatusBarView(context: Context) : LinearLayout(context) {

    private val networkView = TextView(context)
    private val clockView = TextView(context)
    private val protectionView = TextView(context)
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            clockView.text = currentTime()
            handler.postDelayed(this, 30_000)
        }
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(32), 0, dp(32), 0)

        val brand = TextView(context).apply {
            text = "✦  NYOTA"
            textSize = 24f
            setTextColor(context.getColor(R.color.nyota_accent))
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(brand, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        networkView.id = R.id.status_network
        styleStatus(networkView)
        addView(networkView)

        clockView.id = R.id.status_clock
        styleStatus(clockView)
        addView(clockView)

        protectionView.id = R.id.status_protection
        styleStatus(protectionView)
        protectionView.text = "● Not configured"
        addView(protectionView)
    }

    fun setNetwork(type: ConnectivityMonitor.NetworkType) {
        networkView.text = type.label
    }

    fun setProtection(snapshot: ProtectionSnapshot) {
        protectionView.text = "● ${snapshot.tunnel.label}"
    }

    fun startClock() {
        handler.removeCallbacks(clockTick)
        clockTick.run()
    }

    fun stopClock() {
        handler.removeCallbacks(clockTick)
    }

    private fun styleStatus(view: TextView) {
        view.textSize = 13f
        view.setTextColor(context.getColor(R.color.nyota_text_secondary))
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPadding(dp(20), 0, 0, 0)
    }

    private fun currentTime(): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 6: Create a temporary section view**

Create `app/src/main/java/com/nyota/tv/ui/screens/PlaceholderSectionView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.ui.LauncherSectionView

/** Temporary section body used until Tasks 5–8 install the real screens. */
class PlaceholderSectionView(context: Context, private val title: String) :
    LinearLayout(context), LauncherSectionView {

    private val action = Button(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(32), dp(20), dp(32), dp(20))

        val heading = TextView(context).apply {
            id = R.id.section_placeholder_title
            text = title
            textSize = 30f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            gravity = Gravity.CENTER
        }
        addView(heading)

        action.text = "Placeholder"
        action.isFocusable = true
        addView(action)
    }

    override val root get() = this as android.view.View

    override fun focusFirst() {
        action.requestFocus()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 7: Replace the shell in MainActivity**

Replace the entire contents of `app/src/main/java/com/nyota/tv/MainActivity.kt` with:

```kotlin
package com.nyota.tv

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.protection.NotConfiguredProtectionStatus
import com.nyota.tv.protection.ProtectionStatusProvider
import com.nyota.tv.system.ConnectivityMonitor
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.NavRailView
import com.nyota.tv.ui.Section
import com.nyota.tv.ui.StatusBarView
import com.nyota.tv.ui.screens.PlaceholderSectionView

class MainActivity : android.app.Activity() {

    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var protectionStatus: ProtectionStatusProvider
    private lateinit var statusBar: StatusBarView
    private lateinit var navRail: NavRailView
    private lateinit var contentHost: FrameLayout
    private lateinit var connectivityMonitor: ConnectivityMonitor

    private val sections = mutableMapOf<Section, LauncherSectionView>()
    private val lastFocused = mutableMapOf<Section, View?>()
    private var currentSection = Section.HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appRepository = AppRepository(this)
        favoritesStore = FavoritesStore(this)
        protectionStatus = NotConfiguredProtectionStatus()
        connectivityMonitor = ConnectivityMonitor(this)
        buildShell()
        showSection(Section.HOME, focus = false)
    }

    override fun onResume() {
        super.onResume()
        connectivityMonitor.start { statusBar.setNetwork(it) }
        statusBar.startClock()
        statusBar.setProtection(protectionStatus.snapshot())
    }

    override fun onPause() {
        connectivityMonitor.stop()
        statusBar.stopClock()
        super.onPause()
    }

    override fun onBackPressed() {
        when {
            currentSection != Section.HOME -> {
                showSection(Section.HOME, focus = false)
                navRail.focusItem(Section.HOME)
            }
            !navRail.hasFocus() -> navRail.focusItem(currentSection)
            else -> Unit
        }
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.nyota_wallpaper)
        }

        statusBar = StatusBarView(this)
        root.addView(statusBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(56)
        ))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        navRail = NavRailView(this)
        navRail.onSectionSelected = { showSection(it, focus = false) }
        navRail.onSectionEntered = { showSection(it, focus = true) }
        body.addView(navRail, LinearLayout.LayoutParams(
            dp(LauncherLayout.railWidthDp(resources.configuration.screenWidthDp)),
            LinearLayout.LayoutParams.MATCH_PARENT
        ))

        contentHost = FrameLayout(this).apply {
            id = R.id.section_content
            setPadding(dp(32), dp(20), dp(32), dp(20))
        }
        body.addView(contentHost, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.MATCH_PARENT,
            1f
        ))

        root.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        setContentView(root)
    }

    private fun showSection(section: Section, focus: Boolean) {
        if (section != currentSection) {
            lastFocused[currentSection] = contentHost.findFocus()
        }
        currentSection = section
        navRail.setSelected(section)

        val sectionView = sections.getOrPut(section) { createSection(section) }
        if (sectionView.root.parent == null) {
            contentHost.addView(sectionView.root, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        sections.forEach { (candidate, view) ->
            view.root.visibility = if (candidate == section) View.VISIBLE else View.GONE
        }
        sectionView.onShown()

        if (focus) {
            val remembered = lastFocused[section]
            if (remembered != null && remembered.isAttachedToWindow && remembered.isShown) {
                remembered.requestFocus()
            } else {
                sectionView.focusFirst()
            }
        }
    }

    private fun createSection(section: Section): LauncherSectionView =
        PlaceholderSectionView(this, section.label)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

> The placeholder factory is replaced in Task 9. `appRepository` and `favoritesStore` are retained now so later tasks do not re-create them.

- [ ] **Step 8: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/NavRailTest.kt`:

```kotlin
package com.nyota.tv

import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavRailTest {

    @Test
    fun railSelectsSectionsAndStatusIsHonest() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<FrameLayout>(R.id.section_content)
                assertNotNull(content)

                listOf(
                    R.id.nav_all_apps,
                    R.id.nav_protection,
                    R.id.nav_quick_settings,
                    R.id.nav_system_settings
                ).forEach { assertNotNull(activity.findViewById<android.view.View>(it)) }

                activity.findViewById<android.view.View>(R.id.nav_all_apps).performClick()
                assertTrue("content host must have a section attached", content.childCount > 0)

                val chip = activity.findViewById<TextView>(R.id.status_protection)
                assertTrue(chip.text.toString().contains("Not configured"))
                assertTrue(activity.findViewById<TextView>(R.id.status_clock).text.isNotBlank())
                assertNotNull(activity.findViewById<TextView>(R.id.status_network))

                activity.onBackPressed()
                assertTrue("Back must leave a section attached", content.childCount > 0)
            }
        }
    }
}
```

- [ ] **Step 9: Run the instrumentation test to verify it fails**

With the Mi TV Stick connected:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.NavRailTest' --no-daemon --console=plain
```

Expected: fails before Step 7 is applied. If you applied Steps 1–7 first, this test should pass; if it fails, fix the shell before continuing.

- [ ] **Step 10: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.NavRailTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 11: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/res/values/ids.xml \
  app/src/main/java/com/nyota/tv/MainActivity.kt \
  app/src/main/java/com/nyota/tv/ui/Section.kt \
  app/src/main/java/com/nyota/tv/ui/LauncherSectionView.kt \
  app/src/main/java/com/nyota/tv/ui/NavRailView.kt \
  app/src/main/java/com/nyota/tv/ui/StatusBarView.kt \
  app/src/main/java/com/nyota/tv/ui/screens/PlaceholderSectionView.kt \
  app/src/main/java/com/nyota/tv/system/ConnectivityMonitor.kt \
  app/src/androidTest/java/com/nyota/tv/NavRailTest.kt
git commit -m "feat: add five-section shell, nav rail and status bar"
```

---

### Task 5: Reusable app tile grid and Home section

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Create: `app/src/main/java/com/nyota/tv/ui/AppTileGrid.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/HomeScreenTest.kt`

**Interfaces:**
- Produces:
  - `class AppTileGrid(context: Context)` with `bind(apps, favourites, columns, tileWidthPx, onLaunch, onToggleFavourite)`.
  - `class HomeScreenView(context, onLaunch: (AppInfo) -> Unit, onToggleFavourite: (AppInfo) -> Unit, onOpenProtection: () -> Unit, onOpenAllApps: () -> Unit)` with `bind(apps, favourites, snapshot)`.
- Consumes: `AppTileView`, `LauncherLayout`, `ProtectionSnapshot`, `AppInfo`.

- [ ] **Step 1: Add Home resource IDs**

Append these items inside the existing `<resources>` element of `app/src/main/res/values/ids.xml`:

```xml
    <item name="home_favourites_grid" type="id" />
    <item name="home_favourites_hint" type="id" />
    <item name="home_protection_status" type="id" />
    <item name="home_protection_button" type="id" />
    <item name="home_apps_grid" type="id" />
    <item name="home_view_all_apps" type="id" />
```

- [ ] **Step 2: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/HomeScreenTest.kt`:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @Test
    fun homeShowsProtectionSummaryAndAppPreview() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))

                val status = activity.findViewById<TextView>(R.id.home_protection_status)
                assertTrue(status.text.toString().contains("Not configured"))

                val preview = activity.findViewById<GridLayout>(R.id.home_apps_grid)
                assertTrue("device must expose at least one app for the preview", preview.childCount > 0)
            }
        }
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.HomeScreenTest' --no-daemon --console=plain
```

Expected: failure because the Home views and IDs are not implemented yet.

- [ ] **Step 4: Create the reusable tile grid**

Create `app/src/main/java/com/nyota/tv/ui/AppTileGrid.kt`:

```kotlin
package com.nyota.tv.ui

import android.content.Context
import android.view.KeyEvent
import android.widget.GridLayout
import com.nyota.tv.data.AppInfo

class AppTileGrid(context: Context) : GridLayout(context) {

    init {
        rowCount = UNDEFINED
        useDefaultMargins = false
        alignmentMode = ALIGN_BOUNDS
    }

    fun bind(
        apps: List<AppInfo>,
        favourites: Set<String>,
        columns: Int,
        tileWidthPx: Int,
        onLaunch: (AppInfo) -> Unit,
        onToggleFavourite: (AppInfo) -> Unit
    ) {
        removeAllViews()
        columnCount = columns
        apps.forEach { app ->
            val tile = AppTileView(context).apply {
                bind(app, app.packageName in favourites)
                setOnClickListener { onLaunch(app) }
                setOnLongClickListener {
                    onToggleFavourite(app)
                    true
                }
                setOnKeyListener { _, keyCode, event ->
                    val handled = event.action == KeyEvent.ACTION_UP &&
                        (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BUTTON_Y)
                    if (handled) onToggleFavourite(app)
                    handled
                }
            }
            addView(tile, LayoutParams().apply {
                width = tileWidthPx
                height = dp(132)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            })
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 5: Create the Home section**

Create `app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.data.AppInfo
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.ui.AppTileGrid
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView

class HomeScreenView(
    context: Context,
    private val onLaunch: (AppInfo) -> Unit,
    private val onToggleFavourite: (AppInfo) -> Unit,
    private val onOpenProtection: () -> Unit,
    private val onOpenAllApps: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val favouritesHint = TextView(context).apply {
        id = R.id.home_favourites_hint
        text = "Your favourite apps will appear here. Focus an app and press MENU to add it."
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }
    private val favouritesGrid = AppTileGrid(context).apply { id = R.id.home_favourites_grid }
    private val protectionStatus = TextView(context).apply {
        id = R.id.home_protection_status
        textSize = 15f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val protectionButton = Button(context).apply {
        id = R.id.home_protection_button
        text = "View protection"
        isFocusable = true
        setOnClickListener { onOpenProtection() }
    }
    private val appsGrid = AppTileGrid(context).apply { id = R.id.home_apps_grid }
    private val viewAllButton = Button(context).apply {
        id = R.id.home_view_all_apps
        text = "View all apps"
        isFocusable = true
        setOnClickListener { onOpenAllApps() }
    }

    private var apps: List<AppInfo> = emptyList()
    private var favourites: Set<String> = emptySet()

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
    }

    fun bind(apps: List<AppInfo>, favourites: Set<String>, snapshot: ProtectionSnapshot) {
        this.apps = apps
        this.favourites = favourites
        render(snapshot)
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            favouritesGrid.childCount > 0 -> favouritesGrid.getChildAt(0).requestFocus()
            appsGrid.childCount > 0 -> appsGrid.getChildAt(0).requestFocus()
            else -> protectionButton.requestFocus()
        }
    }

    private fun build() {
        content.addView(title("Your TV. Your space.", 30f), matchWrap(top = dp(4)))
        content.addView(subtitle("Your applications, ready when you are."), matchWrap())
        content.addView(heading("Favourites"), matchHeight(dp(30), top = dp(10)))
        content.addView(favouritesHint, matchWrap())
        content.addView(favouritesGrid, matchWrap())

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(context.getColor(R.color.nyota_surface))
                setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
            }
        }
        card.addView(heading("Protection"))
        card.addView(protectionStatus, matchWrap(top = dp(6)))
        card.addView(
            TextView(context).apply {
                text = "DNS-only filtering is not set up. Video and ordinary traffic never pass through the VPS."
                textSize = 13f
                setTextColor(context.getColor(R.color.nyota_text_muted))
            },
            matchWrap(top = dp(4))
        )
        card.addView(protectionButton, wrapWrap(top = dp(10)))
        content.addView(card, matchWrap(top = dp(16)))

        content.addView(heading("All applications"), matchHeight(dp(30), top = dp(16)))
        content.addView(appsGrid, matchWrap())
        content.addView(viewAllButton, wrapWrap(top = dp(8)))
    }

    private fun render(snapshot: ProtectionSnapshot) {
        val columns = LauncherLayout.columnsForScreen(resources.configuration.screenWidthDp)
        val contentWidth = LauncherLayout.contentWidthPx(
            resources.displayMetrics.widthPixels,
            resources.configuration.screenWidthDp,
            resources.displayMetrics.density
        )
        val tileWidth = LauncherLayout.tileWidthPx(contentWidth, columns, dp(5))

        val favouriteApps = apps.filter { it.packageName in favourites }
        val hasFavourites = favouriteApps.isNotEmpty()
        favouritesHint.visibility = if (hasFavourites) View.GONE else View.VISIBLE
        favouritesGrid.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesGrid.bind(favouriteApps, favourites, columns, tileWidth, onLaunch, onToggleFavourite)

        appsGrid.bind(apps.take(columns), favourites, columns, tileWidth, onLaunch, onToggleFavourite)
        protectionStatus.text = "● ${snapshot.tunnel.label}"
    }

    private fun title(text: String, size: Float): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun subtitle(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 15f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

    private fun heading(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 19f
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun matchHeight(height: Int, top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        height
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 6: Wire Home into MainActivity**

Modify `MainActivity.kt`:

1. Add imports:

```kotlin
import android.widget.Toast
import com.nyota.tv.data.AppInfo
import com.nyota.tv.ui.screens.HomeScreenView
```

2. Add fields after `connectivityMonitor`:

```kotlin
    private var apps: List<AppInfo> = emptyList()
    private var homeScreen: HomeScreenView? = null
```

3. In `onCreate`, after `showSection(Section.HOME, focus = false)` add:

```kotlin
        refreshData()
```

4. In `onResume`, after `statusBar.setProtection(protectionStatus.snapshot())` add:

```kotlin
        refreshData()
```

5. Replace `createSection` with:

```kotlin
    private fun createSection(section: Section): LauncherSectionView = when (section) {
        Section.HOME -> HomeScreenView(
            this,
            ::launchApp,
            ::toggleFavourite,
            { showSection(Section.PROTECTION, focus = true) },
            { showSection(Section.ALL_APPS, focus = true) }
        ).also { homeScreen = it }
        else -> PlaceholderSectionView(this, section.label)
    }
```

6. Add these methods before `dp`:

```kotlin
    private fun refreshData() {
        apps = appRepository.getLaunchableApps()
        val favourites = favoritesStore.getFavorites()
        val snapshot = protectionStatus.snapshot()
        statusBar.setProtection(snapshot)
        homeScreen?.bind(apps, favourites, snapshot)
    }

    private fun launchApp(app: AppInfo) {
        if (!appRepository.launch(app.packageName)) {
            Toast.makeText(this, "Unable to launch ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFavourite(app: AppInfo) {
        val nowFavourite = favoritesStore.toggle(app.packageName)
        Toast.makeText(
            this,
            if (nowFavourite) getString(R.string.favorite_added)
            else getString(R.string.favorite_removed),
            Toast.LENGTH_SHORT
        ).show()
        refreshData()
    }
```

- [ ] **Step 7: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.HomeScreenTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/res/values/ids.xml \
  app/src/main/java/com/nyota/tv/ui/AppTileGrid.kt \
  app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt \
  app/src/main/java/com/nyota/tv/MainActivity.kt \
  app/src/androidTest/java/com/nyota/tv/HomeScreenTest.kt
git commit -m "feat: add Home section with favourites, protection summary and app preview"
```

---

### Task 6: All Apps section with filters, sort and search

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/AllAppsScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/AllAppsScreenTest.kt`

**Interfaces:**
- Produces:
  - `class AllAppsScreenView(context, onLaunch: (AppInfo) -> Unit, onToggleFavourite: (AppInfo) -> Unit)` with `bind(apps, favourites)`.
- Consumes: `AppListState`, `AppFilter`, `AppSort`, `AppTileGrid`, `LauncherLayout`.

- [ ] **Step 1: Add All Apps resource IDs**

Append these items inside the existing `<resources>` element of `app/src/main/res/values/ids.xml`:

```xml
    <item name="all_apps_count" type="id" />
    <item name="filter_all" type="id" />
    <item name="filter_favourites" type="id" />
    <item name="filter_other" type="id" />
    <item name="sort_button" type="id" />
    <item name="search_field" type="id" />
    <item name="search_clear" type="id" />
    <item name="all_apps_grid" type="id" />
    <item name="all_apps_empty" type="id" />
```

- [ ] **Step 2: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/AllAppsScreenTest.kt`:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AllAppsScreenTest {

    @Test
    fun filtersSortsAndSearchesTheGrid() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()

                val grid = activity.findViewById<GridLayout>(R.id.all_apps_grid)
                val count = activity.findViewById<TextView>(R.id.all_apps_count)
                val search = activity.findViewById<EditText>(R.id.search_field)
                val sort = activity.findViewById<View>(R.id.sort_button)
                val empty = activity.findViewById<View>(R.id.all_apps_empty)

                assertTrue("grid should contain apps", grid.childCount > 0)
                assertTrue(count.text.toString().endsWith("apps"))

                assertEquals("A–Z", (sort as TextView).text.toString())
                sort.performClick()
                assertEquals("Z–A", sort.text.toString())
                sort.performClick()
                assertEquals("A–Z", sort.text.toString())

                search.setText("zzzz-no-match")
                assertEquals(View.VISIBLE, empty.visibility)
                assertTrue(count.text.toString().startsWith("0 of"))

                search.setText("")
                assertEquals(View.GONE, empty.visibility)
                assertTrue(grid.childCount > 0)

                activity.findViewById<View>(R.id.filter_favourites).performClick()
                assertTrue(count.text.toString().endsWith("apps"))
                activity.findViewById<View>(R.id.filter_all).performClick()
                assertTrue(grid.childCount > 0)
            }
        }
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.AllAppsScreenTest' --no-daemon --console=plain
```

Expected: failure because the All Apps screen and IDs are not implemented.

- [ ] **Step 4: Implement the All Apps screen**

Create `app/src/main/java/com/nyota/tv/ui/screens/AllAppsScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.applist.AppFilter
import com.nyota.tv.applist.AppListState
import com.nyota.tv.applist.AppSort
import com.nyota.tv.data.AppInfo
import com.nyota.tv.ui.AppTileGrid
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView

class AllAppsScreenView(
    context: Context,
    private val onLaunch: (AppInfo) -> Unit,
    private val onToggleFavourite: (AppInfo) -> Unit
) : LinearLayout(context), LauncherSectionView {

    private var state = AppListState()
    private var apps: List<AppInfo> = emptyList()
    private var favourites: Set<String> = emptySet()

    private val countView = TextView(context).apply {
        id = R.id.all_apps_count
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
        gravity = Gravity.CENTER_VERTICAL
    }
    private val filterButtons = mapOf(
        AppFilter.ALL to filterButton("All", R.id.filter_all, AppFilter.ALL),
        AppFilter.FAVOURITES to filterButton("Favourites", R.id.filter_favourites, AppFilter.FAVOURITES),
        AppFilter.OTHER to filterButton("Other", R.id.filter_other, AppFilter.OTHER)
    )
    private val sortButton = Button(context).apply {
        id = R.id.sort_button
        text = AppSort.AZ.label
        isFocusable = true
        setOnClickListener {
            state = state.copy(sort = state.sort.toggled())
            render()
        }
    }
    private val searchField = EditText(context).apply {
        id = R.id.search_field
        hint = "Search apps"
        singleLine = true
        textSize = 14f
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setTextColor(context.getColor(R.color.nyota_text_primary))
        setHintTextColor(context.getColor(R.color.nyota_text_muted))
        isFocusable = true
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                state = state.copy(query = s?.toString().orEmpty())
                render()
            }
        })
        setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                post {
                    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }
    private val clearButton = Button(context).apply {
        id = R.id.search_clear
        text = "Clear"
        isFocusable = true
        setOnClickListener { searchField.setText("") }
    }
    private val grid = AppTileGrid(context).apply { id = R.id.all_apps_grid }
    private val scroll = ScrollView(context).apply {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(grid)
    }
    private val emptyView = TextView(context).apply {
        id = R.id.all_apps_empty
        text = "No applications match"
        textSize = 16f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    init {
        orientation = VERTICAL
        build()
    }

    fun bind(apps: List<AppInfo>, favourites: Set<String>) {
        this.apps = apps
        this.favourites = favourites
        render()
    }

    override val root: View get() = this

    override fun focusFirst() {
        filterButtons[state.filter]?.requestFocus()
    }

    private fun build() {
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = "All applications"
            textSize = 24f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        header.addView(countView)
        addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))

        val filterRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterButtons.values.forEach { button ->
            filterRow.addView(button, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(38)
            ).apply { rightMargin = dp(8) })
        }
        filterRow.addView(sortButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(38)
        ))
        addView(filterRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(42)
        ).apply { topMargin = dp(8) })

        val searchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(44), 1f))
        searchRow.addView(clearButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(38)
        ).apply { leftMargin = dp(8) })
        addView(searchRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply { topMargin = dp(8) })

        val body = FrameLayout(context)
        body.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        body.addView(emptyView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { topMargin = dp(8) })
    }

    private fun render() {
        val visible = state.apply(apps, favourites, { it.packageName }, { it.label })
        val columns = LauncherLayout.columnsForScreen(resources.configuration.screenWidthDp)
        val contentWidth = LauncherLayout.contentWidthPx(
            resources.displayMetrics.widthPixels,
            resources.configuration.screenWidthDp,
            resources.displayMetrics.density
        )
        val tileWidth = LauncherLayout.tileWidthPx(contentWidth, columns, dp(5))

        grid.bind(visible, favourites, columns, tileWidth, onLaunch, onToggleFavourite)
        countView.text = "${visible.size} of ${apps.size} apps"
        emptyView.text = when {
            state.query.isNotBlank() -> "No applications match \"${state.query}\""
            state.filter != AppFilter.ALL ->
                "No applications match the ${state.filter.label.lowercase()} filter"
            else -> "No applications match"
        }
        emptyView.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        scroll.visibility = if (visible.isEmpty()) View.GONE else View.VISIBLE
        sortButton.text = state.sort.label
        clearButton.visibility = if (state.query.isEmpty()) View.GONE else View.VISIBLE
        filterButtons.forEach { (filter, button) -> styleFilter(button, filter) }
    }

    private fun filterButton(text: String, id: Int, filter: AppFilter): Button =
        Button(context).apply {
            this.id = id
            this.text = text
            isFocusable = true
            setOnClickListener {
                state = state.copy(filter = filter)
                render()
            }
            setOnFocusChangeListener { _, _ -> styleFilter(this, filter) }
        }

    private fun styleFilter(button: Button, filter: AppFilter) {
        val active = state.filter == filter
        button.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(
                if (active) context.getColor(R.color.nyota_surface_elevated)
                else android.graphics.Color.TRANSPARENT
            )
            if (button.isFocused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
        }
        button.setTextColor(
            context.getColor(if (active) R.color.nyota_accent else R.color.nyota_text_secondary)
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 5: Wire All Apps into MainActivity**

Modify `MainActivity.kt`:

1. Add import:

```kotlin
import com.nyota.tv.ui.screens.AllAppsScreenView
```

2. Add field:

```kotlin
    private var allAppsScreen: AllAppsScreenView? = null
```

3. In `createSection`, add the `ALL_APPS` branch before `else`:

```kotlin
        Section.ALL_APPS -> AllAppsScreenView(this, ::launchApp, ::toggleFavourite).also {
            allAppsScreen = it
            it.bind(apps, favoritesStore.getFavorites())
        }
```

4. In `refreshData`, after `homeScreen?.bind(...)`, add:

```kotlin
        allAppsScreen?.bind(apps, favourites)
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.AllAppsScreenTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/res/values/ids.xml \
  app/src/main/java/com/nyota/tv/ui/screens/AllAppsScreenView.kt \
  app/src/main/java/com/nyota/tv/MainActivity.kt \
  app/src/androidTest/java/com/nyota/tv/AllAppsScreenTest.kt
git commit -m "feat: add All Apps section with filters, sort and search"
```

---

### Task 7: Protection section with honest not-configured state

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`

**Interfaces:**
- Produces:
  - `class ProtectionScreenView(context, onBackHome: () -> Unit)` with `bind(snapshot: ProtectionSnapshot)`.
- Consumes: `ProtectionSnapshot`, `ProtectionState`.

- [ ] **Step 1: Add Protection resource IDs**

Append these items inside the existing `<resources>` element of `app/src/main/res/values/ids.xml`:

```xml
    <item name="protection_tunnel_status" type="id" />
    <item name="protection_dns_status" type="id" />
    <item name="protection_backend_status" type="id" />
    <item name="protection_setup_button" type="id" />
    <item name="protection_back_home" type="id" />
```

- [ ] **Step 2: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionScreenTest {

    @Test
    fun protectionIsHonestlyNotConfigured() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_protection).performClick()

                listOf(
                    R.id.protection_tunnel_status,
                    R.id.protection_dns_status,
                    R.id.protection_backend_status
                ).forEach { id ->
                    assertEquals(
                        "Not configured",
                        activity.findViewById<TextView>(id).text.toString()
                    )
                }

                val setup = activity.findViewById<Button>(R.id.protection_setup_button)
                assertFalse("setup must be disabled until Nyota Control exists", setup.isEnabled)

                val body = activity.findViewById<View>(R.id.section_content)
                assertTrue(body.findViewById<TextView>(R.id.protection_tunnel_status) != null)
                assertFalse("must not claim a connected tunnel", body.text().contains("Connected"))

                activity.findViewById<View>(R.id.protection_back_home).performClick()
                assertNotNull(
                    "Back to Home must attach the Home section",
                    activity.findViewById<View>(R.id.home_apps_grid)
                )
            }
        }
    }

    private fun View.text(): String {
        if (this is TextView) return text.toString()
        if (this is android.view.ViewGroup) {
            return (0 until childCount).joinToString(" ") { getChildAt(it).text() }
        }
        return ""
    }
}
```

> The final assertion is intentionally simple: after “Back to Home”, the Home section is attached and its protection button exists.

- [ ] **Step 3: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.ProtectionScreenTest' --no-daemon --console=plain
```

Expected: failure because the Protection screen and IDs are not implemented.

- [ ] **Step 4: Implement the Protection screen**

Create `app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.ui.LauncherSectionView

class ProtectionScreenView(
    context: Context,
    private val onBackHome: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)
    private val setupButton = Button(context).apply {
        id = R.id.protection_setup_button
        text = "Set up protection"
        isEnabled = false
    }
    private val backButton = Button(context).apply {
        id = R.id.protection_back_home
        text = "Back to Home"
        isFocusable = true
        setOnClickListener { onBackHome() }
    }

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
    }

    fun bind(snapshot: ProtectionSnapshot) {
        tunnelStatus.text = snapshot.tunnel.label
        dnsStatus.text = snapshot.dns.label
        backendStatus.text = snapshot.backend.label
    }

    override val root: View get() = this

    override fun focusFirst() {
        backButton.requestFocus()
    }

    private fun build() {
        content.addView(title("Protection not set up", 30f), matchWrap(top = dp(4)))
        content.addView(
            body("Nyota Protect and Nyota Control must be installed and enrolled before a DNS tunnel can be configured."),
            matchWrap(top = dp(8))
        )

        content.addView(statusRow("VPN tunnel", tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow("DNS filtering", dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow("Nyota Control backend", backendStatus), matchWrap(top = dp(8)))

        content.addView(setupButton, wrapWrap(top = dp(18)))
        content.addView(
            body("Requires Nyota Control and Nyota Protect. This build does not connect automatically."),
            matchWrap(top = dp(6))
        )

        content.addView(heading("What DNS-only protection means"), matchWrap(top = dp(22)))
        content.addView(
            bullet("Only DNS requests travel through the VPS. Video and ordinary app traffic stay direct."),
            matchWrap(top = dp(6))
        )
        content.addView(
            bullet("This is not a full VPN and does not hide your IP address or location."),
            matchWrap()
        )
        content.addView(
            bullet("First-party/in-stream ads, hard-coded IPs, Private DNS, and app-level DoH/DoT may bypass filtering."),
            matchWrap()
        )

        content.addView(backButton, wrapWrap(top = dp(22)))
    }

    private fun statusRow(label: String, value: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(context.getColor(R.color.nyota_surface))
                setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
            }
            addView(TextView(context).apply {
                text = label
                textSize = 15f
                setTextColor(context.getColor(R.color.nyota_text_primary))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
        }

    private fun statusValue(id: Int): TextView = TextView(context).apply {
        this.id = id
        text = "Not configured"
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
        gravity = Gravity.END
    }

    private fun title(text: String, size: Float): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun heading(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 18f
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun body(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

    private fun bullet(text: String): TextView = body("•  $text")

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

- [ ] **Step 5: Wire Protection into MainActivity**

Modify `MainActivity.kt`:

1. Add import:

```kotlin
import com.nyota.tv.ui.screens.ProtectionScreenView
```

2. Add field:

```kotlin
    private var protectionScreen: ProtectionScreenView? = null
```

3. Add the `PROTECTION` branch in `createSection`:

```kotlin
        Section.PROTECTION -> ProtectionScreenView(this) {
            showSection(Section.HOME, focus = true)
        }.also {
            protectionScreen = it
            it.bind(protectionStatus.snapshot())
        }
```

4. In `refreshData`, after the All Apps bind, add:

```kotlin
        protectionScreen?.bind(snapshot)
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.ProtectionScreenTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/res/values/ids.xml \
  app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt \
  app/src/main/java/com/nyota/tv/MainActivity.kt \
  app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt
git commit -m "feat: add honest not-configured Protection section"
```

---

### Task 8: Settings launcher, Quick Settings and System Settings

**Files:**
- Modify: `app/src/main/res/values/ids.xml`
- Create: `app/src/main/java/com/nyota/tv/system/SettingsLauncher.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/SettingsShortcutScreenView.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/QuickSettingsScreenView.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/screens/SystemSettingsScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Test: `app/src/androidTest/java/com/nyota/tv/SettingsLauncherTest.kt`

**Interfaces:**
- Produces:
  - `data class SettingsShortcut(val id: Int, val label: String, val description: String, val action: String)`
  - `class SettingsLauncher(context)` with `destinationFor(action: String): Intent` and `open(action: String): Result`.
  - `open class SettingsShortcutScreenView(context, title, shortcuts, launcher)` implementing `LauncherSectionView`.
  - `class QuickSettingsScreenView(context, launcher)` and `class SystemSettingsScreenView(context, launcher)`.

- [ ] **Step 1: Add settings resource IDs**

Append these items inside the existing `<resources>` element of `app/src/main/res/values/ids.xml`:

```xml
    <item name="quick_wifi" type="id" />
    <item name="quick_bluetooth" type="id" />
    <item name="quick_display" type="id" />
    <item name="quick_sound" type="id" />
    <item name="quick_apps" type="id" />
    <item name="system_network" type="id" />
    <item name="system_date" type="id" />
    <item name="system_accessibility" type="id" />
    <item name="system_about" type="id" />
```

- [ ] **Step 2: Write the failing instrumentation test**

Create `app/src/androidTest/java/com/nyota/tv/SettingsLauncherTest.kt`:

```kotlin
package com.nyota.tv

import android.provider.Settings
import android.view.View
import androidx.test.core.app.ActivityScenario
import android.content.pm.ApplicationInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.system.SettingsLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsLauncherTest {

    @Test
    fun destinationsAndShortcutTilesExist() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val launcher = SettingsLauncher(activity)
                listOf(
                    Settings.ACTION_WIFI_SETTINGS,
                    Settings.ACTION_BLUETOOTH_SETTINGS,
                    Settings.ACTION_DISPLAY_SETTINGS,
                    Settings.ACTION_SOUND_SETTINGS,
                    Settings.ACTION_APPLICATION_SETTINGS,
                    Settings.ACTION_WIRELESS_SETTINGS,
                    Settings.ACTION_DATE_SETTINGS,
                    Settings.ACTION_ACCESSIBILITY_SETTINGS,
                    Settings.ACTION_DEVICE_INFO_SETTINGS
                ).forEach { action ->
                    launcher.destinationFor(action)?.let { intent ->
                        assertEquals(action, intent.action)
                        val systemFlags =
                            ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                        assertTrue(
                            "settings intent must target a system app",
                            activity.packageManager
                                .getApplicationInfo(intent.component!!.packageName, 0)
                                .flags and systemFlags != 0
                        )
                    }
                }

                activity.findViewById<View>(R.id.nav_quick_settings).performClick()
                listOf(
                    R.id.quick_wifi,
                    R.id.quick_bluetooth,
                    R.id.quick_display,
                    R.id.quick_sound,
                    R.id.quick_apps
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }

                activity.findViewById<View>(R.id.nav_system_settings).performClick()
                listOf(
                    R.id.system_network,
                    R.id.system_date,
                    R.id.system_accessibility,
                    R.id.system_about
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }
            }
        }
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.SettingsLauncherTest' --no-daemon --console=plain
```

Expected: failure because `SettingsLauncher` and the screens do not exist.

- [ ] **Step 4: Implement SettingsLauncher**

Create `app/src/main/java/com/nyota/tv/system/SettingsLauncher.kt`:

```kotlin
package com.nyota.tv.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.provider.Settings

class SettingsLauncher(private val context: Context) {

    enum class Result {
        DIRECT,
        FALLBACK,
        FAILED
    }

    /**
     * Resolves a settings action to an explicit system-app component.
     * Returning null means no trusted system activity handles the action.
     * Do NOT use resolveActivity alone: a third-party app could register a
     * matching intent filter and hijack the settings launch.
     */
    fun destinationFor(action: String): Intent? =
        trustedSystemActivity(action)?.let { explicitIntent(action, it) }

    fun open(action: String): Result {
        val direct = destinationFor(action)
        if (direct != null) {
            return start(direct, Result.DIRECT)
        }

        val fallback = destinationFor(Settings.ACTION_SETTINGS) ?: return Result.FAILED
        return start(fallback, Result.FALLBACK)
    }

    private fun trustedSystemActivity(action: String): ResolveInfo? {
        val intent = Intent(action).addCategory(Intent.CATEGORY_DEFAULT)
        return context.packageManager.queryIntentActivities(intent, 0)
            .firstOrNull { info ->
                val flags = info.activityInfo.applicationInfo.flags
                flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
                    flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
            }
    }

    private fun explicitIntent(action: String, info: ResolveInfo): Intent =
        Intent(action).apply {
            component = ComponentName(info.activityInfo.packageName, info.activityInfo.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun start(intent: Intent, success: Result): Result =
        try {
            context.startActivity(intent)
            success
        } catch (_: Exception) {
            Result.FAILED
        }
}
```

- [ ] **Step 5: Implement the shortcut screen base and the two screens**

Create `app/src/main/java/com/nyota/tv/ui/screens/SettingsShortcutScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.LauncherSectionView

data class SettingsShortcut(
    val id: Int,
    val label: String,
    val description: String,
    val action: String
)

open class SettingsShortcutScreenView(
    context: Context,
    title: String,
    private val shortcuts: List<SettingsShortcut>,
    private val launcher: SettingsLauncher
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tiles = mutableListOf<View>()

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build(title)
    }

    override val root: View get() = this

    override fun focusFirst() {
        tiles.firstOrNull()?.requestFocus()
    }

    private fun build(title: String) {
        content.addView(TextView(context).apply {
            text = title
            textSize = 30f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, matchWrap(top = dp(4)))

        content.addView(TextView(context).apply {
            text = "These shortcut to the TV's native Android settings. Nyota does not fake or silently change restricted settings."
            textSize = 14f
            setTextColor(context.getColor(R.color.nyota_text_secondary))
        }, matchWrap(top = dp(6)))

        shortcuts.forEach { shortcut ->
            val tile = shortcutTile(shortcut)
            tiles += tile
            content.addView(tile, matchWrap(top = dp(10)))
        }
    }

    private fun shortcutTile(shortcut: SettingsShortcut): LinearLayout =
        LinearLayout(context).apply {
            id = shortcut.id
            orientation = VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(18), dp(14), dp(18), dp(14))
            contentDescription = shortcut.label
            background = tileBackground(focused = false)

            addView(TextView(context).apply {
                text = shortcut.label
                textSize = 17f
                setTextColor(context.getColor(R.color.nyota_text_primary))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(context).apply {
                text = shortcut.description
                textSize = 13f
                setTextColor(context.getColor(R.color.nyota_text_muted))
            })

            setOnFocusChangeListener { _, hasFocus ->
                background = tileBackground(focused = hasFocus)
            }
            setOnClickListener {
                val result = launcher.open(shortcut.action)
                if (result != SettingsLauncher.Result.DIRECT) {
                    Toast.makeText(
                        context,
                        "This TV does not expose that settings screen directly",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

    private fun tileBackground(focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(context.getColor(R.color.nyota_surface))
            if (focused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
            else setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
        }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
```

Create `app/src/main/java/com/nyota/tv/ui/screens/QuickSettingsScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.provider.Settings
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher

class QuickSettingsScreenView(
    context: Context,
    launcher: SettingsLauncher
) : SettingsShortcutScreenView(
    context,
    "Quick Settings",
    listOf(
        SettingsShortcut(
            R.id.quick_wifi,
            "Wi-Fi",
            "Open network and Wi-Fi settings",
            Settings.ACTION_WIFI_SETTINGS
        ),
        SettingsShortcut(
            R.id.quick_bluetooth,
            "Bluetooth",
            "Open Bluetooth settings",
            Settings.ACTION_BLUETOOTH_SETTINGS
        ),
        SettingsShortcut(
            R.id.quick_display,
            "Display",
            "Open display and picture settings",
            Settings.ACTION_DISPLAY_SETTINGS
        ),
        SettingsShortcut(
            R.id.quick_sound,
            "Sound",
            "Open sound and audio settings",
            Settings.ACTION_SOUND_SETTINGS
        ),
        SettingsShortcut(
            R.id.quick_apps,
            "Installed Apps",
            "Open the installed applications list",
            Settings.ACTION_APPLICATION_SETTINGS
        )
    ),
    launcher
)
```

Create `app/src/main/java/com/nyota/tv/ui/screens/SystemSettingsScreenView.kt`:

```kotlin
package com.nyota.tv.ui.screens

import android.content.Context
import android.provider.Settings
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher

class SystemSettingsScreenView(
    context: Context,
    launcher: SettingsLauncher
) : SettingsShortcutScreenView(
    context,
    "System Settings",
    listOf(
        SettingsShortcut(
            R.id.system_network,
            "Network & Internet",
            "Open network, Wi-Fi and internet settings",
            Settings.ACTION_WIRELESS_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_date,
            "Date & Time",
            "Open date, time and time-zone settings",
            Settings.ACTION_DATE_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_accessibility,
            "Accessibility",
            "Open accessibility options",
            Settings.ACTION_ACCESSIBILITY_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_about,
            "About",
            "Open device information and build details",
            Settings.ACTION_DEVICE_INFO_SETTINGS
        )
    ),
    launcher
)
```

- [ ] **Step 6: Wire the settings screens into MainActivity**

Modify `MainActivity.kt`:

1. Add imports:

```kotlin
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.screens.QuickSettingsScreenView
import com.nyota.tv.ui.screens.SystemSettingsScreenView
```

2. Add field after `allAppsScreen`:

```kotlin
    private lateinit var settingsLauncher: SettingsLauncher
```

3. In `onCreate`, after `connectivityMonitor = ConnectivityMonitor(this)` add:

```kotlin
        settingsLauncher = SettingsLauncher(this)
```

4. Add the branches in `createSection` before `else`:

```kotlin
        Section.QUICK_SETTINGS -> QuickSettingsScreenView(this, settingsLauncher)
        Section.SYSTEM_SETTINGS -> SystemSettingsScreenView(this, settingsLauncher)
```

- [ ] **Step 7: Run the test to verify it passes**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:connectedDebugAndroidTest --tests 'com.nyota.tv.SettingsLauncherTest' --no-daemon --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/res/values/ids.xml \
  app/src/main/java/com/nyota/tv/system/SettingsLauncher.kt \
  app/src/main/java/com/nyota/tv/ui/screens/SettingsShortcutScreenView.kt \
  app/src/main/java/com/nyota/tv/ui/screens/QuickSettingsScreenView.kt \
  app/src/main/java/com/nyota/tv/ui/screens/SystemSettingsScreenView.kt \
  app/src/main/java/com/nyota/tv/MainActivity.kt \
  app/src/androidTest/java/com/nyota/tv/SettingsLauncherTest.kt
git commit -m "feat: add Quick Settings and System Settings shortcuts"
```

---

### Task 9: Remove placeholders, update integration tests and documentation

**Files:**
- Delete: `app/src/main/java/com/nyota/tv/ui/screens/PlaceholderSectionView.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/MainActivityTest.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/NavRailTest.kt`
- Create: `app/src/androidTest/java/com/nyota/tv/FocusNavigationTest.kt`
- Modify: `README.md`
- Modify: `CHANGELOG.md`

**Interfaces:**
- Consumes: all section views from Tasks 5–8.
- Produces: final exhaustive `createSection`, updated integration tests, device-verified documentation.

- [ ] **Step 1: Remove the placeholder and make the section factory exhaustive**

Delete `app/src/main/java/com/nyota/tv/ui/screens/PlaceholderSectionView.kt`.

In `MainActivity.kt`:

1. Remove the import:

```kotlin
import com.nyota.tv.ui.screens.PlaceholderSectionView
```

2. Replace `createSection` with:

```kotlin
    private fun createSection(section: Section): LauncherSectionView = when (section) {
        Section.HOME -> HomeScreenView(
            this,
            ::launchApp,
            ::toggleFavourite,
            { showSection(Section.PROTECTION, focus = true) },
            { showSection(Section.ALL_APPS, focus = true) }
        ).also { homeScreen = it }

        Section.ALL_APPS -> AllAppsScreenView(this, ::launchApp, ::toggleFavourite).also {
            allAppsScreen = it
            it.bind(apps, favoritesStore.getFavorites())
        }

        Section.PROTECTION -> ProtectionScreenView(this) {
            showSection(Section.HOME, focus = true)
        }.also {
            protectionScreen = it
            it.bind(protectionStatus.snapshot())
        }

        Section.QUICK_SETTINGS -> QuickSettingsScreenView(this, settingsLauncher)

        Section.SYSTEM_SETTINGS -> SystemSettingsScreenView(this, settingsLauncher)
    }
```

- [ ] **Step 2: Replace the old Stage 1 MainActivity test**

Replace `app/src/androidTest/java/com/nyota/tv/MainActivityTest.kt` with:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Test
    fun shellShowsHomeStatusAndNavigation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.nav_home))
                assertNotNull(activity.findViewById<View>(R.id.nav_all_apps))
                assertNotNull(activity.findViewById<View>(R.id.nav_protection))
                assertNotNull(activity.findViewById<View>(R.id.nav_quick_settings))
                assertNotNull(activity.findViewById<View>(R.id.nav_system_settings))

                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_clock).text.isNotBlank()
                )
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_protection)
                        .text.toString().contains("Not configured")
                )
                assertTrue(
                    activity.findViewById<GridLayout>(R.id.home_apps_grid).childCount > 0
                )
            }
        }
    }
}
```

- [ ] **Step 3: Update the nav rail test for real sections**

Replace `app/src/androidTest/java/com/nyota/tv/NavRailTest.kt` with:

```kotlin
package com.nyota.tv

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavRailTest {

    @Test
    fun railSelectsRealSectionsAndBackReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<FrameLayout>(R.id.section_content))
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))

                activity.findViewById<View>(R.id.nav_all_apps).performClick()
                assertNotNull(activity.findViewById<View>(R.id.all_apps_grid))

                activity.findViewById<View>(R.id.nav_protection).performClick()
                assertNotNull(activity.findViewById<View>(R.id.protection_tunnel_status))

                activity.findViewById<View>(R.id.nav_quick_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.quick_wifi))

                activity.findViewById<View>(R.id.nav_system_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.system_network))

                val chip = activity.findViewById<TextView>(R.id.status_protection)
                assertTrue(chip.text.toString().contains("Not configured"))

                activity.onBackPressed()
                assertNotNull(
                    "Back from a non-Home section must attach Home",
                    activity.findViewById<View>(R.id.home_apps_grid)
                )
            }
        }
    }
}
```

- [ ] **Step 4: Add a focus-navigation test**

Create `app/src/androidTest/java/com/nyota/tv/FocusNavigationTest.kt`:

```kotlin
package com.nyota.tv

import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusNavigationTest {

    @Test
    fun dpadMovesFromRailIntoContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_home).requestFocus()
            }

            sendKey(KeyEvent.KEYCODE_DPAD_DOWN)
            scenario.onActivity { activity ->
                assertEquals(R.id.nav_all_apps, activity.currentFocus?.id)
            }

            sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            scenario.onActivity { activity ->
                val contentFocus = activity.currentFocus
                assertNotNull("Right must move focus into the section", contentFocus)
                assertNotEquals(R.id.nav_all_apps, contentFocus?.id)
            }
        }
    }

    private fun sendKey(keyCode: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    }
}
```

> Left-from-content is verified on the device in Step 6; if Android focus search does not return to the rail on the target device, set `contentHost.nextFocusLeftId` to the current rail item in `showSection`. Do not intercept Left globally; it would break horizontal movement inside the grid.

- [ ] **Step 5: Update README and CHANGELOG**

In `README.md`, replace the “Current status” bullet about the single home screen with:

```markdown
- The launcher now has five sections: **Home**, **All Apps** (with A–Z/Z–A
  sorting, All/Favourites/Other filters and search), **Protection**,
  **Quick Settings** and **System Settings**.
- Protection is shown truthfully as **Not configured** until Nyota Control and
  Nyota Protect exist; real tunnel/DNS/backend states are wired in sub-project 5.
- Quick Settings and System Settings open the TV’s native Android settings
  screens and fall back to the main Settings screen when a specific screen is
  unavailable.
```

Add the new test commands if not already present:

```bash
./gradlew :app:connectedDebugAndroidTest
```

In `CHANGELOG.md`, under `[Unreleased]` → `### Added`, add:

```markdown
- Five-section launcher shell with a persistent status bar and left navigation rail.
- Home section with favourites, a protection summary and an app preview.
- All Apps section with A–Z/Z–A sorting, All/Favourites/Other filters and search.
- Honest not-configured Protection section with separate tunnel, DNS and backend rows.
- Quick Settings and System Settings shortcuts to native Android settings.
- Unit tests for app-list filtering/sorting/search, protection states and responsive layout.
- Instrumentation tests for the shell, sections, search, settings shortcuts and focus.
```

Under `### Changed`, add:

```markdown
- Replaced the Stage 1 single-screen layout with the five-section shell.
- `MainActivity` now hosts sections through `LauncherSectionView`; App tile rendering is shared via `AppTileGrid`.
```

- [ ] **Step 6: Run the full test suite and device verification**

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:connectedDebugAndroidTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Expected: all unit tests pass; all instrumentation tests pass on the Mi TV Stick
(Android 9); debug APK builds.

Then install and manually verify on the stick:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.nyota.tv/.MainActivity
```

Manual checks with the live view (`http://localhost:8099/`):
1. D-pad Up/Down moves through all five rail items.
2. Right/centre enters the section; Left returns to the rail.
3. Home shows favourites, protection summary and app preview.
4. All Apps filters, sorts and searches; the IME opens for the search field.
5. Protection shows “Not configured” for tunnel, DNS and backend; setup is disabled.
6. Quick Settings opens Wi-Fi/Bluetooth/Display/Sound/Apps; System Settings opens
   Network & Internet, Date & Time, Accessibility and About. Back returns to Nyota.
7. Back from any non-Home section returns Home; Back from a Home control focuses
   the rail; Back on the rail does nothing.
8. The status bar shows network, clock and “● Not configured”.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: complete five-section launcher integration and tests"
```

---

## Self-Review

**Spec coverage:**

- Five-section shell, rail, focus, Back: Tasks 4, 5, 9.
- Home favourites/protection summary/app preview: Task 5.
- All Apps sort/filter/search: Tasks 1, 6.
- Protection not-configured state, separate rows, limitations, disabled setup: Tasks 2, 7.
- Quick/System shortcuts and fallback: Task 8.
- Status bar network/clock/protection chip: Task 4.
- Responsive columns/rail: Task 3 and screen use.
- Protection seam for real states: Task 2.
- Accessibility content descriptions: Tasks 4, 5, 8 (rail, status labels, tiles, shortcuts).
- Unit/instrumentation tests: Tasks 1–9.
- README/CHANGELOG: Task 9.
- No new runtime dependencies: global constraints.
- Server naming/production server: recorded in the design spec and memory; no server work in this plan.

**Placeholder scan:** No `TBD`, `TODO`, “implement later” or “similar to Task N” steps. The only temporary artifact is `PlaceholderSectionView`, explicitly created in Task 4 and deleted in Task 9.

**Type consistency:**

- `LauncherSectionView.root/focusFirst` defined in Task 4 and implemented by every screen.
- `AppTileGrid.bind` signature defined in Task 5 and used by Home and All Apps.
- `AppListState.apply` generic signature defined in Task 1 and called with `AppInfo` selectors in Task 6.
- `ProtectionSnapshot` fields used consistently in Tasks 4, 5, 7.
- `SettingsShortcut` and `SettingsLauncher.Result` defined in Task 8 before use.
- `MainActivity` fields (`homeScreen`, `allAppsScreen`, `protectionScreen`, `settingsLauncher`) are created in the tasks that need them.






