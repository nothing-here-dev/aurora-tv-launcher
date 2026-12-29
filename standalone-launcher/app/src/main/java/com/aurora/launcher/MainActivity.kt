package com.aurora.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var bgImage: ImageView
    private lateinit var bgVideo: VideoView
    private lateinit var tvGreeting: TextView
    private lateinit var tvFocusedApp: TextView
    private lateinit var btnWifi: TextView

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let {
                takePersistablePermission(it)
                WallpaperManagerHelper.saveStaticWallpaper(this, it)
                WallpaperManagerHelper.applySavedWallpaper(this, bgImage, bgVideo)
            }
        }

    private val pickVideoLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let {
                takePersistablePermission(it)
                WallpaperManagerHelper.saveLiveWallpaper(this, it)
                WallpaperManagerHelper.applySavedWallpaper(this, bgImage, bgVideo)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bgImage = findViewById(R.id.bgImage)
        bgVideo = findViewById(R.id.bgVideo)
        tvGreeting = findViewById(R.id.tvGreeting)
        tvFocusedApp = findViewById(R.id.tvFocusedApp)
        btnWifi = findViewById(R.id.btnWifi)

        WallpaperManagerHelper.applySavedWallpaper(this, bgImage, bgVideo)
        tvGreeting.text = greetingForHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        updateWifiLabel()

        val apps = discoverApps()
        val dockApps = apps.take(8)
        val secondRowApps = apps.drop(8).take(12)

        val rvDock: RecyclerView = findViewById(R.id.rvDock)
        rvDock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvDock.adapter = createAppAdapter(dockApps)

        val gridApps: RecyclerView = findViewById(R.id.gridApps)
        gridApps.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        gridApps.adapter = createAppAdapter(secondRowApps)

        findViewById<TextView>(R.id.btnInputs).setOnClickListener {
            openSystemSetting(Settings.ACTION_INPUT_METHOD_SETTINGS)
        }
        btnWifi.setOnClickListener {
            openWifiPanel()
        }
        findViewById<TextView>(R.id.btnSettings).setOnClickListener {
            showSettingsMenu()
        }

        rvDock.requestFocus()
    }

    private fun createAppAdapter(apps: List<ResolveInfo>): AppAdapter =
        AppAdapter(apps, { label -> tvFocusedApp.smoothTitleChange(label) }, ::launchApp)

    private fun discoverApps(): List<ResolveInfo> {
        val pm = packageManager
        val tvIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(tvIntent, 0).filter {
            it.activityInfo.packageName != packageName
        }.toMutableList()

        val mobileIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        for (info in pm.queryIntentActivities(mobileIntent, 0)) {
            if (info.activityInfo.packageName != packageName &&
                apps.none { it.activityInfo.packageName == info.activityInfo.packageName }
            ) {
                apps.add(info)
            }
        }
        return apps.sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    private fun launchApp(info: ResolveInfo) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(info.activityInfo.packageName, info.activityInfo.name)
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to open ${info.loadLabel(packageManager)}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSettingsMenu() {
        val adGuard = AdGuardHelper.isAdGuardEnabled(this)
        val items = arrayOf(
            "Static wallpaper",
            "Live video wallpaper",
            "AdGuard Private DNS: ${if (adGuard) "On" else "Off"}",
            "Android TV settings"
        )
        AlertDialog.Builder(this)
            .setTitle("Aurora Settings")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> pickImageLauncher.launch(arrayOf("image/*"))
                    1 -> pickVideoLauncher.launch(arrayOf("video/*"))
                    2 -> toggleAdGuardDns()
                    3 -> openSystemSetting(Settings.ACTION_SETTINGS)
                }
            }
            .show()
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

    private fun openWifiPanel() {
        try {
            startActivity(Intent(Settings.Panel.ACTION_WIFI))
        } catch (_: Exception) {
            openSystemSetting(Settings.ACTION_WIFI_SETTINGS)
        }
    }

    private fun openSystemSetting(action: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(this, "Settings unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateWifiLabel() {
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ssid = wifiManager.connectionInfo?.ssid
        btnWifi.text = if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") {
            ssid.trim('"')
        } else {
            "Wi-Fi"
        }
    }

    private fun takePersistablePermission(uri: android.net.Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
    }

    private fun greetingForHour(hour: Int): String = when (hour) {
        in 5..11 -> "GOOD MORNING"
        in 12..17 -> "GOOD AFTERNOON"
        in 18..21 -> "GOOD EVENING"
        else -> "GOOD NIGHT"
    }
}
