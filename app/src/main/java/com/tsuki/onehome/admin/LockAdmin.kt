package com.tsuki.onehome.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Double-tap to lock.
 *
 * A third-party app cannot turn the screen off directly. The only public route
 * is a device administrator with USES_POLICY_FORCE_LOCK, so the user activates it
 * once in system settings. Without it the gesture is not offered.
 */
class LockAdmin : DeviceAdminReceiver()

object LockHelper {

    fun component(context: Context) = ComponentName(context, LockAdmin::class.java)

    fun isActive(context: Context): Boolean = runCatching {
        context.getSystemService(DevicePolicyManager::class.java).isAdminActive(component(context))
    }.getOrDefault(false)

    fun requestActivation(context: Context) {
        runCatching {
            context.startActivity(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
                    putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Lets the launcher lock the screen when you double tap the home screen."
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun lockNow(context: Context): Boolean = runCatching {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        if (!dpm.isAdminActive(component(context))) return false
        dpm.lockNow()
        true
    }.getOrDefault(false)
}
