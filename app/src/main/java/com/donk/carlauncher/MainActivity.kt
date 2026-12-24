package com.donk.carlauncher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import com.donk.carlauncher.databinding.ActivityMainBinding
import com.donk.carlauncher.tiles.TileContract
import com.donk.carlauncher.tiles.TileDescriptor
import com.donk.carlauncher.tiles.TileRepository
import com.donk.carlauncher.tiles.TileState
import com.donk.carlauncher.ui.AppEntry
import com.donk.carlauncher.ui.AppFlowGrid
import com.donk.carlauncher.ui.TileGridView

class MainActivity : AppCompatActivity() {

    companion object {
        private const val SHORTCUT_TILE_GALLERY = "shortcut/tile_gallery"
        private const val SHORTCUT_SETTINGS = "shortcut/launcher_settings"
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: TileRepository
    private var editMode = false

    // CarPlay / Android Auto connection state
    private var carPlayConnected = false
    private var androidAutoConnected = false

    private val linkStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val phoneMode = intent.getStringExtra("phoneMode") ?: return
            val status = intent.getStringExtra("status") ?: return
            val connected = status == "CONNECTED"
            when {
                phoneMode.startsWith("carplay_") -> {
                    carPlayConnected = connected
                    pushLinkState("carplay", connected)
                }
                phoneMode.startsWith("aauto_") -> {
                    androidAutoConnected = connected
                    pushLinkState("android_auto", connected)
                }
            }
        }
    }

    private val tileStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val provider = intent.getStringExtra(TileContract.EXTRA_PROVIDER) ?: return
            val tileId = intent.getStringExtra(TileContract.EXTRA_TILE_ID) ?: return
            val text = intent.getStringExtra(TileContract.EXTRA_STATE_TEXT)
            val enabled = intent.getBooleanExtra(TileContract.EXTRA_ENABLED, true)
            val art = intent.getByteArrayExtra(TileContract.EXTRA_STATE_ART)
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            val title = intent.getStringExtra(TileContract.EXTRA_STATE_TITLE)
            repository.setState("$provider/$tileId", TileState(text, enabled, art, title))
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadAll()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideNavigationBar()

        repository = TileRepository(this)
        repository.rowCount = LauncherSettingsActivity.gridRows(this)
        repository.onChanged = { runOnUiThread { refreshTiles() } }

        setupGrid()
        setupAppsPage()
        setupPageArrow()
        registerReceivers()

        onBackPressedDispatcher.addCallback(this) {
            when {
                binding.pager.currentPage == 1 -> binding.pager.setPage(0)
                editMode -> exitEditMode()
                else -> {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reloadAll()
        startMinuteTicker()
    }

    override fun onPause() {
        stopMinuteTicker()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideNavigationBar()
    }

    /**
     * Headunit home screen: keep the system nav bar hidden while this activity
     * is focused (a swipe from the edge reveals it transiently). The status
     * bar is already hidden by the theme's windowFullscreen.
     */
    private fun hideNavigationBar() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        for (receiver in listOf(linkStateReceiver, tileStateReceiver, packageReceiver)) {
            try {
                unregisterReceiver(receiver)
            } catch (e: IllegalArgumentException) {
                // not registered
            }
        }
    }

    private fun reloadAll() {
        val rows = LauncherSettingsActivity.gridRows(this)
        val rowsChanged = rows != repository.rowCount
        if (rowsChanged) {
            repository.rowCount = rows
            binding.tileGrid.rowCount = rows
        }
        repository.reload()
        if (rowsChanged) repository.reflow()
        refreshAppsPage()
        requestTileStates()
    }

    // --- Home canvas (pager page 0) ---

    private fun setupGrid() {
        binding.tileGrid.rowCount = repository.rowCount
        binding.tileGrid.positionResolver = { key, col, row, w, h ->
            repository.resolvePosition(key, col, row, w, h)
        }
        binding.tileGrid.listener = object : TileGridView.Listener {
            override fun onTileClicked(key: String) {
                if (editMode) {
                    if (!repository.cycleSize(key)) {
                        Toast.makeText(this@MainActivity, R.string.resize_blocked, Toast.LENGTH_SHORT).show()
                    }
                } else {
                    launchTile(key)
                }
            }

            override fun onTileLongClicked(key: String) {
                if (!editMode) enterEditMode()
            }

            override fun onTileRemoveClicked(key: String) {
                repository.removeTile(key)
            }

            override fun onTileDroppedAt(draggedKey: String, col: Int, row: Int) {
                repository.moveTileTo(draggedKey, col, row)
            }
        }
        val exitEdit = View.OnClickListener { if (editMode) exitEditMode() }
        binding.tileGrid.setOnClickListener(exitEdit)
        binding.tileScroll.setOnClickListener(exitEdit)

        // Rescale cells so visibleColumns columns fit the viewport with the
        // same padding on the left and right.
        binding.tileScroll.doOnLayout {
            binding.tileGrid.viewportWidth = it.width
        }
    }

    private fun refreshTiles() {
        val items = repository.placed.mapNotNull { placed ->
            val descriptor = repository.descriptors[placed.key] ?: return@mapNotNull null
            Triple(descriptor, placed, repository.states[placed.key])
        }
        binding.tileGrid.editMode = editMode
        binding.tileGrid.setTiles(items)
        binding.emptyHint.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun enterEditMode() {
        editMode = true
        refreshTiles()
        Toast.makeText(this, R.string.edit_mode_hint, Toast.LENGTH_LONG).show()
    }

    private fun exitEditMode() {
        editMode = false
        refreshTiles()
    }

    private fun launchTile(key: String) {
        val descriptor = repository.descriptors[key] ?: return
        val tileIntent = descriptor.intent ?: return
        val intent = when {
            tileIntent.action != null -> Intent(tileIntent.action).apply {
                if (tileIntent.packageName != null && tileIntent.className != null) {
                    setComponent(ComponentName(tileIntent.packageName, tileIntent.className))
                } else if (tileIntent.packageName != null) {
                    setPackage(tileIntent.packageName)
                }
            }
            tileIntent.packageName != null && tileIntent.className != null ->
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(tileIntent.packageName, tileIntent.className))
            else -> return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(R.string.tile_unavailable, descriptor.label),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // --- All apps page (pager page 1, physically below the home page) ---

    private fun setupAppsPage() {
        binding.appsGrid.listener = object : AppFlowGrid.Listener {
            override fun onAppClicked(app: AppEntry) {
                if (app.resolveInfo == null) {
                    openShortcut(app.key)
                } else {
                    launchApp(app)
                    binding.pager.setPage(0, animated = false)
                }
            }

            override fun onAppLongClicked(app: AppEntry) {
                if (app.resolveInfo != null) pinApp(app)
            }
        }
        binding.pager.onPageChanged = { page ->
            if (page == 1 && editMode) exitEditMode()
        }
    }

    private fun openShortcut(key: String) {
        val target = when (key) {
            SHORTCUT_TILE_GALLERY -> TileGalleryActivity::class.java
            SHORTCUT_SETTINGS -> LauncherSettingsActivity::class.java
            else -> return
        }
        startActivity(Intent(this, target))
    }

    private fun refreshAppsPage() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .filter { !TileRepository.isBlacklisted(it.activityInfo.packageName) }
            .filter { ri ->
                val ai = ri.activityInfo
                // Apps that only exist to provide tiles (clock/media
                // extensions) stay out of the app drawer, unless one of
                // their tiles is associated with this launcher activity
                // (intent explicitly targets it) — those are real apps
                // with a tile, and long-press pins that tile.
                val providesTiles = repository.descriptors.values.any {
                    it.providerPackage == ai.packageName
                }
                !providesTiles ||
                    repository.tileKeyForComponent(ComponentName(ai.packageName, ai.name)) != null
            }
            .sortedBy { it.loadLabel(pm).toString() }
            .map { ri ->
                val ai = ri.activityInfo
                AppEntry(
                    key = "app/${ComponentName(ai.packageName, ai.name).flattenToString()}",
                    label = ri.loadLabel(pm).toString(),
                    icon = try { ri.loadIcon(pm) } catch (e: Exception) { null },
                    resolveInfo = ri
                )
            }
        val shortcuts = listOf(
            AppEntry(
                SHORTCUT_TILE_GALLERY,
                getString(R.string.tile_gallery),
                ResourcesCompat.getDrawable(resources, R.drawable.ic_tile_gallery, theme)
            ),
            AppEntry(
                SHORTCUT_SETTINGS,
                getString(R.string.launcher_settings),
                ResourcesCompat.getDrawable(resources, R.drawable.ic_settings, theme)
            )
        )
        binding.appsGrid.setApps(shortcuts + apps)
    }

    private fun launchApp(app: AppEntry) {
        val info = app.resolveInfo?.activityInfo ?: return
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(info.packageName, info.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        startActivity(intent)
    }

    private fun pinApp(app: AppEntry) {
        val info = app.resolveInfo?.activityInfo ?: return
        val component = ComponentName(info.packageName, info.name)
        // Apps with an associated provider/built-in tile pin as that tile
        // (its own size, color, icon and live state), not a generic app tile.
        val key = repository.tileKeyForComponent(component)
            ?: "app/${component.flattenToString()}"
        val descriptor = repository.descriptors[key] ?: return
        if (repository.placed.any { it.key == key }) {
            Toast.makeText(this, getString(R.string.already_pinned, descriptor.label), Toast.LENGTH_SHORT).show()
            return
        }
        repository.addTile(descriptor)
        Toast.makeText(this, getString(R.string.pinned, descriptor.label), Toast.LENGTH_SHORT).show()
    }

    // --- Page arrow (single chevron, rotated and glided by pager progress) ---

    private var arrowTravel = 0f
    private var pageProgress = 0f

    private fun setupPageArrow() {
        binding.pager.onPageProgress = { progress ->
            pageProgress = progress
            applyArrowState()
        }
        binding.pageArrow.doOnLayout {
            // Resting spot is bottom-start; the apps-page spot is top-start.
            val targetTop = (16 * resources.displayMetrics.density).toInt()
            arrowTravel = (it.top - targetTop).toFloat()
            applyArrowState()
        }
        // Tap toggles the page; the resulting page animation drives the same
        // rotation/glide as a swipe.
        binding.pageArrow.setOnClickListener {
            binding.pager.setPage(if (binding.pager.currentPage == 0) 1 else 0)
        }
    }

    private fun applyArrowState() {
        val arrow = binding.pageArrow
        // Base icon points up: on the apps page (progress 1) it points up at
        // home; on home (progress 0) it is rotated 180° to point down at the
        // apps page below. Rotation and glide follow the swipe continuously.
        arrow.rotation = 180f * (1f - pageProgress)
        arrow.translationY = -arrowTravel * pageProgress
    }

    // --- Provider state ---

    private fun pushLinkState(tileId: String, connected: Boolean) {
        repository.setState(
            "$packageName/$tileId",
            TileState(if (connected) "Connected" else "Disconnected", connected)
        )
    }

    // --- Minute ticker ---

    /**
     * Re-requests provider state at every minute boundary while the home
     * screen is visible. Alarm-driven tiles (e.g. the clock) depend on their
     * provider's alarms firing, which the system may defer; the ticker keeps
     * every tile in sync whenever the user is actually looking at the canvas.
     * onResume already refreshes immediately, so the first tick is due at the
     * next boundary.
     */
    private val tickHandler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            requestTileStates()
            scheduleNextTick()
        }
    }

    private fun scheduleNextTick() {
        val now = System.currentTimeMillis()
        tickHandler.postDelayed(tickRunnable, 60_000L - now % 60_000L + 100L)
    }

    private fun startMinuteTicker() {
        tickHandler.removeCallbacks(tickRunnable)
        scheduleNextTick()
    }

    private fun stopMinuteTicker() {
        tickHandler.removeCallbacks(tickRunnable)
    }

    private fun requestTileStates() {
        pushLinkState("carplay", carPlayConnected)
        pushLinkState("android_auto", androidAutoConnected)
        for (pkg in repository.providerPackages) {
            // Explicit broadcast so manifest-declared receivers of the
            // extension get it even when the extension app is not running.
            // INCLUDE_STOPPED_PACKAGES also reaches a freshly installed
            // extension that has never been launched (still in the
            // force-stopped state) — extensions need no launchable activity.
            sendBroadcast(
                Intent(TileContract.ACTION_REQUEST_TILE_STATE)
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            )
        }
    }

    private fun registerReceivers() {
        registerReceiver(linkStateReceiver, IntentFilter().apply {
            addAction("com.zjinnova.zlink")
            addAction("com.carletter.car")
        })
        registerReceiver(tileStateReceiver, IntentFilter(TileContract.ACTION_TILE_STATE))
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
    }
}
