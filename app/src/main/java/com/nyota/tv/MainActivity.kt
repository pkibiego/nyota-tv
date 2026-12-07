package com.nyota.tv

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import com.nyota.tv.data.AppInfo
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.protection.NotConfiguredProtectionStatus
import com.nyota.tv.protection.ProtectionStatusProvider
import com.nyota.tv.system.ConnectivityMonitor
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.NavRailView
import com.nyota.tv.ui.Section
import com.nyota.tv.ui.StatusBarView
import com.nyota.tv.ui.screens.AllAppsScreenView
import com.nyota.tv.ui.screens.HomeScreenView
import com.nyota.tv.ui.screens.PlaceholderSectionView
import com.nyota.tv.ui.screens.ProtectionScreenView
import com.nyota.tv.ui.screens.QuickSettingsScreenView
import com.nyota.tv.ui.screens.SystemSettingsScreenView

class MainActivity : android.app.Activity() {

    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var protectionStatus: ProtectionStatusProvider
    private lateinit var statusBar: StatusBarView
    private lateinit var navRail: NavRailView
    private lateinit var contentHost: FrameLayout
    private lateinit var connectivityMonitor: ConnectivityMonitor
    private lateinit var settingsLauncher: SettingsLauncher

    private val sections = mutableMapOf<Section, LauncherSectionView>()
    private val lastFocused = mutableMapOf<Section, View?>()
    private var currentSection = Section.HOME
    private var apps: List<AppInfo> = emptyList()
    private var homeScreen: HomeScreenView? = null
    private var allAppsScreen: AllAppsScreenView? = null
    private var protectionScreen: ProtectionScreenView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appRepository = AppRepository(this)
        favoritesStore = FavoritesStore(this)
        protectionStatus = NotConfiguredProtectionStatus()
        connectivityMonitor = ConnectivityMonitor(this)
        settingsLauncher = SettingsLauncher(this)
        buildShell()
        showSection(Section.HOME, focus = false)
        refreshData()
    }

    override fun onResume() {
        super.onResume()
        connectivityMonitor.start { statusBar.setNetwork(it) }
        statusBar.startClock()
        statusBar.setProtection(protectionStatus.snapshot())
        refreshData()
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

    private fun refreshData() {
        apps = appRepository.getLaunchableApps()
        val favourites = favoritesStore.getFavorites()
        val snapshot = protectionStatus.snapshot()
        statusBar.setProtection(snapshot)
        homeScreen?.bind(apps, favourites, snapshot)
        allAppsScreen?.bind(apps, favourites)
        protectionScreen?.bind(snapshot)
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

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
