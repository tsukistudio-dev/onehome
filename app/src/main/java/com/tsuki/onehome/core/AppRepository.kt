package com.tsuki.onehome.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Collator

/** One launchable activity, identified the way LauncherApps identifies it. */
data class AppEntry(
    val pkg: String,
    val cls: String,
    val userSerial: Int,
    val label: String,
    val suspended: Boolean = false
) {
    val key: String get() = "$pkg/$cls/$userSerial"
    val component: ComponentName get() = ComponentName(pkg, cls)
    fun toItem(cell: Cell = Cell.EMPTY) = HomeItem.app(pkg, cls, userSerial, label, cell)
}

/**
 * Discovers launchable apps through LauncherApps (the launcher API: profile
 * aware, no package-visibility filtering) and keeps the list live through
 * LauncherApps.Callback plus a profile receiver.
 */
class AppRepository(private val context: Context) {

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    /** Bumped on every content change so views can rebuild. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** package -> unread notification count, filled by the badge listener. */
    val badges = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** UserHandle keeps its numeric id hidden, so cache what we resolved. */
    private val userIdCache = HashMap<UserHandle, Int>()

    private val pending = HashSet<String>()
    private var refreshQueued = false

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = schedule(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = schedule(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = schedule(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            schedule(null)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            schedule(null)
    }

    init {
        launcherApps.registerCallback(callback, main)
        refresh()
    }

    fun close() {
        runCatching { launcherApps.unregisterCallback(callback) }
    }

    /** Coalesce bursts of package events (Samsung fires many per update). */
    private fun schedule(pkg: String?) {
        if (pkg != null) pending.add(pkg)
        if (refreshQueued) return
        refreshQueued = true
        main.postDelayed({
            refreshQueued = false
            pending.clear()
            refresh()
        }, 250)
    }

    fun profiles(): List<UserHandle> =
        runCatching { launcherApps.profiles }.getOrElse {
            userManager?.userProfiles?.toList() ?: listOf(android.os.Process.myUserHandle())
        }

    /** Stable per-user id. UserHandle keeps its identifier hidden, so read it once. */
    fun userId(user: UserHandle): Int = userIdCache.getOrPut(user) {
        runCatching {
            UserHandle::class.java.getMethod("getIdentifier").invoke(user) as Int
        }.getOrElse {
            Regex("\\d+").find(user.toString())?.value?.toIntOrNull() ?: 0
        }
    }


    fun userFor(serial: Int): UserHandle? = profiles().firstOrNull { userId(it) == serial }

    fun refresh() {
        val list = ArrayList<AppEntry>()
        for (user in profiles()) {
            val serial = userId(user)
            val acts = runCatching { launcherApps.getActivityList(null, user) }.getOrNull() ?: continue
            for (a in acts) {
                val ai = a.applicationInfo
                val suspended = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED) != 0
                list.add(AppEntry(
                    pkg = a.componentName.packageName,
                    cls = a.componentName.className,
                    userSerial = serial,
                    label = a.label?.toString()?.trim().orEmpty(),
                    suspended = suspended
                ))
            }
        }
        val collator = Collator.getInstance()
        val sorted = list.distinctBy { it.key }.sortedWith(
            compareBy<AppEntry> { it.label.lowercase() }
        )
        _apps.value = sorted
        _version.value = _version.value + 1
    }

    /** Visible apps for the drawer: hidden ones removed, sorted per settings. */
    fun visibleApps(hidden: Set<String>, sort: SortMode): List<AppEntry> {
        val base = _apps.value.filterNot { it.key in hidden || it.pkg in hidden }
        return if (sort == SortMode.ALPHABETICAL) base.sortedBy { it.label.lowercase() } else base
    }

    /** Entries for the given package names, in that order, skipping anything hidden or gone. */
    fun entriesForPackages(pkgs: List<String>, hidden: Set<String>): List<AppEntry> {
        if (pkgs.isEmpty()) return emptyList()
        val byPkg = _apps.value.filter { it.pkg !in hidden }.groupBy { it.pkg }
        return pkgs.mapNotNull { byPkg[it]?.firstOrNull() }
    }

    fun entryFor(key: String): AppEntry? = _apps.value.firstOrNull { it.key == key }

    fun entryFor(pkg: String, cls: String, userSerial: Int): AppEntry? =
        _apps.value.firstOrNull { it.pkg == pkg && it.cls == cls && it.userSerial == userSerial }

    fun existingKeys(): Set<String> = _apps.value.map { it.key }.toSet()

    // ------------------------------------------------------------- launching

    fun launch(entry: AppEntry): Boolean = runCatching {
        val user = userFor(entry.userSerial)
        if (user != null) {
            launcherApps.startMainActivity(entry.component, user, null, null)
        } else {
            context.startActivity(Intent.makeMainActivity(entry.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }
        true
    }.getOrElse {
        Log.w(TAG, "launch failed for ${entry.key}", it)
        false
    }

    fun launchShortcut(entry: AppEntry, shortcutId: String): Boolean = runCatching {
        val user = userFor(entry.userSerial) ?: android.os.Process.myUserHandle()
        launcherApps.startShortcut(entry.pkg, shortcutId, null, null, user)
        true
    }.getOrElse { false }

    fun shortcutsFor(entry: AppEntry): List<ShortcutInfo> = runCatching {
        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(entry.pkg)
            setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        }
        val user = userFor(entry.userSerial) ?: return emptyList()
        launcherApps.getShortcuts(query, user) ?: emptyList()
    }.getOrElse { emptyList() }

    fun appInfo(entry: AppEntry) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", entry.pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun uninstall(entry: AppEntry) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object { private const val TAG = "AppRepository" }
}
