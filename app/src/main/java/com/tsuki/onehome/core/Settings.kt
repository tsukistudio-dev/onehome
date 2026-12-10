package com.tsuki.onehome.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class IconShape { SYSTEM, SQUIRCLE, CIRCLE, ROUNDED_SQUARE, SQUARE, TEARDROP }
enum class SortMode { ALPHABETICAL, CUSTOM }
enum class HomeRotation { AUTO, PORTRAIT, LANDSCAPE }
enum class DoubleTapAction { NONE, LOCK, SEARCH, DRAWER, NOTIFICATIONS }
enum class FolderStyle { LIGHT_BLUR, DARK_BLUR, SOLID, TRANSPARENT }

/** Everything the user can change. One immutable snapshot, persisted in prefs. */
data class Settings(
    val homeColumns: Int = 4,
    val homeRows: Int = 6,
    val drawerColumns: Int = 4,
    val drawerRows: Int = 6,
    val iconSizeDp: Int = 58,
    val labelSizeSp: Int = 13,
    val showLabels: Boolean = true,
    val showDockLabels: Boolean = false,
    val iconShape: IconShape = IconShape.SQUIRCLE,
    val iconPack: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val gestureSwipeUpDrawer: Boolean = true,
    val gestureSwipeDownSearch: Boolean = true,
    val gestureSwipeDownNotifications: Boolean = false,
    val gestureDoubleTapAction: DoubleTapAction = DoubleTapAction.LOCK,
    val gesturePinchToEdit: Boolean = true,
    val gestureDoubleTapLock: Boolean = true,
    val homeRotation: HomeRotation = HomeRotation.AUTO,
    val showPageIndicators: Boolean = true,
    val lockLayout: Boolean = false,
    val sortMode: SortMode = SortMode.ALPHABETICAL,
    val hiddenApps: Set<String> = emptySet(),
    val showRecentApps: Boolean = true,
    val showSuggestions: Boolean = true,
    val folderColumns: Int = 3,
    val folderStyle: FolderStyle = FolderStyle.LIGHT_BLUR,
    val showBadges: Boolean = true,
    val blurWallpaper: Boolean = false,
    val wallpaperDim: Float = 0.12f,
    val drawerOpaque: Boolean = false,
    val customIcons: Map<String, String> = emptyMap(),
    val wallpaperPath: String = ""
) {
    val homeGrid: GridConfig get() = GridConfig(homeColumns, homeRows)
    val drawerGrid: GridConfig get() = GridConfig(drawerColumns, drawerRows)
}

