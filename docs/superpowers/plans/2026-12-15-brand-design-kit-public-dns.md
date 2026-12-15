# Nyota TV Brand, Design Kit, Critique Fixes and Public AdGuard DNS — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan inline (user requested inline execution; do not dispatch sub-agents). Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship Nyota TV's brand guidelines and Android Views design kit, fix all 18 critique findings, and add a built-in one-tap public AdGuard DNS mode (default for fresh installs, private Nyota pairing preserved).

**Architecture:** Keep the single-activity launcher shell. Add `ui/kit/` (theme tokens, buttons, segmented control, cards/rows/status chips, backdrop/scrim, dialog, progress star) and migrate screens to it while keeping view IDs. Add a section back stack in `MainActivity`. Protection gains a `mode` (`PUBLIC_ADGUARD` default, `NYOTA_PRIVATE` migration for paired TVs) and a local `VpnService` DNS-only relay (`PublicDnsVpnService` + pure `PublicDnsRelay`) routing only `94.140.14.14/32` and `94.140.15.15/32`. `ProtectionService` stays the foreground service and orchestrates both modes.

**Tech Stack:** Kotlin, Android Views (no XML layouts), minSdk 28 / targetSdk 35, WireGuard tunnel 1.0.x (private mode), JUnit 4 (JVM + AndroidX instrumented tests).

## Global Constraints

- Build with JDK 17: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew ...`.
- Sideload-only; no Google Play distribution.
- Android 9 (API 28) minimum, target/compile SDK 35, Kotlin JVM 17.
- Keep existing view resource IDs stable; update tests where copy/behaviour intentionally changes.
- Brand rules from `docs/superpowers/specs/2026-12-15-brand-design-kit-public-dns-design.md`: sentence case, British spelling (`Favourites`), plain language, min 14 sp text, gold `#F5C65B` restrained accent, dark scrim over wallpaper, 2 dp gold focus ring, status always paired with text.
- Public AdGuard relay routes only `94.140.14.14/32` and `94.140.15.15/32`; no full tunnel, no query logging, no IPv6.
- Do not commit or push unless the user asks.
- Run everything inline (no sub-agents).

---

### Task 1: Brand guidelines, tokens and scrim drawable

**Files:**
- Create: `PRODUCT.md`
- Create: `DESIGN.md`
- Modify: `app/src/main/res/values/colors.xml`
- Modify: `design-assets/brand/palette.json`
- Create: `app/src/main/res/drawable/nyota_scrim.xml`

**Interfaces:**
- Produces colour resources: `nyota_surface_focused`, `nyota_outline`, `nyota_on_accent`, `nyota_scrim_start`, `nyota_scrim_end`.
- Produces `R.drawable.nyota_scrim`.

- [ ] **Step 1: Write `PRODUCT.md`** with product truth (Nyota = star in Swahili; sideloaded Android TV launcher + DNS filtering; promise "Your TV. Your space."; users: household remote users, public first-time sideloaders, privacy-conscious parents, household admin; primary interaction: D-pad remote at 10 feet; constraints: Android 9+, sideload only).
- [ ] **Step 2: Write `DESIGN.md`** containing the brand guidelines from the spec: essence, voice (plain language, sentence case, British spelling, surface names Home/All apps/Protection/Settings/TV shortcuts/System settings), colour table, wallpaper scrim rule, 10-foot type scale, geometry/focus/motion/accessibility rules, component rules for the design kit, and the public-mode copy.
- [ ] **Step 3: Update `colors.xml`** to:

```xml
<resources>
    <color name="nyota_background">#101319</color>
    <color name="nyota_surface">#191F29</color>
    <color name="nyota_surface_elevated">#222B38</color>
    <color name="nyota_surface_focused">#2A3443</color>
    <color name="nyota_outline">#2B3340</color>
    <color name="nyota_accent">#F5C65B</color>
    <color name="nyota_on_accent">#101319</color>
    <color name="nyota_text_primary">#F5F6F8</color>
    <color name="nyota_text_secondary">#AAB2C0</color>
    <color name="nyota_text_muted">#8D98A8</color>
    <color name="nyota_success">#55C995</color>
    <color name="nyota_warning">#E8A84C</color>
    <color name="nyota_error">#E56B6F</color>
    <color name="nyota_icon_background">#101725</color>
    <color name="nyota_scrim_start">#E6101319</color>
    <color name="nyota_scrim_end">#CC101319</color>
</resources>
```

- [ ] **Step 4: Sync `design-assets/brand/palette.json`** add `surface_focused`, `outline`, `on_accent`, `scrim_start`, `scrim_end`; set `text_muted` to `#8D98A8`.
- [ ] **Step 5: Create `nyota_scrim.xml`**:

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <gradient
        android:angle="270"
        android:startColor="@color/nyota_scrim_start"
        android:endColor="@color/nyota_scrim_end" />
</shape>
```

- [ ] **Step 6: Verify resources compile**

Run: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:processDebugResources -q`
Expected: exits 0.

---

### Task 2: Design kit (`ui/kit`)

