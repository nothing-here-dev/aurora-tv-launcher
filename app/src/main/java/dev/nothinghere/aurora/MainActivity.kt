package dev.nothinghere.aurora

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF090B12)
private val Glass = Color(0xB8222633)
private val Gold = Color(0xFFD8BC83)
private val TextMain = Color(0xFFF6F4EF)
private val TextMuted = Color(0xFFAAAEB9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink,
                surface = Glass,
                primary = Gold,
                onBackground = TextMain,
                onSurface = TextMain,
            )) {
                AuroraHome()
            }
        }
    }
}

private data class TvApp(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val launchIntent: Intent,
)

private data class LauncherConfig(
    val hiddenPackages: Set<String> = emptySet(),
    val favoritePackages: Set<String> = emptySet(),
    val appOrder: List<String> = emptyList(),
    val posterTiles: Boolean = false,
    val wallpaperUri: String? = null,
)

private class LauncherPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("aurora_launcher", Context.MODE_PRIVATE)

    fun load(): LauncherConfig {
        val raw = preferences.getString("config_json", null) ?: return LauncherConfig()
        return try {
            val json = JSONObject(raw)
            LauncherConfig(
                hiddenPackages = json.getJSONArray("hidden").toStringSet(),
                favoritePackages = json.getJSONArray("favorites").toStringSet(),
                appOrder = json.getJSONArray("order").toStringList(),
                posterTiles = json.optBoolean("posterTiles", false),
                wallpaperUri = json.optString("wallpaperUri").takeUnless { it.isBlank() || it == "null" },
            )
        } catch (error: JSONException) {
            Log.w("Aurora", "Ignoring invalid local launcher preferences", error)
            LauncherConfig()
        }
    }

    fun save(config: LauncherConfig) {
        val json = JSONObject()
            .put("hidden", JSONArray(config.hiddenPackages.sorted()))
            .put("favorites", JSONArray(config.favoritePackages.sorted()))
            .put("order", JSONArray(config.appOrder))
            .put("posterTiles", config.posterTiles)
            .put("wallpaperUri", config.wallpaperUri)
        preferences.edit().putString("config_json", json.toString()).apply()
    }

    private fun JSONArray.toStringSet(): Set<String> =
        (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }.toSet()

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }
}

