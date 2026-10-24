package com.yasui.data

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

// Idioma por app (Android 13+). El sistema recrea la Activity al cambiarlo.
// "" = el del sistema.
@Singleton
class AppLocale @Inject constructor(@param:ApplicationContext private val ctx: Context) {
    val supported: Boolean get() = Build.VERSION.SDK_INT >= 33

    fun current(): String {
        if (!supported) return ""
        val l = ctx.getSystemService(LocaleManager::class.java).applicationLocales
        return if (l.isEmpty) "" else l[0].language
    }

    fun set(tag: String) {
        if (!supported) return
        ctx.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    }
}
