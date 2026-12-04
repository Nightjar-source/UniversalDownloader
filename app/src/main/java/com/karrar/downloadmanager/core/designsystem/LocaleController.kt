package com.karrar.downloadmanager.core.designsystem

import android.content.Context
import com.karrar.downloadmanager.core.model.LanguageMode
import java.util.Locale

/** Applies the chosen UI language before Compose reads resources. */
object LocaleController {
    private var applied: LanguageMode? = null

    fun apply(context: Context, mode: LanguageMode): Boolean {
        if (applied == mode) return false
        applied = mode
        val locale = when (mode) {
            LanguageMode.SYSTEM -> Locale.getDefault()
            LanguageMode.ENGLISH -> Locale("en")
            LanguageMode.ARABIC -> Locale("ar")
        }
        Locale.setDefault(locale)
        @Suppress("DEPRECATION")
        val config = context.resources.configuration
        @Suppress("DEPRECATION")
        config.setLocale(locale)
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        return true
    }
}
