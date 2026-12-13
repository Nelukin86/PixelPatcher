package com.pixelpatcher.core.designsystem.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight self-contained Material Symbols vector icon set.
 * Avoids any dependency on legacy Material 2 (`androidx.compose.material`).
 */
object PixelIcons {

    val Dashboard: ImageVector by lazy {
        materialIcon("Dashboard") {
            // 4-tile grid (rounded style)
            moveTo(4f, 4f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(4f); close()
            moveTo(13f, 4f); horizontalLineTo(20f); verticalLineTo(9f); horizontalLineTo(13f); close()
            moveTo(13f, 11f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(13f); close()
            moveTo(4f, 15f); horizontalLineTo(11f); verticalLineTo(20f); horizontalLineTo(4f); close()
        }
    }

    val Diagnostics: ImageVector by lazy {
        materialIcon("Diagnostics") {
            // Pulse / ECG activity line inside monitor frame
            moveTo(3f, 13f)
            horizontalLineTo(7f)
            lineTo(9.5f, 7.5f)
            lineTo(13.5f, 17f)
            lineTo(16f, 12f)
            horizontalLineTo(21f)
            verticalLineTo(14f)
            horizontalLineTo(17.2f)
            lineTo(13.4f, 21f)
            lineTo(9.4f, 11.8f)
            lineTo(8.1f, 15f)
            horizontalLineTo(3f)
            close()
        }
    }

    val Apn: ImageVector by lazy {
        materialIcon("Apn") {
            // Network / router / cellular nodes
            moveTo(12f, 3f)
            curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
            reflectiveCurveTo(7.03f, 21f, 12f, 21f)
            reflectiveCurveTo(21f, 16.97f, 21f, 12f)
            reflectiveCurveTo(16.97f, 3f, 12f, 3f)
            close()
            moveTo(11f, 18.93f)
            curveTo(7.05f, 18.44f, 4f, 15.08f, 4f, 11f)
            curveTo(4f, 10.38f, 4.08f, 9.79f, 4.21f, 9.21f)
            lineTo(9f, 14f)
            verticalLineTo(15f)
            curveTo(9f, 16.1f, 9.9f, 17f, 11f, 17f)
            verticalLineTo(18.93f)
            close()
            moveTo(17.9f, 16.39f)
            curveTo(17.64f, 15.58f, 16.9f, 15f, 16f, 15f)
            horizontalLineTo(15f)
            verticalLineTo(12f)
            curveTo(15f, 11.45f, 14.55f, 11f, 14f, 11f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            horizontalLineTo(10f)
            curveTo(10.55f, 9f, 11f, 8.55f, 11f, 8f)
            verticalLineTo(6f)
            horizontalLineTo(13f)
            curveTo(14.1f, 6f, 15f, 5.1f, 15f, 4f)
            verticalLineTo(3.59f)
            curveTo(17.93f, 4.78f, 20f, 7.65f, 20f, 11f)
            curveTo(20f, 13.08f, 19.2f, 14.97f, 17.9f, 16.39f)
            close()
        }
    }

    val Settings: ImageVector by lazy {
        materialIcon("Settings") {
            moveTo(19.14f, 12.94f)
            curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
            curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.13f, 11.06f)
            lineTo(21.16f, 9.48f)
            curveTo(21.34f, 9.34f, 21.39f, 9.07f, 21.28f, 8.87f)
            lineTo(19.36f, 5.55f)
            curveTo(19.24f, 5.33f, 18.99f, 5.26f, 18.77f, 5.33f)
            lineTo(16.38f, 6.29f)
            curveTo(15.88f, 5.91f, 15.35f, 5.59f, 14.76f, 5.35f)
            lineTo(14.4f, 2.81f)
            curveTo(14.36f, 2.57f, 14.16f, 2.4f, 13.92f, 2.4f)
            horizontalLineTo(10.08f)
            curveTo(9.84f, 2.4f, 9.65f, 2.57f, 9.61f, 2.81f)
            lineTo(9.25f, 5.35f)
            curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
            lineTo(5.24f, 5.33f)
            curveTo(5.02f, 5.25f, 4.77f, 5.33f, 4.65f, 5.55f)
            lineTo(2.74f, 8.87f)
            curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
            lineTo(4.89f, 11.06f)
            curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12f)
            curveTo(4.8f, 12.31f, 4.82f, 12.64f, 4.87f, 12.94f)
            lineTo(2.84f, 14.52f)
            curveTo(2.66f, 14.66f, 2.61f, 14.93f, 2.72f, 15.13f)
            lineTo(4.64f, 18.45f)
            curveTo(4.76f, 18.67f, 5.01f, 18.74f, 5.23f, 18.67f)
            lineTo(7.62f, 17.71f)
            curveTo(8.12f, 18.09f, 8.65f, 18.41f, 9.24f, 18.65f)
            lineTo(9.6f, 21.19f)
            curveTo(9.65f, 21.43f, 9.84f, 21.6f, 10.08f, 21.6f)
            horizontalLineTo(13.92f)
            curveTo(14.16f, 21.6f, 14.36f, 21.43f, 14.39f, 21.19f)
            lineTo(14.75f, 18.65f)
            curveTo(15.34f, 18.41f, 15.88f, 18.09f, 16.37f, 17.71f)
            lineTo(18.76f, 18.67f)
            curveTo(18.98f, 18.75f, 19.23f, 18.67f, 19.35f, 18.45f)
            lineTo(21.27f, 15.13f)
            curveTo(21.39f, 14.91f, 21.34f, 14.66f, 21.15f, 14.52f)
            lineTo(19.14f, 12.94f)
            close()
            moveTo(12f, 15.6f)
            curveTo(10.02f, 15.6f, 8.4f, 13.98f, 8.4f, 12f)
            curveTo(8.4f, 10.02f, 10.02f, 8.4f, 12f, 8.4f)
            curveTo(13.98f, 8.4f, 15.6f, 10.02f, 15.6f, 12f)
            curveTo(15.6f, 13.98f, 13.98f, 15.6f, 12f, 15.6f)
            close()
        }
    }

    val SimCard: ImageVector by lazy {
        materialIcon("SimCard") {
            moveTo(19.99f, 4f)
            curveTo(19.99f, 2.9f, 19.1f, 2f, 18f, 2f)
            horizontalLineTo(10f)
            lineTo(4.02f, 8f)
            lineTo(4f, 20f)
            curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
            horizontalLineTo(18f)
            curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
            lineTo(19.99f, 4f)
            close()
            moveTo(9f, 19f); horizontalLineTo(7f); verticalLineTo(17f); horizontalLineTo(9f); close()
            moveTo(17f, 19f); horizontalLineTo(15f); verticalLineTo(17f); horizontalLineTo(17f); close()
            moveTo(9f, 15f); horizontalLineTo(7f); verticalLineTo(11f); horizontalLineTo(9f); close()
            moveTo(13f, 19f); horizontalLineTo(11f); verticalLineTo(15f); horizontalLineTo(13f); close()
            moveTo(13f, 13f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(17f, 15f); horizontalLineTo(15f); verticalLineTo(11f); horizontalLineTo(17f); close()
        }
    }

    val SignalCellular: ImageVector by lazy {
        materialIcon("SignalCellular") {
            moveTo(4f, 20f); horizontalLineTo(7f); verticalLineTo(14f); horizontalLineTo(4f); close()
            moveTo(9f, 20f); horizontalLineTo(12f); verticalLineTo(10f); horizontalLineTo(9f); close()
            moveTo(14f, 20f); horizontalLineTo(17f); verticalLineTo(6f); horizontalLineTo(14f); close()
            moveTo(19f, 20f); horizontalLineTo(22f); verticalLineTo(3f); horizontalLineTo(19f); close()
        }
    }

    val WifiCalling: ImageVector by lazy {
        materialIcon("WifiCalling") {
            moveTo(20f, 15.5f)
            curveTo(18.75f, 15.5f, 17.55f, 15.3f, 16.43f, 14.93f)
            curveTo(16.08f, 14.82f, 15.69f, 14.9f, 15.41f, 15.17f)
            lineTo(13.21f, 17.37f)
            curveTo(10.38f, 15.93f, 8.06f, 13.62f, 6.62f, 10.78f)
            lineTo(8.82f, 8.57f)
            curveTo(9.1f, 8.31f, 9.18f, 7.92f, 9.07f, 7.57f)
            curveTo(8.7f, 6.45f, 8.5f, 5.25f, 8.5f, 4f)
            curveTo(8.5f, 3.45f, 8.05f, 3f, 7.5f, 3f)
            horizontalLineTo(4f)
            curveTo(3.45f, 3f, 3f, 3.45f, 3f, 4f)
            curveTo(3f, 13.39f, 10.61f, 21f, 20f, 21f)
            curveTo(20.55f, 21f, 21f, 20.55f, 21f, 20f)
            verticalLineTo(16.5f)
            curveTo(21f, 15.95f, 20.55f, 15.5f, 20f, 15.5f)
            close()
            moveTo(16.5f, 10.5f)
            lineTo(22f, 5.05f)
            curveTo(18.96f, 2.3f, 14.04f, 2.3f, 11f, 5.05f)
            lineTo(16.5f, 10.5f)
            close()
        }
    }

    val Bolt: ImageVector by lazy {
        materialIcon("Bolt") {
            moveTo(11f, 21f)
            horizontalLineTo(10f)
            lineTo(11f, 14f)
            horizontalLineTo(7.5f)
            curveTo(6.92f, 14f, 6.93f, 13.68f, 7.12f, 13.34f)
            lineTo(13f, 3f)
            horizontalLineTo(14f)
            lineTo(13f, 10f)
            horizontalLineTo(16.5f)
            curveTo(17f, 10f, 17.06f, 10.33f, 16.9f, 10.66f)
            lineTo(11f, 21f)
            close()
        }
    }

    val Shield: ImageVector by lazy {
        materialIcon("Shield") {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineTo(11.09f)
            curveTo(4f, 16.14f, 7.41f, 20.85f, 12f, 22f)
            curveTo(16.59f, 20.85f, 20f, 16.14f, 20f, 11.09f)
            verticalLineTo(5f)
            lineTo(12f, 2f)
            close()
            moveTo(10.5f, 16f)
            lineTo(7f, 12.5f)
            lineTo(8.41f, 11.09f)
            lineTo(10.5f, 13.17f)
            lineTo(15.59f, 8.09f)
            lineTo(17f, 9.5f)
            lineTo(10.5f, 16f)
            close()
        }
    }

    val CheckCircle: ImageVector by lazy {
        materialIcon("CheckCircle") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.48f, 22f, 12f, 22f)
            reflectiveCurveTo(22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f)
            close()
            moveTo(10f, 17f)
            lineTo(5f, 12f)
            lineTo(6.41f, 10.59f)
            lineTo(10f, 14.17f)
            lineTo(17.59f, 6.58f)
            lineTo(19f, 8f)
            lineTo(10f, 17f)
            close()
        }
    }