**Files:**
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaTheme.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaButton.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaSurfaces.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaBackdrop.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaDialog.kt`
- Create: `app/src/main/java/com/nyota/tv/ui/kit/NyotaMotion.kt`

**Interfaces (produced, consumed by Tasks 3–9):**
- `NyotaTheme.dp(context, Int): Int`, `NyotaTheme.color(context, Int): Int`, `NyotaTheme.Type` enum (`WORDMARK, PAGE_TITLE, SECTION, CARD_TITLE, BODY, SECONDARY, CAPTION, BUTTON, CODE`), `NyotaTheme.styleText(TextView, Type, colorRes: Int)`, `NyotaTheme.cardBackground(context, focused: Boolean = false): GradientDrawable`.
- `enum class NyotaTone { NEUTRAL, SUCCESS, WARNING, ERROR }` + `NyotaTone.colorRes(): Int`.
- `NyotaButton(context, variant: Variant = SECONDARY, label: String = "")` with `enum Variant { PRIMARY, SECONDARY, GHOST, DESTRUCTIVE }`, `fun setLabel(String)`.
- `NyotaSegmentedButton(context, label: String)` extending `Button`, `var selected: Boolean`, `fun setSelected(Boolean)`.
- `NyotaStatusChip(context)` extending `TextView`, `fun set(text: String, tone: NyotaTone)`.
- `nyotaCard(context, id: Int? = null): LinearLayout`.
- `NyotaSectionHeader(context, text: String)` (TextView) and `NyotaListRow(context, title: String, description: String, iconRes: Int? = null)` focusable `LinearLayout`.
- `NyotaBackdrop(context)` FrameLayout with `fun setContent(view: View)` (wallpaper ImageView + scrim View).
- `NyotaDialog.confirm(context, title, message, confirmLabel, destructive: Boolean = true, onConfirm: () -> Unit): Dialog`.
- `NyotaProgressStar(context)` ImageView with `fun setRunning(running: Boolean)` (uses `nyota_star_pulse`, respects animator duration scale, stops on detach).

- [ ] **Step 1: Create `NyotaTheme.kt`** with tokens and helpers. Text style helper sets `setTextSize(TypedValue.COMPLEX_UNIT_SP, type.sp)` and `Typeface.create(type.family, if (type.bold) Typeface.BOLD else Typeface.NORMAL)`. `cardBackground` returns radius 14 dp, fill `nyota_surface`, stroke 1 dp `nyota_outline` (2 dp `nyota_accent` when focused). `NyotaTone.colorRes()` maps NEUTRAL→`text_secondary`, SUCCESS→`success`, WARNING→`warning`, ERROR→`error`.
- [ ] **Step 2: Create `NyotaButton.kt`** with `NyotaButton` and `NyotaSegmentedButton`:
  - `NyotaButton`: `isAllCaps = false`, `stateListAnimator = null`, min height 44 dp, padding 22 dp horizontal, gravity center, `NyotaTheme.styleText(this, Type.BUTTON, R.color.nyota_text_primary)`. Focus listener re-applies `GradientDrawable` radius 10 dp:
    - PRIMARY: fill accent, text `nyota_on_accent`; focused adds 2 dp `nyota_text_primary` stroke.
    - SECONDARY: fill `surface_focused` when focused else `surface_elevated`; stroke 2 dp accent when focused else 1 dp outline; text primary.
    - GHOST: fill `surface_focused` when focused else transparent; 2 dp accent stroke when focused; text secondary (primary when focused).
    - DESTRUCTIVE: fill `surface_focused` when focused else `surface`; stroke 2 dp error when focused else 1 dp error; text error.
  - `NyotaSegmentedButton`: `isAllCaps = false`, min height 44 dp, padding 18 dp, CAPTION 14 sp medium; selected → `surface_elevated` fill + accent text; unselected → transparent + secondary text; focused → `surface_focused` fill + 2 dp accent stroke. Override `setText`/`setSelected` to re-apply style after init.
- [ ] **Step 3: Create `NyotaSurfaces.kt`** with `NyotaStatusChip` (TextView with SpannableStringBuilder dot `"● "` colored by tone and label colored by tone; `contentDescription = text`), `nyotaCard`, `NyotaSectionHeader` (SECTION 20 sp, primary), `NyotaListRow` (horizontal, focusable/focusableInTouchMode, padding 18/14, radius 14 dp surface + 1 dp outline, focused `surface_focused` + 2 dp accent; optional leading 24 dp ImageView tinted secondary/accent; title CARD_TITLE primary; description SECONDARY muted; `contentDescription = "$title. $description"`).
- [ ] **Step 4: Create `NyotaBackdrop.kt`**: FrameLayout adding `ImageView` (`nyota_wallpaper`, CENTER_CROP, MATCH/MATCH), `View` with `nyota_scrim` background (MATCH/MATCH), and content host FrameLayout; `setContent(view)` adds to host.
- [ ] **Step 5: Create `NyotaDialog.kt`**: build custom content LinearLayout (padding 24/22, radius 16 dp, surface fill, 1 dp outline): title SECTION primary, message BODY secondary, button row with `NyotaButton(GHOST, "Cancel")` and `NyotaButton(if destructive DESTRUCTIVE else PRIMARY, confirmLabel)`. Use `Dialog(context, android.R.style.Theme_DeviceDefault_Dialog)`, transparent window background, set content view, set width to `min(screenWidth * 0.6, dp(720))` after show, focus Cancel on show; confirm dismisses then invokes callback.
- [ ] **Step 6: Create `NyotaMotion.kt`**: `NyotaProgressStar`: ImageView 40 dp with contentDescription "Loading"; `setRunning(true)` checks `Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f` → static `nyota_star_mark`; else `setImageResource(R.drawable.nyota_star_pulse)` and `(drawable as? Animatable)?.start()`; `setRunning(false)` stops and `visibility = GONE`; override `onDetachedFromWindow` stops animation.
- [ ] **Step 7: Compile**

Run: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:compileDebugKotlin -q`
Expected: exits 0.