@Composable
private fun AuroraHome() {
    val context = LocalContext.current
    val preferences = remember { LauncherPreferences(context.applicationContext) }
    var config by remember { mutableStateOf(preferences.load()) }
    var apps by remember { mutableStateOf(emptyList<TvApp>()) }
    var focusedPackage by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAllApps by remember { mutableStateOf(false) }
    var wifiConnected by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(currentTime()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun refresh() {
        apps = queryLaunchableApps(context)
        wifiConnected = isWifiConnected(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        refresh()
        while (true) {
            clock = currentTime()
            delay(30_000)
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            config = config.copy(wallpaperUri = uri.toString()).also(preferences::save)
        }
    }
    val visibleApps = apps
        .filterNot { it.packageName in config.hiddenPackages }
        .orderedBy(config.appOrder)
    val favorites = visibleApps.filter { it.packageName in config.favoritePackages }
    val heroApps = (favorites.ifEmpty { visibleApps }).take(8)
    val focusedApp = apps.firstOrNull { it.packageName == focusedPackage }
    val focusColor = remember(focusedPackage, focusedApp?.label) {
        focusedApp?.let { appAmbientColor(it.label) } ?: Color(0xFF394669)
    }
    val animatedFocusColor by animateColorAsState(
        targetValue = focusColor,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "ambient focus color",
    )

    Box(Modifier.fillMaxSize().background(Ink)) {
        AmbientBackdrop(color = animatedFocusColor, wallpaperUri = config.wallpaperUri)
        if (showSettings) {
            SettingsScreen(
                apps = apps.orderedBy(config.appOrder),
                config = config,
                onBack = { showSettings = false },
                onToggleFavorite = { app -> updateConfig(preferences, config) { current ->
                    val favoritesNow = current.favoritePackages.toMutableSet()
                    if (!favoritesNow.add(app.packageName)) favoritesNow.remove(app.packageName)
                    val orderNow = current.appOrder.toMutableList()
                    if (app.packageName !in orderNow) orderNow.add(app.packageName)
                    current.copy(favoritePackages = favoritesNow, appOrder = orderNow)
                }.also { config = it } },
                onToggleHidden = { app -> updateConfig(preferences, config) { current ->
                    val hiddenNow = current.hiddenPackages.toMutableSet()
                    if (!hiddenNow.add(app.packageName)) hiddenNow.remove(app.packageName)
                    current.copy(hiddenPackages = hiddenNow)
                }.also { config = it } },
                onMoveFavorite = { app, direction -> updateConfig(preferences, config) { current ->
                    current.copy(appOrder = movePackage(current.appOrder, app.packageName, direction))
                }.also { config = it } },
                onTogglePoster = {
                    config = config.copy(posterTiles = !config.posterTiles).also(preferences::save)
                },
                onChooseWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                onClearWallpaper = {
                    config = config.copy(wallpaperUri = null).also(preferences::save)
                },
            )
        } else {
            HomeScreen(
                apps = if (showAllApps) visibleApps else favorites.ifEmpty { visibleApps.take(8) },
                heroApps = heroApps,
                allApps = visibleApps,
                showAllApps = showAllApps,
                posterTiles = config.posterTiles,
                clock = clock,
                wifiConnected = wifiConnected,
                onAppFocused = { focusedPackage = it.packageName },
                onAppLaunch = { app ->
                    try {
                        context.startActivity(app.launchIntent)
                    } catch (error: ActivityNotFoundException) {
                        Log.w("Aurora", "Could not launch ${app.packageName}", error)
                        refresh()
                    }
                },
                onSettings = { showSettings = true },
                onDeviceSettings = {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                },
                onAllApps = { showAllApps = !showAllApps },
            )
        }
    }
}

@Composable
private fun HomeScreen(
    apps: List<TvApp>,
    heroApps: List<TvApp>,
    allApps: List<TvApp>,
    showAllApps: Boolean,
    posterTiles: Boolean,
    clock: String,
    wifiConnected: Boolean,
    onAppFocused: (TvApp) -> Unit,
    onAppLaunch: (TvApp) -> Unit,
    onSettings: () -> Unit,
    onDeviceSettings: () -> Unit,
    onAllApps: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 62.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("AURORA", color = Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
            Spacer(Modifier.weight(1f))
            Text(if (wifiConnected) "●  Wi-Fi" else "○  Offline", color = TextMuted, fontSize = 14.sp)
            Spacer(Modifier.width(24.dp))
            Text(clock, color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(20.dp))
            AuroraButton("Customize", onSettings, compact = true)
            Spacer(Modifier.width(8.dp))
            AuroraButton("⚙", onDeviceSettings, contentDescription = "Open Android settings", compact = true)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (showAllApps) "YOUR LIBRARY" else "TOP SHELF", color = TextMuted, fontSize = 13.sp, letterSpacing = 3.sp)
                Text(
                    if (showAllApps) "All apps" else "A little room for wonder.",
                    color = TextMain,
                    fontSize = if (showAllApps) 28.sp else 25.sp,
                    fontWeight = FontWeight.Light,
                )
            }
            if (allApps.isNotEmpty()) {
                AuroraButton(if (showAllApps) "Home" else "All apps  ›", onAllApps)
            }
        }

        if (!showAllApps && heroApps.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(17.dp),
                contentPadding = PaddingValues(vertical = 7.dp, horizontal = 4.dp),
                modifier = Modifier.fillMaxWidth().height(137.dp),
            ) {
                items(heroApps, key = { "hero-${it.packageName}" }) { app ->
                    AppTile(
                        app = app,
                        poster = false,
                        featured = true,
                        onFocus = { onAppFocused(app) },
                        onClick = { onAppLaunch(app) },
                        modifier = Modifier.width(232.dp),
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (showAllApps) "INSTALLED" else "YOUR APPS",
                color = TextMuted,
                fontSize = 12.sp,
                letterSpacing = 2.5.sp,
            )
            Spacer(Modifier.width(10.dp))
            Text("${apps.size}", color = TextMuted.copy(alpha = 0.65f), fontSize = 12.sp)
        }

        if (apps.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No visible apps yet. Open Settings to manage your library.", color = TextMuted, fontSize = 18.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (posterTiles) 115.dp else 175.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(17.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(start = 4.dp, end = 18.dp, top = 2.dp, bottom = 22.dp),
            ) {
                items(apps, key = { it.packageName }) { app ->
                    AppTile(
                        app = app,
                        poster = posterTiles,
                        featured = false,
                        onFocus = { onAppFocused(app) },
                        onClick = { onAppLaunch(app) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppTile(
    app: TvApp,
    poster: Boolean,
    featured: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "tile focus scale",
    )
    val shape = RoundedCornerShape(if (featured) 20.dp else 17.dp)
    Column(
        modifier
            .scale(scale)
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .shadow(
                elevation = if (focused) 22.dp else 0.dp,
                shape = shape,
                ambientColor = Gold.copy(alpha = 0.32f),
                spotColor = Gold.copy(alpha = 0.25f),
            )
            .clip(shape)
            .background(if (focused) Color(0xDD303647) else Glass)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Gold.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = 16.dp, vertical = if (featured) 13.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val icon = remember(app.packageName) { drawableToImageBitmap(app.icon) }
        Image(
            bitmap = icon,
            contentDescription = app.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = if (poster) 12.dp else 29.dp, vertical = 3.dp),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            app.label,
            color = if (focused) TextMain else TextMain.copy(alpha = 0.9f),
            fontSize = if (featured) 13.sp else 12.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
        .then(Modifier.aspectRatio(if (featured) 1.55f else if (poster) 0.78f else 1.52f))
}

@Composable
private fun SettingsScreen(
    apps: List<TvApp>,
    config: LauncherConfig,
    onBack: () -> Unit,
    onToggleFavorite: (TvApp) -> Unit,
    onToggleHidden: (TvApp) -> Unit,
    onMoveFavorite: (TvApp, Int) -> Unit,
    onTogglePoster: () -> Unit,
    onChooseWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 28.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PREFERENCES", color = Gold, fontSize = 12.sp, letterSpacing = 3.sp)
                Text("Make it yours", color = TextMain, fontSize = 29.sp, fontWeight = FontWeight.Light)
            }
            AuroraButton("Done", onBack)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AuroraButton(if (config.posterTiles) "Portrait posters  ✓" else "Landscape banners  ✓", onTogglePoster)
            AuroraButton("Choose wallpaper", onChooseWallpaper)
            if (config.wallpaperUri != null) AuroraButton("Remove wallpaper", onClearWallpaper)
        }
        Spacer(Modifier.height(13.dp))
        Text("APP LIBRARY     ★ favorite  ·  hidden apps stay off the home screen", color = TextMuted, fontSize = 12.sp, letterSpacing = 1.4.sp)
        Spacer(Modifier.height(7.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(apps, key = { it.packageName }) { app ->
                val favorite = app.packageName in config.favoritePackages
                val hidden = app.packageName in config.hiddenPackages
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Glass)
                        .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        bitmap = remember(app.packageName) { drawableToImageBitmap(app.icon) },
                        contentDescription = null,
                        modifier = Modifier.size(37.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(app.label, color = if (hidden) TextMuted else TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    AuroraButton(if (favorite) "★ Pinned" else "☆ Pin", { onToggleFavorite(app) }, compact = true)
                    Spacer(Modifier.width(7.dp))
                    AuroraButton("↑", { onMoveFavorite(app, -1) }, compact = true, contentDescription = "Move ${app.label} earlier")
                    Spacer(Modifier.width(4.dp))
                    AuroraButton("↓", { onMoveFavorite(app, 1) }, compact = true, contentDescription = "Move ${app.label} later")
                    Spacer(Modifier.width(7.dp))
                    AuroraButton(if (hidden) "Hidden" else "Hide", { onToggleHidden(app) }, compact = true)
                }
            }
        }
    }
}

@Composable
private fun AuroraButton(
    text: String,
    onClick: () -> Unit,
    contentDescription: String = text,
    compact: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.045f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "button focus scale",
    )
    Box(
        Modifier.scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color(0xFF353949) else Glass)
            .border(1.dp, if (focused) Gold else Color.White.copy(alpha = 0.12f), CircleShape)
            .clickable(onClick = onClick)
            .focusable()
            .padding(horizontal = if (compact) 13.dp else 18.dp, vertical = if (compact) 8.dp else 11.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (focused) TextMain else TextMuted, fontSize = if (compact) 13.sp else 14.sp, maxLines = 1)
    }
}

@Composable
private fun AmbientBackdrop(color: Color, wallpaperUri: String?) {
    val context = LocalContext.current
    val wallpaper by produceState<ImageBitmap?>(initialValue = null, key1 = wallpaperUri) {
        value = withContext(Dispatchers.IO) {
            wallpaperUri?.let { raw ->
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(raw))?.use(BitmapFactory::decodeStream)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(26.dp),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0xD8080A10),
                    0.48f to Color(0x9B0A0C13),
                    1f to Color(0xF2080A10),
                ),
            ),
        )
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.54f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.34f), color.copy(alpha = 0.09f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.70f, size.height * 0.35f),
                    radius = radius,
                ),
                radius = radius,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.70f, size.height * 0.35f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF29314B).copy(alpha = 0.24f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.84f),
                    radius = radius * 0.8f,
                ),
                radius = radius * 0.8f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.84f),
            )
        }
    }
}

