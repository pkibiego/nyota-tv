package com.nyota.tv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import com.nyota.tv.data.AppInfo
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.data.RecentsStore
import com.nyota.tv.protection.ProtectionActions
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.DeviceName
import com.nyota.tv.protection.vpn.ProtectionManager
import com.nyota.tv.protection.vpn.ProtectionService
import com.nyota.tv.system.ConnectivityMonitor
import com.nyota.tv.system.ScreensaverPolicy
import com.nyota.tv.system.ScreensaverSetup
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.Section
import com.nyota.tv.ui.SectionStack
import com.nyota.tv.ui.StatusBarView
import com.nyota.tv.ui.kit.NyotaBackdrop
import com.nyota.tv.ui.kit.NyotaDialog
import com.nyota.tv.ui.screens.AllAppsScreenView
import com.nyota.tv.ui.screens.HomeScreenView
import com.nyota.tv.ui.screens.ProtectionScreenView
import com.nyota.tv.ui.screens.QuickSettingsScreenView
import com.nyota.tv.ui.screens.SettingsHubScreenView
import com.nyota.tv.ui.screens.SystemSettingsScreenView

class MainActivity : android.app.Activity() {

    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var recentsStore: RecentsStore
    private lateinit var protectionManager: ProtectionManager
    private lateinit var statusBar: StatusBarView
    private lateinit var contentHost: FrameLayout
    private lateinit var connectivityMonitor: ConnectivityMonitor
    private lateinit var settingsLauncher: SettingsLauncher
    private lateinit var screensaverSetup: ScreensaverSetup

    private val requestVpn = 7001
    private val requestNotifications = 7002
    private val protectionListener: (ProtectionSnapshot) -> Unit = { refreshProtection(it) }

