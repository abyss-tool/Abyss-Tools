// 设置分区通用卡片（M3 卡 / 引导重入 / 插件缓存 / 关于 / 诊断导出）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import android.Manifest
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.CrashGuard
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import com.abyss.tools.feature.wallpaper.LocalWallpaperFrameHeartbeat
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** M3 设置分区卡：Surface 分级底色 + HudListItem 键值行 + FilledTonalButton 主操作。 */
@Composable
private fun SettingsM3Card(
    title: String,
    rows: List<Pair<String, String>>,
    actionText: String,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) HorizontalDivider()
                HudListItem(
                    headlineContent = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingContent = {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
            }
            HorizontalDivider()
            FilledTonalButton(
                onClick = onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .heightIn(min = 48.dp),
            ) {
                Icon(actionIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun OnboardingSectionCard(onRestart: () -> Unit) {
    SettingsM3Card(
        title = "新手引导与权限",
        rows = listOf(
            "Shizuku" to "系统级功能钥匙（伪装四件套 / 提权指令）",
            "安装未知应用" to "插件安装 / App 自更新",
            "可选权限" to "定位基准（伪装定位）/ 通知",
            "重跑引导" to "换机 / 授权失效时重新配置",
        ),
        actionText = "重新运行新手引导",
        actionIcon = Icons.Rounded.Refresh,
        onAction = onRestart,
    )
}

@Composable
internal fun PluginSectionCard(onClearPluginCache: () -> Unit) {
    SettingsM3Card(
        title = "插件与缓存",
        rows = listOf(
            "索引源" to AbyssChannels.PLUGIN_HUB_REPO,
            "补丁引擎" to "abyss-patch-v1 · 备份 + 回滚 + SHA-256",
            "插件目录" to "filesDir/plugins/<id>/plugin.json",
            "本地缓存" to "下载中的补丁 / 安装包",
        ),
        actionText = "清除本地插件缓存",
        actionIcon = Icons.Rounded.Delete,
        onAction = onClearPluginCache,
    )
}

@Composable
internal fun AboutCard(versionName: String, onShowLicense: () -> Unit) {
    SettingsM3Card(
        title = "深渊工具 Abyss Tools",
        rows = listOf(
            "版本" to "v$versionName",
            "开发仓库" to AbyssChannels.DEV_REPO,
            "发布仓库" to AbyssChannels.RELEASE_REPO,
            "插件中心" to AbyssChannels.PLUGIN_HUB_REPO,
        ),
        actionText = "许可与免责声明（UGRL）",
        actionIcon = Icons.Rounded.Info,
        onAction = onShowLicense,
    )
}


/**
 * 诊断卡片（v0.7.0）：崩溃防护网（CrashGuard）本地取证入口。
 *
 *  - 无崩溃：显示「运行稳定」状态徽章；
 *  - 有崩溃：最近一次崩溃摘要（时间 / 版本 / 异常首行）+「查看完整报告」
 *    （AlertDialog 展示全文，可长按选择复制）+「下载报告」（CORE-007
 *    FR-003：一键导出到系统下载库，附件场景不用手抄堆栈）+「清除全部
 *    诊断记录」。
 *
 * 纯读文件（files/crash/），不触网 —— 侧载渠道闪退排障的唯一现场来源。
 * API 26–28 写公共下载目录需 WRITE_EXTERNAL_STORAGE 运行时权限（按需
 * 申请，拒绝就如实说）；API 29+ MediaStore 免权限。
 */
@Composable
internal fun DiagnosticsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val crashRoot = remember { context.filesDir }
    var lastReport by remember { mutableStateOf(CrashGuard.lastReport(crashRoot)) }
    var reportCount by remember { mutableStateOf(CrashGuard.allReports(crashRoot).size) }
    var showFullReport by remember { mutableStateOf(false) }

    // ── CORE-007 FR-003：崩溃报告一键下载（导出结果就地一行人话反馈）──
    var downloadNote by remember { mutableStateOf<String?>(null) }
    var downloadNoteError by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    val downloadScope = rememberCoroutineScope()

    // API 26–28 写公共下载目录的运行时权限闸门（QrCraft / MpkgScan 同款：
    // 授权后接续被拦下的动作，拒绝给人话，不静默降级）。
    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingDownload
        pendingDownload = null
        if (granted) {
            action?.invoke()
        } else {
            downloadNoteError = true
            // keep-text: 授权引导（低版本写公共下载目录的权限前置说明）
            downloadNote = "未获存储写入权限 —— Android 9 及以下写入下载库需要它"
        }
    }

    fun performDownloadReport() {
        val report = lastReport ?: return
        downloading = true
        downloadScope.launch {
            withContext(Dispatchers.IO) {
                CrashReportIo.saveText(context, report)
            }.onSuccess { name ->
                downloadNoteError = false
                downloadNote = "已保存到下载库 Download/$name"
            }.onFailure { e ->
                downloadNoteError = true
                downloadNote = "下载失败：${e.message ?: e.javaClass.simpleName}"
            }
            downloading = false
        }
    }

    fun downloadReport() {
        if (downloading) return
        if (lastReport == null) return
        // API 29+ 走 MediaStore 免权限；API 26–28 公共目录直写需运行时权限
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = { performDownloadReport() }
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            performDownloadReport()
        }
    }

    AbyssGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "崩溃报告",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (lastReport == null) {
                    StatusChip("运行稳定", ChipTone.OK)
                } else {
                    StatusChip("$reportCount 份记录", ChipTone.WARN)
                }
            }

            // N-WP-007 / N-BG-010（FR-014 · P4）：壁纸帧行 —— 最近 1s 渲染
            // 帧数（内存计数，零网络零落盘）；null = 未接线（动态媒体链
            // 帧心跳未接线，如实标注）；0 = 暂停 / 静帧 / 让位（不冒充播放）。
            val wallpaperHeartbeat = LocalWallpaperFrameHeartbeat.current
            val wallpaperResolution = LocalWallpaperResolution.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "壁纸帧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        wallpaperResolution == null -> "未接线"
                        wallpaperHeartbeat == null -> "未接线"
                        wallpaperHeartbeat > 0 -> "${'$'}{wallpaperHeartbeat}/s"
                        else -> wallpaperResolution.humanReason
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (lastReport == null) {
                Text(
                    text = "自本版本安装以来未捕获到崩溃",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                // 摘要：报告头五行（时间 / 版本 / 线程 / 设备 / 分隔线前）
                val summary = lastReport!!.lines()
                    .filter { it.isNotBlank() && !it.startsWith("═") }
                    .take(4)
                    .joinToString("\n")
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 主动作行（查看 / 下载）。清除是破坏性操作，单独一行与
                // 主动作拉开 —— 三键同行在 360dp 级窄屏会溢出。
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
                    OutlinedButton(onClick = { showFullReport = true }) {
                        Text("查看完整报告")
                    }
                    OutlinedButton(
                        enabled = !downloading,
                        onClick = { downloadReport() },
                    ) {
                        Text("下载报告")
                    }
                }
                Row {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 同款：清除键单独成行也保右手位
                    TextButton(
                        onClick = {
                            if (CrashGuard.clear(crashRoot)) {
                                lastReport = null
                                reportCount = 0
                            }
                        },
                    ) {
                        Text("清除记录", color = MaterialTheme.colorScheme.error)
                    }
                }
                // 导出结果反馈（成功 / 失败各一行人话，失败取 error 色）。
                if (downloadNote != null) {
                    Text(
                        text = downloadNote ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (downloadNoteError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }

    if (showFullReport && lastReport != null) {
        AlertDialog(
            onDismissRequest = { showFullReport = false },
            title = { Text("崩溃报告全文") },
            text = {
                Text(
                    text = lastReport!!,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            // 读全文时随手带走：dismiss 槽放「下载」，弹窗不自动关（导出
            // 结果反馈在卡片上，用户看完再关）。
            dismissButton = {
                TextButton(onClick = { downloadReport() }) { Text("下载") }
            },
            confirmButton = {
                TextButton(onClick = { showFullReport = false }) { Text("关闭") }
            },
        )
    }

}

/** 字节量人话化（v0.7.8）：整包体积显示在安装按钮上 —— 用户知道要下多大。 */
internal fun humanizeBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / 1024f / 1024f / 1024f)
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}
