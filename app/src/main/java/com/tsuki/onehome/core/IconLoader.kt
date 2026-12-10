package com.tsuki.onehome.core

import android.content.Context
import android.content.pm.LauncherApps
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.LruCache
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * Loads app icons at a pixel size and applies the One UI shape mask.
 *
 * Icons come from LauncherApps (so work-profile badging is preserved), then an
 * ADW-style icon pack if one is selected and covers the component, then a
 * user-picked custom image. The masked result is cached per key+size.
 */
class IconLoader(
    private val context: Context,
    private val apps: AppRepository,
    private val settings: () -> Settings
) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val densityDpi = context.resources.displayMetrics.densityDpi
    private val cache = LruCache<String, Bitmap>(300)
    private var pack: IconPack? = null
    private var packPkg: String = ""
    private val customCache = HashMap<String, Bitmap?>()

    fun invalidate() {
        cache.evictAll()
        customCache.clear()
        pack = null
        packPkg = ""
    }

    fun iconFor(item: HomeItem, sizePx: Int): Bitmap? = when (item.type) {
        ItemType.APP, ItemType.SHORTCUT -> iconFor(item.appKey, item.pkg, item.cls, item.userSerial, sizePx)
        else -> null
    }

    fun iconFor(entry: AppEntry, sizePx: Int): Bitmap? =
        iconFor(entry.key, entry.pkg, entry.cls, entry.userSerial, sizePx)

    fun iconFor(key: String, pkg: String, cls: String, userSerial: Int, sizePx: Int): Bitmap? {
        val s = settings()
        val cacheKey = "$key|$sizePx|${s.iconShape.name}|${s.iconPack}"
        cache.get(cacheKey)?.let { return it }

        val customPath = s.customIcons[key]
        if (!customPath.isNullOrBlank()) {
            loadCustom(customPath, sizePx, s.iconShape)?.let {
                cache.put(cacheKey, it)
                return it
            }
        }

        val drawable = packDrawable(pkg, cls) ?: systemDrawable(pkg, cls, userSerial)
        if (drawable == null) return null
        val bmp = IconMask.render(drawable, sizePx, s.iconShape)
        cache.put(cacheKey, bmp)
        return bmp
    }

    /** Up to four icons for a folder preview. */
    fun folderPreview(item: HomeItem, sizePx: Int): List<Bitmap> =
        item.folderApps.take(4).mapNotNull { a -> iconFor(a.key, a.pkg, a.cls, a.userSerial, sizePx) }

    private fun loadCustom(path: String, sizePx: Int, shape: IconShape): Bitmap? {
        val ck = "$path|$sizePx|${shape.name}"
        if (customCache.containsKey(ck)) return customCache[ck]
        val bmp = runCatching {
            val f = File(path)
            if (!f.exists()) null
            else {
                val src = BitmapFactory.decodeFile(path)
                if (src == null) null
                else IconMask.render(BitmapDrawable(context.resources, src), sizePx, shape)
            }
        }.getOrNull()
        customCache[ck] = bmp
        return bmp
    }

    private fun systemDrawable(pkg: String, cls: String, userSerial: Int): Drawable? = runCatching {
        val user = apps.userFor(userSerial) ?: Process.myUserHandle()
        val list = launcherApps.getActivityList(pkg, user)
        val info = list.firstOrNull { it.componentName.className == cls } ?: list.firstOrNull()
        info?.getBadgedIcon(densityDpi)
    }.getOrElse {
        runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
    }

    private fun packDrawable(pkg: String, cls: String): Drawable? {
        val s = settings()
        if (s.iconPack.isBlank()) return null
        if (pack == null || packPkg != s.iconPack) {
            pack = IconPack.load(context, s.iconPack)
            packPkg = s.iconPack
        }
        return pack?.drawableFor(pkg, cls)
    }
}