    private val sections = mutableMapOf<Section, LauncherSectionView>()
    private val lastFocused = mutableMapOf<Section, View?>()
    private val sectionStack = SectionStack<Section>().apply { reset(Section.HOME) }
    private var currentSection = Section.HOME
    private var apps: List<AppInfo> = emptyList()
    private var homeScreen: HomeScreenView? = null
    private var allAppsScreen: AllAppsScreenView? = null
    private var protectionScreen: ProtectionScreenView? = null
    private var homeFocusApplied = false
    private var screensaverChecked = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appRepository = AppRepository(this)
        favoritesStore = FavoritesStore(this)
        recentsStore = RecentsStore(this)
        protectionManager = (application as NyotaApplication).protectionManager
        connectivityMonitor = ConnectivityMonitor(this)
        settingsLauncher = SettingsLauncher(this)
        screensaverSetup = ScreensaverSetup(this, favoritesStore)
        buildShell()
        showSection(Section.HOME, focus = true)
        protectionManager.resumePairing()
        refreshData()
    }

    override fun onResume() {
        super.onResume()
        connectivityMonitor.start { statusBar.setNetwork(it) }
        statusBar.startClock()
        protectionManager.addListener(protectionListener)
        refreshData()
        scheduleScreensaverSetup()
    }

    override fun onPause() {
        mainHandler.removeCallbacksAndMessages(null)
        protectionManager.removeListener(protectionListener)
        connectivityMonitor.stop()
        statusBar.stopClock()
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestVpn) {
            if (resultCode == RESULT_OK) {
                ProtectionService.start(this)
            } else {
                refreshProtection(
                    protectionManager.snapshot().copy(
                        tunnel = ProtectionState.PERMISSION_REQUIRED,
                        detail = "VPN permission was not granted"
                    )
                )
            }
        }
    }

    /**
     * HOME must always land on the home section. As the default launcher this activity is
     * already top-most when the key is pressed, so Android re-delivers a MAIN/HOME intent
     * here instead of starting a new task — without this the user stayed on whatever page
     * they opened (e.g. the pairing screen).
     */
    fun handleHomeIntent() {
        sectionStack.reset(Section.HOME)
        showSection(Section.HOME, focus = true, record = false)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntent(intent)) handleHomeIntent()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        // Some TV firmwares hand the key straight to the focused activity.
        if (keyCode == KeyEvent.KEYCODE_HOME) {
            handleHomeIntent()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isHomeIntent(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_MAIN) return false
        val categories = intent.categories ?: return false
        return Intent.CATEGORY_HOME in categories
    }

    override fun onBackPressed() {
        when {
            currentSection != Section.HOME -> {
                val previous = sectionStack.back()
                showSection(previous ?: Section.HOME, focus = true, record = false)
            }
            !statusBar.hasFocusWithin() -> statusBar.focusFirst()
            else -> Unit
        }
    }

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        statusBar = StatusBarView(this)
        statusBar.onOpenAllApps = { showSection(Section.ALL_APPS, focus = true) }
        statusBar.onOpenSettings = { openSettings() }
        root.addView(statusBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(64)
        ))

        contentHost = FrameLayout(this).apply {
            id = R.id.section_content
            setPadding(0, dp(20), 0, dp(20))
        }
        root.addView(contentHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        val backdrop = NyotaBackdrop(this)
        backdrop.setContent(root)
        setContentView(backdrop)
    }

    private fun openSettings() {
        if (currentSection == Section.QUICK_SETTINGS || currentSection == Section.SYSTEM_SETTINGS) {
            sectionStack.back()
            showSection(Section.SETTINGS, focus = true, record = false)
        } else {
            showSection(Section.SETTINGS, focus = true)
        }
    }

    private fun showSection(section: Section, focus: Boolean, record: Boolean = true) {
        if (section != currentSection) {
            lastFocused[currentSection] = contentHost.findFocus()
        }
        if (record) sectionStack.open(section)
        currentSection = section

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

    private val protectionActions = object : ProtectionActions {
        override fun pair() {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    requestNotifications
                )
            }
            protectionManager.pair(DeviceName.displayName(Build.MODEL))
        }

        override fun cancelPairing() = protectionManager.cancelPairing()

        override fun allowVpn() {
            val intent = VpnService.prepare(this@MainActivity)
            if (intent != null) {
                startActivityForResult(intent, requestVpn)
            } else {
                ProtectionService.start(this@MainActivity)
            }
        }

        override fun connect() {
            if (VpnService.prepare(this@MainActivity) != null) {
                allowVpn()
            } else {
                ProtectionService.start(this@MainActivity)
            }
        }

        override fun disconnect() = ProtectionService.stop(this@MainActivity)

        override fun retry() = connect()

        override fun reset() {
            protectionManager.reset()
            ProtectionService.stop(this@MainActivity)
        }

        override fun rePair() {
            protectionManager.rePair(DeviceName.displayName(Build.MODEL))
            ProtectionService.stop(this@MainActivity)
        }

        override fun backHome() = showSection(Section.HOME, focus = true)

        override fun usePublicDns() {
            protectionManager.switchToPublic()
            connect()
        }

        override fun usePrivateProtection() {
            protectionManager.switchToPrivate()
            if (protectionManager.hasPrivateConfig()) connect()
        }
    }

    private fun createSection(section: Section): LauncherSectionView = when (section) {
        Section.HOME -> HomeScreenView(
            this,
            ::launchApp,
            ::toggleFavourite,
            { showSection(Section.PROTECTION, focus = true) },
            { showSection(Section.ALL_APPS, focus = true) }
        ).also {
            homeScreen = it
            it.onRequestTopBarFocus = { statusBar.focusFirst() }
        }
        Section.ALL_APPS -> AllAppsScreenView(this, ::launchApp, ::toggleFavourite).also {
            allAppsScreen = it
            it.bind(apps, favoritesStore.getFavorites())
        }
        Section.PROTECTION -> ProtectionScreenView(this, protectionActions).also {
            protectionScreen = it
            it.bind(protectionManager.snapshot())
        }
        Section.SETTINGS -> SettingsHubScreenView(
            this,
            onOpenProtection = { showSection(Section.PROTECTION, focus = true) },
            onOpenQuickSettings = { showSection(Section.QUICK_SETTINGS, focus = true) },
            onOpenSystemSettings = { showSection(Section.SYSTEM_SETTINGS, focus = true) }
        )
        Section.QUICK_SETTINGS -> QuickSettingsScreenView(this, settingsLauncher)
        Section.SYSTEM_SETTINGS -> SystemSettingsScreenView(this, settingsLauncher)
    }


    private fun refreshData() {
        apps = appRepository.getLaunchableApps()
        val favourites = favoritesStore.getFavorites()
        val snapshot = protectionManager.snapshot()
        statusBar.setProtection(snapshot)
        homeScreen?.bind(
            apps,
            favourites,
            recentsStore.packages(),
            snapshot,
            favoritesStore.isFavouriteHintSeen()
        )
        allAppsScreen?.bind(apps, favourites)
        protectionScreen?.bind(snapshot)
        // The shell focuses the section before the first bind, when the grids are still
        // empty, so focus fell through to the last button and the home screen opened
        // scrolled past Favourites and Games. Re-apply it once the data is in.
        if (!homeFocusApplied && currentSection == Section.HOME) {
            homeFocusApplied = true
            val home = sections[Section.HOME]
            home?.focusFirst()
            home?.root?.post { home.focusFirst() }
        }
    }

    private fun refreshProtection(snapshot: ProtectionSnapshot) {
        statusBar.setProtection(snapshot)
        homeScreen?.bind(
            apps,
            favoritesStore.getFavorites(),
            recentsStore.packages(),
            snapshot,
            favoritesStore.isFavouriteHintSeen()
        )
        protectionScreen?.bind(snapshot)
    }

    /**
     * First-run screensaver setup, once per process and only while Home is showing. Applies it
     * silently when WRITE_SECURE_SETTINGS was granted over adb, otherwise asks the user once.
     */
    private fun scheduleScreensaverSetup() {
        if (screensaverChecked) return
        mainHandler.postDelayed({
            if (isFinishing || isDestroyed || currentSection != Section.HOME) return@postDelayed
            screensaverChecked = true
            if (screensaverSetup.evaluate() == ScreensaverPolicy.Action.PROMPT) {
                showScreensaverPrompt()
            }
        }, SCREENSAVER_PROMPT_DELAY_MS)
    }

    private fun showScreensaverPrompt() {
        NyotaDialog.confirm(
            context = this,
            title = getString(R.string.screensaver_prompt_title),
            message = getString(R.string.screensaver_prompt_message),
            confirmLabel = getString(R.string.screensaver_prompt_confirm),
            destructive = false
        ) {
            val result = settingsLauncher.open(Settings.ACTION_DREAM_SETTINGS)
            if (result != SettingsLauncher.Result.DIRECT) {
                Toast.makeText(
                    this,
                    getString(R.string.settings_shortcut_unavailable),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun launchApp(app: AppInfo) {
        if (appRepository.launch(app.packageName)) {
            recentsStore.record(app.packageName)
        } else {
            Toast.makeText(this, "Unable to launch ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFavourite(app: AppInfo) {
        val nowFavourite = favoritesStore.toggle(app.packageName)
        favoritesStore.markFavouriteHintSeen()
        Toast.makeText(
            this,
            if (nowFavourite) getString(R.string.favorite_added)
            else getString(R.string.favorite_removed),
            Toast.LENGTH_SHORT
        ).show()
        refreshData()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private companion object {
        /** Lets Home draw and settle before any first-run dialog appears over it. */
        const val SCREENSAVER_PROMPT_DELAY_MS = 1_500L
    }
}
