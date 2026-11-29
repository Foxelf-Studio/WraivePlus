package moye.wear.wraive.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeText
import moye.wear.wraive.ui.theme.isLightScheme

/**
 * TimeText forces its glyphs to a light luminance, so on paper backgrounds the
 * clock renders as pale grey on a dark arc. Light palettes drop the arc and
 * re-tint the rendered glyphs to the body ink; dark palettes keep stock.
 */
@Composable
fun WraiveTimeText() {
    val ink = MaterialTheme.colorScheme.onBackground
    if (!MaterialTheme.colorScheme.isLightScheme) {
        TimeText()
        return
    }
    val paint = remember(ink) {
        Paint().apply { colorFilter = ColorFilter.tint(ink, BlendMode.SrcIn) }
    }
    Box(
        Modifier.drawWithContent {
            drawContext.canvas.saveLayer(Rect(Offset.Zero, size), paint)
            drawContent()
            drawContext.canvas.restore()
        }
    ) {
        TimeText(backgroundColor = Color.Transparent)
    }
}
