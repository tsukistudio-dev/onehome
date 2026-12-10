package com.tsuki.onehome.core

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Recently used apps for the drawer's suggestion row.
 *
 * Android gives no third-party "recent tasks" API, so this reads UsageStats,
 * which the user grants in Settings. Without the grant it returns nothing and
 * the drawer omits the row.
 */
class UsageTracker(private val context: Context) {

    fun hasAccess(): Boolean = runCatching {
        val appOps = context.getSystemService(android.app.AppOpsManager::class.java)
        appOps.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        ) == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun requestAccess() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun recentPackages(limit: Int = 6): List<String> {
        if (!hasAccess()) return emptyList()
        val now = System.currentTimeMillis()
        return runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7L * 24 * 3600 * 1000, now)
                ?.filter { it.lastTimeUsed > 0 && it.packageName != context.packageName }
                ?.sortedByDescending { it.lastTimeUsed }
                ?.map { it.packageName }
                ?.distinct()
                ?.take(limit)
                ?: emptyList()
        }.getOrElse { emptyList() }
    }

    /**
     * Apps the user spends the most time in over the last week, minus the ones
     * already shown in the recent row. A different signal from [recentPackages]
     * (last used vs. total time), which is why it is a separate row.
     */
    fun suggestedPackages(exclude: List<String>, limit: Int = 5): List<String> {
        if (!hasAccess()) return emptyList()
        val now = System.currentTimeMillis()
        return runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7L * 24 * 3600 * 1000, now)
                ?.filter { it.packageName != context.packageName && it.totalTimeInForeground > 0 }
                ?.groupBy { it.packageName }
                ?.mapValues { (_, stats) -> stats.sumOf { it.totalTimeInForeground } }
                ?.entries
                ?.sortedByDescending { it.value }
                ?.map { it.key }
                ?.filter { it !in exclude }
                ?.take(limit)
                ?: emptyList()
        }.getOrElse { emptyList() }
    }
}
