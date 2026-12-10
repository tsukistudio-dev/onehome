package com.tsuki.onehome

import com.tsuki.onehome.core.L

import android.app.Application
import android.content.Context
import com.tsuki.onehome.core.AppRepository
import com.tsuki.onehome.core.IconLoader
import com.tsuki.onehome.core.SettingsStore
import com.tsuki.onehome.core.UsageTracker
import com.tsuki.onehome.core.WidgetHostController
import com.tsuki.onehome.core.WorkspaceStore

/** Process-wide singletons: one app index, one settings store, one layout, one widget host. */
class OneHomeApp : Application() {

    val appRepo: AppRepository by lazy { AppRepository(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val workspace: WorkspaceStore by lazy { WorkspaceStore(this) }
    val icons: IconLoader by lazy { IconLoader(this, appRepo) { settings.get() } }
    val widgets: WidgetHostController by lazy { WidgetHostController(this) }
    val usage: UsageTracker by lazy { UsageTracker(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        L.init(this)
        installCrashLogger()
    }

    override fun onTerminate() {
        super.onTerminate()
        appRepo.close()
    }

    companion object {
        lateinit var instance: OneHomeApp
            private set

        fun of(context: Context): OneHomeApp = context.applicationContext as OneHomeApp
    }

    /**
     * Writes the last uncaught exception to filesDir/last-crash.txt before the
     * process dies, so a failure on a real device can be read back instead of
     * guessed at.
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val text = buildString {
                    append("time: ").append(java.util.Date()).append('\n')
                    append("thread: ").append(thread.name).append('\n')
                    append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
                    append(" / Android ").append(android.os.Build.VERSION.RELEASE)
                    append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n\n")
                    append(android.util.Log.getStackTraceString(error))
                }
                java.io.File(filesDir, "last-crash.txt").writeText(text)
            }
            previous?.uncaughtException(thread, error) ?: kotlin.system.exitProcess(2)
        }
    }
}
