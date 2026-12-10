package com.tsuki.onehome.service

import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.tsuki.onehome.OneHomeApp

/**
 * Notification dots. Counts active notifications per package so icons can show a
 * badge. Needs the user to grant notification access; without it no badges are
 * shown at all rather than invented ones.
 */
class BadgeListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        publish()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = publish()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = publish()

    private fun publish() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val counts = HashMap<String, Int>()
        for (sbn in active) {
            if (sbn.packageName == packageName) continue
            if (!sbn.isClearable) continue
            counts[sbn.packageName] = (counts[sbn.packageName] ?: 0) + 1
        }
        OneHomeApp.of(this).appRepo.badges.value = counts
    }

    companion object {
        @Volatile
        var instance: BadgeListener? = null

        fun hasAccess(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
