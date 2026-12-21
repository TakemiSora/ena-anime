package dev.anigui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.runtime.remember
import kotlin.math.*
import androidx.compose.ui.graphics.drawscope.scale

private val skies = listOf(
    listOf(0xFF6253AF, 0xFFE996B7, 0xFFFFC488, 0xFF714C90, 0xFF28244E),
    listOf(0xFF197F93, 0xFF8FD7C7, 0xFFFFEEB0, 0xFF286D74, 0xFF0D3648),
    listOf(0xFF262562, 0xFF7552CA, 0xFFF997CC, 0xFF423572, 0xFF161632),
    listOf(0xFFD45842, 0xFFFFA561, 0xFFFFE29B, 0xFF963D46, 0xFF431F39),
    listOf(0xFF3854AE, 0xFF77B9FF, 0xFFFFE8D4, 0xFF315689, 0xFF192959)
).map { row -> row.map { Color(it) } }

@Composable
internal fun Landscape(index: Int, modifier: Modifier, banner: Boolean = false) {
    // Shared artwork changes bounds every frame. Scale the same geometry with the canvas.
    val ridges = remember(index) {
        Array(4) { layer ->
            Path().apply {
                moveTo(0f, 1f)
                for (i in 0..80) {
                    val t = i / 80f
                    val y = .49f + layer*.107f + sin(10*t+layer*2+index)*.078f +
                        sin(22*t+layer)*.032f + sin(80*t)*.012f
                    lineTo(t, y)
                }
                lineTo(1f, 1f)
                close()
            }
        }
    }
    Canvas(modifier) {
        val colors = skies[index % skies.size]
        val w = size.width
        val h = size.height
        val sun = Offset(w * if (banner) .74f else .58f, h * .34f)
        drawRect(Brush.verticalGradient(colors.take(3), endY = h * .61f))
        for (i in 0..21) {
            val p = Offset(w * ((i * 37 + 13) % 99) / 100, h * ((i * 17 + 4) % 39) / 100)
            drawCircle(Color.White.copy(.7f), h * .003f, p)
        }
        drawCircle(Color(0xFFFFE8AF).copy(.18f), h * .23f, sun)
        drawCircle(Color(0xFFFFF1CA), h * .176f, sun)
        for (i in 1..8) {
            val x = w * (i * 31 % 100) / 100
            val y = h * (.21f + (i * 13 % 25) / 100f)
            drawLine(Color.White.copy(.4f), Offset(x, y), Offset(x+w*.15f, y), h*.009f, StrokeCap.Round)
        }
        scale(w, h, Offset.Zero) {
            ridges.forEachIndexed { layer, ridge ->
                drawPath(ridge, lerp(colors[3], colors[4], layer / 3f).copy(if (layer == 0) .54f else 1f))
            }
        }
        val forest = Path()
        for (i in 0..26) {
            val t = i / 26f
            val height = h * (.12f + abs(t - .54f) * .52f + (i * 13 % 9) * .015f)
            forest.pine(t * w, h, height)
        }
        drawPath(forest, colors[4])
        if (banner) drawRect(Brush.horizontalGradient(listOf(Color(0xCC191533), Color(0x81191533), Color.Transparent)))
    }
}

private fun Path.pine(x: Float, y: Float, height: Float) {
    repeat(5) { i ->
        val top = y - height + i * height * .145f
        val half = height * (.07f + i * .024f)
        moveTo(x, top)
        lineTo(x - half, top + height * .42f)
        lineTo(x + half, top + height * .42f)
        close()
    }
}
