package moye.wear.wraive.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView

val LocalHapticsEnabled = staticCompositionLocalOf { true }

/**
 * Emits a short confirmation tick on touch-down without consuming the gesture.
 * Applied by shared button components; the input field, bottom back/edit controls
 * and the jump-to-bottom control deliberately do not use it.
 */
@Composable
fun Modifier.hapticTap(enabled: Boolean = true): Modifier {
    if (!enabled || !LocalHapticsEnabled.current) return this
    val view = LocalView.current
    return pointerInput(view) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.VIRTUAL_KEY
                }
            )
        }
    }
}
