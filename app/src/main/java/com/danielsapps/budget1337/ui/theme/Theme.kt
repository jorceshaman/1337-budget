package com.danielsapps.budget1337.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager

@Immutable
data class FinanceColors(
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val warning: Color
)

private val LightFinanceColors = FinanceColors(
    income = IncomeGreen,
    incomeContainer = IncomeContainerLight,
    expense = ExpenseRed,
    expenseContainer = ExpenseContainerLight,
    warning = WarningAmber
)

private val OledDarkFinanceColors = FinanceColors(
    income = IncomeGreenDark,
    incomeContainer = IncomeContainerDark,
    expense = ExpenseRedDark,
    expenseContainer = ExpenseContainerDark,
    warning = WarningAmberDark
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

/**
 * True OLED black dark theme: pure #000000 background and base surfaces with
 * subtle elevated card containers and crisp borders for high contrast & battery savings.
 */
private val OledDarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealOnContainerDark,
    secondary = SlateSecondaryDark,
    onSecondary = SlateOnSecondaryDark,
    secondaryContainer = SlateContainerDark,
    onSecondaryContainer = SlateOnContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = AmberOnTertiaryDark,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    background = OledBlack,
    onBackground = OledOnSurface,
    surface = OledBlack,
    onSurface = OledOnSurface,
    surfaceVariant = OledSurfaceHigh,
    onSurfaceVariant = OledOnSurfaceVariant,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = OledSurfaceLow,
    surfaceContainer = OledSurface,
    surfaceContainerHigh = OledSurfaceHigh,
    surfaceContainerHighest = OledSurfaceHighest,
    outline = OledOutline,
    outlineVariant = OledOutlineVariant
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = SlateSecondaryLight,
    secondaryContainer = SlateContainerLight,
    tertiary = AmberTertiaryLight
)

@Composable
fun isDarkForThemeMode(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.OLED_BLACK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Suppress("ComposableNaming", "FunctionName")
@Composable
fun _1337BudgetTheme(
    themeMode: ThemeMode = ThemeMode.OLED_BLACK,
    content: @Composable () -> Unit
) {
    val useDark = isDarkForThemeMode(themeMode)
    val colorScheme = if (useDark) OledDarkColorScheme else LightColorScheme
    val financeColors = if (useDark) OledDarkFinanceColors else LightFinanceColors
    val currentLocale = LocalConfiguration.current.locales[0]
    val layoutDirection = if (AppLocaleManager.isRtlLocale(currentLocale)) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    CompositionLocalProvider(
        LocalFinanceColors provides financeColors,
        LocalLayoutDirection provides layoutDirection
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
