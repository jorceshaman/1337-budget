package com.danielsapps.budget1337.ui.theme

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager

enum class ThemeMode(val label: String, @param:StringRes val labelRes: Int) {
    OLED_BLACK("OLED Black", R.string.theme_oled_black),
    SYSTEM("System", R.string.theme_system),
    LIGHT("Light", R.string.theme_light);

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

data class AppSettingsState(
    val billRemindersEnabled: Boolean = false,
    val reminderDaysAhead: Int = 2,
    val promoRemindersEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
    val maxPaycheckAllocationPercent: Int = 90,
    val surplusAllocationOrder: SurplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST
)

class AppPreferencesStore(context: Context) {
    private val appContext = context.applicationContext

    fun load(): AppSettingsState = AppPreferences.load(appContext)

    fun setBillRemindersEnabled(enabled: Boolean) {
        AppPreferences.setBillRemindersEnabled(appContext, enabled)
    }

    fun setReminderDaysAhead(days: Int) {
        AppPreferences.setReminderDaysAhead(appContext, days)
    }

    fun setPromoRemindersEnabled(enabled: Boolean) {
        AppPreferences.setPromoRemindersEnabled(appContext, enabled)
    }

    fun setAppLockEnabled(enabled: Boolean) {
        AppPreferences.setAppLockEnabled(appContext, enabled)
    }

    fun setMaxPaycheckAllocationPercent(percent: Int) {
        AppPreferences.setMaxPaycheckAllocationPercent(appContext, percent)
    }

    fun setSurplusAllocationOrder(order: SurplusAllocationOrder) {
        AppPreferences.setSurplusAllocationOrder(appContext, order)
    }
}

object AppPreferences {
    private const val PREFS_NAME = "budget_1337_prefs"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_APP_LOCALE = "app_locale_tag"
    private const val KEY_BILL_REMINDERS = "bill_reminders_enabled"
    private const val KEY_REMINDER_DAYS = "reminder_days_ahead"
    private const val KEY_PROMO_REMINDERS = "promo_reminders_enabled"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_MAX_PAYCHECK_ALLOC_PCT = "max_paycheck_allocation_percent"
    private const val KEY_SURPLUS_ALLOC_ORDER = "surplus_allocation_order"

    const val MIN_PAYCHECK_ALLOCATION_PERCENT = 50
    const val MAX_PAYCHECK_ALLOCATION_PERCENT = 100
    const val DEFAULT_PAYCHECK_ALLOCATION_PERCENT = 90

    fun loadLanguageTag(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_APP_LOCALE, AppLocaleManager.SYSTEM_DEFAULT_TAG)
            ?: AppLocaleManager.SYSTEM_DEFAULT_TAG
    }

    fun saveLanguageTag(context: Context, tag: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_APP_LOCALE, tag)
        }
    }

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
