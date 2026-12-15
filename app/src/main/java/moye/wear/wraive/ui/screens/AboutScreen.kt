package moye.wear.wraive.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moye.wear.wraive.BuildConfig
import moye.wear.wraive.R
import moye.wear.wraive.data.UpdateInstaller
import moye.wear.wraive.data.appReleaseNotes
import moye.wear.wraive.data.releaseNotesFor
import moye.wear.wraive.network.UpdateCheckResult
import moye.wear.wraive.network.UpdateChecker
import moye.wear.wraive.network.UpdateInfo
import moye.wear.wraive.network.UpdateSource
import moye.wear.wraive.ui.components.UpdateDownloadDialog
import moye.wear.wraive.ui.components.rememberDialogSession
import moye.wear.wraive.ui.theme.isLightScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.WearBackButton
import moye.wear.wraive.ui.tr
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private const val SOURCE_URL = "https://github.com/Foxelf-Studio/WraivePlus"
private const val UPSTREAM_URL = "https://github.com/youshen2/Wraive"

@Composable
fun AboutScreen(httpClient: OkHttpClient) {
    var sourceDialogUrl by remember { mutableStateOf(SOURCE_URL) }
    var showSourceDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<UpdateSource?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var showChangelog by remember { mutableStateOf(false) }

    fun checkUpdate() {
        if (checking) return
        scope.launch {
            checking = true
            downloadError = null
            status = null
            val result = runCatching { UpdateChecker.fetch(httpClient) }.getOrNull()
            checking = false
            when (result) {
                null, UpdateCheckResult.Unreachable -> status = "无法连接 GitHub / Gitee"
                UpdateCheckResult.NoRelease -> status = "GitHub / Gitee 暂无发布版本"
                is UpdateCheckResult.Available -> {
                    val info = result.info
                    if (!UpdateChecker.isNewer(info.version, BuildConfig.VERSION_NAME)) {
                        status = "已是最新版本 v${BuildConfig.VERSION_NAME}"
                    } else {
                        update = info
                        status = "发现新版本 v${info.version}"
                        showUpdate = true
                    }
                }
            }
        }
    }

    fun startDownload(source: UpdateSource) {
        val info = update ?: return
        val release = info.releaseFor(source) ?: return
        if (downloading != null) return
        scope.launch {
            downloading = source
            progress = 0
            downloadError = null
            runCatching {
                UpdateInstaller.downloadAndInstall(context, httpClient, release) { value ->
                    progress = value
                }
            }.onSuccess {
                showUpdate = false
            }.onFailure {
                downloadError = it.message ?: "下载失败"
            }
            downloading = null
        }
    }

    fun openPage(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { downloadError = "此设备没有可用的浏览器" }
    }

    WearListScreen("关于软件") {
        item(key = "app-identity") { AppIdentity() }
        item(key = "update-section") { AboutSectionLabel("更新") }
        item(key = "update-check") {
            WearActionButton(
                label = if (checking) "正在检查更新…" else "检查更新",
                secondary = status ?: "当前版本 v${BuildConfig.VERSION_NAME} · GitHub / Gitee",
                icon = Icons.Default.Refresh,
                enabled = !checking,
                onClick = { checkUpdate() }
            )
        }
        update?.takeIf { !showUpdate }?.let { info ->
            item(key = "update-download") {
                WearActionButton(
                    label = "下载 v${info.version}",
                    secondary = "GitHub / Gitee 双下载源",
                    icon = Icons.Default.SystemUpdate,
                    primary = true,
                    onClick = { showUpdate = true }
                )
            }
        }
        item(key = "developer-section") { AboutSectionLabel("开发者") }
        item(key = "developer-foxelf") {
            DeveloperPanel(R.drawable.foxelf_studio, "Foxelf Studio", "二次开发")
        }
        item(key = "developer-moye") {
            DeveloperPanel(R.drawable.developer_moye, "爅峫", "设计与开发（上游）")
        }
        item(key = "source-section") { AboutSectionLabel("开源项目") }
        item(key = "source-upstream") {
            WearActionButton("原仓库地址", {
                sourceDialogUrl = UPSTREAM_URL
                showSourceDialog = true
            }, icon = Icons.Default.Code, secondary = UPSTREAM_URL.removePrefix("https://"))
        }
        item(key = "source-fork") {
            WearActionButton("本仓库地址", {
                sourceDialogUrl = SOURCE_URL
                showSourceDialog = true
            }, icon = Icons.Default.Code, secondary = SOURCE_URL.removePrefix("https://"))
        }
        item(key = "credits-section") { AboutSectionLabel("参考与致谢") }
        item(key = "wraive-credit") {
            AboutPanel("Wraive", Icons.Default.Code) {
                Text(tr("本项目基于爅峫的 Wraive 修改，感谢原作者。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface)
            }
        }
        item(key = "kelivo-credit") {
            AboutPanel("Kelivo", Icons.Default.Code) {
                Text(tr("本应用参考了 Kelivo 项目，感谢其带来的启发。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface)
            }
        }
        item(key = "changelog-section") { AboutSectionLabel("更新日志") }
        item(key = "changelog") {
            val current = releaseNotesFor(BuildConfig.VERSION_NAME)
            AboutPanel("更新内容", Icons.Default.History) {
                Text("v${current.version}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 2.dp))
                current.theme?.let { theme ->
                    Text("更新主题：$theme", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp))
                }
                current.notes.forEach { entry ->
                    ChangelogBulletItem(entry)
                }
            }
        }
        item(key = "changelog-history") {
            WearActionButton(
                label = "查看更新历史",
                secondary = appReleaseNotes.joinToString(" · ") { "v${it.version}" },
                icon = Icons.Default.History,
                onClick = { showChangelog = true }
            )
        }
        item(key = "footer") {
            Text("Wraive+ · Based on Wraive by MOYE",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val updateSession = rememberDialogSession(showUpdate, update)
    updateSession.value?.let { info ->
        UpdateDownloadDialog(
            info = info,
            downloading = downloading,
            progress = progress,
            error = downloadError,
            onDownload = { startDownload(it) },
            onOpenPage = { openPage(it) },
            onDismiss = { if (downloading == null) showUpdate = false },
            visible = showUpdate
        )
    }
    Dialog(visible = showChangelog, onDismissRequest = { showChangelog = false }) {
        WearListScreen("更新历史", edgeButton = { WearBackButton { showChangelog = false } }) {
            appReleaseNotes.forEach { release ->
                item(key = "release-${release.version}") {
                    AboutPanel("v${release.version}", Icons.Default.History) {
                        release.theme?.let { theme ->
                            Text("更新主题：$theme", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp))
                        }
                        release.notes.forEach { note -> ChangelogBulletItem(note) }
                    }
                }
            }
        }
    }
    SourceAddressDialog(sourceDialogUrl, showSourceDialog) { showSourceDialog = false }
}

@Composable
private fun SourceAddressDialog(url: String, visible: Boolean, onDismiss: () -> Unit) {
    val qrCode = remember(url) {
        val size = 384
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size, index / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val qrSize = LocalConfiguration.current.screenWidthDp.dp * 0.5f
    Dialog(visible = visible, onDismissRequest = onDismiss) {
        WearListScreen("开源地址", edgeButton = { WearBackButton(onDismiss) }) {
            item(key = "source-qr") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(qrCode, contentDescription = tr("开源仓库二维码"), modifier = Modifier.size(qrSize))
                }
            }
            item(key = "source-url") {
                Text(url, modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface)
            }
            item(key = "source-hint") {
                Text(tr("使用手机扫码访问"), modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AppIdentity() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(painterResource(R.drawable.wraive_mark), contentDescription = null,
            modifier = Modifier.size(76.dp))
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary)
        Text(Build.MODEL, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, start = 12.dp, end = 12.dp))
    }
}

@Composable
private fun AboutSectionLabel(label: String) {
    Text(tr(label), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp))
}

@Composable
private fun AboutPanel(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(
                if (MaterialTheme.colorScheme.isLightScheme) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(24.dp)
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text(tr(title), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun DeveloperPanel(
    avatarRes: Int,
    name: String,
    role: String
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(
                if (MaterialTheme.colorScheme.isLightScheme) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(24.dp)
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(avatarRes), contentDescription = tr("开发者头像"),
            contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(tr(role), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChangelogBulletItem(text: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text("• ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text(tr(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