---

### Task 3: Section back stack, shell backdrop and top bar

**Files:**
- Create: `app/src/main/java/com/nyota/tv/ui/SectionStack.kt`
- Create: `app/src/test/java/com/nyota/tv/ui/SectionStackTest.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/Section.kt`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/StatusBarView.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/MainActivityTest.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/NavRailTest.kt`

**Interfaces:**
- `class SectionStack<T> { var current: T?; fun open(next: T); fun back(): T?; fun reset(root: T) }` (pure, JVM-testable).
- `StatusBarView.setProtection(snapshot: ProtectionSnapshot)` keeps signature; uses `NyotaStatusChip` for `R.id.status_protection`; nav IDs `R.id.nav_all_apps` (NyotaButton "All apps") and `R.id.nav_settings` (NyotaButton "Settings" with gear compound drawable).

- [ ] **Step 1: Write failing `SectionStackTest`**:

```kotlin
package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionStackTest {
    @Test fun openAndBackFollowHierarchy() {
        val stack = SectionStack<String>(); stack.reset("home")
        stack.open("settings"); stack.open("quick")
        assertEquals("quick", stack.current)
        assertEquals("settings", stack.back())
        assertEquals("home", stack.back())
        assertNull(stack.back())
    }
    @Test fun reopeningCurrentIsNoOpAndResetClears() {
        val stack = SectionStack<String>(); stack.reset("home")
        stack.open("settings"); stack.open("settings")
        assertEquals("settings", stack.back())
        stack.open("protection"); stack.reset("home")
        assertEquals("home", stack.current); assertNull(stack.back())
    }
}
```

- [ ] **Step 2: Run test to see it fail** (`JAVA_HOME=... ./gradlew :app:testDebugUnitTest --tests com.nyota.tv.ui.SectionStackTest`) — FAIL unresolved reference.
- [ ] **Step 3: Implement `SectionStack<T>`** with `private val stack = ArrayDeque<T>()`, `var current: T? = null; private set`, `open(next)` returns if next == current else pushes current if non-null then sets current; `back()` pops into current or returns null if empty; `reset(root)` clears and sets current = root.
- [ ] **Step 4: Update `MainActivity`** to use `NyotaBackdrop` (root = vertical LinearLayout transparent, statusBar + contentHost; `backdrop.setContent(root)`; `setContentView(backdrop)`), and `SectionStack<Section>()`:
  - `showSection(section, focus)`: if section != currentSection save lastFocused; `stack.open(section)`; currentSection = section; add/visibility/focus logic unchanged.
  - `handleHomeIntent()`: `stack.reset(Section.HOME); showSection(Section.HOME, focus = true)`.
  - `onBackPressed()`: if currentSection != HOME: `stack.back()?.let { showSection(it, focus = true, record = false) } ?: showSection(Section.HOME, focus = true, record = false)`; else if !statusBar.hasFocusWithin() statusBar.focusFirst().
  - Keep `isHomeIntent`, `onKeyUp`, `onNewIntent`.
  - Add `ProtectionActions` methods `usePublicDns()` / `usePrivateProtection()` wired to `protectionManager` (implemented fully in Task 8; add stubs `protectionManager.switchToPublic(); connect()` / `protectionManager.switchToPrivate()` here and finalize Task 8).
- [ ] **Step 5: Rewrite `StatusBarView`** using `NyotaTheme`, `NyotaStatusChip`, `NyotaButton`:
  - Brand row: `ImageView` with `nyota_star_mark` (22 dp, accent tint) + `"NYOTA"` WORDMARK accent, container weight 1.
  - Network + clock: CAPTION secondary as before (IDs `status_network`, `status_clock`).
  - Protection chip: `NyotaStatusChip` id `status_protection`; `setProtection(snapshot)` computes text/tone: public mode → CONNECTED "Connected", CONNECTING/RECONNECTING "Connecting", ERROR/PERMISSION_REQUIRED/VPN_CONFLICT "Needs attention", else "Off", tone from `ProtectionSummaryPolicy.summarize(snapshot).tone` mapped; private mode → `snapshot.tunnel.label + privateDns.chipSuffix`, same tone mapping. Call `chip.set(text, tone)`.
  - `appsButton = NyotaButton(this, SECONDARY, "All apps").apply { id = R.id.nav_all_apps }`; `settingsButton = NyotaButton(this, SECONDARY, "Settings").apply { id = R.id.nav_settings; setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_settings_gear, 0, 0, 0); compoundDrawablePadding = dp(8) }`; tint gear drawable with `DrawableCompat.setTint` / `setTint` to current text color.
  - nav params: height 44 dp, wrap width, leftMargin 12.
- [ ] **Step 6: Update `Section` labels** to `ALL_APPS("All apps", R.id.nav_all_apps)`, `QUICK_SETTINGS("TV shortcuts", ...)`, `SYSTEM_SETTINGS("System settings", ...)`; update `MainActivityTest`/`NavRailTest` expectations: fresh-install public default chip text is "Off"; BACK tests reflect the new stack (Quick → BACK shows Settings hub, not Home; HOME intent returns Home).
- [ ] **Step 7: Run unit test + compile** — PASS.

---

### Task 4: Home and All Apps screens + tiles

**Files:**
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/HomeScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/AllAppsScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/AppTileView.kt`
- Modify: `app/src/main/res/values/ids.xml` (add `home_welcome_card`, `home_empty_browse`, `all_apps_hint`)
- Modify: `app/src/androidTest/java/com/nyota/tv/HomeScreenTest.kt`
- Modify: `app/src/androidTest/java/com/nyota/tv/AllAppsScreenTest.kt`

