package com.goldaiquant.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Persisted language choice. On first launch the device language is detected (unsupported -> English) and saved. */
object LanguageStore {
    private const val PREFS = "gold_ai_quant"
    private const val KEY = "language"

    fun resolve(ctx: Context): Lang {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        Lang.fromTag(prefs.getString(KEY, null))?.let { return it }
        val detected = Lang.detect(Locale.getDefault().toLanguageTag())
        prefs.edit().putString(KEY, detected.tag).apply()
        return detected
    }

    fun save(ctx: Context, lang: Lang) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, lang.tag).apply()
    }

    /** The Locale of [lang] (Arabic with Latin digits). */
    fun localeOf(lang: Lang): Locale = Locale.forLanguageTag(if (lang == Lang.AR) "ar-u-nu-latn" else lang.tag)

    /** The chosen language's Locale — for dates and day names; never Locale.getDefault(), which Android resets
     *  to the PHONE language on some events (2026-12-21 owner: French day names inside the Arabic app). */
    fun locale(ctx: Context): Locale = localeOf(resolve(ctx))

    /** 2026-12-21 (owner: a French notification while the app is Arabic, French mixed in the app): the whole process
     *  follows the chosen language too — the application context (background work, view model) and the default
     *  Locale — not only the screens wrapped by [wrap]. Called at start, on resume and after a change. */
    @Suppress("DEPRECATION")
    fun applyToApp(ctx: Context) {
        val app = ctx.applicationContext ?: ctx
        val locale = localeOf(resolve(app))
        Locale.setDefault(locale)
        val res = app.resources
        if (res.configuration.locales[0] != locale) {
            val cfg = Configuration(res.configuration)
            cfg.setLocale(locale)
            cfg.setLayoutDirection(locale)
            res.updateConfiguration(cfg, res.displayMetrics)
        }
    }

    /** Context whose resources, locale and layout direction follow [lang] (not the device setting). */
    fun wrap(base: Context, lang: Lang): Context {
        // 2026-12-10 audit: Arabic with Latin digits everywhere («37», not «٣٧») — the rest of the app writes 37
        val locale = localeOf(lang)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }
}
