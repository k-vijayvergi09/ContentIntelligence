package com.samsung.android.contentintelligence.settings

import android.content.Context
import android.content.SharedPreferences

object AppPreferences {

    private const val PREFS_NAME = "content_intelligence_prefs"
    private const val KEY_CONTENT_OBSERVER_ENABLED = "content_observer_enabled"
    private const val KEY_POLLING_ENABLED = "polling_enabled"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var contentObserverEnabled: Boolean
        get() = prefs.getBoolean(KEY_CONTENT_OBSERVER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_CONTENT_OBSERVER_ENABLED, value).apply()

    var pollingEnabled: Boolean
        get() = prefs.getBoolean(KEY_POLLING_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_POLLING_ENABLED, value).apply()
}