**Behavior:**
- `HomeScreenView`:
  - Use `nyotaCard` for `protectionCard` (id kept) with compact padding; `home_protection_status` becomes `NyotaStatusChip`; `home_protection_button` and `home_view_all_apps` become `NyotaButton` (SECONDARY), plus new `home_empty_browse` PRIMARY inside `home_welcome_card`.
  - `render()`: compute `favouriteApps`, `recentApps`, `games`. If `favouriteApps.isEmpty() && recentApps.isEmpty()` show `welcomeCard` (id `home_welcome_card`, NyotaCard with title "Welcome to Nyota TV", CAPTION/BODY hint from old favourites hint text, PRIMARY button `home_empty_browse` "Browse all apps"); hide Favourites and Recently opened headings/grids/hints; otherwise hide welcome card and show Favourites section only when non-empty (heading+grid; hint GONE), show Recently opened only when non-empty (heading+grid; hint GONE). Games section shown only when non-empty (existing).
  - Keep views/IDs attached even when GONE so tests/accessibility lookup works: `home_favourites_hint` and `home_recents_hint` remain created; `home_view_all_apps` secondary button remains at bottom (hidden when welcome card shown? keep visible; simpler keep visible always). Focus order: first visible grid tile, else `protectionButton`, else `emptyBrowse`, else `viewAllButton`.
  - Typography via `NyotaTheme.Type`; remove hardcoded dp/text color helpers in favour of `NyotaTheme`.
  - `protectionCard.visibility` unchanged policy (hide when `isDnsFilteringActive`).
- `AllAppsScreenView`:
  - Title "All apps" (PAGE_TITLE 30 sp); count CAPTION muted.
  - Filter/sort use `NyotaSegmentedButton` for IDs `filter_all`, `filter_favourites`, `filter_other`, `sort_button`; labels stay "All", "Favourites", "Other", "A–Z"/"Z–A" (tests assert).
  - Add `TextView` id `R.id.all_apps_hint` CAPTION muted: "Press MENU on an app to add or remove it from Favourites." between search row and grid.
  - Search hint "Search apps — press OK to type"; `clearButton` is `NyotaButton(GHOST, "Clear")` with `visibility = INVISIBLE` (and `isFocusable = false`) when query empty instead of GONE.
  - Search field styling with tokens (`nyota_surface`, outline/focus accent); keep existing IME/focus/DPAD handlers.
  - `AppTileView`: use tokens (`nyota_surface`, `nyota_surface_focused`, `nyota_outline`, `nyota_accent`, `nyota_text_primary`, `nyota_icon_background`); on focus, if not favourite show "☆" muted in `favoriteView` (else "★" accent); update `contentDescription` to `"$label, favourite. Press MENU to remove from favourites."` or `"$label. Press MENU to add to favourites."`.
- Tests: update `HomeScreenTest` fresh-install assertion to public copy ("DNS protection is off" from summary), keep card visible; update `AllAppsScreenTest` as needed (it already checks A–Z text; keep pass).

- [ ] Implement changes, run: `JAVA_HOME=... ./gradlew :app:compileDebugKotlin -q` — PASS.

---

### Task 5: Settings hub, shortcuts and icons

**Files:**
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/SettingsHubScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/SettingsShortcutScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/QuickSettingsScreenView.kt`
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/SystemSettingsScreenView.kt`
- Create: `app/src/main/res/drawable/ic_bluetooth.xml`, `ic_display.xml`, `ic_sound.xml`, `ic_apps.xml`, `ic_calendar.xml`, `ic_accessibility.xml`, `ic_info.xml` (simple 24 dp monochrome vectors)
- Modify: `app/src/androidTest/java/com/nyota/tv/SettingsLauncherTest.kt`