/**
 * Settings store. Values live in SharedPreferences; the launcher reads the
 * [state] flow so any change repaints every surface immediately.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state.asStateFlow()

    fun get(): Settings = _state.value

    fun set(block: (Settings) -> Settings) {
        val next = block(_state.value)
        write(next)
        _state.value = next
    }

    private fun read(): Settings {
        val d = Settings()
        return Settings(
            homeColumns = prefs.getInt("homeColumns", d.homeColumns),
            homeRows = prefs.getInt("homeRows", d.homeRows),
            drawerColumns = prefs.getInt("drawerColumns", d.drawerColumns),
            drawerRows = prefs.getInt("drawerRows", d.drawerRows),
            iconSizeDp = prefs.getInt("iconSizeDp", d.iconSizeDp),
            labelSizeSp = prefs.getInt("labelSizeSp", d.labelSizeSp),
            showLabels = prefs.getBoolean("showLabels", d.showLabels),
            showDockLabels = prefs.getBoolean("showDockLabels", d.showDockLabels),
            iconShape = enum(prefs.getString("iconShape", null), d.iconShape),
            iconPack = prefs.getString("iconPack", d.iconPack) ?: "",
            themeMode = enum(prefs.getString("themeMode", null), d.themeMode),
            gestureSwipeUpDrawer = prefs.getBoolean("gSwipeUpDrawer", d.gestureSwipeUpDrawer),
            gestureSwipeDownSearch = prefs.getBoolean("gSwipeDownSearch", d.gestureSwipeDownSearch),
            gestureSwipeDownNotifications = prefs.getBoolean("gSwipeDownNotif", d.gestureSwipeDownNotifications),
            gestureDoubleTapAction = enum(prefs.getString("gDoubleTap", null), d.gestureDoubleTapAction),
            gesturePinchToEdit = prefs.getBoolean("gPinchEdit", d.gesturePinchToEdit),
            gestureDoubleTapLock = prefs.getBoolean("gDoubleTapLock", d.gestureDoubleTapLock),
            homeRotation = enum(prefs.getString("homeRotation", null), d.homeRotation),
            showPageIndicators = prefs.getBoolean("pageIndicators", d.showPageIndicators),
            lockLayout = prefs.getBoolean("lockLayout", d.lockLayout),
            sortMode = enum(prefs.getString("sortMode", null), d.sortMode),
            hiddenApps = prefs.getStringSet("hiddenApps", emptySet()) ?: emptySet(),
            showRecentApps = prefs.getBoolean("showRecent", d.showRecentApps),
            showSuggestions = prefs.getBoolean("showSuggestions", d.showSuggestions),
            folderColumns = prefs.getInt("folderColumns", d.folderColumns),
            folderStyle = enum(prefs.getString("folderStyle", null), d.folderStyle),
            showBadges = prefs.getBoolean("showBadges", d.showBadges),
            blurWallpaper = prefs.getBoolean("blurWallpaper", d.blurWallpaper),
            wallpaperDim = prefs.getFloat("wallpaperDim", d.wallpaperDim),
            drawerOpaque = prefs.getBoolean("drawerOpaque", d.drawerOpaque),
            customIcons = readMap("customIcons"),
            wallpaperPath = prefs.getString("wallpaperPath", "") ?: ""
        )
    }

    private fun write(s: Settings) {
        prefs.edit().apply {
            putInt("homeColumns", s.homeColumns); putInt("homeRows", s.homeRows)
            putInt("drawerColumns", s.drawerColumns); putInt("drawerRows", s.drawerRows)
            putInt("iconSizeDp", s.iconSizeDp); putInt("labelSizeSp", s.labelSizeSp)
            putBoolean("showLabels", s.showLabels); putBoolean("showDockLabels", s.showDockLabels)
            putString("iconShape", s.iconShape.name); putString("iconPack", s.iconPack)
            putString("themeMode", s.themeMode.name)
            putBoolean("gSwipeUpDrawer", s.gestureSwipeUpDrawer)
            putBoolean("gSwipeDownSearch", s.gestureSwipeDownSearch)
            putBoolean("gSwipeDownNotif", s.gestureSwipeDownNotifications)
            putString("gDoubleTap", s.gestureDoubleTapAction.name)
            putBoolean("gPinchEdit", s.gesturePinchToEdit)
            putBoolean("gDoubleTapLock", s.gestureDoubleTapLock)
            putString("homeRotation", s.homeRotation.name)
            putBoolean("pageIndicators", s.showPageIndicators)
            putBoolean("lockLayout", s.lockLayout)
            putString("sortMode", s.sortMode.name)
            putStringSet("hiddenApps", s.hiddenApps)
            putBoolean("showRecent", s.showRecentApps)
            putBoolean("showSuggestions", s.showSuggestions)
            putInt("folderColumns", s.folderColumns)
            putString("folderStyle", s.folderStyle.name)
            putBoolean("showBadges", s.showBadges)
            putBoolean("blurWallpaper", s.blurWallpaper)
            putFloat("wallpaperDim", s.wallpaperDim)
            putBoolean("drawerOpaque", s.drawerOpaque)
            val ci = JSONObject()
            s.customIcons.forEach { (k, v) -> ci.put(k, v) }
            putString("customIcons", ci.toString())
            putString("wallpaperPath", s.wallpaperPath)
        }.apply()
    }

    private fun readMap(key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, String>()
        o.keys().forEach { k -> out[k] = o.optString(k) }
        return out
    }

    private inline fun <reified T : Enum<T>> enum(name: String?, fallback: T): T =
        if (name == null) fallback else runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)

    fun exportJson(): JSONObject = JSONObject().apply {
        val s = _state.value
        put("homeColumns", s.homeColumns); put("homeRows", s.homeRows)
        put("drawerColumns", s.drawerColumns); put("drawerRows", s.drawerRows)
        put("iconSizeDp", s.iconSizeDp); put("labelSizeSp", s.labelSizeSp)
        put("showLabels", s.showLabels); put("showDockLabels", s.showDockLabels)
        put("iconShape", s.iconShape.name); put("iconPack", s.iconPack)
        put("themeMode", s.themeMode.name)
        put("gSwipeUpDrawer", s.gestureSwipeUpDrawer)
        put("gSwipeDownSearch", s.gestureSwipeDownSearch)
        put("gSwipeDownNotif", s.gestureSwipeDownNotifications)
        put("gDoubleTap", s.gestureDoubleTapAction.name)
        put("gPinchEdit", s.gesturePinchToEdit)
        put("gDoubleTapLock", s.gestureDoubleTapLock)
        put("homeRotation", s.homeRotation.name)
        put("pageIndicators", s.showPageIndicators)
        put("lockLayout", s.lockLayout)
        put("sortMode", s.sortMode.name)
        put("hiddenApps", org.json.JSONArray(s.hiddenApps.toList()))
        put("showRecent", s.showRecentApps)
        put("showSuggestions", s.showSuggestions)
        put("folderColumns", s.folderColumns)
        put("folderStyle", s.folderStyle.name)
        put("showBadges", s.showBadges)
        put("blurWallpaper", s.blurWallpaper)
        put("wallpaperDim", s.wallpaperDim.toDouble())
        put("drawerOpaque", s.drawerOpaque)
        val ci = JSONObject()
        s.customIcons.forEach { (k, v) -> ci.put(k, v) }
        put("customIcons", ci)
    }

    fun importJson(o: JSONObject) {
        set { s ->
            s.copy(
                homeColumns = o.optInt("homeColumns", s.homeColumns),
                homeRows = o.optInt("homeRows", s.homeRows),
                drawerColumns = o.optInt("drawerColumns", s.drawerColumns),
                drawerRows = o.optInt("drawerRows", s.drawerRows),
                iconSizeDp = o.optInt("iconSizeDp", s.iconSizeDp),
                labelSizeSp = o.optInt("labelSizeSp", s.labelSizeSp),
                showLabels = o.optBoolean("showLabels", s.showLabels),
                showDockLabels = o.optBoolean("showDockLabels", s.showDockLabels),
                iconShape = runCatching { IconShape.valueOf(o.optString("iconShape", s.iconShape.name)) }.getOrDefault(s.iconShape),
                iconPack = o.optString("iconPack", s.iconPack),
                themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode", s.themeMode.name)) }.getOrDefault(s.themeMode),
                gestureSwipeUpDrawer = o.optBoolean("gSwipeUpDrawer", s.gestureSwipeUpDrawer),
                gestureSwipeDownSearch = o.optBoolean("gSwipeDownSearch", s.gestureSwipeDownSearch),
                gestureSwipeDownNotifications = o.optBoolean("gSwipeDownNotif", s.gestureSwipeDownNotifications),
                gestureDoubleTapAction = runCatching { DoubleTapAction.valueOf(o.optString("gDoubleTap", s.gestureDoubleTapAction.name)) }.getOrDefault(s.gestureDoubleTapAction),
                gesturePinchToEdit = o.optBoolean("gPinchEdit", s.gesturePinchToEdit),
                gestureDoubleTapLock = o.optBoolean("gDoubleTapLock", s.gestureDoubleTapLock),
                homeRotation = runCatching { HomeRotation.valueOf(o.optString("homeRotation", s.homeRotation.name)) }.getOrDefault(s.homeRotation),
                showPageIndicators = o.optBoolean("pageIndicators", s.showPageIndicators),
                lockLayout = o.optBoolean("lockLayout", s.lockLayout),
                sortMode = runCatching { SortMode.valueOf(o.optString("sortMode", s.sortMode.name)) }.getOrDefault(s.sortMode),
                hiddenApps = o.optJSONArray("hiddenApps")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }.toSet()
                } ?: s.hiddenApps,
                showRecentApps = o.optBoolean("showRecent", s.showRecentApps),
                showSuggestions = o.optBoolean("showSuggestions", s.showSuggestions),
                folderColumns = o.optInt("folderColumns", s.folderColumns),
                folderStyle = runCatching { FolderStyle.valueOf(o.optString("folderStyle", s.folderStyle.name)) }.getOrDefault(s.folderStyle),
                showBadges = o.optBoolean("showBadges", s.showBadges),
                blurWallpaper = o.optBoolean("blurWallpaper", s.blurWallpaper),
                wallpaperDim = o.optDouble("wallpaperDim", s.wallpaperDim.toDouble()).toFloat(),
                drawerOpaque = o.optBoolean("drawerOpaque", s.drawerOpaque),
                customIcons = o.optJSONObject("customIcons")?.let { m ->
                    val out = HashMap<String, String>()
                    m.keys().forEach { k -> out[k] = m.optString(k) }
                    out
                } ?: s.customIcons
            )
        }
    }

    fun resetToDefaults() {
        prefs.edit().clear().apply()
        _state.value = Settings()
        write(_state.value)
    }
}
