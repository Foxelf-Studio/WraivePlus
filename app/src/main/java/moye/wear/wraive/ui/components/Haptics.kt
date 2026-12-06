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
 * Emits a short confirmation tick only when the pointer is released as a tap.
 *
 * Firing on touch-down made every scroll that started on a button vibrate. This
 * waits for release and cancels once the finger moves beyond the touch slop, so
 * scrolling stays silent while real taps still get feedback.
 */
@Composable
fun Modifier.hapticTap(enabled: Boolean = true): Modifier {
    if (!enabled || !LocalHapticsEnabled.current) return this
    val view = LocalView.current
    return pointerInput(view) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            var moved = false
            var canceled = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    canceled = true
                    break
                }
                if (!change.pressed) {
                    if (!moved && !canceled && change.previousPressed) {
                        view.performHapticFeedback(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                HapticFeedbackConstants.CONFIRM
                            } else {
                                HapticFeedbackConstants.VIRTUAL_KEY
                            }
                        )
                    }
                    break
                }
                if ((change.position - down.position).getDistance() > slop) {
                    moved = true
                }
            }
        }
    }
}
