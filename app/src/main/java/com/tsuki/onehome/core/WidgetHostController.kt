package com.tsuki.onehome.core

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Owns the single AppWidgetHost for the launcher.
 *
 * The rules this follows are the ones that break naive implementations: the
 * host id is a constant (a new id orphans every bound widget), listening starts
 * in onStart and stops in onStop, a bind the system refuses goes through
 * ACTION_APPWIDGET_BIND for the user's approval, a cancelled picker deletes its
 * allocated id, and a saved id whose provider is gone is deleted rather than
 * shown as a placeholder.
 */
class WidgetHostController(private val context: Context) {

    val host: AppWidgetHost = AppWidgetHost(context, HOST_ID)
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private var listening = false

    fun startListening() {
        if (!listening) {
            runCatching { host.startListening() }
            listening = true
        }
    }

    fun stopListening() {
        if (listening) {
            runCatching { host.stopListening() }
            listening = false
        }
    }

    fun installedProviders(): List<AppWidgetProviderInfo> =
        runCatching { manager.installedProviders }.getOrElse { emptyList() }
            .sortedWith(compareBy({ labelOf(it).lowercase() }, { it.minWidth }))

    fun labelOf(info: AppWidgetProviderInfo): String =
        runCatching { info.loadLabel(context.packageManager)?.toString() }.getOrNull()
            ?: info.provider.packageName

    fun allocateId(): Int = host.allocateAppWidgetId()

    fun deleteId(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
    }

    fun providerInfo(id: Int): AppWidgetProviderInfo? =
        runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun bindDirect(id: Int, provider: ComponentName, options: Bundle? = null): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, provider, options) }.getOrDefault(false)

    fun bindApprovalIntent(id: Int, provider: ComponentName, options: Bundle? = null): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
            if (options != null) putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun configureIntent(id: Int): Intent? {
        val info = providerInfo(id) ?: return null
        val cfg = info.configure ?: return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = cfg
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createView(id: Int): AppWidgetHostView? = runCatching {
        val info = providerInfo(id) ?: return null
        host.createView(context, id, info)
    }.getOrElse {
        Log.w(TAG, "createView failed for $id", it)
        null
    }

    fun updateOptions(id: Int, minWidthDp: Int, minHeightDp: Int, maxWidthDp: Int, maxHeightDp: Int) {
        val opts = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minWidthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minHeightDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxWidthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxHeightDp)
        }
        runCatching { manager.updateAppWidgetOptions(id, opts) }
    }

    /** Saved widget ids the system no longer knows about (app uninstalled). */
    fun orphaned(ids: Collection<Int>): Set<Int> = ids.filter { providerInfo(it) == null }.toSet()

    fun canResize(info: AppWidgetProviderInfo): Boolean =
        (info.resizeMode and (AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL)) != 0

    companion object {
        const val TAG = "WidgetHost"
        const val HOST_ID = 1024
        const val REQ_PICK = 9001
        const val REQ_BIND = 9002
        const val REQ_CONFIGURE = 9003
    }
}
