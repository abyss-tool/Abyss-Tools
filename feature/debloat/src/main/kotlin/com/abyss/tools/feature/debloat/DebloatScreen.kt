package com.abyss.tools.feature.debloat

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.PrivilegeChannel
import com.abyss.tools.core.shell.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 两个页签：已安装的系统应用（可移除）/ 已移除可恢复。 */
private enum class DebloatTab(val label: String) {
    INSTALLED("已安装"),
    REMOVED("可恢复"),
}

/** 一次扫描的系统真值快照（两个列表均以系统为准，不维护本地历史）。 */
private data class DebloatSnapshot(
    val installedSystem: List<String>,
    val removed: List<String>,
)

/** 运行期角色保护查询结果：[packages] = 受保护的包，[failures] = 查询失败的角色数（如实上屏）。 */
private data class RuntimeProtection(val packages: Set<String>, val failures: Int)

/**
 * 运行期保护：本应用自身 + 默认桌面 / 默认输入法 / 默认拨号 / 活跃设备管理器。
 * 每项尽力而为 —— 查不到不冒充「已保护」，失败计数由页面如实提示。
 */
private fun runtimeProtection(context: Context): RuntimeProtection {
    val packages = mutableSetOf(context.packageName)
    var failures = 0
    val pm = context.packageManager

    @Suppress("DEPRECATION") // resolveActivity(flags=0)：targetSdk 28 口径，Int 形态全版本可用
    fun launcherPackage(): String? =
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName

    @Suppress("DEPRECATION")
    fun dialerPackage(): String? =
        pm.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName

    fun imePackage(): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')?.takeIf { it.isNotBlank() }

    fun adminPackages(): List<String> {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return emptyList()
        return dpm.activeAdmins.orEmpty().mapNotNull { admin ->
            runCatching { admin.packageName }.getOrNull()
        }
    }

    listOf<() -> List<String?>>(
        { listOf(launcherPackage()) },
        { listOf(dialerPackage()) },
        { listOf(imePackage()) },
        { adminPackages() },
    ).forEach { lookup ->
        val found = runCatching { lookup() }.getOrNull()
        if (found == null) {
            failures++
        } else {
            packages.addAll(found.filterNotNull())
        }
    }
    return RuntimeProtection(packages = packages, failures = failures)
}

/** 应用名解析（IO 线程）：已移除的包查不到 label 时如实回退包名，不编造名字。 */
private fun resolveLabels(context: Context, packages: Collection<String>): Map<String, String> {
    val pm = context.packageManager
    return packages.associateWith { pkg ->
        runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull() ?: pkg
    }
}

