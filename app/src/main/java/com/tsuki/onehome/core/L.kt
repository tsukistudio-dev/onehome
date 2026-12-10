package com.tsuki.onehome.core

import android.content.Context
import androidx.annotation.StringRes

/**
 * Resolves UI copy from resources. Every string the launcher shows lives in
 * res/values/strings.xml and res/values-ar/strings.xml, so the whole interface
 * follows the device language and layout direction.
 *
 * Used from Compose and from plain callbacks alike. A language change recreates
 * the activity, so the strings are re-read on the next composition.
 */
object L {
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun s(@StringRes id: Int): String = app?.getString(id).orEmpty()

    fun f(@StringRes id: Int, vararg args: Any): String = app?.getString(id, *args).orEmpty()
}
