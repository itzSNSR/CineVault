package com.example.seasonal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar

/**
 * Single controller for the isolated Christmas Easter egg.
 * Keeps seasonal preferences strictly separate from Appearance and user data.
 */
object SeasonalFeatureController {
    private var prefs: SharedPreferences? = null

    private var year by mutableIntStateOf(Calendar.getInstance().get(Calendar.YEAR))
    private var month by mutableIntStateOf(Calendar.getInstance().get(Calendar.MONTH) + 1)
    private var day by mutableIntStateOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH))
    private var greetingShownYear by mutableIntStateOf(-1)

    var userDisabled by mutableStateOf(false)
        private set

    /** True from Dec 22, 2026 through Jan 15, 2027 while the master switch is on. */
    val isSeasonWindow: Boolean
        get() = ChristmasConfig.CHRISTMAS_EASTER_EGG_ENABLED &&
            ChristmasConfig.isSeasonActive(year, month, day)

    /** Active seasonal visual effects (snowfall + walking Santa + seasonal wordmark hook). */
    val isActive: Boolean
        get() = isSeasonWindow && !userDisabled

    /** True once on December 25 when the app opens and user hasn't dismissed it yet for this year. */
    val shouldShowGreetingToday: Boolean
        get() = isActive &&
            ChristmasConfig.isGreetingDate(month, day) &&
            greetingShownYear != year

    fun initialize(context: Context) {
        if (prefs == null) {
            val p = context.applicationContext
                .getSharedPreferences(ChristmasConfig.PREFS_NAME, Context.MODE_PRIVATE)
            prefs = p
            userDisabled = p.getBoolean(ChristmasConfig.KEY_SEASONAL_DISABLED, false)
            greetingShownYear = p.getInt(ChristmasConfig.KEY_GREETING_SHOWN_YEAR, -1)
        }
        refreshDate()
    }

    fun refreshDate(calendar: Calendar = Calendar.getInstance()) {
        val currentYear = calendar.get(Calendar.YEAR)
        val currentMonth = calendar.get(Calendar.MONTH) + 1
        val currentDay = calendar.get(Calendar.DAY_OF_MONTH)
        if (currentYear != year) year = currentYear
        if (currentMonth != month) month = currentMonth
        if (currentDay != day) day = currentDay
    }

    fun markGreetingShown(context: Context) {
        greetingShownYear = year
        val p = prefs ?: context.applicationContext
            .getSharedPreferences(ChristmasConfig.PREFS_NAME, Context.MODE_PRIVATE)
            .also { prefs = it }
        p.edit().putInt(ChristmasConfig.KEY_GREETING_SHOWN_YEAR, year).apply()
    }

    fun setUserEnabled(context: Context, enabled: Boolean) {
        userDisabled = !enabled
        val p = prefs ?: context.applicationContext
            .getSharedPreferences(ChristmasConfig.PREFS_NAME, Context.MODE_PRIVATE)
            .also { prefs = it }
        p.edit().putBoolean(ChristmasConfig.KEY_SEASONAL_DISABLED, !enabled).apply()
    }
}