    val Warning: ImageVector by lazy {
        materialIcon("Warning") {
            moveTo(1f, 21f)
            horizontalLineTo(23f)
            lineTo(12f, 2f)
            lineTo(1f, 21f)
            close()
            moveTo(13f, 18f); horizontalLineTo(11f); verticalLineTo(16f); horizontalLineTo(13f); close()
            moveTo(13f, 14f); horizontalLineTo(11f); verticalLineTo(10f); horizontalLineTo(13f); close()
        }
    }

    val ErrorCircle: ImageVector by lazy {
        materialIcon("ErrorCircle") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.48f, 22f, 12f, 22f)
            reflectiveCurveTo(22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f)
            close()
            moveTo(13f, 17f); horizontalLineTo(11f); verticalLineTo(15f); horizontalLineTo(13f); close()
            moveTo(13f, 13f); horizontalLineTo(11f); verticalLineTo(7f); horizontalLineTo(13f); close()
        }
    }

    val Info: ImageVector by lazy {
        materialIcon("Info") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.48f, 22f, 12f, 22f)
            reflectiveCurveTo(22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f)
            close()
            moveTo(13f, 17f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(13f, 9f); horizontalLineTo(11f); verticalLineTo(7f); horizontalLineTo(13f); close()
        }
    }

    val AutoFix: ImageVector by lazy {
        materialIcon("AutoFix") {
            moveTo(7.5f, 5.6f); lineTo(10f, 7f); lineTo(8.6f, 4.5f); lineTo(10f, 2f); lineTo(7.5f, 3.4f); lineTo(5f, 2f); lineTo(6.4f, 4.5f); lineTo(5f, 7f); close()
            moveTo(19.5f, 15.4f); lineTo(17f, 14f); lineTo(18.4f, 16.5f); lineTo(17f, 19f); lineTo(19.5f, 17.6f); lineTo(22f, 19f); lineTo(20.6f, 16.5f); lineTo(22f, 14f); close()
            moveTo(22f, 2f); lineTo(19.5f, 3.4f); lineTo(17f, 2f); lineTo(18.4f, 4.5f); lineTo(17f, 7f); lineTo(19.5f, 5.6f); lineTo(22f, 7f); lineTo(20.6f, 4.5f); close()
            moveTo(14.37f, 7.29f)
            curveTo(13.98f, 6.9f, 13.35f, 6.9f, 12.96f, 7.29f)
            lineTo(2.29f, 17.96f)
            curveTo(1.9f, 18.35f, 1.9f, 18.98f, 2.29f, 19.37f)
            lineTo(4.63f, 21.71f)
            curveTo(5.02f, 22.1f, 5.65f, 22.1f, 6.04f, 21.71f)
            lineTo(16.71f, 11.04f)
            curveTo(17.1f, 10.65f, 17.1f, 10.02f, 16.71f, 9.63f)
            lineTo(14.37f, 7.29f)
            close()
        }
    }

    val ArrowDropDown: ImageVector by lazy {
        materialIcon("ArrowDropDown") {
            moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f); close()
        }
    }

    val ChevronRight: ImageVector by lazy {
        materialIcon("ChevronRight") {
            moveTo(10f, 6f); lineTo(8.59f, 7.41f); lineTo(13.17f, 12f); lineTo(8.59f, 16.59f); lineTo(10f, 18f); lineTo(16f, 12f); close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        materialIcon("ExpandMore") {
            moveTo(16.59f, 8.59f); lineTo(12f, 13.17f); lineTo(7.41f, 8.59f); lineTo(6f, 10f); lineTo(12f, 16f); lineTo(18f, 10f); close()
        }
    }

    val Refresh: ImageVector by lazy {
        materialIcon("Refresh") {
            moveTo(17.65f, 6.35f)
            curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
            curveTo(7.58f, 4f, 4.01f, 7.58f, 4.01f, 12f)
            reflectiveCurveTo(7.58f, 20f, 12f, 20f)
            curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
            horizontalLineTo(17.65f)
            curveTo(16.83f, 16.33f, 14.61f, 18f, 12f, 18f)
            curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
            reflectiveCurveTo(8.69f, 6f, 12f, 6f)
            curveTo(13.66f, 6f, 15.14f, 6.69f, 16.22f, 7.78f)
            lineTo(13f, 11f)
            horizontalLineTo(20f)
            verticalLineTo(4f)
            lineTo(17.65f, 6.35f)
            close()
        }
    }

    val Restore: ImageVector by lazy {
        materialIcon("Restore") {
            moveTo(13f, 3f)
            curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f)
            horizontalLineTo(1f)
            lineTo(4.89f, 15.89f)
            lineTo(4.96f, 16.03f)
            lineTo(9f, 12f)
            horizontalLineTo(6f)
            curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
            reflectiveCurveTo(20f, 8.13f, 20f, 12f)
            reflectiveCurveTo(16.87f, 19f, 13f, 19f)
            curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
            lineTo(6.64f, 18.36f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
            curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
            reflectiveCurveTo(17.97f, 3f, 13f, 3f)
            close()
            moveTo(12f, 8f); verticalLineTo(13f); lineTo(16.28f, 15.54f); lineTo(17f, 14.33f); lineTo(13.5f, 12.25f); verticalLineTo(8f); close()
        }
    }

    val Copy: ImageVector by lazy {
        materialIcon("Copy") {
            moveTo(16f, 1f); horizontalLineTo(4f); curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f); horizontalLineTo(4f); verticalLineTo(3f); horizontalLineTo(16f); close()
            moveTo(19f, 5f); horizontalLineTo(8f); curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f); curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f); curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f); verticalLineTo(7f); curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); close()
        }
    }

    val PlayArrow: ImageVector by lazy {
        materialIcon("PlayArrow") {
            moveTo(8f, 5f); verticalLineTo(19f); lineTo(19f, 12f); close()
        }
    }

    val Tune: ImageVector by lazy {
        materialIcon("Tune") {
            moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); horizontalLineTo(3f); close()
            moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); horizontalLineTo(3f); close()
            moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
            moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
            moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(21f); close()
            moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f); verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
        }
    }

    val Terminal: ImageVector by lazy {
        materialIcon("Terminal") {
            moveTo(20f, 4f); horizontalLineTo(4f); curveTo(2.89f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f); curveTo(2f, 19.1f, 2.89f, 20f, 4f, 20f); horizontalLineTo(20f); curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(6f); curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
            moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineTo(20f); close()
            moveTo(18f, 17f); horizontalLineTo(12f); verticalLineTo(15f); horizontalLineTo(18f); close()
            moveTo(7.5f, 17f); lineTo(6.09f, 15.59f); lineTo(8.67f, 13f); lineTo(6.09f, 10.41f); lineTo(7.5f, 9f); lineTo(11.5f, 13f); close()
        }
    }

    val DeveloperMode: ImageVector by lazy {
        materialIcon("DeveloperMode") {
            moveTo(9.4f, 16.6f); lineTo(4.8f, 12f); lineTo(9.4f, 7.4f); lineTo(8f, 6f); lineTo(2f, 12f); lineTo(8f, 18f); close()
            moveTo(14.6f, 16.6f); lineTo(19.2f, 12f); lineTo(14.6f, 7.4f); lineTo(16f, 6f); lineTo(22f, 12f); lineTo(16f, 18f); close()
        }
    }

    val Lock: ImageVector by lazy {
        materialIcon("Lock") {
            moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f); curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f); reflectiveCurveTo(7f, 3.24f, 7f, 6f); verticalLineTo(8f); horizontalLineTo(6f); curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f); curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f); curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
            moveTo(12f, 17f); curveTo(10.9f, 17f, 10f, 16.1f, 10f, 15f); reflectiveCurveTo(10.9f, 13f, 12f, 13f); reflectiveCurveTo(14f, 13.9f, 14f, 15f); reflectiveCurveTo(13.1f, 17f, 12f, 17f); close()
            moveTo(15.1f, 8f); horizontalLineTo(8.9f); verticalLineTo(6f); curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f); reflectiveCurveTo(15.1f, 4.29f, 15.1f, 6f); close()
        }
    }

    val Edit: ImageVector by lazy {
        materialIcon("Edit") {
            moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineTo(6.75f); lineTo(17.81f, 9.94f); lineTo(14.06f, 6.19f); close()
            moveTo(20.71f, 7.04f); curveTo(21.1f, 6.65f, 21.1f, 6.02f, 20.71f, 5.63f); lineTo(18.37f, 3.29f); curveTo(17.98f, 2.9f, 17.35f, 2.9f, 16.96f, 3.29f); lineTo(15.13f, 5.12f); lineTo(18.88f, 8.87f); close()
        }
    }

    val ArrowForward: ImageVector by lazy {
        materialIcon("ArrowForward") {
            moveTo(12f, 4f); lineTo(10.59f, 5.41f); lineTo(16.17f, 11f); horizontalLineTo(4f); verticalLineTo(13f); horizontalLineTo(16.17f); lineTo(10.59f, 18.59f); lineTo(12f, 20f); lineTo(20f, 12f); close()
        }
    }

    val ArrowBack: ImageVector by lazy {
        materialIcon("ArrowBack") {
            moveTo(20f, 11f); horizontalLineTo(7.83f); lineTo(13.42f, 5.41f); lineTo(12f, 4f); lineTo(4f, 12f); lineTo(12f, 20f); lineTo(13.41f, 18.59f); lineTo(7.83f, 13f); horizontalLineTo(20f); close()
        }
    }

    val SwapCalls: ImageVector by lazy {
        materialIcon("SwapCalls") {
            moveTo(18f, 4f); lineTo(14f, 8f); horizontalLineTo(17f); verticalLineTo(15f); curveTo(17f, 16.1f, 16.1f, 17f, 15f, 17f); reflectiveCurveTo(13f, 16.1f, 13f, 15f); verticalLineTo(8f); curveTo(13f, 5.79f, 11.21f, 4f, 9f, 4f); reflectiveCurveTo(5f, 5.79f, 5f, 8f); verticalLineTo(15f); horizontalLineTo(2f); lineTo(6f, 19f); lineTo(10f, 15f); horizontalLineTo(7f); verticalLineTo(8f); curveTo(7f, 6.9f, 7.9f, 6f, 9f, 6f); reflectiveCurveTo(11f, 6.9f, 11f, 8f); verticalLineTo(15f); curveTo(11f, 17.21f, 12.79f, 19f, 15f, 19f); reflectiveCurveTo(19f, 17.21f, 19f, 15f); verticalLineTo(8f); horizontalLineTo(22f); close()
        }
    }

    val HdVoice: ImageVector by lazy {
        materialIcon("HdVoice") {
            moveTo(19f, 3f); horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(19f); curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineTo(19f); curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); close()
            moveTo(11f, 15f); horizontalLineTo(9.5f); verticalLineTo(13f); horizontalLineTo(7.5f); verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(9f); horizontalLineTo(7.5f); verticalLineTo(11.5f); horizontalLineTo(9.5f); verticalLineTo(9f); horizontalLineTo(11f); close()
            moveTo(13f, 9f); horizontalLineTo(17f); curveTo(17.55f, 9f, 18f, 9.45f, 18f, 10f); verticalLineTo(14f); curveTo(18f, 14.55f, 17.55f, 15f, 17f, 15f); horizontalLineTo(13f); close()
            moveTo(14.5f, 13.5f); horizontalLineTo(16.5f); verticalLineTo(10.5f); horizontalLineTo(14.5f); close()
        }
    }

    val WirelessAdb: ImageVector by lazy {
        materialIcon("WirelessAdb") {
            moveTo(12f, 4f); curveTo(7.31f, 4f, 3.07f, 5.9f, 0f, 8.98f); lineTo(1.77f, 10.75f); curveTo(4.39f, 8.13f, 8.01f, 6.5f, 12f, 6.5f); reflectiveCurveTo(19.61f, 8.13f, 22.23f, 10.75f); lineTo(24f, 8.98f); curveTo(20.93f, 5.9f, 16.69f, 4f, 12f, 4f); close()
            moveTo(12f, 9f); curveTo(8.69f, 9f, 5.69f, 10.34f, 3.52f, 12.52f); lineTo(5.29f, 14.29f); curveTo(7f, 12.57f, 9.38f, 11.5f, 12f, 11.5f); reflectiveCurveTo(17f, 12.57f, 18.71f, 14.29f); lineTo(20.48f, 12.52f); curveTo(18.31f, 10.34f, 15.31f, 9f, 12f, 9f); close()
            moveTo(12f, 14f); curveTo(10.07f, 14f, 8.32f, 14.78f, 7.05f, 16.05f); lineTo(12f, 21f); lineTo(16.95f, 16.05f); curveTo(15.68f, 14.78f, 13.93f, 14f, 12f, 14f); close()
        }
    }

    val Search: ImageVector by lazy {
        materialIcon("Search") {
            moveTo(15.5f, 14f); horizontalLineTo(14.71f); lineTo(14.43f, 13.73f)
            curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f)
            curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
            reflectiveCurveTo(3f, 5.91f, 3f, 9.5f)
            reflectiveCurveTo(5.91f, 16f, 9.5f, 16f)
            curveTo(11.11f, 16f, 12.59f, 15.41f, 13.73f, 14.43f)
            lineTo(14f, 14.71f); verticalLineTo(15.5f); lineTo(19f, 20.49f); lineTo(20.49f, 19f); lineTo(15.5f, 14f); close()
            moveTo(9.5f, 14f); curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f); reflectiveCurveTo(7.01f, 5f, 9.5f, 5f); reflectiveCurveTo(14f, 7.01f, 14f, 9.5f); reflectiveCurveTo(11.99f, 14f, 9.5f, 14f); close()
        }
    }

    val Add: ImageVector by lazy {
        materialIcon("Add") {
            moveTo(19f, 13f); horizontalLineTo(13f); verticalLineTo(19f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(5f); horizontalLineTo(13f); verticalLineTo(11f); horizontalLineTo(19f); verticalLineTo(13f); close()
        }
    }

    val Close: ImageVector by lazy {
        materialIcon("Close") {
            moveTo(19f, 6.41f); lineTo(17.59f, 5f); lineTo(12f, 10.59f); lineTo(6.41f, 5f); lineTo(5f, 6.41f); lineTo(10.59f, 12f); lineTo(5f, 17.59f); lineTo(6.41f, 19f); lineTo(12f, 13.41f); lineTo(17.59f, 19f); lineTo(19f, 17.59f); lineTo(13.41f, 12f); close()
        }
    }

    private inline fun materialIcon(
        name: String,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
            pathBuilder = block
        )
    }.build()
}
