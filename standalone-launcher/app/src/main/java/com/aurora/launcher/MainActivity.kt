package com.aurora.launcher

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class LauncherApp(
    val packageName: String,
    val label: String,
    val resolveInfo: ResolveInfo,
    val icon: Drawable?,
    val banner: Drawable?
)

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val clockHandler = Handler(Looper.getMainLooper())
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idleTimeoutMs = 300_000L

    private lateinit var bgVideoView: VideoView
    private lateinit var uiOverlay: View
    private lateinit var scrimOverlay: View
    private lateinit var txtClock: TextView
    private lateinit var txtDate: TextView
    private lateinit var txtGreeting: TextView
    private lateinit var rvFavorites: RecyclerView
    private lateinit var rvApps: RecyclerView
    private var isAmbientMode = false
    private var isResumed = false
    private var wallpaperConfigured = false
    private var videoPrepared = false
    private var usingExternalVideo = false
    private var ambientWakeKeyCode: Int? = null

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClockAndGreeting()
            clockHandler.postDelayed(this, CLOCK_UPDATE_MS)
        }

        private fun requestMediaPermissions(): Boolean {
            val requiredPermissions = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                else -> emptyArray()
            }
            val missing = requiredPermissions.filter {
                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) return true
            requestPermissions(missing.toTypedArray(), MEDIA_PERMISSION_REQUEST)
            return false
        }
    }

    private val enterAmbientRunnable = Runnable {
        if (isAmbientEnabled() && isResumed) enterAmbientMode()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        bgVideoView = findViewById(R.id.bgVideoView)
        uiOverlay = findViewById(R.id.uiOverlay)
        scrimOverlay = findViewById(R.id.scrimOverlay)
        txtClock = findViewById(R.id.txtClock)
        txtDate = findViewById(R.id.txtDate)
        txtGreeting = findViewById(R.id.txtGreeting)
        rvFavorites = findViewById(R.id.rvFavorites)
        rvApps = findViewById(R.id.rvApps)

        rvFavorites.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvApps.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        val btnVoice = findViewById<ImageButton>(R.id.btnVoice)
        val btnSettings = findViewById<ImageButton>(R.id.btnSettings)
        btnVoice.setOnClickListener { launchVoiceAssistant() }
        btnSettings.setOnClickListener { showAuroraSettings() }
        applySmoothFocus(btnVoice)
        applySmoothFocus(btnSettings)
        setupNavigationTabs()

        updateClockAndGreeting()
        setupLiveWallpaper()
        loadApps()
        requestMediaPermissions()
        rvApps.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        clockHandler.removeCallbacks(clockRunnable)
        clockHandler.post(clockRunnable)
        updateClockAndGreeting()
        if (wallpaperConfigured) {
            if (videoPrepared) bgVideoView.start()
        } else {
            setupLiveWallpaper()
        }
        loadApps()
        exitAmbientMode(animate = false)
        resetIdleTimer()
    }

    override fun onPause() {
        isResumed = false
        clockHandler.removeCallbacks(clockRunnable)
        idleHandler.removeCallbacks(enterAmbientRunnable)
        if (bgVideoView.isPlaying) bgVideoView.pause()
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != MEDIA_PERMISSION_REQUEST) return
        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            setupLiveWallpaper()
            loadApps()
        } else {
            Toast.makeText(
                this,
                "Allow media access to use Downloads wallpapers and custom icons",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (isAmbientMode) {
                ambientWakeKeyCode = event.keyCode
                exitAmbientMode(animate = true)
                resetIdleTimer()
                return true
            }
        }
        if (ambientWakeKeyCode == event.keyCode) {
            if (event.action == KeyEvent.ACTION_UP) ambientWakeKeyCode = null
            resetIdleTimer()
            return true
        }
        resetIdleTimer()
        return super.dispatchKeyEvent(event)
    }

    private fun setupNavigationTabs() {
        val tabs = listOf(
            R.id.tabForYou,
            R.id.tabMovies,
            R.id.tabShows,
            R.id.tabApps,
            R.id.tabLibrary
        ).map { findViewById<TextView>(it) }
        tabs.forEach { tab ->
            applySmoothFocus(tab)
            tab.setOnClickListener {
                tabs.forEach { it.isSelected = false }
                tab.isSelected = true
            }
        }
        tabs.first().isSelected = true
        applySmoothFocus(findViewById(R.id.profileButton))
    }

    private fun isAmbientEnabled(): Boolean =
        prefs.getBoolean(KEY_AMBIENT_ENABLED, true)

    private fun resetIdleTimer() {
        idleHandler.removeCallbacks(enterAmbientRunnable)
        if (isAmbientEnabled() && isResumed) {
            idleHandler.postDelayed(enterAmbientRunnable, idleTimeoutMs)
        }
    }

    private fun enterAmbientMode() {
        if (isAmbientMode) return
        isAmbientMode = true
        uiOverlay.animate().cancel()
        scrimOverlay.animate().cancel()
        uiOverlay.animate().alpha(0f).setDuration(600L).start()
        scrimOverlay.animate().alpha(0f).setDuration(600L).start()
    }

    private fun exitAmbientMode(animate: Boolean) {
        isAmbientMode = false
        uiOverlay.visibility = View.VISIBLE
        uiOverlay.animate().cancel()
        scrimOverlay.animate().cancel()
        if (animate) {
            uiOverlay.alpha = 0f
            scrimOverlay.alpha = 0f
            uiOverlay.animate().alpha(1f).setDuration(300L).start()
            scrimOverlay.animate().alpha(1f).setDuration(300L).start()
        } else {
            uiOverlay.alpha = 1f
            scrimOverlay.alpha = 1f
        }
    }

    private fun updateClockAndGreeting() {
        val now = Date()
        txtClock.text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)
        txtDate.text = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(now)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        txtGreeting.text = when (hour) {
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            in 17..20 -> "Good Evening"
            else -> "Good Night"
        }
    }

    private fun setupLiveWallpaper() {
        val downloads = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS
        )
        val externalVideo = File(downloads, "aurora_bg.mp4")
        val bundledId = resources.getIdentifier("bg_live", "raw", packageName)

        if (externalVideo.isFile && externalVideo.length() > 0) {
            startWallpaper(Uri.fromFile(externalVideo), external = true)
        } else if (bundledId != 0) {
            startWallpaper(
                Uri.parse("android.resource://$packageName/$bundledId"),
                external = false
            )
        } else {
            wallpaperConfigured = true
            videoPrepared = false
            bgVideoView.stopPlayback()
            bgVideoView.visibility = View.GONE
        }
    }

    private fun startWallpaper(uri: Uri, external: Boolean) {
        wallpaperConfigured = true
        videoPrepared = false
        usingExternalVideo = external
        bgVideoView.visibility = View.VISIBLE
        bgVideoView.setOnPreparedListener { player ->
            videoPrepared = true
            player.isLooping = true
            player.setVolume(0f, 0f)
            if (isResumed) bgVideoView.start()
        }
        bgVideoView.setOnErrorListener { _, _, _ ->
            if (usingExternalVideo) {
                val bundledId = resources.getIdentifier("bg_live", "raw", packageName)
                if (bundledId != 0) {
                    startWallpaper(
                        Uri.parse("android.resource://$packageName/$bundledId"),
                        external = false
                    )
                    return@setOnErrorListener true
                }
            }
            videoPrepared = false
            bgVideoView.visibility = View.GONE
            true
        }
        bgVideoView.setVideoURI(uri)
    }

    private fun launchVoiceAssistant() {
        val intents = listOf(
            Intent(Intent.ACTION_VOICE_COMMAND),
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
            },
            Intent(Intent.ACTION_ASSIST)
        )
        intents.forEach { intent ->
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next supported voice action.
            } catch (_: SecurityException) {
                // Try the next supported voice action.
            }
        }
        Toast.makeText(this, "Voice Assistant is not available on this TV", Toast.LENGTH_SHORT)
            .show()
    }

    private fun getHiddenApps(): MutableSet<String> =
        prefs.getStringSet(KEY_HIDDEN_APPS, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun getPinnedApps(): MutableSet<String> =
        prefs.getStringSet(KEY_PINNED_APPS, emptySet())?.toMutableSet() ?: mutableSetOf()

    private fun getCustomOrder(): List<String> {
        val raw = prefs.getString(KEY_CUSTOM_ORDER, "").orEmpty()
        return if (raw.isBlank()) emptyList() else raw.split(",")
    }

    private fun saveCustomOrder(order: List<String>) {
        prefs.edit().putString(KEY_CUSTOM_ORDER, order.joinToString(",")).apply()
    }

    private fun getCustomIcon(packageName: String): Drawable? {
        val iconFile = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "aurora_icons/$packageName.png"
        )
        return if (iconFile.isFile && iconFile.canRead()) {
            Drawable.createFromPath(iconFile.absolutePath)
        } else {
            null
        }
    }

    private fun loadApps() {
        val pm = packageManager
        val hidden = getHiddenApps()
        val customOrder = getCustomOrder()
        val tvIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val mobileIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolved = (pm.queryIntentActivities(tvIntent, 0) +
            pm.queryIntentActivities(mobileIntent, 0))
            .distinctBy { it.activityInfo.packageName }
            .filter {
                it.activityInfo.packageName != packageName &&
                    it.activityInfo.packageName !in hidden
            }

        val apps = resolved.map { info ->
            val pkg = info.activityInfo.packageName
            val defaultLabel = info.loadLabel(pm).toString()
            val label = prefs.getString("label_$pkg", defaultLabel) ?: defaultLabel
            val customIcon = getCustomIcon(pkg)
            LauncherApp(
                packageName = pkg,
                label = label,
                resolveInfo = info,
                icon = customIcon ?: info.loadIcon(pm),
                banner = if (customIcon != null) null else info.activityInfo.loadBanner(pm)
            )
        }.sortedWith(
            compareBy<LauncherApp> {
                val index = customOrder.indexOf(it.packageName)
                if (index == -1) Int.MAX_VALUE else index
            }.thenBy { it.label.lowercase(Locale.getDefault()) }
        )

        val pinned = getPinnedApps()
        val favorites = apps.filter { it.packageName in pinned }.ifEmpty { apps.take(4) }
        rvFavorites.adapter = createAppAdapter(favorites, wide = true, currentOrder = apps)
        rvApps.adapter = createAppAdapter(apps, wide = false, currentOrder = apps)
    }

    private fun createAppAdapter(
        apps: List<LauncherApp>,
        wide: Boolean,
        currentOrder: List<LauncherApp>
    ) = AppAdapter(
        apps = apps,
        wide = wide,
        onAppClicked = ::launchApp,
        onAppLongClicked = { app -> showAppMenu(app, currentOrder) },
    )

    private fun launchApp(app: LauncherApp) {
        val info = app.resolveInfo
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(info.activityInfo.packageName, info.activityInfo.name)
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppMenu(app: LauncherApp, currentOrder: List<LauncherApp>) {
        val pinnedApps = getPinnedApps()
        val isPinned = app.packageName in pinnedApps
        val options = arrayOf(
            if (isPinned) "Unpin from Top Picks" else "Pin to Top Picks",
            "Move Left",
            "Move Right",
            "Rename app",
            "Change icon",
            "Hide from home",
            "App Info / Uninstall"
        )
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (isPinned) pinnedApps.remove(app.packageName)
                        else pinnedApps.add(app.packageName)
                        prefs.edit().putStringSet(KEY_PINNED_APPS, pinnedApps).apply()
                        loadApps()
                    }
                    1 -> moveApp(app.packageName, currentOrder, -1)
                    2 -> moveApp(app.packageName, currentOrder, 1)
                    3 -> showRenameDialog(app)
                    4 -> {
                        if (!requestMediaPermissions()) return@setItems
                        val icon = getCustomIcon(app.packageName)
                        Toast.makeText(
                            this,
                            if (icon != null) "Custom icon loaded" else
                                "Add /sdcard/Download/aurora_icons/${app.packageName}.png",
                            Toast.LENGTH_LONG
                        ).show()
                        loadApps()
                    }
                    5 -> {
                        val hidden = getHiddenApps()
                        hidden.add(app.packageName)
                        prefs.edit().putStringSet(KEY_HIDDEN_APPS, hidden).apply()
                        loadApps()
                    }
                    6 -> openAppInfo(app.packageName)
                }
            }
            .show()
    }

    private fun moveApp(packageName: String, currentApps: List<LauncherApp>, delta: Int) {
        val order = currentApps.map { it.packageName }.toMutableList()
        val index = order.indexOf(packageName)
        val target = index + delta
        if (index >= 0 && target in order.indices) {
            order.removeAt(index)
            order.add(target, packageName)
            saveCustomOrder(order)
            loadApps()
        }
    }

    private fun showRenameDialog(app: LauncherApp) {
        val input = EditText(this).apply {
            setText(app.label)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename ${app.label}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newLabel = input.text.toString().trim()
                if (newLabel.isNotEmpty()) {
                    prefs.edit().putString("label_${app.packageName}", newLabel).apply()
                    loadApps()
                }
            }
            .setNegativeButton("Reset") { _, _ ->
                prefs.edit().remove("label_${app.packageName}").apply()
                loadApps()
            }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun openAppInfo(packageName: String) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "App info is unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAuroraSettings() {
        val items = arrayOf(
            "Refresh live wallpaper (/sdcard/Download/aurora_bg.mp4)",
            "5-min Wallpaper Ambient Mode: ${if (isAmbientEnabled()) "ON" else "OFF"}",
            "Set as Default Home Launcher",
            "Show all hidden apps",
            "Reset custom app order & names",
            "AdGuard Private DNS: ${if (AdGuardHelper.isAdGuardEnabled(this)) "On" else "Off"}",
            "Wi-Fi settings",
            "Input settings",
            "Android TV Settings"
        )
        AlertDialog.Builder(this)
            .setTitle("Aurora Settings")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        if (requestMediaPermissions()) {
                            setupLiveWallpaper()
                            Toast.makeText(this, "Wallpaper refreshed", Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> {
                        val enabled = !isAmbientEnabled()
                        prefs.edit().putBoolean(KEY_AMBIENT_ENABLED, enabled).apply()
                        if (enabled) resetIdleTimer()
                        else idleHandler.removeCallbacks(enterAmbientRunnable)
                        Toast.makeText(
                            this,
                            if (enabled) "Ambient mode ON (5 min idle)"
                            else "Ambient mode OFF",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    2 -> openHomeSettings()
                    3 -> {
                        prefs.edit().remove(KEY_HIDDEN_APPS).apply()
                        loadApps()
                        Toast.makeText(this, "All hidden apps restored", Toast.LENGTH_SHORT).show()
                    }
                    4 -> resetCustomizations()
                    5 -> toggleAdGuardDns()
                    6 -> openWifiSettings()
                    7 -> openSystemSetting(Settings.ACTION_INPUT_METHOD_SETTINGS)
                    8 -> openSystemSettings()
                }
            }
            .show()
    }

    private fun resetCustomizations() {
        val editor = prefs.edit().remove(KEY_CUSTOM_ORDER)
        prefs.all.keys.filter { it.startsWith("label_") }.forEach(editor::remove)
        editor.apply()
        loadApps()
        Toast.makeText(this, "Custom order and names reset", Toast.LENGTH_SHORT).show()
    }

    private fun openHomeSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            openSystemSettings()
        }
    }

    private fun toggleAdGuardDns() {
        val enabling = !AdGuardHelper.isAdGuardEnabled(this)
        val success = AdGuardHelper.setAdGuardDns(this, enabling)
        val message = if (!success) {
            "Aurora needs WRITE_SECURE_SETTINGS permission"
        } else if (enabling) {
            "AdGuard Private DNS enabled"
        } else {
            "AdGuard Private DNS disabled"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Android TV Settings unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openWifiSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startActivity(Intent(Settings.Panel.ACTION_WIFI))
                return
            } catch (_: ActivityNotFoundException) {
                // Fall back to the full settings page.
            }
        }
        openSystemSetting(Settings.ACTION_WIFI_SETTINGS)
    }

    private fun openSystemSetting(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Settings unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applySmoothFocus(view: View) {
        view.setOnFocusChangeListener { focusedView, hasFocus ->
            focusedView.animate()
                .scaleX(if (hasFocus) 1.12f else 1f)
                .scaleY(if (hasFocus) 1.12f else 1f)
                .translationZ(if (hasFocus) 12f else 0f)
                .setDuration(180L)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
        }
    }

    companion object {
        private const val PREFS_NAME = "aurora_prefs"
        private const val KEY_AMBIENT_ENABLED = "ambient_mode_enabled"
        private const val KEY_HIDDEN_APPS = "hidden_apps"
        private const val KEY_PINNED_APPS = "pinned_apps"
        private const val KEY_CUSTOM_ORDER = "custom_order"
        private const val CLOCK_UPDATE_MS = 30_000L
        private const val MEDIA_PERMISSION_REQUEST = 1001
    }
}