**Behavior:**
- Hub: title "Settings" PAGE_TITLE; tiles via `NyotaListRow` with leading icons (`ic_shield_check` Protection / `ic_wifi` TV shortcuts / `ic_settings_gear` System settings); labels/descriptions: "Protection" / "DNS filtering and status"; "TV shortcuts" / "Wi-Fi, Bluetooth, display, sound and apps"; "System settings" / "Date & time, accessibility and about". Keep IDs.
- Shortcut screen: title PAGE_TITLE; subtitle "These open the TV's built-in Android settings."; tiles via `NyotaListRow` with `iconRes` (extend `SettingsShortcut` data class with `iconRes: Int`). Toast "This TV doesn't open that settings screen directly."
- Quick: title "TV shortcuts"; icons wifi/bluetooth/display/sound/apps.
- System: title "System settings"; items Date & Time (`system_date`), Accessibility (`system_accessibility`), About (`system_about`); remove `system_network` item; update `SettingsLauncherTest` to drop `system_network` assertion and keep others.
- [ ] Compile — PASS.

---

### Task 6: Protection modes, copy, migration and pairing countdown

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/ProtectionMode.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/config/ProtectionModeStore.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/PairingCountdown.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/ProtectionSnapshot.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/ProtectionSummary.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/diagnostics/PrivateDns.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/pairing/PairingCoordinator.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/vpn/ProtectionManager.kt` (remove exception class from detail string only in this task)
- Create tests: `app/src/test/java/com/nyota/tv/protection/ProtectionModeTest.kt`, `PairingCountdownTest.kt`
- Modify tests: `ProtectionSummaryTest.kt`, `PrivateDnsTest.kt`

**Interfaces:**
- `enum class ProtectionMode { PUBLIC_ADGUARD, NYOTA_PRIVATE }`
- `object ProtectionModeResolver { fun initialMode(savedMode: String?, hasPrivateConfig: Boolean): ProtectionMode }` — saved valid name wins; null/unknown → private if config exists else public.
- `ProtectionModeStore(context)` methods: `savedMode(): String?`, `saveMode(ProtectionMode)`, `publicAutoConnect(): Boolean`, `savePublicAutoConnect(Boolean)`.
- `ProtectionSnapshot.mode: ProtectionMode = ProtectionMode.NYOTA_PRIVATE` (default keeps private unit tests; `ProtectionManager` sets public default explicitly).
- `PairingCountdown.format(remainingMillis): String` -> `"Code expires in m:ss"`; `remaining(expiresAtMillis: Long?, now: Long): String?` -> null/null, "Code expired" or format.
- Public/private copy exactly as spec §5.3; private copy plain-language updates; `PrivateDns` warnings: `"Private DNS is set to $name, so some lookups may skip filtering."`, `"...a hostname..."`, `"Private DNS is set to Automatic, which can let some lookups skip filtering."`.
- `PairingCoordinator` error detail: `"Couldn't reach the protection server. Check the TV's internet connection and try again."`
- `ProtectionManager` stored-load error detail: `"Saved protection couldn't be opened. It has been kept and will be retried."`
- `ProtectionSummaryPolicy.summarize`: if `snapshot.mode == PUBLIC_ADGUARD` use public branches (off, permission required, connecting/reconnecting/disconnecting, VPN conflict, connected fresh → "AdGuard DNS protection is active" / "Only DNS lookups go to AdGuard DNS. Video and other traffic stay direct." tone SUCCESS action NONE; connected stale DNS → "DNS protection needs attention"/"The relay is running, but DNS has not been verified recently." WARNING RETRY; ERROR → "DNS protection needs attention"/detail ?: "The DNS relay couldn't be started." RETRY ERROR). Private branches updated copy (see DESIGN.md).

- [ ] **Step 1: Write failing tests** for `ProtectionModeResolver`, `PairingCountdown`, public summary states, updated `PrivateDns` strings.
- [ ] **Step 2: Run tests to confirm FAIL.**
- [ ] **Step 3: Implement** the files above; update existing private summary copy tests accordingly.
- [ ] **Step 4: Run tests** `JAVA_HOME=... ./gradlew :app:testDebugUnitTest --tests "com.nyota.tv.protection.*"` — PASS.

---

### Task 7: Public DNS relay core (pure, unit-tested)

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/publicdns/DnsPacket.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/publicdns/PublicDnsRelay.kt`
- Create: `app/src/main/java/com/nyota/tv/protection/publicdns/DnsUpstream.kt`
- Create: `app/src/test/java/com/nyota/tv/protection/publicdns/DnsPacketTest.kt`
- Create: `app/src/test/java/com/nyota/tv/protection/publicdns/PublicDnsRelayTest.kt`

