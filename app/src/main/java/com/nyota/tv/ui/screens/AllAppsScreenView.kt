package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import com.nyota.tv.ui.kit.NyotaButton
import com.nyota.tv.ui.kit.NyotaSegmentedButton
import com.nyota.tv.ui.kit.NyotaTheme

class AllAppsScreenView(
    context: Context,
    private val onLaunch: (AppInfo) -> Unit,
    private val onToggleFavourite: (AppInfo) -> Unit
) : LinearLayout(context), LauncherSectionView {

    private var state = AppListState()
    private var measuredGridWidth = 0
    private var apps: List<AppInfo> = emptyList()
    private var favourites: Set<String> = emptySet()
    private var keyboardOpen = false

    private val keyboardWatcher = object : Runnable {
        override fun run() {
            if (!keyboardOpen) return
            if (!searchField.hasFocus()) {
                keyboardOpen = false
                return
            }
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            if (imm.isActive(searchField)) {
                searchField.postDelayed(this, 250)
            } else {
                keyboardOpen = false
                hideKeyboard()
                enterGrid()
            }
        }
    }

    private val countView = TextView(context).apply {
        id = R.id.all_apps_count
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }
    private val filterButtons = mapOf(
        AppFilter.ALL to filterButton("All", R.id.filter_all, AppFilter.ALL),
        AppFilter.FAVOURITES to filterButton(
            "Favourites", R.id.filter_favourites, AppFilter.FAVOURITES
        ),
        AppFilter.OTHER to filterButton("Other", R.id.filter_other, AppFilter.OTHER)
    )
    private val sortButton = NyotaSegmentedButton(context, AppSort.AZ.label).apply {
        id = R.id.sort_button
        setOnClickListener {
            state = state.copy(sort = state.sort.toggled())
            render()
        }
    }
    private val searchField = EditText(context).apply {
        id = R.id.search_field
        hint = context.getString(R.string.all_apps_search_hint)
        setSingleLine(true)
        NyotaTheme.styleText(this, NyotaTheme.Type.BODY, R.color.nyota_text_primary)
        setHintTextColor(NyotaTheme.color(context, R.color.nyota_text_muted))
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        isFocusable = true
        isFocusableInTouchMode = true
        setPadding(dp(14), 0, dp(14), 0)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) =
                Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                state = state.copy(query = s?.toString().orEmpty())
                render()
            }
        })
        // The soft keyboard is opened deliberately (OK/click), never just because the field
        // got focus: a focus-triggered IME swallowed the first D-pad press and trapped the
        // user on this field (they had to dismiss the keyboard with BACK to reach the grid).
        setOnClickListener { showKeyboard() }
        setOnFocusChangeListener { _, _ -> styleSearch() }
        // Gboard TV is a focus-taking overlay: while it is up the D-pad drives the keys,
        // never this view. Both ways out of it (its Search key, or BACK) end with the IME
        // closing, so watch for that and drop the user straight into the grid.
        setOnEditorActionListener { _, actionId, event ->
            val pressedEnter = event?.action == KeyEvent.ACTION_UP &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER ||
                    event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            val action = actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE
            if (pressedEnter || action) {
                hideKeyboard()
                enterGrid()
                true
            } else {
                false
            }
        }
        setOnKeyListener { _, keyCode, event ->
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) enterGrid() else false
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (event.action == KeyEvent.ACTION_UP) {
                        showKeyboard()
                        true
                    } else {
                        false
                    }
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_UP) hideKeyboard() else false
                }
                else -> false
            }
        }
    }
    private val clearButton = NyotaButton(
        context,
        NyotaButton.Variant.GHOST,
        context.getString(R.string.all_apps_clear)
    ).apply {
        id = R.id.search_clear
        setOnClickListener { searchField.setText("") }
    }
    private val hintView = TextView(context).apply {
        id = R.id.all_apps_hint
        text = context.getString(R.string.all_apps_favourite_hint)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        includeFontPadding = false
    }
    private val grid = AppTileGrid(context).apply {
        id = R.id.all_apps_grid
        setPadding(dp(24), 0, dp(24), 0)
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        setPadding(0, 0, 0, dp(24))
        clipToPadding = false
        addView(grid)
    }
    private val emptyView = TextView(context).apply {
        id = R.id.all_apps_empty
        text = context.getString(R.string.all_apps_empty)
        NyotaTheme.styleText(this, NyotaTheme.Type.BODY, R.color.nyota_text_secondary)
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    init {
        orientation = VERTICAL
        setPadding(dp(48), 0, dp(48), 0)
        build()
        grid.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            val width = right - left
            if (width > 0 && width != measuredGridWidth) {
                measuredGridWidth = width
                grid.post { render() }
            }
        }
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
        grid.upTarget = searchField

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.all_apps)
            NyotaTheme.styleText(this, NyotaTheme.Type.PAGE_TITLE, R.color.nyota_text_primary)
            includeFontPadding = false
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(countView)
        addView(header, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val filterRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterButtons.values.forEach { button ->
            filterRow.addView(button, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44)
            ).apply { rightMargin = dp(8) })
        }
        filterRow.addView(sortButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(44)
        ))
        addView(filterRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val searchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(44), 1f))
        searchRow.addView(clearButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(44)
        ).apply { leftMargin = dp(8) })
        addView(searchRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        // Moving down from the filters/sort must land on Search before the grid.
        val downToSearch = View.OnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                searchField.requestFocus()
                true
            } else {
                false
            }
        }
        filterButtons.values.forEach {
            it.nextFocusDownId = R.id.search_field
            it.setOnKeyListener(downToSearch)
        }
        sortButton.nextFocusDownId = R.id.search_field
        sortButton.setOnKeyListener(downToSearch)

        addView(hintView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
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
        val gridWidth = if (measuredGridWidth > 0) {
            measuredGridWidth
        } else {
            resources.displayMetrics.widthPixels - paddingLeft - paddingRight
        }
        val contentWidth = (gridWidth - grid.paddingLeft - grid.paddingRight).coerceAtLeast(1)
        val tileWidth = LauncherLayout.tileWidthPx(contentWidth, columns, dp(5))

        grid.bind(visible, favourites, columns, tileWidth, onLaunch, onToggleFavourite)
        countView.text = resources.getQuantityString(
            R.plurals.all_apps_count,
            apps.size,
            visible.size,
            apps.size
        )
        emptyView.text = when {
            state.query.isNotBlank() ->
                context.getString(R.string.all_apps_empty_query, state.query)
            state.filter != AppFilter.ALL ->
                context.getString(
                    R.string.all_apps_empty_filter,
                    state.filter.label.lowercase()
                )
            else -> context.getString(R.string.all_apps_empty)
        }
        emptyView.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        scroll.visibility = if (visible.isEmpty()) View.GONE else View.VISIBLE
        sortButton.text = state.sort.label
        sortButton.setSelected(true)
        val hasQuery = state.query.isNotEmpty()
        clearButton.visibility = if (hasQuery) View.VISIBLE else View.INVISIBLE
        clearButton.isFocusable = hasQuery
        filterButtons.forEach { (filter, button) -> button.setSelected(state.filter == filter) }
        searchField.nextFocusUpId = filterButtons[state.filter]?.id ?: R.id.search_field
        styleSearch()
    }

    private fun filterButton(text: String, id: Int, filter: AppFilter): NyotaSegmentedButton =
        NyotaSegmentedButton(context, text).apply {
            this.id = id
            setOnClickListener {
                state = state.copy(filter = filter)
                render()
            }
        }

    /** Focus ring + hint colour for the search field. */
    private fun styleSearch() {
        val focused = searchField.isFocused
        searchField.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(NyotaTheme.color(context, R.color.nyota_surface))
            setStroke(
                dp(if (focused) 2 else 1),
                NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_accent else R.color.nyota_outline
                )
            )
        }
    }

    /** Leave the search field for the app grid; always dismisses the IME first. */
    private fun enterGrid(): Boolean {
        hideKeyboard()
        val first = grid.getChildAt(0)
        if (first == null) {
            filterButtons[state.filter]?.requestFocus()
            return true
        }
        first.requestFocus()
        scroll.scrollTo(0, 0)
        return true
    }

    private fun showKeyboard() {
        searchField.requestFocus()
        keyboardOpen = true
        searchField.post {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
            searchField.postDelayed(keyboardWatcher, 400)
        }
    }

    /** Returns true when the IME was actually showing and got dismissed. */
    private fun hideKeyboard(): Boolean {
        keyboardOpen = false
        searchField.removeCallbacks(keyboardWatcher)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val showing = imm.isActive(searchField)
        imm.hideSoftInputFromWindow(searchField.windowToken, 0)
        return showing
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
