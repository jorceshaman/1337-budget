package com.danielsapps.budget1337.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Self-contained Material 24x24 vector icons used across 1337 Budgeting.
 * Eliminates the ~30 MB deprecated `material-icons-extended` dependency while keeping icons
 * lazily allocated on first use.
 */
object AppIcons {

    private val BlackFill = SolidColor(Color.Black)

    private inline fun icon(
        name: String,
        autoMirror: Boolean = false,
        pathFillType: PathFillType = PathFillType.NonZero,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply {
        path(
            fill = BlackFill,
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = pathFillType,
            pathBuilder = block
        )
    }.build()

    val AccountBalance: ImageVector by lazy {
        icon("AccountBalance") {
            moveTo(4f, 10f); verticalLineToRelative(7f); horizontalLineToRelative(3f); verticalLineToRelative(-7f); close()
            moveTo(10f, 10f); verticalLineToRelative(7f); horizontalLineToRelative(3f); verticalLineToRelative(-7f); close()
            moveTo(2f, 22f); horizontalLineToRelative(19f); verticalLineToRelative(-3f); horizontalLineTo(2f); close()
            moveTo(16f, 10f); verticalLineToRelative(7f); horizontalLineToRelative(3f); verticalLineToRelative(-7f); close()
            moveTo(11.5f, 1f); lineTo(2f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(19f); verticalLineTo(6f); close()
        }
    }

    val AccountBalanceWallet: ImageVector by lazy {
        icon("AccountBalanceWallet") {
            moveTo(21f, 18f); verticalLineToRelative(1f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f)
            horizontalLineTo(5f); curveToRelative(-1.11f, 0f, -2f, -0.9f, -2f, -2f); verticalLineTo(5f)
            curveToRelative(0f, -1.1f, 0.89f, -2f, 2f, -2f); horizontalLineToRelative(14f)
            curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f); verticalLineToRelative(1f); horizontalLineToRelative(-9f)
            curveToRelative(-1.11f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(8f)
            curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f); horizontalLineToRelative(9f); close()
            moveTo(12f, 16f); horizontalLineToRelative(10f); verticalLineTo(8f); horizontalLineTo(12f); verticalLineToRelative(8f); close()
            moveTo(16f, 13.5f); curveToRelative(-0.83f, 0f, -1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f); reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f)
            reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f); close()
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            moveTo(19f, 13f); horizontalLineToRelative(-6f); verticalLineToRelative(6f); horizontalLineToRelative(-2f)
            verticalLineToRelative(-6f); horizontalLineTo(5f); verticalLineToRelative(-2f); horizontalLineToRelative(6f)
            verticalLineTo(5f); horizontalLineToRelative(2f); verticalLineToRelative(6f); horizontalLineToRelative(6f); verticalLineToRelative(2f); close()
        }
    }

    val Autorenew: ImageVector by lazy {
        icon("Autorenew") {
            moveTo(12f, 6f); verticalLineToRelative(3f); lineToRelative(4f, -4f); lineToRelative(-4f, -4f); verticalLineToRelative(3f)
            curveToRelative(-4.42f, 0f, -8f, 3.58f, -8f, 8f); curveToRelative(0f, 1.57f, 0.46f, 3.03f, 1.24f, 4.26f)
            lineTo(6.7f, 14.8f); curveToRelative(-0.45f, -0.83f, -0.7f, -1.79f, -0.7f, -2.8f)
            curveToRelative(0f, -3.31f, 2.69f, -6f, 6f, -6f); close()
            moveTo(18.76f, 7.74f); lineTo(17.3f, 9.2f); curveToRelative(0.44f, 0.84f, 0.7f, 1.79f, 0.7f, 2.8f)
            curveToRelative(0f, 3.31f, -2.69f, 6f, -6f, 6f); verticalLineToRelative(-3f); lineToRelative(-4f, 4f)
            lineToRelative(4f, 4f); verticalLineToRelative(-3f); curveToRelative(4.42f, 0f, 8f, -3.58f, 8f, -8f)
            curveToRelative(0f, -1.57f, -0.46f, -3.03f, -1.24f, -4.26f); close()
        }
    }

    val Backup: ImageVector by lazy {
        icon("Backup") {
            moveTo(19.35f, 10.04f); curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
            curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f); curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
            curveToRelative(0f, 3.31f, 2.69f, 6f, 6f, 6f); horizontalLineToRelative(13f)
            curveToRelative(2.76f, 0f, 5f, -2.24f, 5f, -5f); curveToRelative(0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f); close()
            moveTo(14f, 13f); verticalLineToRelative(4f); horizontalLineToRelative(-4f); verticalLineToRelative(-4f)
            horizontalLineTo(7f); lineToRelative(5f, -5f); lineToRelative(5f, 5f); horizontalLineToRelative(-3f); close()
        }
    }

    val BarChart: ImageVector by lazy {
        icon("BarChart") {
            moveTo(4f, 9f); horizontalLineToRelative(4f); verticalLineToRelative(11f); horizontalLineTo(4f); close()
            moveTo(16f, 13f); horizontalLineToRelative(4f); verticalLineToRelative(7f); horizontalLineToRelative(-4f); close()
            moveTo(10f, 4f); horizontalLineToRelative(4f); verticalLineToRelative(16f); horizontalLineToRelative(-4f); close()
        }
    }

    val BrightnessAuto: ImageVector by lazy {
        icon("BrightnessAuto") {
            moveTo(10.85f, 12.65f); horizontalLineToRelative(2.3f); lineTo(12f, 9f); close()
            moveTo(20f, 8.69f); verticalLineTo(4f); horizontalLineToRelative(-4.69f); lineTo(12f, 0.69f)
            lineTo(8.69f, 4f); horizontalLineTo(4f); verticalLineToRelative(4.69f); lineTo(0.69f, 12f)
            lineTo(4f, 15.31f); verticalLineTo(20f); horizontalLineToRelative(4.69f); lineTo(12f, 23.31f)
            lineTo(15.31f, 20f); horizontalLineTo(20f); verticalLineToRelative(-4.69f); lineTo(23.31f, 12f)
            lineTo(20f, 8.69f); close()
            moveTo(14.3f, 16f); lineToRelative(-0.7f, -2f); horizontalLineToRelative(-3.2f); lineToRelative(-0.7f, 2f)
            horizontalLineTo(7.8f); lineTo(11f, 7f); horizontalLineToRelative(2f); lineToRelative(3.2f, 9f); horizontalLineToRelative(-1.9f); close()
        }
    }

    val Calculate: ImageVector by lazy {
        icon("Calculate") {
            moveTo(19f, 3f); horizontalLineTo(5f); curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f); verticalLineToRelative(14f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(14f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); close()
            moveTo(13.03f, 7.06f); lineTo(14.09f, 6f); lineToRelative(1.41f, 1.41f); lineTo(16.91f, 6f)
            lineToRelative(1.06f, 1.06f); lineToRelative(-1.41f, 1.41f); lineToRelative(1.41f, 1.41f)
            lineToRelative(-1.06f, 1.06f); lineTo(15.5f, 9.54f); lineToRelative(-1.41f, 1.41f)
            lineToRelative(-1.06f, -1.06f); lineToRelative(1.41f, -1.41f); lineTo(13.03f, 7.06f); close()
            moveTo(6.25f, 7.72f); horizontalLineToRelative(5f); verticalLineToRelative(1.5f); horizontalLineToRelative(-5f); verticalLineTo(7.72f); close()
            moveTo(11.5f, 16f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); horizontalLineTo(8f)
            verticalLineToRelative(-2f); horizontalLineTo(6f); verticalLineToRelative(-1.5f); horizontalLineToRelative(2f)
            verticalLineToRelative(-2f); horizontalLineToRelative(1.5f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineTo(16f); close()
            moveTo(18f, 17.25f); horizontalLineToRelative(-5f); verticalLineToRelative(-1.5f); horizontalLineToRelative(5f); verticalLineTo(17.25f); close()
            moveTo(18f, 14.75f); horizontalLineToRelative(-5f); verticalLineToRelative(-1.5f); horizontalLineToRelative(5f); verticalLineTo(14.75f); close()
        }
    }

    val CalendarMonth: ImageVector by lazy {
        icon("CalendarMonth") {
            moveTo(19f, 4f); horizontalLineToRelative(-1f); verticalLineTo(2f); horizontalLineToRelative(-2f); verticalLineToRelative(2f)
            horizontalLineTo(8f); verticalLineTo(2f); horizontalLineTo(6f); verticalLineToRelative(2f); horizontalLineTo(5f)
            curveTo(3.89f, 4f, 3.01f, 4.9f, 3.01f, 6f); lineTo(3f, 20f); curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
            horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(6f)
            curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f); close()
            moveTo(19f, 20f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineToRelative(14f); verticalLineTo(20f); close()
            moveTo(9f, 14f); horizontalLineTo(7f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(14f); close()
            moveTo(13f, 14f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(14f); close()
            moveTo(17f, 14f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(14f); close()
            moveTo(9f, 18f); horizontalLineTo(7f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(18f); close()
            moveTo(13f, 18f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(18f); close()
            moveTo(17f, 18f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineTo(18f); close()
        }
    }

    val CalendarToday: ImageVector by lazy {
        icon("CalendarToday") {
            moveTo(20f, 3f); horizontalLineToRelative(-1f); verticalLineTo(1f); horizontalLineToRelative(-2f); verticalLineToRelative(2f)
            horizontalLineTo(7f); verticalLineTo(1f); horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineTo(4f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(16f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(16f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(5f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            moveTo(20f, 21f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineToRelative(16f); verticalLineToRelative(13f); close()
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
            reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
            moveTo(10f, 17f); lineToRelative(-5f, -5f); lineToRelative(1.41f, -1.41f); lineTo(10f, 14.17f)
            lineToRelative(7.59f, -7.59f); lineTo(19f, 8f); lineToRelative(-9f, 9f); close()
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            moveTo(19f, 6.41f); lineTo(17.59f, 5f); lineTo(12f, 10.59f); lineTo(6.41f, 5f); lineTo(5f, 6.41f)
            lineTo(10.59f, 12f); lineTo(5f, 17.59f); lineTo(6.41f, 19f); lineTo(12f, 13.41f)
            lineTo(17.59f, 19f); lineTo(19f, 17.59f); lineTo(13.41f, 12f); close()
        }
    }

    val CloudSync: ImageVector by lazy {
        icon("CloudSync") {
            moveTo(21.5f, 14.98f); curveToRelative(-0.02f, 0f, -0.03f, 0f, -0.05f, 0.01f)
            curveTo(21.2f, 13.3f, 19.76f, 12f, 18f, 12f); curveToRelative(-1.4f, 0f, -2.6f, 0.83f, -3.16f, 2.02f)
            curveTo(13.26f, 14.1f, 12f, 15.4f, 12f, 17f); curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
            lineToRelative(6.5f, -0.02f); curveToRelative(1.38f, 0f, 2.5f, -1.12f, 2.5f, -2.5f)
            reflectiveCurveTo(22.88f, 14.98f, 21.5f, 14.98f); close()
            moveTo(10f, 4.26f); verticalLineToRelative(2.09f); curveTo(7.67f, 7.18f, 6f, 9.39f, 6f, 12f)
            curveToRelative(0f, 1.77f, 0.78f, 3.34f, 2f, 4.44f); verticalLineTo(14f); horizontalLineToRelative(2f)
            verticalLineToRelative(6f); horizontalLineTo(4f); verticalLineToRelative(-2f); horizontalLineToRelative(2.73f)
            curveTo(5.06f, 16.54f, 4f, 14.4f, 4f, 12f); curveTo(4f, 8.27f, 6.55f, 5.15f, 10f, 4.26f); close()
            moveTo(20f, 6f); horizontalLineToRelative(-2.73f); curveToRelative(1.43f, 1.26f, 2.41f, 3.01f, 2.66f, 5f)
            horizontalLineToRelative(-2.02f); curveToRelative(-0.23f, -1.36f, -0.93f, -2.55f, -1.91f, -3.44f)
            verticalLineTo(10f); horizontalLineToRelative(-2f); verticalLineTo(4f); horizontalLineToRelative(6f); verticalLineTo(6f); close()
        }
    }

    val CompareArrows: ImageVector by lazy {
        icon("CompareArrows", autoMirror = true) {
            moveTo(9.01f, 14f); horizontalLineTo(2f); verticalLineToRelative(2f); horizontalLineToRelative(7.01f)
            verticalLineToRelative(3f); lineTo(13f, 15f); lineToRelative(-3.99f, -4f); verticalLineToRelative(3f); close()
            moveTo(14.99f, 13f); verticalLineToRelative(-3f); horizontalLineTo(22f); verticalLineTo(8f)
            horizontalLineToRelative(-7.01f); verticalLineTo(5f); lineTo(11f, 9f); lineToRelative(3.99f, 4f); close()
        }
    }

    val Contrast: ImageVector by lazy {
        icon("Contrast") {
            moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
            reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
            moveTo(13f, 19.93f); verticalLineTo(4.07f); curveToRelative(3.94f, 0.49f, 7f, 3.85f, 7f, 7.93f)
            reflectiveCurveTo(16.94f, 19.44f, 13f, 19.93f); close()
        }
    }

    val CreditCard: ImageVector by lazy {
        icon("CreditCard") {
            moveTo(20f, 4f); horizontalLineTo(4f); curveToRelative(-1.11f, 0f, -1.99f, 0.89f, -1.99f, 2f)
            lineTo(2f, 18f); curveToRelative(0f, 1.11f, 0.89f, 2f, 2f, 2f); horizontalLineToRelative(16f)
            curveToRelative(1.11f, 0f, 2f, -0.89f, 2f, -2f); verticalLineTo(6f); curveToRelative(0f, -1.11f, -0.89f, -2f, -2f, -2f); close()
            moveTo(20f, 18f); horizontalLineTo(4f); verticalLineToRelative(-6f); horizontalLineToRelative(16f); verticalLineToRelative(6f); close()
            moveTo(20f, 8f); horizontalLineTo(4f); verticalLineTo(6f); horizontalLineToRelative(16f); verticalLineToRelative(2f); close()
        }
    }

    val DarkMode: ImageVector by lazy {
        icon("DarkMode") {
            moveTo(12f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); reflectiveCurveToRelative(4.03f, 9f, 9f, 9f)
            reflectiveCurveToRelative(9f, -4.03f, 9f, -9f); curveToRelative(0f, -0.46f, -0.04f, -0.92f, -0.1f, -1.36f)
            curveToRelative(-0.98f, 1.37f, -2.58f, 2.26f, -4.4f, 2.26f); curveToRelative(-2.98f, 0f, -5.4f, -2.42f, -5.4f, -5.4f)
            curveToRelative(0f, -1.81f, 0.89f, -3.42f, 2.26f, -4.4f); curveTo(12.92f, 3.04f, 12.46f, 3f, 12f, 3f); close()
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            moveTo(6f, 19f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(7f); horizontalLineTo(6f); verticalLineToRelative(12f); close()
            moveTo(19f, 4f); horizontalLineToRelative(-3.5f); lineToRelative(-1f, -1f); horizontalLineToRelative(-5f)
            lineToRelative(-1f, 1f); horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(14f); verticalLineTo(4f); close()
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            moveTo(5f, 20f); horizontalLineToRelative(14f); verticalLineToRelative(-2f); horizontalLineTo(5f); verticalLineTo(20f); close()
            moveTo(19f, 9f); horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineToRelative(6f)
            horizontalLineTo(5f); lineToRelative(7f, 7f); lineTo(19f, 9f); close()
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineToRelative(3.75f); lineTo(17.81f, 9.94f)
            lineToRelative(-3.75f, -3.75f); lineTo(3f, 17.25f); close()
            moveTo(20.71f, 7.04f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineToRelative(-2.34f, -2.34f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineToRelative(-1.83f, 1.83f); lineToRelative(3.75f, 3.75f); lineToRelative(1.83f, -1.83f); close()
        }
    }

    val EventBusy: ImageVector by lazy {
        icon("EventBusy") {
            moveTo(9.31f, 17f); lineToRelative(2.44f, -2.44f); lineTo(14.19f, 17f); lineToRelative(1.06f, -1.06f)
            lineToRelative(-2.44f, -2.44f); lineToRelative(2.44f, -2.44f); lineTo(14.19f, 10f); lineToRelative(-2.44f, 2.44f)
            lineTo(9.31f, 10f); lineToRelative(-1.06f, 1.06f); lineToRelative(2.44f, 2.44f); lineToRelative(-2.44f, 2.44f)
            lineTo(9.31f, 17f); close()
            moveTo(19f, 3f); horizontalLineToRelative(-1f); verticalLineTo(1f); horizontalLineToRelative(-2f); verticalLineToRelative(2f)
            horizontalLineTo(8f); verticalLineTo(1f); horizontalLineTo(6f); verticalLineToRelative(2f); horizontalLineTo(5f)
            curveToRelative(-1.11f, 0f, -1.99f, 0.9f, -1.99f, 2f); lineTo(3f, 19f); curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
            horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(5f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(8f); horizontalLineToRelative(14f); verticalLineToRelative(11f); close()
        }
    }

    val ExpandLess: ImageVector by lazy {
        icon("ExpandLess") {
            moveTo(12f, 8f); lineToRelative(-6f, 6f); lineToRelative(1.41f, 1.41f); lineTo(12f, 10.83f)
            lineToRelative(4.59f, 4.58f); lineTo(18f, 14f); close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            moveTo(16.59f, 8.59f); lineTo(12f, 13.17f); lineTo(7.41f, 8.59f); lineTo(6f, 10f)
            lineToRelative(6f, 6f); lineToRelative(6f, -6f); close()
        }
    }

    val Flag: ImageVector by lazy {
        icon("Flag") {
            moveTo(14.4f, 6f); lineTo(14f, 4f); horizontalLineTo(5f); verticalLineToRelative(17f); horizontalLineToRelative(2f)
            verticalLineToRelative(-7f); horizontalLineToRelative(5.6f); lineToRelative(0.4f, 2f); horizontalLineToRelative(7f)
            verticalLineTo(6f); close()
        }
    }

    val HealthAndSafety: ImageVector by lazy {
        icon("HealthAndSafety") {
            moveTo(10.5f, 13f); horizontalLineTo(8f); verticalLineToRelative(-3f); horizontalLineToRelative(2.5f)
            verticalLineTo(7.5f); horizontalLineToRelative(3f); verticalLineTo(10f); horizontalLineTo(16f)
            verticalLineToRelative(3f); horizontalLineToRelative(-2.5f); verticalLineToRelative(2.5f); horizontalLineToRelative(-3f); verticalLineTo(13f); close()
            moveTo(12f, 2f); lineTo(4f, 5f); verticalLineToRelative(6.09f); curveToRelative(0f, 5.05f, 3.41f, 9.76f, 8f, 10.91f)
            curveToRelative(4.59f, -1.15f, 8f, -5.86f, 8f, -10.91f); verticalLineTo(5f); lineTo(12f, 2f); close()
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            moveTo(13f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); horizontalLineTo(1f); lineToRelative(3.89f, 3.89f)
            lineToRelative(0.07f, 0.14f); lineTo(9f, 12f); horizontalLineTo(6f); curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f)
            reflectiveCurveToRelative(7f, 3.13f, 7f, 7f); reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f)
            curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f); lineToRelative(-1.42f, 1.42f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f); curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f)
            reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f); close()
            moveTo(12f, 8f); verticalLineToRelative(5f); lineToRelative(4.28f, 2.54f); lineToRelative(0.72f, -1.21f)
            lineToRelative(-3.5f, -2.08f); verticalLineTo(8f); horizontalLineTo(12f); close()
        }
    }

    val Home: ImageVector by lazy {
        icon("Home") {
            moveTo(10f, 20f); verticalLineToRelative(-6f); horizontalLineToRelative(4f); verticalLineToRelative(6f)
            horizontalLineToRelative(5f); verticalLineToRelative(-8f); horizontalLineToRelative(3f)
            lineTo(12f, 3f); lineTo(2f, 12f); horizontalLineToRelative(3f); verticalLineToRelative(8f); close()
        }
    }

    val KeyboardArrowLeft: ImageVector by lazy {
        icon("KeyboardArrowLeft", autoMirror = true) {
            moveTo(15.41f, 16.59f); lineTo(10.83f, 12f); lineToRelative(4.58f, -4.59f); lineTo(14f, 6f)
            lineToRelative(-6f, 6f); lineToRelative(6f, 6f); lineToRelative(1.41f, -1.41f); close()
        }
    }

    val KeyboardArrowRight: ImageVector by lazy {
        icon("KeyboardArrowRight", autoMirror = true) {
            moveTo(8.59f, 16.59f); lineTo(13.17f, 12f); lineTo(8.59f, 7.41f); lineTo(10f, 6f)
            lineToRelative(6f, 6f); lineToRelative(-6f, 6f); lineToRelative(-1.41f, -1.41f); close()
        }
    }

    val Language: ImageVector by lazy {
        icon("Language") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(18.92f, 8f); horizontalLineToRelative(-2.95f); curveToRelative(-0.32f, -1.25f, -0.78f, -2.45f, -1.38f, -3.56f)
            curveToRelative(1.84f, 0.63f, 3.37f, 1.91f, 4.33f, 3.56f); close()
            moveTo(12f, 4.04f); curveToRelative(0.83f, 1.2f, 1.48f, 2.53f, 1.91f, 3.96f); horizontalLineToRelative(-3.82f)
            curveToRelative(0.43f, -1.43f, 1.08f, -2.76f, 1.91f, -3.96f); close()
            moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f); reflectiveCurveToRelative(0.1f, -1.36f, 0.26f, -2f)
            horizontalLineToRelative(3.38f); curveToRelative(-0.08f, 0.66f, -0.14f, 1.32f, -0.14f, 2f)
            reflectiveCurveToRelative(0.06f, 1.34f, 0.14f, 2f); horizontalLineTo(4.26f); close()
            moveTo(5.08f, 16f); horizontalLineToRelative(2.95f); curveToRelative(0.32f, 1.25f, 0.78f, 2.45f, 1.38f, 3.56f)
            curveToRelative(-1.84f, -0.63f, -3.37f, -1.9f, -4.33f, -3.56f); close()
            moveTo(8.03f, 8f); horizontalLineTo(5.08f); curveToRelative(0.96f, -1.66f, 2.49f, -2.93f, 4.33f, -3.56f)
            curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
            moveTo(12f, 19.96f); curveToRelative(-0.83f, -1.2f, -1.48f, -2.53f, -1.91f, -3.96f); horizontalLineToRelative(3.82f)
            curveToRelative(-0.43f, 1.43f, -1.08f, 2.76f, -1.91f, 3.96f); close()
            moveTo(14.34f, 14f); horizontalLineTo(9.66f); curveToRelative(-0.09f, -0.66f, -0.16f, -1.32f, -0.16f, -2f)
            reflectiveCurveToRelative(0.07f, -1.35f, 0.16f, -2f); horizontalLineToRelative(4.68f)
            curveToRelative(0.09f, 0.65f, 0.16f, 1.32f, 0.16f, 2f); reflectiveCurveToRelative(-0.07f, 1.34f, -0.16f, 2f); close()
            moveTo(14.59f, 19.56f); curveToRelative(0.6f, -1.11f, 1.06f, -2.31f, 1.38f, -3.56f); horizontalLineToRelative(2.95f)
            curveToRelative(-0.96f, 1.65f, -2.49f, 2.93f, -4.33f, 3.56f); close()
            moveTo(16.36f, 14f); curveToRelative(0.08f, -0.66f, 0.14f, -1.32f, 0.14f, -2f)
            reflectiveCurveToRelative(-0.06f, -1.34f, -0.14f, -2f); horizontalLineToRelative(3.38f)
            curveToRelative(0.16f, 0.64f, 0.26f, 1.31f, 0.26f, 2f); reflectiveCurveToRelative(-0.1f, 1.36f, -0.26f, 2f)
            horizontalLineToRelative(-3.38f); close()
        }
    }

    val LightMode: ImageVector by lazy {
        icon("LightMode") {
            moveTo(12f, 7f); curveToRelative(-2.76f, 0f, -5f, 2.24f, -5f, 5f); reflectiveCurveToRelative(2.24f, 5f, 5f, 5f)
            reflectiveCurveToRelative(5f, -2.24f, 5f, -5f); reflectiveCurveToRelative(-2.24f, -5f, -5f, -5f); close()
            moveTo(2f, 13f); horizontalLineToRelative(2f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
            reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); horizontalLineTo(2f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
            reflectiveCurveToRelative(0.45f, 1f, 1f, 1f); close()
            moveTo(20f, 13f); horizontalLineToRelative(2f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
            reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); horizontalLineToRelative(-2f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
            reflectiveCurveToRelative(0.45f, 1f, 1f, 1f); close()
            moveTo(11f, 2f); verticalLineToRelative(2f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
            reflectiveCurveToRelative(1f, -0.45f, 1f, -1f); verticalLineTo(2f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
            reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); close()
            moveTo(11f, 20f); verticalLineToRelative(2f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
            reflectiveCurveToRelative(1f, -0.45f, 1f, -1f); verticalLineToRelative(-2f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
            reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); close()
            moveTo(5.99f, 4.58f); curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0f, 1.41f); lineToRelative(1.06f, 1.06f)
            curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0f); reflectiveCurveToRelative(0.39f, -1.03f, 0f, -1.41f)
            lineTo(5.99f, 4.58f); close()
            moveTo(18.36f, 16.95f); curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0f, 1.41f); lineToRelative(1.06f, 1.06f)
            curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0f); curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0f, -1.41f)
            lineTo(18.36f, 16.95f); close()
            moveTo(19.42f, 5.99f); curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0f, -1.41f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0f); lineToRelative(-1.06f, 1.06f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0f, 1.41f); reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0f)
            lineTo(19.42f, 5.99f); close()
            moveTo(7.05f, 18.36f); curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0f, -1.41f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0f); lineToRelative(-1.06f, 1.06f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0f, 1.41f); reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0f)
            lineTo(7.05f, 18.36f); close()
        }
    }

    val Link: ImageVector by lazy {
        icon("Link") {
            moveTo(3.9f, 12f); curveToRelative(0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f); horizontalLineToRelative(4f)
            verticalLineTo(7f); horizontalLineTo(7f); curveToRelative(-2.76f, 0f, -5f, 2.24f, -5f, 5f)
            reflectiveCurveToRelative(2.24f, 5f, 5f, 5f); horizontalLineToRelative(4f); verticalLineToRelative(-1.9f)
            horizontalLineTo(7f); curveToRelative(-1.71f, 0f, -3.1f, -1.39f, -3.1f, -3.1f); close()
            moveTo(8f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(-2f); horizontalLineTo(8f); verticalLineToRelative(2f); close()
            moveTo(17f, 7f); horizontalLineToRelative(-4f); verticalLineToRelative(1.9f); horizontalLineToRelative(4f)
            curveToRelative(1.71f, 0f, 3.1f, 1.39f, 3.1f, 3.1f); reflectiveCurveToRelative(-1.39f, 3.1f, -3.1f, 3.1f)
            horizontalLineToRelative(-4f); verticalLineTo(17f); horizontalLineToRelative(4f)
            curveToRelative(2.76f, 0f, 5f, -2.24f, 5f, -5f); reflectiveCurveToRelative(-2.24f, -5f, -5f, -5f); close()
        }
    }

    val LinkOff: ImageVector by lazy {
        icon("LinkOff") {
            moveTo(17f, 7f); horizontalLineToRelative(-4f); verticalLineToRelative(1.9f); horizontalLineToRelative(4f)
            curveToRelative(1.71f, 0f, 3.1f, 1.39f, 3.1f, 3.1f); curveToRelative(0f, 1.43f, -0.98f, 2.63f, -2.31f, 2.98f)
            lineToRelative(1.46f, 1.46f); curveTo(20.88f, 15.61f, 22f, 13.95f, 22f, 12f)
            curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f); close()
            moveTo(16f, 11f); horizontalLineToRelative(-2.18f); lineToRelative(2f, 2f); horizontalLineTo(16f); verticalLineToRelative(-2f); close()
            moveTo(2f, 4.27f); lineToRelative(3.11f, 3.11f); curveTo(3.29f, 8.12f, 2f, 9.91f, 2f, 12f)
            curveToRelative(0f, 2.76f, 2.24f, 5f, 5f, 5f); horizontalLineToRelative(4f); verticalLineToRelative(-1.9f)
            horizontalLineTo(7f); curveToRelative(-1.71f, 0f, -3.1f, -1.39f, -3.1f, -3.1f)
            curveToRelative(0f, -1.59f, 1.21f, -2.9f, 2.76f, -3.07f); lineTo(8.73f, 11f); horizontalLineTo(8f)
            verticalLineToRelative(2f); horizontalLineToRelative(2.73f); lineTo(13f, 15.27f); verticalLineTo(17f)
            horizontalLineToRelative(1.73f); lineToRelative(4.01f, 4.01f); lineToRelative(1.41f, -1.41f)
            lineTo(3.41f, 2.86f); lineTo(2f, 4.27f); close()
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f); curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f)
            reflectiveCurveTo(7f, 3.24f, 7f, 6f); verticalLineToRelative(2f); horizontalLineTo(6f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(10f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(10f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            moveTo(12f, 17f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
            reflectiveCurveToRelative(2f, 0.9f, 2f, 2f); reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f); close()
            moveTo(15.1f, 8f); horizontalLineTo(8.9f); verticalLineTo(6f); curveToRelative(0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
            curveToRelative(1.71f, 0f, 3.1f, 1.39f, 3.1f, 3.1f); verticalLineToRelative(2f); close()
        }
    }

    val Notifications: ImageVector by lazy {
        icon("Notifications") {
            moveTo(12f, 22f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); horizontalLineToRelative(-4f)
            curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f); close()
            moveTo(18f, 16f); verticalLineToRelative(-5f); curveToRelative(0f, -3.07f, -1.64f, -5.64f, -4.5f, -6.32f)
            verticalLineTo(4f); curveToRelative(0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f)
            reflectiveCurveToRelative(-1.5f, 0.67f, -1.5f, 1.5f); verticalLineToRelative(0.68f)
            curveTo(7.63f, 5.36f, 6f, 7.92f, 6f, 11f); verticalLineToRelative(5f); lineToRelative(-2f, 2f)
            verticalLineToRelative(1f); horizontalLineToRelative(16f); verticalLineToRelative(-1f); lineToRelative(-2f, -2f); close()
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); verticalLineToRelative(14f); close()
            moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineToRelative(-4f); close()
        }
    }

    val Payments: ImageVector by lazy {
        icon("Payments") {
            moveTo(19f, 14f); verticalLineTo(6f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineTo(3f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(8f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); close()
            moveTo(10f, 13f); curveToRelative(-1.66f, 0f, -3f, -1.34f, -3f, -3f); reflectiveCurveToRelative(1.34f, -3f, 3f, -3f)
            reflectiveCurveToRelative(3f, 1.34f, 3f, 3f); reflectiveCurveToRelative(-1.34f, 3f, -3f, 3f); close()
            moveTo(23f, 7f); verticalLineToRelative(11f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); horizontalLineTo(4f)
            verticalLineToRelative(-2f); horizontalLineToRelative(17f); verticalLineTo(7f); horizontalLineToRelative(2f); close()
        }
    }

    val Percent: ImageVector by lazy {
        icon("Percent") {
            moveTo(7.5f, 11f); curveTo(9.43f, 11f, 11f, 9.43f, 11f, 7.5f); reflectiveCurveTo(9.43f, 4f, 7.5f, 4f)
            reflectiveCurveTo(4f, 5.57f, 4f, 7.5f); reflectiveCurveTo(5.57f, 11f, 7.5f, 11f); close()
            moveTo(7.5f, 6f); curveTo(8.33f, 6f, 9f, 6.67f, 9f, 7.5f); reflectiveCurveTo(8.33f, 9f, 7.5f, 9f)
            reflectiveCurveTo(6f, 8.33f, 6f, 7.5f); reflectiveCurveTo(6.67f, 6f, 7.5f, 6f); close()
            moveTo(4.0025f, 18.5831f); lineTo(18.59f, 3.9956f); lineToRelative(1.4142f, 1.4142f)
            lineTo(5.4167f, 19.9973f); close()
            moveTo(16.5f, 13f); curveToRelative(-1.93f, 0f, -3.5f, 1.57f, -3.5f, 3.5f); reflectiveCurveToRelative(1.57f, 3.5f, 3.5f, 3.5f)
            reflectiveCurveToRelative(3.5f, -1.57f, 3.5f, -3.5f); reflectiveCurveTo(18.43f, 13f, 16.5f, 13f); close()
            moveTo(16.5f, 18f); curveToRelative(-0.83f, 0f, -1.5f, -0.67f, -1.5f, -1.5f); reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
            reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f); reflectiveCurveTo(17.33f, 18f, 16.5f, 18f); close()
        }
    }

    val PictureAsPdf: ImageVector by lazy {
        icon("PictureAsPdf") {
            moveTo(20f, 2f); horizontalLineTo(8f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(4f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            moveTo(11.5f, 9.5f); curveToRelative(0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f); horizontalLineTo(9f)
            verticalLineToRelative(2f); horizontalLineTo(7.5f); verticalLineTo(7f); horizontalLineTo(10f)
            curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); verticalLineToRelative(1f); close()
            moveTo(16.5f, 11.5f); curveToRelative(0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f); horizontalLineToRelative(-2.5f)
            verticalLineTo(7f); horizontalLineTo(15f); curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); verticalLineToRelative(3f); close()
            moveTo(20.5f, 8.5f); horizontalLineTo(19f); verticalLineToRelative(1f); horizontalLineToRelative(1.5f)
            verticalLineTo(11f); horizontalLineTo(19f); verticalLineToRelative(2f); horizontalLineToRelative(-1.5f)
            verticalLineTo(7f); horizontalLineToRelative(3f); verticalLineToRelative(1.5f); close()
            moveTo(9f, 9.5f); horizontalLineToRelative(1f); verticalLineToRelative(-1f); horizontalLineTo(9f); verticalLineToRelative(1f); close()
            moveTo(4f, 6f); horizontalLineTo(2f); verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(14f); verticalLineToRelative(-2f); horizontalLineTo(4f); verticalLineTo(6f); close()
            moveTo(14f, 11.5f); horizontalLineToRelative(1f); verticalLineToRelative(-3f); horizontalLineToRelative(-1f); verticalLineToRelative(3f); close()
        }
    }

    val PlayArrow: ImageVector by lazy {
        icon("PlayArrow") {
            moveTo(8f, 5f); verticalLineToRelative(14f); lineToRelative(11f, -7f); close()
        }
    }

    val RadioButtonUnchecked: ImageVector by lazy {
        icon("RadioButtonUnchecked") {
            moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
            reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
            moveTo(12f, 20f); curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f); reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
            reflectiveCurveToRelative(8f, 3.58f, 8f, 8f); reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f); close()
        }
    }

    val ReceiptLong: ImageVector by lazy {
        icon("ReceiptLong", autoMirror = true) {
            moveTo(19.5f, 3.5f); lineTo(18f, 2f); lineToRelative(-1.5f, 1.5f); lineTo(15f, 2f)
            lineToRelative(-1.5f, 1.5f); lineTo(12f, 2f); lineToRelative(-1.5f, 1.5f); lineTo(9f, 2f)
            lineTo(7.5f, 3.5f); lineTo(6f, 2f); verticalLineToRelative(14f); horizontalLineTo(3f); verticalLineToRelative(3f)
            curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f); horizontalLineToRelative(12f)
            curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f); verticalLineTo(2f); lineTo(19.5f, 3.5f); close()
            moveTo(15f, 20f); horizontalLineTo(6f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
            verticalLineToRelative(-1f); horizontalLineToRelative(10f); verticalLineTo(20f); close()
            moveTo(19f, 19f); curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f)
            verticalLineToRelative(-3f); horizontalLineTo(8f); verticalLineTo(5f); horizontalLineToRelative(11f); verticalLineTo(19f); close()
            moveTo(9f, 7f); horizontalLineToRelative(6f); verticalLineToRelative(2f); horizontalLineTo(9f); close()
            moveTo(16f, 7f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
            moveTo(9f, 10f); horizontalLineToRelative(6f); verticalLineToRelative(2f); horizontalLineTo(9f); close()
            moveTo(16f, 10f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
        }
    }

    val Restore: ImageVector by lazy {
        icon("Restore") {
            moveTo(13f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); horizontalLineTo(1f); lineToRelative(3.89f, 3.89f)
            lineToRelative(0.07f, 0.14f); lineTo(9f, 12f); horizontalLineTo(6f); curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f)
            reflectiveCurveToRelative(7f, 3.13f, 7f, 7f); reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f)
            curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f); lineToRelative(-1.42f, 1.42f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f); curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f)
            reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f); close()
            moveTo(12f, 8f); verticalLineToRelative(5f); lineToRelative(4.28f, 2.54f); lineToRelative(0.72f, -1.21f)
            lineToRelative(-3.5f, -2.08f); verticalLineTo(8f); horizontalLineTo(12f); close()
        }
    }

    val Savings: ImageVector by lazy {
        icon("Savings") {
            moveTo(19.83f, 7.5f); lineToRelative(-2.27f, -2.27f); curveToRelative(0.07f, -0.42f, 0.18f, -0.81f, 0.32f, -1.15f)
            curveTo(17.96f, 3.9f, 18f, 3.71f, 18f, 3.5f); curveTo(18f, 2.67f, 17.33f, 2f, 16.5f, 2f)
            curveToRelative(-1.64f, 0f, -3.09f, 0.79f, -4f, 2f); lineToRelative(-5f, 0f); curveTo(4.46f, 4f, 2f, 6.46f, 2f, 9.5f)
            reflectiveCurveTo(4.5f, 21f, 4.5f, 21f); lineToRelative(5.5f, 0f); verticalLineToRelative(-2f); horizontalLineToRelative(2f)
            verticalLineToRelative(2f); lineToRelative(5.5f, 0f); lineToRelative(1.68f, -5.59f); lineTo(22f, 14.47f)
            verticalLineTo(7.5f); horizontalLineTo(19.83f); close()
            moveTo(13f, 9f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineToRelative(5f); verticalLineTo(9f); close()
            moveTo(16f, 11f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
            reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveTo(16.55f, 11f, 16f, 11f); close()
        }
    }

    val Schedule: ImageVector by lazy {
        icon("Schedule") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(12f, 20f); curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f); reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
            reflectiveCurveToRelative(8f, 3.58f, 8f, 8f); reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f); close()
            moveTo(12.5f, 7f); horizontalLineTo(11f); verticalLineToRelative(6f); lineToRelative(5.25f, 3.15f)
            lineToRelative(0.75f, -1.23f); lineToRelative(-4.5f, -2.67f); close()
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            moveTo(15.5f, 14f); horizontalLineToRelative(-0.79f); lineToRelative(-0.28f, -0.27f)
            curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f); curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
            reflectiveCurveTo(3f, 5.91f, 3f, 9.5f); reflectiveCurveTo(5.91f, 16f, 9.5f, 16f)
            curveToRelative(1.61f, 0f, 3.09f, -0.59f, 4.23f, -1.57f); lineToRelative(0.27f, 0.28f); verticalLineToRelative(0.79f)
            lineToRelative(5f, 4.99f); lineTo(20.49f, 19f); lineToRelative(-4.99f, -5f); close()
            moveTo(9.5f, 14f); curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f); reflectiveCurveTo(7.01f, 5f, 9.5f, 5f)
            reflectiveCurveTo(14f, 7.01f, 14f, 9.5f); reflectiveCurveTo(11.99f, 14f, 9.5f, 14f); close()
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            moveTo(18f, 16.08f); curveToRelative(-0.76f, 0f, -1.44f, 0.3f, -1.96f, 0.77f); lineTo(8.91f, 12.7f)
            curveToRelative(0.05f, -0.23f, 0.09f, -0.46f, 0.09f, -0.7f); reflectiveCurveToRelative(-0.04f, -0.47f, -0.09f, -0.7f)
            lineToRelative(7.05f, -4.11f); curveToRelative(0.54f, 0.5f, 1.25f, 0.81f, 2.04f, 0.81f)
            curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f); reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f)
            reflectiveCurveToRelative(-3f, 1.34f, -3f, 3f); curveToRelative(0f, 0.24f, 0.04f, 0.47f, 0.09f, 0.7f)
            lineTo(8.04f, 9.81f); curveTo(7.5f, 9.31f, 6.79f, 9f, 6f, 9f); curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f)
            reflectiveCurveToRelative(1.34f, 3f, 3f, 3f); curveToRelative(0.79f, 0f, 1.5f, -0.31f, 2.04f, -0.81f)
            lineToRelative(7.12f, 4.16f); curveToRelative(-0.05f, 0.21f, -0.08f, 0.43f, -0.08f, 0.65f)
            curveToRelative(0f, 1.61f, 1.31f, 2.92f, 2.92f, 2.92f); curveToRelative(1.61f, 0f, 2.92f, -1.31f, 2.92f, -2.92f)
            reflectiveCurveToRelative(-1.31f, -2.92f, -2.92f, -2.92f); close()
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext", autoMirror = true) {
            moveTo(6f, 18f); lineToRelative(8.5f, -6f); lineTo(6f, 6f); verticalLineToRelative(12f); close()
            moveTo(16f, 6f); verticalLineToRelative(12f); horizontalLineToRelative(2f); verticalLineTo(6f); horizontalLineToRelative(-2f); close()
        }
    }

    val Storage: ImageVector by lazy {
        icon("Storage") {
            moveTo(2f, 20f); horizontalLineToRelative(20f); verticalLineToRelative(-4f); horizontalLineTo(2f); verticalLineToRelative(4f); close()
            moveTo(4f, 17f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineTo(4f); verticalLineToRelative(-2f); close()
            moveTo(2f, 4f); verticalLineToRelative(4f); horizontalLineToRelative(20f); verticalLineTo(4f); horizontalLineTo(2f); close()
            moveTo(6f, 7f); horizontalLineTo(4f); verticalLineTo(5f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
            moveTo(2f, 14f); horizontalLineToRelative(20f); verticalLineToRelative(-4f); horizontalLineTo(2f); verticalLineToRelative(4f); close()
            moveTo(4f, 11f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineTo(4f); verticalLineToRelative(-2f); close()
        }
    }

    val SwapHoriz: ImageVector by lazy {
        icon("SwapHoriz") {
            moveTo(6.99f, 11f); lineTo(3f, 15f); lineToRelative(3.99f, 4f); verticalLineToRelative(-3f); horizontalLineTo(14f)
            verticalLineToRelative(-2f); horizontalLineTo(6.99f); verticalLineToRelative(-3f); close()
            moveTo(21f, 9f); lineToRelative(-3.99f, -4f); verticalLineToRelative(3f); horizontalLineTo(10f)
            verticalLineToRelative(2f); horizontalLineToRelative(7.01f); verticalLineToRelative(3f); lineTo(21f, 9f); close()
        }
    }

    val Sync: ImageVector by lazy {
        icon("Sync") {
            moveTo(12f, 4f); verticalLineTo(1f); lineTo(8f, 5f); lineToRelative(4f, 4f); verticalLineTo(6f)
            curveToRelative(3.31f, 0f, 6f, 2.69f, 6f, 6f); curveToRelative(0f, 1.01f, -0.25f, 1.97f, -0.7f, 2.8f)
            lineToRelative(1.46f, 1.46f); curveTo(19.54f, 15.03f, 20f, 13.57f, 20f, 12f)
            curveToRelative(0f, -4.42f, -3.58f, -8f, -8f, -8f); close()
            moveTo(12f, 18f); curveToRelative(-3.31f, 0f, -6f, -2.69f, -6f, -6f); curveToRelative(0f, -1.01f, 0.25f, -1.97f, 0.7f, -2.8f)
            lineTo(5.24f, 7.74f); curveTo(4.46f, 8.97f, 4f, 10.43f, 4f, 12f); curveToRelative(0f, 4.42f, 3.58f, 8f, 8f, 8f)
            verticalLineToRelative(3f); lineToRelative(4f, -4f); lineToRelative(-4f, -4f); verticalLineToRelative(3f); close()
        }
    }

    val TableChart: ImageVector by lazy {
        icon("TableChart") {
            moveTo(10f, 10.02f); horizontalLineToRelative(5f); verticalLineTo(21f); horizontalLineToRelative(-5f); close()
            moveTo(17f, 21f); horizontalLineToRelative(3f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineToRelative(-9f); horizontalLineToRelative(-5f); verticalLineToRelative(11f); close()
            moveTo(20f, 3f); horizontalLineTo(5f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(3f)
            horizontalLineToRelative(19f); verticalLineTo(5f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            moveTo(3f, 19f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(3f); verticalLineTo(10f)
            horizontalLineTo(3f); verticalLineToRelative(9f); close()
        }
    }

    val Timer: ImageVector by lazy {
        icon("Timer") {
            moveTo(9f, 1f); horizontalLineToRelative(6f); verticalLineToRelative(2f); horizontalLineTo(9f); close()
            moveTo(19.03f, 7.39f); lineToRelative(1.42f, -1.42f); curveToRelative(-0.43f, -0.51f, -0.9f, -0.99f, -1.41f, -1.41f)
            lineToRelative(-1.42f, 1.42f); curveTo(16.07f, 4.74f, 14.12f, 4f, 12f, 4f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f)
            reflectiveCurveToRelative(4.02f, 9f, 9f, 9f); reflectiveCurveToRelative(9f, -4.03f, 9f, -9f)
            curveTo(21f, 10.88f, 20.26f, 8.93f, 19.03f, 7.39f); close()
            moveTo(13f, 14f); horizontalLineToRelative(-2f); verticalLineTo(8f); horizontalLineToRelative(2f); verticalLineTo(14f); close()
        }
    }

    val TrendingUp: ImageVector by lazy {
        icon("TrendingUp", autoMirror = true) {
            moveTo(16f, 6f); lineToRelative(2.29f, 2.29f); lineToRelative(-4.88f, 4.88f); lineToRelative(-4f, -4f)
            lineTo(2f, 16.59f); lineTo(3.41f, 18f); lineToRelative(6f, -6f); lineToRelative(4f, 4f)
            lineToRelative(6.3f, -6.29f); lineTo(22f, 12f); verticalLineTo(6f); close()
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            moveTo(3f, 17f); verticalLineToRelative(2f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
            moveTo(3f, 5f); verticalLineToRelative(2f); horizontalLineToRelative(10f); verticalLineTo(5f); horizontalLineTo(3f); close()
            moveTo(13f, 21f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(-2f); horizontalLineToRelative(-8f)
            verticalLineToRelative(-2f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); horizontalLineToRelative(2f); close()
            moveTo(7f, 9f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(4f)
            verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineTo(9f); horizontalLineTo(7f); close()
            moveTo(21f, 13f); verticalLineToRelative(-2f); horizontalLineTo(11f); verticalLineToRelative(2f); horizontalLineToRelative(10f); close()
            moveTo(15f, 9f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(4f); verticalLineTo(5f)
            horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); close()
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo", autoMirror = true) {
            moveTo(12.5f, 8f); curveToRelative(-2.65f, 0f, -5.05f, 0.99f, -6.9f, 2.6f); lineTo(2f, 7f)
            verticalLineToRelative(9f); horizontalLineToRelative(9f); lineToRelative(-3.62f, -3.62f)
            curveToRelative(1.39f, -1.16f, 3.16f, -1.88f, 5.12f, -1.88f); curveToRelative(3.54f, 0f, 6.55f, 2.31f, 7.6f, 5.5f)
            lineToRelative(2.37f, -0.78f); curveTo(21.08f, 11.03f, 17.15f, 8f, 12.5f, 8f); close()
        }
    }

    val UploadFile: ImageVector by lazy {
        icon("UploadFile") {
            moveTo(14f, 2f); horizontalLineTo(6f); curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f)
            lineTo(4f, 20f); curveToRelative(0f, 1.1f, 0.89f, 2f, 1.99f, 2f); horizontalLineTo(18f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f); lineToRelative(-6f, -6f); close()
            moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineToRelative(7f); verticalLineToRelative(5f)
            horizontalLineToRelative(5f); verticalLineToRelative(11f); close()
            moveTo(8f, 15.01f); lineToRelative(1.41f, 1.41f); lineTo(11f, 14.84f); verticalLineTo(19f)
            horizontalLineToRelative(2f); verticalLineToRelative(-4.16f); lineToRelative(1.59f, 1.59f)
            lineTo(16f, 15.01f); lineTo(12.01f, 11f); close()
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            moveTo(1f, 21f); horizontalLineToRelative(22f); lineTo(12f, 2f); lineTo(1f, 21f); close()
            moveTo(13f, 18f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
            moveTo(13f, 14f); horizontalLineToRelative(-2f); verticalLineToRelative(-4f); horizontalLineToRelative(2f); verticalLineToRelative(4f); close()
        }
    }

    val WarningAmber: ImageVector by lazy {
        icon("WarningAmber") {
            moveTo(12f, 5.99f); lineTo(19.53f, 19f); horizontalLineTo(4.47f); lineTo(12f, 5.99f)
            moveTo(12f, 2f); lineTo(1f, 21f); horizontalLineToRelative(22f); lineTo(12f, 2f); close()
            moveTo(13f, 16f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
            moveTo(13f, 10f); horizontalLineToRelative(-2f); verticalLineToRelative(4f); horizontalLineToRelative(2f); verticalLineToRelative(-4f); close()
        }
    }
}
