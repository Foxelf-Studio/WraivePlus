package moye.wear.wraive.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.R
import moye.wear.wraive.ui.components.hapticTap
import moye.wear.wraive.ui.tr

/** The overlay animates independently of the chat list. */
@Composable
internal fun ChatBottomActions(
    visible: Boolean,
    reasoningEnabled: Boolean,
    onReasoningToggle: () -> Unit,
    onInput: () -> Unit,
    modifier: Modifier = Modifier,
    onPresenceChange: (Boolean) -> Unit = {},
    effortLabel: String? = null,
    onReasoningLongClick: (() -> Unit)? = null
) {
    val reduceMotion = LocalReduceMotion.current
    val reportPresence = rememberUpdatedState(onPresenceChange)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(0.70f).padding(bottom = 22.dp),
        enter = if (reduceMotion) fadeIn(tween(0)) else
            fadeIn(tween(120, easing = FastOutSlowInEasing)) +
                slideInVertically(spring(dampingRatio = 0.68f, stiffness = 380f)) { it + it / 2 },
        exit = if (reduceMotion) fadeOut(tween(0)) else
            fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { it + it / 2 }
    ) {
        DisposableEffect(Unit) {
            reportPresence.value(true)
            onDispose { reportPresence.value(false) }
        }
        Row(
            Modifier.fillMaxWidth().testTag("chat-bottom-control-row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(if (reasoningEnabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .hapticTap(visible)
                    .then(
                        if (onReasoningLongClick != null) {
                            Modifier
                                .combinedClickable(
                                    enabled = visible,
                                    role = Role.Switch,
                                    onClick = onReasoningToggle,
                                    onLongClick = onReasoningLongClick
                                )
                                .semantics {
                                    toggleableState = ToggleableState(reasoningEnabled)
                                }
                        } else {
                            Modifier.toggleable(
                                reasoningEnabled,
                                enabled = visible,
                                role = Role.Switch,
                                onValueChange = { onReasoningToggle() }
                            )
                        }
                    )
                    .testTag("chat-reasoning-toggle"),
                contentAlignment = Alignment.Center
            ) {
                if (reasoningEnabled && !effortLabel.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.deepthink_on),
                            contentDescription = "DeepThink",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = effortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                letterSpacing = 0.sp
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Icon(
                        painterResource(if (reasoningEnabled) R.drawable.deepthink_on else R.drawable.deepthink_off),
                        contentDescription = "DeepThink",
                        tint = if (reasoningEnabled) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primary).hapticTap()
                    .clickable(enabled = visible, role = Role.Button, onClick = onInput).testTag("chat-input-action"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Edit, contentDescription = tr("输入"),
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
            }
        }
    }
}
