package com.carcast.mirror

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Lightweight 24dp stroke vector icons — zero external icon-font APK bloat. */
object CarCastIcons {
    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()

    private val strokeBrush = SolidColor(Color.White)

    val Cast: ImageVector by lazy {
        strokeIcon("Cast") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 16.1f); arcTo(5f, 5f, 0f, false, true, 5.9f, 20f)
                moveTo(2f, 12.05f); arcTo(9f, 9f, 0f, false, true, 9.95f, 20f)
                moveTo(2f, 8f); verticalLineTo(6f); arcTo(2f, 2f, 0f, false, true, 4f, 4f)
                horizontalLineTo(20f); arcTo(2f, 2f, 0f, false, true, 22f, 6f)
                verticalLineTo(18f); arcTo(2f, 2f, 0f, false, true, 20f, 20f); horizontalLineTo(14f)
                moveTo(2f, 20f); horizontalLineTo(2.01f)
            }
        }
    }

    val TvBrowser: ImageVector by lazy {
        strokeIcon("TvBrowser") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 4f); horizontalLineTo(20f); arcTo(2f, 2f, 0f, false, true, 22f, 6f)
                verticalLineTo(16f); arcTo(2f, 2f, 0f, false, true, 20f, 18f); horizontalLineTo(4f)
                arcTo(2f, 2f, 0f, false, true, 2f, 16f); verticalLineTo(6f); arcTo(2f, 2f, 0f, false, true, 4f, 4f)
                moveTo(8f, 21f); horizontalLineTo(16f)
                moveTo(12f, 18f); verticalLineTo(21f)
                moveTo(2f, 8f); horizontalLineTo(22f)
            }
        }
    }

    val ReceiveDisplay: ImageVector by lazy {
        strokeIcon("ReceiveDisplay") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 4f); horizontalLineTo(20f); arcTo(2f, 2f, 0f, false, true, 22f, 6f)
                verticalLineTo(16f); arcTo(2f, 2f, 0f, false, true, 20f, 18f); horizontalLineTo(4f)
                arcTo(2f, 2f, 0f, false, true, 2f, 16f); verticalLineTo(6f); arcTo(2f, 2f, 0f, false, true, 4f, 4f)
                moveTo(12f, 8f); verticalLineTo(14f)
                moveTo(9f, 11.5f); lineTo(12f, 14.5f); lineTo(15f, 11.5f)
                moveTo(8f, 21f); horizontalLineTo(16f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 6f); horizontalLineTo(10f); moveTo(14f, 6f); horizontalLineTo(20f)
                moveTo(12f, 4f); verticalLineTo(8f)
                moveTo(4f, 12f); horizontalLineTo(14f); moveTo(18f, 12f); horizontalLineTo(20f)
                moveTo(16f, 10f); verticalLineTo(14f)
                moveTo(4f, 18f); horizontalLineTo(6f); moveTo(10f, 18f); horizontalLineTo(20f)
                moveTo(8f, 16f); verticalLineTo(20f)
            }
        }
    }

    val QrCode: ImageVector by lazy {
        strokeIcon("QrCode") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(3f); close()
                moveTo(15f, 3f); horizontalLineTo(21f); verticalLineTo(9f); horizontalLineTo(15f); close()
                moveTo(3f, 15f); horizontalLineTo(9f); verticalLineTo(21f); horizontalLineTo(3f); close()
                moveTo(15f, 15f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(15f); close()
                moveTo(19f, 19f); horizontalLineTo(21f); verticalLineTo(21f)
                moveTo(21f, 15f); verticalLineTo(16f)
            }
        }
    }

    val Radar: ImageVector by lazy {
        strokeIcon("Radar") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20f); horizontalLineTo(12.01f)
                moveTo(8.5f, 16.5f); arcTo(5f, 5f, 0f, false, true, 15.5f, 16.5f)
                moveTo(5f, 13f); arcTo(10f, 10f, 0f, false, true, 19f, 13f)
                moveTo(2f, 9.5f); arcTo(15f, 15f, 0f, false, true, 22f, 9.5f)
            }
        }
    }

    val ShieldCheck: ImageVector by lazy {
        strokeIcon("ShieldCheck") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f); curveTo(12f, 22f, 20f, 18f, 20f, 12f); verticalLineTo(5f); lineTo(12f, 2f); lineTo(4f, 5f); verticalLineTo(12f); curveTo(4f, 18f, 12f, 22f, 12f, 22f)
                moveTo(9f, 12f); lineTo(11f, 14f); lineTo(15f, 10f)
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        strokeIcon("VolumeOn") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 5f); lineTo(6f, 9f); horizontalLineTo(2f); verticalLineTo(15f); horizontalLineTo(6f); lineTo(11f, 19f); close()
                moveTo(15.5f, 8.5f); arcTo(5f, 5f, 0f, false, true, 15.5f, 15.5f)
                moveTo(19f, 5f); arcTo(10f, 10f, 0f, false, true, 19f, 19f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        strokeIcon("VolumeOff") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 5f); lineTo(6f, 9f); horizontalLineTo(2f); verticalLineTo(15f); horizontalLineTo(6f); lineTo(11f, 19f); close()
                moveTo(22f, 9f); lineTo(16f, 15f)
                moveTo(16f, 9f); lineTo(22f, 15f)
            }
        }
    }

    val Fullscreen: ImageVector by lazy {
        strokeIcon("Fullscreen") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 3f); horizontalLineTo(3f); verticalLineTo(8f)
                moveTo(16f, 3f); horizontalLineTo(21f); verticalLineTo(8f)
                moveTo(8f, 21f); horizontalLineTo(3f); verticalLineTo(16f)
                moveTo(16f, 21f); horizontalLineTo(21f); verticalLineTo(16f)
            }
        }
    }

    val ExitFullscreen: ImageVector by lazy {
        strokeIcon("ExitFullscreen") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 8f); horizontalLineTo(8f); verticalLineTo(4f)
                moveTo(20f, 8f); horizontalLineTo(16f); verticalLineTo(4f)
                moveTo(4f, 16f); horizontalLineTo(8f); verticalLineTo(20f)
                moveTo(20f, 16f); horizontalLineTo(16f); verticalLineTo(20f)
            }
        }
    }

    val AspectToggle: ImageVector by lazy {
        strokeIcon("AspectToggle") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 5f); horizontalLineTo(21f); verticalLineTo(19f); horizontalLineTo(3f); close()
                moveTo(7f, 9f); horizontalLineTo(11f); moveTo(7f, 9f); verticalLineTo(13f)
                moveTo(17f, 15f); horizontalLineTo(13f); moveTo(17f, 15f); verticalLineTo(11f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20f); horizontalLineTo(21f)
                moveTo(16.5f, 3.5f); arcTo(2.12f, 2.12f, 0f, false, true, 19.5f, 6.5f)
                lineTo(7f, 19f); lineTo(3f, 20f); lineTo(4f, 16f); close()
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 9f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(9f); close()
                moveTo(5f, 15f); horizontalLineTo(4f); arcTo(1f, 1f, 0f, false, true, 3f, 14f)
                verticalLineTo(4f); arcTo(1f, 1f, 0f, false, true, 4f, 3f); horizontalLineTo(14f)
                arcTo(1f, 1f, 0f, false, true, 15f, 4f); verticalLineTo(5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            path(stroke = strokeBrush, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 6f); lineTo(9f, 17f); lineTo(4f, 12f)
            }
        }
    }

    val Car: ImageVector by lazy {
        strokeIcon("Car") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 17f); horizontalLineTo(19f); arcTo(2f, 2f, 0f, false, false, 21f, 15f)
                verticalLineTo(12f); lineTo(18.5f, 6.5f); arcTo(2f, 2f, 0f, false, false, 16.7f, 5f)
                horizontalLineTo(7.3f); arcTo(2f, 2f, 0f, false, false, 5.5f, 6.5f)
                lineTo(3f, 12f); verticalLineTo(15f); arcTo(2f, 2f, 0f, false, false, 5f, 17f)
                moveTo(5f, 17f); verticalLineTo(19f); moveTo(19f, 17f); verticalLineTo(19f)
                moveTo(7f, 13.5f); horizontalLineTo(7.02f); moveTo(17f, 13.5f); horizontalLineTo(17.02f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        strokeIcon("ChevronUp") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18f, 15f); lineTo(12f, 9f); lineTo(6f, 15f)
            }
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink") {
            path(stroke = strokeBrush, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 3f); horizontalLineTo(21f); verticalLineTo(9f)
                moveTo(10f, 14f); lineTo(21f, 3f)
                moveTo(18f, 13f); verticalLineTo(19f); arcTo(2f, 2f, 0f, false, true, 16f, 21f)
                horizontalLineTo(5f); arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(8f); arcTo(2f, 2f, 0f, false, true, 5f, 6f); horizontalLineTo(11f)
            }
        }
    }
}
