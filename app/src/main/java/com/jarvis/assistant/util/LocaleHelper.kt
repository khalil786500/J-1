package com.jarvis.assistant.util

import android.content.Context
import android.content.res.Configuration
import com.jarvis.assistant.domain.model.AppLanguage
import java.util.Locale

object LocaleHelper {
    fun localizedContext(baseContext: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val config = Configuration(baseContext.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return baseContext.createConfigurationContext(config)
    }

    fun isRtl(language: AppLanguage): Boolean =
        language == AppLanguage.URDU || language == AppLanguage.ARABIC
}