/**
 * 预装应用清理页 —— 免 Root 对当前用户移除系统应用（Shizuku `pm uninstall -k
 * --user 0`）并原样恢复（`install-existing`）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 「卸载」只对当前用户移除并**保留数据目录**（-k），APK 仍在 system 分区，
 *    随时可恢复；不做真卸载（会清数据，不可回滚）；
 *  - 「可恢复」列表 = 系统分区全集 − 当前用户已安装集（系统真值），不维护
 *    本地历史 —— OTA 重装后列表自动如实收敛；
 *  - 不内置任何「可卸载清单」（众包清单均为 GPL 系，不可再分发）：哪些能卸
 *    由用户自行判断，本工具只提供**保护名单**（静态核心包 + 运行期角色 +
 *    本应用）与读回验证；卸载后每次都以系统真值读回确认才报成功。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebloatScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var snapshot by remember { mutableStateOf<UiState<DebloatSnapshot>>(UiState.Loading) }
    var refreshing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(DebloatTab.INSTALLED) }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busyPackage by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var confirmTarget by remember { mutableStateOf<String?>(null) }
    val protection = remember { runtimeProtection(context) }

    /** 唯一扫描动作：两条只读列表命令 → 系统真值快照（任一失败即 Error，不展示半份）。 */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            val installed = gateway.exec(DebloatCommands.listSystemInstalled())
            val all = gateway.exec(DebloatCommands.listSystemAll())
            val installedResult = installed.getOrNull()
            val allResult = all.getOrNull()
            if (installedResult?.isSuccess != true || allResult?.isSuccess != true) {
                val reason = installed.exceptionOrNull()?.message
                    ?: all.exceptionOrNull()?.message
                    ?: installedResult?.stderr?.takeIf { it.isNotBlank() }
                    ?: allResult?.stderr?.takeIf { it.isNotBlank() }
                    ?: "系统拒绝了列表命令"
                snapshot = UiState.Error(reason)
            } else {
                val installedSet = DebloatCommands.parsePackageList(installedResult.stdout)
                val allSet = DebloatCommands.parsePackageList(allResult.stdout)
                val removed = DebloatCommands.removedSystem(allSet, installedSet)
                snapshot = UiState.Data(
                    DebloatSnapshot(
                        installedSystem = installedSet.sorted(),
                        removed = removed.sorted(),
                    ),
                )
            }
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    // 应用名解析：IO 线程，快照变化才重查。
    val current = (snapshot as? UiState.Data)?.value
    LaunchedEffect(current) {
        val value = current ?: return@LaunchedEffect
        labels = withContext(Dispatchers.IO) {
            resolveLabels(context, value.installedSystem + value.removed)
        }
    }

    /**
     * 系统写入 + 读回验证：[command] 下发成功后，用 [query] 读回并以
     * [verifiedWhen] 判定 —— 读不到或不符合预期一律按「未确认」上屏，
     * 绝不把「命令退出码 0」当成「已经生效」。
     */
    fun runVerified(pkg: String, label: String, command: String, query: String, verifiedWhen: (Set<String>) -> Boolean) {
        if (busyPackage != null) return
        busyPackage = pkg
        scope.launch {
            val applied = gateway.exec(command).getOrNull()?.isSuccess == true
            val readBack = gateway.exec(query).getOrNull()
            val verified = applied && readBack != null && readBack.isSuccess &&
                verifiedWhen(DebloatCommands.parsePackageList(readBack.stdout))
            notice = when {
                !applied -> Notice(false, "$label 被系统拒绝（命令未成功），请刷新后确认当前状态")
                readBack == null || !readBack.isSuccess ->
                    Notice(false, "$label 已下发但读回失败，请刷新确认当前状态")
                verified -> Notice(true, "$label 成功（已读回验证）")
                else -> Notice(false, "$label 已下发但读回未生效，请刷新确认当前状态")
            }
            busyPackage = null
            refresh()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DebloatHeader(title = "预装应用清理", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "gate") {
                ShizukuInlineWarn(shizukuStatus = shizukuStatus)
            }

            when (val state = snapshot) {
                UiState.Loading -> item(key = "loading") {
                    LoadingState(message = "正在扫描系统应用…")
                }

                is UiState.Error -> item(key = "error") {
                    ErrorState(
                        message = "扫描失败：${state.message}",
                        onRetry = { refresh() },
                    )
                }

                is UiState.Data -> {
                    val snap = state.value
                    val authorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true
                    val keyword = query.trim()

                    item(key = "toolbar") {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "系统分区共 ${snap.installedSystem.size + snap.removed.size} 个包" +
                                        "（已移除 ${snap.removed.size}）",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    // N-UI-002 FR-003：标题显式取色（onSurface）
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { refresh() }, enabled = !refreshing) {
                                    if (refreshing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "刷新",
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = "卸载只对当前用户移除并保留数据，可随时恢复",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    notice?.let { current ->
                        item(key = "notice") { NoticeBanner(notice = current) }
                    }

                    if (protection.failures > 0) {
                        item(key = "protection-partial") {
                            NoticeBanner(
                                notice = Notice(
                                    ok = false,
                                    text = "有 ${protection.failures} 项角色保护检查不可用，卸载前请自行确认",
                                ),
                            )
                        }
                    }

                    item(key = "tabs") {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            DebloatTab.entries.forEachIndexed { index, candidate ->
                                HudSegmentedButton(
                                    selected = tab == candidate,
                                    onClick = { tab = candidate },
                                    shape = SegmentedButtonDefaults.itemShape(index, DebloatTab.entries.size),
                                ) {
                                    val count = if (candidate == DebloatTab.INSTALLED) {
                                        snap.installedSystem.size
                                    } else {
                                        snap.removed.size
                                    }
                                    Text("${candidate.label} $count")
                                }
                            }
                        }
                    }

                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("按应用名或包名过滤") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                )
                            },
                            singleLine = true,
                        )
                    }

                    val pool = if (tab == DebloatTab.INSTALLED) snap.installedSystem else snap.removed
                    val visible = pool.filter { pkg ->
                        keyword.isEmpty() ||
                            pkg.contains(keyword, ignoreCase = true) ||
                            (labels[pkg] ?: pkg).contains(keyword, ignoreCase = true)
                    }

                    if (visible.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                title = if (tab == DebloatTab.INSTALLED) "没有匹配的系统应用" else "没有被移除的应用",
                                message = if (tab == DebloatTab.REMOVED) "当前用户下系统应用均在位，没有可恢复的条目" else "换个关键词试试",
                            )
                        }
                    } else {
                        items(visible, key = { it }) { pkg ->
                            DebloatRow(
                                pkg = pkg,
                                label = labels[pkg] ?: pkg,
                                mode = tab,
                                removable = DebloatCommands.canRemove(pkg, protection.packages),
                                busy = busyPackage == pkg,
                                enabled = busyPackage == null,
                                onRemove = { confirmTarget = pkg },
                                onRestore = {
                                    runVerified(
                                        pkg = pkg,
                                        label = "恢复",
                                        command = DebloatCommands.restore(pkg),
                                        query = DebloatCommands.isInstalledQuery(pkg),
                                        verifiedWhen = { read -> pkg in read },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    confirmTarget?.let { pkg ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = {
                Text(
                    text = "确认移除「${labels[pkg] ?: pkg}」？",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = "只对当前用户移除并保留数据，可在「可恢复」页签随时恢复" +
                        "（不影响系统分区 APK）但该应用会立刻从桌面与后台消失，" +
                        "依赖它的功能（推送 / 账户 / 小组件）会随之不可用",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmTarget = null
                        runVerified(
                            pkg = pkg,
                            label = "移除",
                            command = DebloatCommands.uninstallKeepData(pkg),
                            query = DebloatCommands.isInstalledQuery(pkg),
                            verifiedWhen = { read -> pkg !in read },
                        )
                    },
                ) {
                    Text("确认移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) {
                    Text("取消", color = MaterialTheme.colorScheme.primary)
                }
            },
        )
    }
}

/** 操作结果横幅载体：[ok] 决定色调，[text] 是人话结论（含读回验证结论）。 */
private data class Notice(val ok: Boolean, val text: String)

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见）──────

@Composable
private fun DebloatHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

/** Shizuku 门禁：未授权时诚实指引（已授权不渲染）。 */
@Composable
private fun ShizukuInlineWarn(shizukuStatus: ShizukuStatus) {
    val running = shizukuStatus as? ShizukuStatus.Running
    if (running?.authorized == true) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        StatusChip(
            text = PrivilegeChannel.gateTitle(shizukuStatus),
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = PrivilegeChannel.gateHint(shizukuStatus),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 结果 / 提示横幅：色调随结论，文字是人话（含「读回验证」口径）。 */
@Composable
private fun NoticeBanner(notice: Notice) {
    val tone = if (notice.ok) ChipTone.NEUTRAL else ChipTone.WARN
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(tone.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(
            text = if (notice.ok) "已验证" else "请注意",
            tone = tone,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = notice.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 单行：应用名 + 包名 + 动作。已安装页签：可移除 → 「移除」，受保护 → chip；
 * 可恢复页签：一律给「恢复」（恢复永远安全）。
 */
@Composable
private fun DebloatRow(
    pkg: String,
    label: String,
    mode: DebloatTab,
    removable: Boolean,
    busy: Boolean,
    enabled: Boolean,
    onRemove: () -> Unit,
    onRestore: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pkg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                busy -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )

                mode == DebloatTab.REMOVED ->
                    OutlinedButton(onClick = onRestore, enabled = enabled) { Text("恢复") }

                removable ->
                    OutlinedButton(onClick = onRemove, enabled = enabled) { Text("移除") }

                else -> StatusChip(text = "受保护", tone = ChipTone.NEUTRAL)
            }
        }
        Spacer(Modifier.size(6.dp))
        HorizontalDivider()
    }
}
