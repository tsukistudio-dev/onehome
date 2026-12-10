package com.tsuki.onehome.core

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager

/** Wallpaper read/preview/apply helpers built on the public WallpaperManager API. */
object WallpaperTools {

    private const val TAG = "Wallpaper"

    const val FLAG_HOME = WallpaperManager.FLAG_SYSTEM
    const val FLAG_LOCK = WallpaperManager.FLAG_LOCK
    const val FLAG_BOTH = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK

    fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    /** Decode a picked image, downsampled to screen scale, and centre-crop it. */
    fun loadCropped(context: Context, uri: Uri): Bitmap? = runCatching {
        val (sw, sh) = screenSize(context)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (opts.outWidth / (sample * 2) >= sw && opts.outHeight / (sample * 2) >= sh) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val src = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null
        cropToFill(src, sw, sh)
    }.getOrElse {
        Log.w(TAG, "load failed", it)
        null
    }

    fun cropToFill(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = maxOf(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(targetW)
        val h = (src.height * scale).toInt().coerceAtLeast(targetH)
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        val x = ((w - targetW) / 2).coerceAtLeast(0)
        val y = ((h - targetH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(scaled, x, y, minOf(targetW, w), minOf(targetH, h))
    }

    fun apply(context: Context, bitmap: Bitmap, flags: Int): Boolean = runCatching {
        WallpaperManager.getInstance(context).setBitmap(bitmap, null, true, flags)
        true
    }.getOrElse {
        Log.e(TAG, "set failed", it)
        false
    }

    fun applyUri(context: Context, uri: Uri, flags: Int): Boolean =
        loadCropped(context, uri)?.let { apply(context, it, flags) } ?: false

    /** The system live wallpaper chooser; live wallpapers are owned by the system. */
    fun openLiveWallpaperChooser(context: Context) {
        runCatching {
            context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openWallpaperChooser(context: Context) {
        runCatching {
            context.startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { openLiveWallpaperChooser(context) }
    }

    fun canSetLock(context: Context): Boolean =
        runCatching { WallpaperManager.getInstance(context).isSetWallpaperAllowed }.getOrDefault(true)
}