**Interfaces:**
- `data class UdpDnsQuery(val srcIp: ByteArray, val srcPort: Int, val dstIp: ByteArray, val dstPort: Int, val payload: ByteArray, val ipId: Int, val ttl: Int)`
- `data class TcpDnsSegment(val srcIp: ByteArray, val srcPort: Int, val dstIp: ByteArray, val dstPort: Int, val seq: Int, val ack: Int, val flags: Int, val payload: ByteArray, val window: Int, val ipId: Int, val ttl: Int)`
- `object DnsPacket`: constants `PROTO_TCP=6`, `PROTO_UDP=17`, flags `TCP_SYN=0x02`, `TCP_ACK=0x10`, `TCP_PSH=0x08`, `TCP_FIN=0x01`, `TCP_RST=0x04`; `parseUdpDns(packet: ByteArray, length: Int): UdpDnsQuery?`; `parseTcpDns(packet: ByteArray, length: Int): TcpDnsSegment?`; `buildUdpPacket(srcIp, srcPort, dstIp, dstPort, payload, ttl=64): ByteArray`; `buildTcpPacket(srcIp, srcPort, dstIp, dstPort, seq, ack, flags, payload, window=65535, ttl=64): ByteArray`; `ipChecksum(data, offset, length): Int`.
- `interface RelayTun { fun read(buffer: ByteArray): Int; fun write(packet: ByteArray, length: Int); fun close() }`
- `interface DnsUpstream { fun exchangeUdp(server: InetAddress, query: ByteArray, timeoutMs: Int): ByteArray?; fun openTcp(server: InetAddress, port: Int, timeoutMs: Int): TcpStream? }`
- `interface TcpStream { fun write(bytes: ByteArray); fun read(buffer: ByteArray, timeoutMs: Int): Int; fun close() }`
- `class PublicDnsRelay(tun: RelayTun, upstream: DnsUpstream, upstreams: List<InetAddress>, onRelayed: () -> Unit = {}, timeoutMs: Int = 3000)` with `fun run()` blocking loop (one thread) and `fun stop()`; drops non-IPv4/non-DNS/non-whitelisted packets; UDP forwards to upstreams with fallback and writes response; TCP handles SYN/data/FIN minimally and forwards length-prefixed DNS messages; no logging of payloads.
- Tests: round-trip UDP/TCP packet encode/parse checksums, invalid packet drops, relay UDP forwarding with fake tun + fake upstream, fallback to secondary on null response, `onRelayed` fired, TCP SYN-ACK + data exchange test with fake streams.