private fun queryLaunchableApps(context: Context): List<TvApp> {
    val packageManager = context.packageManager
    val categories = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)
    val resolved = categories.flatMap { category ->
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(category)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            packageManager.queryIntentActivities(
                launcherIntent,
                android.content.pm.PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }
    }
    return resolved.mapNotNull { info ->
        val activity = info.activityInfo ?: return@mapNotNull null
        val packageName = activity.packageName
        if (packageName == context.packageName) return@mapNotNull null
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(Intent.ACTION_MAIN).setComponent(ComponentName(packageName, activity.name))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        TvApp(packageName, info.loadLabel(packageManager).toString(), info.loadIcon(packageManager), launchIntent)
    }
        .distinctBy(TvApp::packageName)
        .sortedBy { it.label.lowercase(Locale.getDefault()) }
}

private fun List<TvApp>.orderedBy(order: List<String>): List<TvApp> {
    val positions = order.withIndex().associate { it.value to it.index }
    return sortedWith(compareBy<TvApp> { positions[it.packageName] ?: Int.MAX_VALUE }
        .thenBy { it.label.lowercase(Locale.getDefault()) })
}

private fun updateConfig(
    preferences: LauncherPreferences,
    current: LauncherConfig,
    transform: (LauncherConfig) -> LauncherConfig,
): LauncherConfig = transform(current).also(preferences::save)

