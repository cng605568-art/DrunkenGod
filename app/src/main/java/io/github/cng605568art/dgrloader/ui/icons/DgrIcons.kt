package io.github.cng605568art.dgrloader.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Original line-art icon set for the loader (24×24 grid, 2px rounded strokes).
 * Drawn in code so no third-party icon assets are bundled.
 */
object DgrIcons {

    private fun stroked(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()

    private fun filled(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White), pathBuilder = block)
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx, cy - r)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy + r)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx, y1 = cy - r)
        close()
    }

    private fun PathBuilder.dot(x: Float, y: Float) {
        moveTo(x, y)
        lineTo(x + 0.01f, y)
    }

    val Folder: ImageVector by lazy {
        stroked("Folder") {
            moveTo(3f, 6f); lineTo(9.5f, 6f); lineTo(11.5f, 8.5f); lineTo(21f, 8.5f)
            lineTo(21f, 18.5f); lineTo(3f, 18.5f); close()
        }
    }

    val Check: ImageVector by lazy {
        stroked("Check") { moveTo(5f, 12.5f); lineTo(10f, 17f); lineTo(19f, 7.5f) }
    }

    val Close: ImageVector by lazy {
        stroked("Close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    }

    val Warning: ImageVector by lazy {
        stroked("Warning") {
            moveTo(12f, 3.5f); lineTo(21.5f, 20f); lineTo(2.5f, 20f); close()
            moveTo(12f, 9.5f); lineTo(12f, 14f)
            dot(12f, 17f)
        }
    }

    val Play: ImageVector by lazy {
        filled("Play") { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
    }

    val Stop: ImageVector by lazy {
        filled("Stop") { moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close() }
    }

    val Gamepad: ImageVector by lazy {
        stroked("Gamepad") {
            moveTo(7f, 8f); lineTo(17f, 8f)
            curveTo(20f, 8f, 21.5f, 11f, 21.5f, 14f)
            curveTo(21.5f, 17f, 19.5f, 18.5f, 17.8f, 17f)
            lineTo(15.5f, 15f); lineTo(8.5f, 15f); lineTo(6.2f, 17f)
            curveTo(4.5f, 18.5f, 2.5f, 17f, 2.5f, 14f)
            curveTo(2.5f, 11f, 4f, 8f, 7f, 8f); close()
            moveTo(7f, 10.5f); lineTo(7f, 13.5f)
            moveTo(5.5f, 12f); lineTo(8.5f, 12f)
            dot(16f, 11f)
            dot(18f, 13f)
        }
    }

    val Tune: ImageVector by lazy {
        stroked("Tune") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(4f, 17f); lineTo(20f, 17f)
            moveTo(9f, 4.5f); lineTo(9f, 9.5f)
            moveTo(15f, 14.5f); lineTo(15f, 19.5f)
        }
    }

    val Download: ImageVector by lazy {
        stroked("Download") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            moveTo(5f, 19.5f); lineTo(19f, 19.5f)
        }
    }

    val Speed: ImageVector by lazy {
        stroked("Speed") {
            moveTo(4.5f, 17f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 19.5f, y1 = 17f)
            moveTo(12f, 14f); lineTo(15.5f, 9.5f)
        }
    }

    val Chip: ImageVector by lazy {
        stroked("Chip") {
            moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close()
            moveTo(10f, 4f); lineTo(10f, 7f); moveTo(14f, 4f); lineTo(14f, 7f)
            moveTo(10f, 17f); lineTo(10f, 20f); moveTo(14f, 17f); lineTo(14f, 20f)
            moveTo(4f, 10f); lineTo(7f, 10f); moveTo(4f, 14f); lineTo(7f, 14f)
            moveTo(17f, 10f); lineTo(20f, 10f); moveTo(17f, 14f); lineTo(20f, 14f)
        }
    }

    val Info: ImageVector by lazy {
        stroked("Info") {
            circle(12f, 12f, 9f)
            moveTo(12f, 11f); lineTo(12f, 16.5f)
            dot(12f, 7.8f)
        }
    }

    val Refresh: ImageVector by lazy {
        stroked("Refresh") {
            moveTo(19.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 16.8f, y1 = 6.2f)
            moveTo(17.5f, 2.8f); lineTo(17.2f, 6.6f); lineTo(13.4f, 6.4f)
        }
    }

    val Terminal: ImageVector by lazy {
        stroked("Terminal") {
            moveTo(3.5f, 5f); lineTo(20.5f, 5f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close()
            moveTo(7f, 9.5f); lineTo(10f, 12f); lineTo(7f, 14.5f)
            moveTo(12f, 15f); lineTo(16f, 15f)
        }
    }

    val Eye: ImageVector by lazy {
        stroked("Eye") {
            moveTo(2.5f, 12f)
            curveTo(5f, 7f, 9f, 5f, 12f, 5f)
            curveTo(15f, 5f, 19f, 7f, 21.5f, 12f)
            curveTo(19f, 17f, 15f, 19f, 12f, 19f)
            curveTo(9f, 19f, 5f, 17f, 2.5f, 12f); close()
            circle(12f, 12f, 3f)
        }
    }

    val EyeOff: ImageVector by lazy {
        stroked("EyeOff") {
            moveTo(2.5f, 12f)
            curveTo(5f, 7f, 9f, 5f, 12f, 5f)
            curveTo(15f, 5f, 19f, 7f, 21.5f, 12f)
            curveTo(19f, 17f, 15f, 19f, 12f, 19f)
            curveTo(9f, 19f, 5f, 17f, 2.5f, 12f); close()
            moveTo(4f, 4f); lineTo(20f, 20f)
        }
    }

    val Delete: ImageVector by lazy {
        stroked("Delete") {
            moveTo(5f, 7f); lineTo(19f, 7f)
            moveTo(10f, 7f); lineTo(10f, 4.5f); lineTo(14f, 4.5f); lineTo(14f, 7f)
            moveTo(7f, 7f); lineTo(8f, 19.5f); lineTo(16f, 19.5f); lineTo(17f, 7f)
        }
    }

    val Back: ImageVector by lazy {
        stroked("Back") { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) }
    }

    val Shield: ImageVector by lazy {
        stroked("Shield") {
            moveTo(12f, 3f); lineTo(20f, 6f); lineTo(20f, 11.5f)
            curveTo(20f, 16f, 16.5f, 19.5f, 12f, 21f)
            curveTo(7.5f, 19.5f, 4f, 16f, 4f, 11.5f)
            lineTo(4f, 6f); close()
            moveTo(12f, 8f); lineTo(12f, 12.5f)
            dot(12f, 15.8f)
        }
    }

    val Edit: ImageVector by lazy {
        stroked("Edit") {
            moveTo(4f, 20f); lineTo(4.5f, 16.5f); lineTo(16f, 5f); lineTo(19f, 8f); lineTo(7.5f, 19.5f); close()
            moveTo(14f, 7f); lineTo(17f, 10f)
        }
    }

    val Monitor: ImageVector by lazy {
        stroked("Monitor") {
            moveTo(3.5f, 5f); lineTo(20.5f, 5f); lineTo(20.5f, 16f); lineTo(3.5f, 16f); close()
            moveTo(9f, 20f); lineTo(15f, 20f)
            moveTo(12f, 16f); lineTo(12f, 20f)
        }
    }

    val Copy: ImageVector by lazy {
        stroked("Copy") {
            moveTo(8f, 8f); lineTo(19f, 8f); lineTo(19f, 20f); lineTo(8f, 20f); close()
            moveTo(5f, 16f); lineTo(5f, 4f); lineTo(15f, 4f)
        }
    }

    val OpenExternal: ImageVector by lazy {
        stroked("OpenExternal") {
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
            moveTo(20f, 4f); lineTo(11f, 13f)
            moveTo(18f, 14f); lineTo(18f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 6f); lineTo(10f, 6f)
        }
    }

    val Export: ImageVector by lazy {
        stroked("Export") {
            moveTo(12f, 15f); lineTo(12f, 4f)
            moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f)
            moveTo(5f, 13f); lineTo(5f, 19.5f); lineTo(19f, 19.5f); lineTo(19f, 13f)
        }
    }
}
