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
}