/** A parsed ADW / Nova style icon pack. */
class IconPack private constructor(
    private val res: Resources,
    private val pkg: String,
    private val map: Map<String, String>
) {
    fun drawableFor(pkg: String, cls: String): Drawable? {
        val name = map["$pkg/$cls"] ?: map["$pkg/*"] ?: return null
        return runCatching {
            val id = res.getIdentifier(name, "drawable", pkg)
            if (id == 0) null else res.getDrawable(id, null)
        }.getOrNull()
    }

    val size: Int get() = map.size

    companion object {
        /** Icon packs a third-party launcher can read: the standard ADW appfilter. */
        fun availablePacks(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            val out = ArrayList<Pair<String, String>>()
            val actions = listOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme", "com.novalauncher.THEME")
            for (action in actions) {
                runCatching {
                    pm.queryIntentActivities(android.content.Intent(action), 0).forEach { ri ->
                        val p = ri.activityInfo.packageName
                        if (out.none { it.first == p }) {
                            out.add(p to (runCatching { ri.loadLabel(pm).toString() }.getOrDefault(p)))
                        }
                    }
                }
            }
            return out.sortedBy { it.second.lowercase() }
        }

        fun load(context: Context, pkg: String): IconPack? = runCatching {
            val res = context.packageManager.getResourcesForApplication(pkg)
            val id = res.getIdentifier("appfilter", "xml", pkg)
            if (id == 0) null
            else {
                val parser: XmlPullParser = res.getXml(id)
                val map = HashMap<String, String>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "item") {
                        val comp = parser.getAttributeValue(null, "component")
                        val drawable = parser.getAttributeValue(null, "drawable")
                        if (comp != null && drawable != null) {
                            val inner = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                            map[inner] = drawable
                        }
                    }
                    event = parser.next()
                }
                IconPack(res, pkg, map)
            }
        }.getOrNull()
    }
}

/** One UI-style icon masking: a superellipse squircle by default. */
object IconMask {

    fun render(src: Drawable, size: Int, shape: IconShape): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (shape == IconShape.SYSTEM) {
            src.setBounds(0, 0, size, size)
            src.draw(c)
            return out
        }
        val path = pathFor(shape, size.toFloat())
        c.save()
        c.clipPath(path)
        if (src is AdaptiveIconDrawable) {
            src.setBounds(0, 0, size, size)
        } else {
            val pad = (size * 0.06f).toInt()
            src.setBounds(pad, pad, size - pad, size - pad)
        }
        src.draw(c)
        c.restore()
        return out
    }

    fun pathFor(shape: IconShape, size: Float): Path {
        val p = Path()
        when (shape) {
            IconShape.CIRCLE -> p.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
            IconShape.SQUARE -> p.addRect(0f, 0f, size, size, Path.Direction.CW)
            IconShape.ROUNDED_SQUARE ->
                p.addRoundRect(RectF(0f, 0f, size, size), size * 0.18f, size * 0.18f, Path.Direction.CW)
            IconShape.TEARDROP -> {
                p.addRoundRect(RectF(0f, 0f, size, size), size * 0.45f, size * 0.45f, Path.Direction.CW)
                p.addRect(0f, size * 0.55f, size * 0.45f, size, Path.Direction.CW)
            }
            else -> p.set(squircle(size))
        }
        return p
    }

    /** Superellipse close to the One UI icon mask. */
    private fun squircle(size: Float): Path {
        val p = Path()
        val c = size / 2f
        val r = size * 0.5f
        val k = 0.76f * r
        p.moveTo(c, 0f)
        p.cubicTo(c + k, 0f, size, c - k, size, c)
        p.cubicTo(size, c + k, c + k, size, c, size)
        p.cubicTo(c - k, size, 0f, c + k, 0f, c)
        p.cubicTo(0f, c - k, c - k, 0f, c, 0f)
        p.close()
        return p
    }

    /** Placeholder used when an icon cannot be loaded, never a fake app icon. */
    fun placeholder(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3A3A3C") }
        c.drawPath(pathFor(IconShape.SQUIRCLE, size.toFloat()), paint)
        return bmp
    }
}