private fun movePackage(order: List<String>, packageName: String, direction: Int): List<String> {
    val result = order.toMutableList()
    if (packageName !in result) result.add(packageName)
    val from = result.indexOf(packageName)
    val to = (from + direction).coerceIn(0, result.lastIndex)
    if (from != to) {
        val moving = result.removeAt(from)
        result.add(to, moving)
    }
    return result
}

private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
    val width = drawable.intrinsicWidth.coerceAtLeast(1)
    val height = drawable.intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val previousBounds = Rect(drawable.bounds)
    drawable.setBounds(0, 0, width, height)
    drawable.draw(AndroidCanvas(bitmap))
    drawable.bounds = previousBounds
    return bitmap.asImageBitmap()
}

private fun appAmbientColor(label: String): Color {
    val hue = (label.hashCode().toLong().and(0x7fffffff) % 360).toFloat()
    return Color.hsv(hue, 0.44f, 0.72f)
}

private fun currentTime(): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())

@Suppress("DEPRECATION")
private fun isWifiConnected(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    return if (android.os.Build.VERSION.SDK_INT >= 23) {
        val network = manager.activeNetwork ?: return false
        manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    } else {
        manager.activeNetworkInfo?.let { it.isConnected && it.type == ConnectivityManager.TYPE_WIFI } == true
    }
}
