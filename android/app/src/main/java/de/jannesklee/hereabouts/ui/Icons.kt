package de.jannesklee.hereabouts.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

/**
 * The app's few icons, drawn here as simple lines on a 24×24 grid (so the
 * app needs no icon library). Icon() tints them.
 */
object AppIcons {
    val Back = icon("back") {
        line(19f, 12f, 5f, 12f)
        moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
    }

    val More = icon("more", stroke = false) {
        circle(12f, 5f, 1.9f); circle(12f, 12f, 1.9f); circle(12f, 19f, 1.9f)
    }

    val Close = icon("close") {
        line(6f, 6f, 18f, 18f)
        line(18f, 6f, 6f, 18f)
    }

    val Share = icon("share") {
        circle(18f, 5f, 2.6f); circle(6f, 12f, 2.6f); circle(18f, 19f, 2.6f)
        line(8.3f, 10.7f, 15.7f, 6.3f)
        line(8.3f, 13.3f, 15.7f, 17.7f)
    }

    val PersonAdd = icon("person_add") {
        circle(9f, 8f, 3.5f)
        moveTo(2.5f, 20f); arcTo(6.5f, 6.5f, 0f, false, true, 15.5f, 20f)
        line(19.5f, 8f, 19.5f, 14f)
        line(16.5f, 11f, 22.5f, 11f)
    }

    val Account = icon("account") {
        circle(12f, 12f, 10f)
        circle(12f, 10f, 3.5f)
        moveTo(5.6f, 19.2f); arcTo(7.5f, 7.5f, 0f, false, true, 18.4f, 19.2f)
    }

    val Info = icon("info") {
        circle(12f, 12f, 10f)
        line(12f, 11f, 12f, 16.5f)
        line(12f, 7.4f, 12f, 7.5f)
    }

    val MyLocation = icon("my_location") {
        circle(12f, 12f, 7f)
        circle(12f, 12f, 2.5f)
        line(12f, 2f, 12f, 5f); line(12f, 19f, 12f, 22f)
        line(2f, 12f, 5f, 12f); line(19f, 12f, 22f, 12f)
    }

    /** "Show everyone": four corners of a frame. */
    val ShowAll = icon("show_all") {
        moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f)
        moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
        moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f)
        moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
    }

    /** A folded paper map. */
    val Map = icon("map") {
        moveTo(3f, 6f); lineTo(9f, 4f); lineTo(15f, 6f); lineTo(21f, 4f)
        lineTo(21f, 18f); lineTo(15f, 20f); lineTo(9f, 18f); lineTo(3f, 20f); close()
        line(9f, 4f, 9f, 18f)
        line(15f, 6f, 15f, 20f)
    }

    val Group = icon("group") {
        circle(9f, 8f, 3.5f)
        moveTo(2.5f, 20f); arcTo(6.5f, 6.5f, 0f, false, true, 15.5f, 20f)
        moveTo(15.5f, 4.8f); arcTo(3.2f, 3.2f, 0f, false, true, 15.5f, 11.2f)
        moveTo(18f, 13.6f); arcTo(6.5f, 6.5f, 0f, false, true, 21.5f, 20f)
    }
}

private fun icon(name: String, stroke: Boolean = true, draw: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        if (stroke) {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw,
            )
        } else {
            path(fill = SolidColor(Color.Black), pathBuilder = draw)
        }
    }.build()

private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
    moveTo(x1, y1)
    lineTo(x2, y2)
}

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, true, cx + r, cy)
    arcTo(r, r, 0f, true, true, cx - r, cy)
    close()
}
