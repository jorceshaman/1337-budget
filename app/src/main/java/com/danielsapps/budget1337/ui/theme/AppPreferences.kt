package com.danielsapps.budget1337.ui.theme

import android.content.Context
import androidx.core.content.edit
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder

enum class ThemeMode(val label: String) {
    OLED_BLACK("OLED Black"),
    SYSTEM("System"),
    LIGHT("Light")
}

data class AppSettingsState(
    val billRemindersEnabled: Boolean = false,
    val reminderDaysAhead: Int = 2,
    val promoRemindersEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
    val maxPaycheckAllocationPercent: Int = 90,
    val surplusAllocationOrder: SurplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST
)

object AppPreferences {
    private const val PREFS_NAME = "budget_1337_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_BILL_REMINDERS = "bill_reminders_enabled"
    private const val KEY_REMINDER_DAYS = "reminder_days_ahead"
    private const val KEY_PROMO_REMINDERS = "promo_reminders_enabled"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_MAX_PAYCHECK_ALLOC_PCT = "max_paycheck_allocation_percent"
    private const val KEY_SURPLUS_ALLOC_ORDER = "surplus_allocation_order"

    const val MIN_PAYCHECK_ALLOCATION_PERCENT = 50
    const val MAX_PAYCHECK_ALLOCATION_PERCENT = 100
    const val DEFAULT_PAYCHECK_ALLOCATION_PERCENT = 90

    fun loadThemeMode(context: Context): ThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.OLED_BLACK.name)
        return ThemeMode.entries.find { it.name == raw } ?: ThemeMode.OLED_BLACK
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_THEME_MODE, mode.name)
        }
    }

    fun load(context: Context): AppSettingsState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawOrder = prefs.getString(KEY_SURPLUS_ALLOC_ORDER, SurplusAllocationOrder.GOALS_FIRST.name)
        val order = SurplusAllocationOrder.entries.find { it.name == rawOrder }
            ?: SurplusAllocationOrder.GOALS_FIRST
        return AppSettingsState(
            billRemindersEnabled = prefs.getBoolean(KEY_BILL_REMINDERS, false),
            reminderDaysAhead = prefs.getInt(KEY_REMINDER_DAYS, 2).coerceIn(0, 7),
            promoRemindersEnabled = prefs.getBoolean(KEY_PROMO_REMINDERS, true),
            appLockEnabled = prefs.getBoolean(KEY_APP_LOCK, false),
            maxPaycheckAllocationPercent = prefs.getInt(
                KEY_MAX_PAYCHECK_ALLOC_PCT,
                DEFAULT_PAYCHECK_ALLOCATION_PERCENT
            ).coerceIn(MIN_PAYCHECK_ALLOCATION_PERCENT, MAX_PAYCHECK_ALLOCATION_PERCENT),
            surplusAllocationOrder = order
        )
    }

    fun setBillRemindersEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_BILL_REMINDERS, enabled)
        }
    }

    fun setReminderDaysAhead(context: Context, days: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putInt(KEY_REMINDER_DAYS, days.coerceIn(0, 7))
        }
    }

    fun setPromoRemindersEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_PROMO_REMINDERS, enabled)
        }
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_APP_LOCK, enabled)
        }
    }

    fun setMaxPaycheckAllocationPercent(context: Context, percent: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putInt(
                KEY_MAX_PAYCHECK_ALLOC_PCT,
                percent.coerceIn(MIN_PAYCHECK_ALLOCATION_PERCENT, MAX_PAYCHECK_ALLOCATION_PERCENT)
            )
        }
    }

    fun setSurplusAllocationOrder(context: Context, order: SurplusAllocationOrder) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_SURPLUS_ALLOC_ORDER, order.name)
        }
    }
}
