package com.example.seasonal

import java.util.Calendar

/**
 * Central configuration for the isolated Christmas Easter egg.
 *
 * Active window: December 22, 2026 through January 15, 2027 (inclusive).
 * Greeting dialog: December 25 only, shown once automatically on app open.
 * Set [CHRISTMAS_EASTER_EGG_ENABLED] to false to disable everything at once.
 */
object ChristmasConfig {
    const val CHRISTMAS_EASTER_EGG_ENABLED: Boolean = true

    const val PREFS_NAME: String = "cinevault_seasonal_prefs"
    const val KEY_SEASONAL_DISABLED: String = "christmas_effects_disabled"
    const val KEY_GREETING_SHOWN_YEAR: String = "christmas_greeting_shown_year"

    /** Pure, JVM-testable check for December 22, 2026 – January 15, 2027 inclusive. */
    fun isSeasonActive(year: Int, month: Int, day: Int): Boolean = when {
        year == 2026 && month == 12 && day >= 22 -> true
        year == 2027 && month == 1 && day <= 15 -> true
        else -> false
    }

    fun isSeasonActive(calendar: Calendar = Calendar.getInstance()): Boolean = isSeasonActive(
        year = calendar.get(Calendar.YEAR),
        month = calendar.get(Calendar.MONTH) + 1,
        day = calendar.get(Calendar.DAY_OF_MONTH)
    )

    /** Greeting displays strictly on December 25. */
    fun isGreetingDate(month: Int, day: Int): Boolean = month == 12 && day == 25

    fun isGreetingDate(calendar: Calendar = Calendar.getInstance()): Boolean = isGreetingDate(
        month = calendar.get(Calendar.MONTH) + 1,
        day = calendar.get(Calendar.DAY_OF_MONTH)
    )
}