- [ ] **Step 1: Write failing `DnsPacketTest`** (build a DNS query payload, wrap via buildUdpPacket, parse back, assert fields/checksum; same for TCP; assert parse returns null for wrong version/protocol/bad length).
- [ ] **Step 2: Implement `DnsPacket.kt`** (20-byte IPv4 header, IHL parsing, checksum ones' complement, UDP checksum pseudo-header, TCP checksum pseudo-header, bounds checks).
- [ ] **Step 3: Write failing `PublicDnsRelayTest`** using an in-memory fake `RelayTun` that yields one query packet then blocks/returns -1, and a fake `DnsUpstream` returning a canned DNS response; assert tun receives a UDP response with matching transaction ID and `onRelayed` count 1; test secondary fallback when primary returns null; test TCP SYN-ACK and DNS-over-TCP echo exchange.
- [ ] **Step 4: Implement `PublicDnsRelay.kt` + `DnsUpstream.kt`** (Android sockets live in `SocketDnsUpstream(protect: (Any) -> Unit)` created in Task 8; upstream sockets time out, bounded executor for UDP responses so read loop stays responsive, response writes synchronized on tun).
- [ ] **Step 5: Run tests** `JAVA_HOME=... ./gradlew :app:testDebugUnitTest --tests "com.nyota.tv.protection.publicdns.*"` — PASS.

---

### Task 8: Public DNS service, manager integration and lifecycle

**Files:**
- Create: `app/src/main/java/com/nyota/tv/protection/vpn/PublicDnsVpnService.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/vpn/ProtectionManager.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/vpn/ProtectionService.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/vpn/BootReceiver.kt`
- Modify: `app/src/main/java/com/nyota/tv/protection/ProtectionActions.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/com/nyota/tv/MainActivity.kt`
- Modify: `app/src/test/java/com/nyota/tv/protection/ProtectionSummaryTest.kt` (add public cases)
- Create: `app/src/test/java/com/nyota/tv/protection/BootDecisionTest.kt` (pure helper)

**Behavior:**
- Manifest: declare `PublicDnsVpnService` with `android:permission="android.permission.BIND_VPN_SERVICE"`, `android:exported="false"`, intent-filter `android.net.VpnService`.
- `PublicDnsVpnService : VpnService()`:
  - companion `start(context)` / `stop(context)` via startService intents `ACTION_START`/`ACTION_STOP`; `var listener: ((PublicRelayStatus) -> Unit)? = null`.
  - `onStartCommand`: START builds `VpnService.Builder()` with session "Nyota Public DNS", `addAddress("10.111.222.1", 32)`, `addDnsServer` + `addRoute` `/32` for `94.140.14.14` and `94.140.15.15`, MTU 1500, `setBlocking(false)`, `establish()`; creates `ParcelTun` (FileInputStream/FileOutputStream from `ParcelFileDescriptor`), `SocketDnsUpstream` whose UDP/TCP sockets are `protect(socket)`-ed, `PublicDnsRelay`; notifies CONNECTING then CONNECTED; runs relay on background thread; runs periodic verification loop (synthetic `example.com` DNS query via protected upstream every 60 s and on start; success updates `dns=CONNECTED`, `lastDnsVerifiedMillis`; failure → `dns=ERROR` or DISCONNECTED). STOP/onRevoke/onDestroy stop relay/threads/tun and notify DISCONNECTED.
  - `PublicRelayStatus(tunnel: ProtectionState, dns: ProtectionState, detail: String?, lastDnsVerifiedMillis: Long?)`.
- `ProtectionManager`:
  - init: `modeStore = ProtectionModeStore(appContext)`; `mode = ProtectionModeResolver.initialMode(modeStore.savedMode(), store.load() != null)`; save resolved mode; initial snapshot: public → `ProtectionSnapshot(mode=PUBLIC_ADGUARD, tunnel=DISCONNECTED, dns=DISCONNECTED, backend=NOT_CONFIGURED)`; private → existing logic with `mode=NYOTA_PRIVATE`. Register `PublicDnsVpnService.listener` to apply public statuses.
  - `connect()` branches: public → save publicAutoConnect(true), publish snapshot(mode public, tunnel CONNECTING, detail null); `PublicDnsVpnService.start(appContext)`. private → existing connect.
  - `disconnect()` branches: public → save publicAutoConnect(false), `PublicDnsVpnService.stop(appContext)`, publish public DISCONNECTED/DISCONNECTED; private existing.
  - `switchToPublic()`: stop private backend if needed, save private autoConnect false, save mode PUBLIC, publish public DISCONNECTED snapshot (pairing cleared display).
  - `switchToPrivate()`: `PublicDnsVpnService.stop`, save public autoConnect false, save mode PRIVATE, load stored → publish private snapshot (DISCONNECTED with identity if stored else NOT_CONFIGURED mode=PRIVATE).
  - `hasPrivateConfig(): Boolean = store.load() != null`.
  - `reset()`: tear down both, clear stores/identity, save mode PUBLIC + publicAutoConnect false, publish public default snapshot.
  - `syncConfig`/heartbeat only private; public `syncConfig` returns early.
  - `pair`/`rePair` guard mode == PRIVATE.
  - stored-load error string plain (Task 6).
- `ProtectionService`:
  - heartbeat: if snapshot.mode == PUBLIC_ADGUARD, skip backend heartbeat and reschedule; on CONNECT action `manager.connect()` (branches); on DISCONNECT `manager.disconnect()`.
  - network callback: onAvailable → if public && `modeStore.publicAutoConnect()` connect; private existing stored.autoConnect connect.
  - notification text: public connected "AdGuard DNS · Connected", public otherwise "DNS is not filtered — protection is off"; private existing.
  - `startForegroundCompat` unchanged; channel maybe "Nyota protection".
- `BootReceiver`: use `ProtectionModeStore` + `ProtectionModeResolver`; private → existing stored autoConnect; public → `publicAutoConnect`; start service only if armed.
- `ProtectionActions`: add `fun usePublicDns()` and `fun usePrivateProtection()`; update `ProtectionScreenTest` anonymous impl.
- `MainActivity` actions: `usePublicDns()` → `protectionManager.switchToPublic(); connect()`; `usePrivateProtection()` → `protectionManager.switchToPrivate(); if (protectionManager.hasPrivateConfig()) connect()`.
- `ProtectionSummaryTest`: add public-mode tests for off/connected fresh/connected stale/VPN conflict/error/pairing ignored.
- `BootDecisionTest`: pure function `BootDecision.shouldStart(mode, privateAutoConnect, publicAutoConnect): Boolean` (implement in `BootReceiver.kt` or `ProtectionMode.kt`).
- [ ] Implement; run `JAVA_HOME=... ./gradlew :app:testDebugUnitTest` and `:app:compileDebugKotlin` — PASS.

---

### Task 9: Protection screen UI (mode-aware rows, countdown, reset dialog, progress star)

**Files:**
- Modify: `app/src/main/java/com/nyota/tv/ui/screens/ProtectionScreenView.kt`
- Modify: `app/src/main/res/values/ids.xml` (add `protection_use_public`, `protection_use_private`, `protection_progress`)
- Modify: `app/src/androidTest/java/com/nyota/tv/ProtectionScreenTest.kt`

**Behavior:**
- Title **"Protection"** (PAGE_TITLE 30 sp).
- Outcome card: `nyotaCard` containing `NyotaProgressStar` (id `protection_progress`) + `outcome` (CARD_TITLE 17 sp? use SECTION? outcome title 26? use PAGE_TITLE-ish 26? use `Type.CARD_TITLE` 17 too small; add token? Keep 24 sp via `PAGE_TITLE`? Actually existing 26sp; use `NyotaTheme.Type.PAGE_TITLE` 30? Let's use a new size? We can use `Type.SECTION` 20? The outcome is the main status; use 24 sp via explicit `setTextSize(COMPLEX_UNIT_SP, 24f)` with token family? Better add `OUTCOME(24f, "sans-serif-medium")` to `NyotaTheme.Type`. Use `OUTCOME` for outcome. outcomeDetail BODY secondary. Outcome card `accessibilityLiveRegion = POLITE`.
- Action buttons: all `NyotaButton` variants (primary for primary action: pair, allowVpn, connect, retry, disconnect? disconnect secondary; cancel ghost; reset destructive; backHome ghost/secondary). Keep IDs and text labels (public connect label "Turn on AdGuard DNS").
- Mode-aware status rows: keep IDs `protection_tunnel_status`, `protection_dns_status`, `protection_backend_status`; row labels are TextViews referenced and updated:
  - Public: labels "DNS relay", "AdGuard DNS", "Mode"; values: relay ("Connected"/"Starting"/"Off"/"Needs attention" etc.), dns ("Connected"/"Not verified"/"Off"), "Public AdGuard DNS"; identity GONE.
  - Private: labels "VPN tunnel", "DNS filtering", "Nyota Control"; values `snapshot.tunnel.label`, `snapshot.dns.label`, `snapshot.backend.label`; identity existing.
- Warnings: privateDns warning mode-neutral copy; fail-open warning visible when mode public ? tunnel != CONNECTED : configured && tunnel != CONNECTED; text public "DNS is not being filtered: while protection is off, lookups go to your ISP." / private existing.
- Pairing UI (private only): waiting code, pairStatus shows countdown "Code expires in m:ss" (use `PairingCountdown.remaining`; post a 1s handler tick while WAITING_FOR_ADMIN; remove callbacks on detach); remove duplicate waiting text; detail guidance from summary.
- Progress star: visible/running when `summary.action == NONE` and (pairing REQUESTING or tunnel CONNECTING/RECONNECTING); otherwise hidden/stopped.
- More actions: `reset` destructive (visible private only and tunnel not NOT_CONFIGURED/REVOKED; click opens `NyotaDialog.confirm` title "Reset protection?" message "This removes this TV's pairing, keys and protection tunnel. You'll need to pair it again." confirm "Reset protection" → actions.reset()); mode switch buttons `protection_use_private` ("Use Nyota private", visible public) and `protection_use_public` ("Use Public AdGuard DNS", visible private), NyotaButton SECONDARY; back button "Back to Home" (existing id/action).
- Bullets rewritten plain language (see DESIGN.md).
- Update `ProtectionScreenTest`: add new actions methods; update default snapshot expectations (mode default private → "Not configured" row still passes; test copy changes if any; add public mode test: snapshot(mode=PUBLIC_ADGUARD, tunnel=DISCONNECTED) shows "DNS protection is off", connect button label "Turn on AdGuard DNS", rows "DNS relay"/"AdGuard DNS"/"Mode"; waiting pairing countdown test with expiresAtMillis; reset dialog can be tested with ActivityScenario).
- [ ] Implement; compile; run unit tests — PASS.

---

### Task 10: Documentation sync, full verification and critique re-run

**Files:**
- Modify: `README.md`, `CHANGELOG.md`, `design-assets/ASSET_GUIDE.md` (point to `DESIGN.md`; update muted token/note), `docs/nyota-dns-fail-open.md` (public mode note), `docs/nyota-protect-runbook.md` (public mode runbook + JDK17 note already there).
- Update `.impeccable`? No.

- [ ] **Step 1: Build & unit tests**

Run:
```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Expected: BUILD SUCCESSFUL, all JVM tests pass.

- [ ] **Step 2: Emulator verification** (start `enclyph-test` AVD headless, `wm size 1920x1080`, `wm density 320`, install debug APK):
  - Capture screenshots: Home (empty & populated), All apps (default/focus/empty), Protection (public off + connected after accepting VPN consent), Settings, TV shortcuts, System settings, reset dialog.
  - Verify: scrim/contrast, unified buttons, back stack (Settings → TV shortcuts → BACK → Settings), reset confirmation, pairing countdown, public mode connect & DNS probe ("AdGuard DNS protection is active"), mode switch labels.
  - Run `adb shell dumpsys connectivity | grep -i vpn` and `adb shell ip addr show tun0`; verify only 94.140.14.14/32 and 94.140.15.15/32 routes; query a blocked domain via the TV/emulator resolver if possible; ensure no query logging.
  - Stop emulator afterwards (`adb emu kill`).
- [ ] **Step 3: Instrumented tests** (if emulator available): `JAVA_HOME=... ./gradlew :app:connectedDebugAndroidTest` — update any failing expectations for new copy/back stack/public default.
- [ ] **Step 4: Re-run `/impeccable critique`** on `app/src/main/java/com/nyota/tv/ui` inline (native method), record new score/trend, and persist snapshot. Confirm all 18 original findings resolved or explicitly superseded; note any new ones.
- [ ] **Step 5: Report** summary of changes, test output, screenshots path, and any residual/manual verification items (e.g., live Mi TV Stick unreachable during this session).

---

## Self-review notes

- Spec coverage: brand docs/Task 1–2, all F1–F18 map to Tasks 3–9, public relay Tasks 6–8, UI Task 9, verification Task 10.
- Types consistent across tasks: `ProtectionMode`, `NyotaTone`, `NyotaTheme.Type`, `SectionStack<T>`, `PublicDnsRelay`, `PublicRelayStatus`.
- No unresolved placeholders: copy strings, token values, IDs, and test expectations are specified.
