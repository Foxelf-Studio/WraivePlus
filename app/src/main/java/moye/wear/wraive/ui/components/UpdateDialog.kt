package moye.wear.wraive.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.network.UpdateInfo
import moye.wear.wraive.network.UpdateSource
import moye.wear.wraive.ui.tr

/**
 * Automatic check landed on a newer build: route the user to the About page,
 * where both download channels live.
 */
@Composable
fun UpdateNoticeDialog(
    version: String,
    notes: String,
    onOpenAbout: () -> Unit,
    onIgnore: () -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    onClosed: () -> Unit = {}
) {
    val afterClose = rememberUpdatedState(onClosed)
    val isVisible = rememberUpdatedState(visible)
    val session = rememberDialogSession(visible, version to notes)
    val (shownVersion, shownNotes) = session.value
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DisposableEffect(Unit) { onDispose { if (!isVisible.value) afterClose.value() } }
        WearListScreen(
            title = "发现新版本 v$shownVersion",
            modifier = Modifier.fillMaxSize(),
            edgeButton = { WearBackButton(onDismiss) }
        ) {
            if (shownNotes.isNotBlank()) {
                item {
                    Text(
                        text = shownNotes.lineSequence().take(4).joinToString("\n").take(400),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
            item {
                WearActionButton(
                    label = "前往关于页更新",
                    onClick = onOpenAbout,
                    icon = Icons.Default.SystemUpdate,
                    primary = true
                )
            }
            item { WearActionButton("忽略此版本", onIgnore) }
            item { WearActionButton("稍后", onDismiss) }
        }
    }
}

/** Manual update result: one download button per published channel. */
@Composable
fun UpdateDownloadDialog(
    info: UpdateInfo,
    downloading: UpdateSource?,
    progress: Int,
    error: String?,
    onDownload: (UpdateSource) -> Unit,
    onOpenPage: (String) -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true
) {
    val context = LocalContext.current
    val session = rememberDialogSession(visible, info)
    val shownInfo = session.value
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        WearListScreen(
            title = "更新 v${shownInfo.version}",
            modifier = Modifier.fillMaxSize(),
            edgeButton = { WearBackButton(onDismiss) }
        ) {
            if (shownInfo.notes.isNotBlank()) {
                item {
                    Text(
                        text = shownInfo.notes.lineSequence().take(5).joinToString("\n").take(500),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
            UpdateSource.entries.forEach { source ->
                val release = shownInfo.releaseFor(source)
                item(key = "source-${source.name}") {
                    when {
                        release?.apkUrl != null -> WearActionButton(
                            label = "${source.label} 下载",
                            secondary = buildString {
                                append("v${release.version}")
                                if (release.apkSize > 0) {
                                    append(" · ")
                                    append(Formatter.formatShortFileSize(context, release.apkSize))
                                }
                            },
                            icon = Icons.Default.Download,
                            enabled = downloading == null,
                            onClick = { onDownload(source) }
                        )
                        release != null -> WearActionButton(
                            label = "打开 ${source.label} 发布页",
                            secondary = "v${release.version} · 暂无安装包",
                            enabled = downloading == null,
                            onClick = { onOpenPage(release.pageUrl) }
                        )
                        else -> WearActionButton(
                            label = "${source.label} 暂无 v${shownInfo.version}",
                            secondary = "该来源尚未发布此版本",
                            enabled = false,
                            onClick = {}
                        )
                    }
                }
            }
            if (downloading != null) {
                item(key = "download-progress") {
                    Text(
                        text = "正在从 ${downloading.label} 下载 · $progress%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            error?.let { message ->
                item(key = "download-error") {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            item(key = "update-later") { WearActionButton("稍后", onDismiss) }
        }
    }
}
