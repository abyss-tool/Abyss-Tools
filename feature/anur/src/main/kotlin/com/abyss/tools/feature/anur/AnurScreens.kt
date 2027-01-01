@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.abyss.tools.feature.anur

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurHashes
import com.abyss.tools.core.anur.AnurPackageReader
import com.abyss.tools.core.anur.AnurReadResult
import com.abyss.tools.core.anur.AnurRegistryPolicy
import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurModuleState
import com.abyss.tools.core.anur.AnurRegistryEntry
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 模块库（FEAT-048 · 第 5 个 tab「脚本」的根页）：两个页签 —— 「已安装」（已装模块列表 +
 * SAF 安装）与「模块仓库」（官方注册表在线浏览 / 安装 / 更新）；外加审计入口与 L1 同意对话。
 * 文案纪律（UI-001）：短句、无句号长文案；解释性长文本一律进注释。
 */

private enum class AnurLibraryTab(val label: String) { INSTALLED("已安装"), STORE("模块仓库") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnurScreen(
    repository: AnurModuleRepository,
    store: AnurStoreRepository,
    onOpenModule: (String) -> Unit,
    onOpenAudit: () -> Unit,
    bottomClearance: Dp,
    onBack: (() -> Unit)?,
) {
    val modules by repository.modules.collectAsState()
    var tab by remember { mutableStateOf(AnurLibraryTab.INSTALLED) }
    // 装机记录变化 → 仓库页签的「已安装 / 可更新」标记重算（不重新拉索引）
    LaunchedEffect(modules) { store.reconcile() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installNote by remember { mutableStateOf<String?>(null) }
    // 装完待征求 L1 同意的模块队列（「全部更新」可能一次装多个，逐个弹）
    var pendingL1 by remember { mutableStateOf<List<String>>(emptyList()) }
    var installing by remember { mutableStateOf(false) }
    var updatingAll by remember { mutableStateOf(false) }

    /**
     * 安装一个模块包并回报结果。读文件、验签、自检都可能要几秒，全部放后台线程（自检上限 5 秒，
     * 在主线程上跑会卡住界面）；结果回主线程弹提示。来源有四个：SAF 选的文件、文件管理器
     * 「打开方式」送来的包、模块仓库下载的包、随 APK 内置的包 —— 几条路在这里汇成一条安装链。
     * 返回是否装上（「全部更新」据此计数）。
     */
    suspend fun installBytes(bytes: ByteArray?): Boolean {
        val result = withContext(Dispatchers.IO) { bytes?.let(repository::install) }
        withContext(Dispatchers.Main) {
            installing = false
            when {
                bytes == null -> installNote = "读取文件失败"
                result is AnurInstallResult.Installed -> {
                    // 批量更新时逐个弹窗太吵：批次进行中只记成功，结束一并汇报
                    if (!updatingAll) installNote = if (result.replaced) "已升级到 ${result.record.version}" else "已安装 ${result.record.name}"
                    if (result.record.id !in pendingL1) pendingL1 = pendingL1 + result.record.id
                }
                result is AnurInstallResult.Rejected -> installNote = "拒绝安装：${result.detail}"
                result is AnurInstallResult.Failed -> installNote = "安装失败：${result.message}"
            }
        }
        return result is AnurInstallResult.Installed
    }

    fun installPackage(bytes: ByteArray?) {
        installing = true
        scope.launch { installBytes(bytes) }
    }

    /**
     * 模块仓库安装：内置模块直接用 APK 里的那份字节（字节数 / 哈希 / 清单 ↔ 条目必须与仓库登记一致），
     * 其余先下载并核对字节（字节数 / SHA-256 / 包内清单 ↔ 条目），再走与侧载完全相同的安装链。
     * 返回 null = 装上了；否则是人话原因。
     */
    suspend fun installFromStore(entry: AnurRegistryEntry): String? {
        val bundled = withContext(Dispatchers.IO) { bundledBytes(context, entry) }
        val bytes = bundled ?: when (val fetched = store.fetchPackage(entry)) {
            is AnurPackageResult.Fetched -> fetched.bytes
            is AnurPackageResult.Failed -> return fetched.reason
        }
        return if (installBytes(bytes)) null else "${entry.name}：${installNote ?: "未能安装"}"
    }

    fun updateAll(entries: List<AnurRegistryEntry>) {
        updatingAll = true
        scope.launch {
            val problems = mutableListOf<String>()
            for (entry in entries) installFromStore(entry)?.let { problems += it }
            updatingAll = false
            val summary = "已更新 ${entries.size - problems.size} / ${entries.size} 个模块"
            installNote = if (problems.isEmpty()) summary else summary + "\n未完成：" + problems.joinToString("\n")
        }
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "没有能打开链接的应用", Toast.LENGTH_SHORT).show() }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            installPackage(runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull())
        }
    }

    // 文件管理器「打开方式」送来的包（AnurOpenActivity 已让用户确认过）：模块库页认领一次
    val pendingInstall by AnurRuntimeHub.pendingInstall.collectAsState()
    LaunchedEffect(pendingInstall) {
        AnurRuntimeHub.claimInstall()?.let { installPackage(it.bytes) }
    }

    val refreshing by remember { derivedStateOf { store.state.value is UiState.Loading } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("脚本", color = MaterialTheme.colorScheme.onSurface) },
                actions = {
                    if (tab == AnurLibraryTab.STORE) {
                        TextButton(onClick = { scope.launch { store.refresh() } }, enabled = !refreshing) { Text("刷新") }
                    }
                    TextButton(onClick = onOpenAudit) { Text("审计") }
                    // 文件管理器给 .anur 报的 MIME 五花八门（zip / octet-stream / 空），放开过滤靠安装器自己验
                    if (tab == AnurLibraryTab.INSTALLED) {
                        TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !installing) { Text("安装") }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                AnurLibraryTab.entries.forEachIndexed { index, option ->
                    HudSegmentedButton(
                        selected = tab == option,
                        onClick = { tab = option },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = AnurLibraryTab.entries.size),
                        label = {
                            Text(
                                text = option.label,
                                style = if (tab == option) {
                                    MaterialTheme.typography.labelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                            )
                        },
                    )
                }
            }
            if (tab == AnurLibraryTab.STORE) {
                AnurStoreTab(
                    store = store,
                    onInstall = { entry ->
                        installing = true
                        scope.launch {
                            try {
                                installFromStore(entry)?.let { reason -> installNote = reason }
                            } finally {
                                installing = false
                            }
                        }
                    },
                    onOpenModule = onOpenModule,
                    onUpdateAll = { entries -> updateAll(entries) },
                    onOpenUrl = openUrl,
                    updatingAll = updatingAll,
                    bottomClearance = bottomClearance,
                )
            } else if (modules.isEmpty()) {
                InstalledEmptyBlock(bottomClearance)
            } else {
                InstalledList(
                    modules = modules,
                    repository = repository,
                    onOpenModule = onOpenModule,
                    bottomClearance = bottomClearance,
                )
            }
        }
    }
    if (installNote != null) {
        AlertDialog(
            onDismissRequest = { installNote = null },
            confirmButton = { TextButton(onClick = { installNote = null }) { Text("知道了") } },
            title = { Text("安装结果") },
            text = { Text(installNote ?: "") },
        )
    }
    // 队首模块有尚未同意的 L1 标签才弹（装完即问，拒绝不拦安装 —— 用的时候才拦）；没有要问的就出队看下一个
    pendingL1.firstOrNull()?.let { moduleId ->
        val l1Tags = repository.describe(moduleId)
            ?.let { (record, manifest) -> manifest.capabilities.filter { it !in record.l1Consented && AnurRiskTags.isL1(it) } }
            .orEmpty()
        LaunchedEffect(moduleId, l1Tags.isEmpty()) {
            if (l1Tags.isEmpty() && pendingL1.firstOrNull() == moduleId) pendingL1 = pendingL1.drop(1)
        }
        if (l1Tags.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { pendingL1 = pendingL1.dropWhile { it == moduleId } },
                title = { Text("允许模块修改系统设置") },
                text = {
                    Column {
                        l1Tags.forEach { tag ->
                            Text("· $tag（${AnurRiskTags.summaryOf(tag)}）", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "修改会在时限内自动恢复",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        repository.grantL1(moduleId, l1Tags)
                        pendingL1 = pendingL1.dropWhile { it == moduleId }
                    }) { Text("允许") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingL1 = pendingL1.dropWhile { it == moduleId } }) { Text("先不要") }
                },
            )
        }
    }
}

/**
 * 内置模块的字节 APK 里本来就有（整包哈希命中固定表 [AnurBuiltinPins]）：从「模块仓库」重装时
 * 直接读资产，不必再经网络（github.com 在部分地区不可达）。资产必须与仓库登记的 SHA-256 逐位
 * 一致，否则仍按普通条目下载 —— 不以「随包」为由放行任何不同的字节。读不到返回 null。
 */
internal fun bundledBytes(context: Context, entry: AnurRegistryEntry): ByteArray? {
    val asset = AnurBuiltinPins.assetNameFor(entry.download.sha256) ?: return null
    val bytes = runCatching {
        context.assets.open("${AnurBuiltinPins.ASSET_DIR}/$asset").use { it.readBytes() }
    }.getOrNull() ?: return null
    return acceptBundled(bytes, entry)
}

/**
 * 随包字节要同时满足字节数与 SHA-256 与仓库登记一致，且包内清单与条目逐项相符（与下载路径同一道关：
 * [com.abyss.tools.core.anur.AnurRegistryPolicy.packageMismatch]），才算「就是登记的那个包」；任一不满足返回 null。
 */
internal fun acceptBundled(bytes: ByteArray, entry: AnurRegistryEntry): ByteArray? {
    if (bytes.size.toLong() != entry.download.sizeBytes || AnurHashes.sha256Hex(bytes) != entry.download.sha256) return null
    return when (val read = AnurPackageReader.read(bytes)) {
        is AnurReadResult.Rejected -> null
        is AnurReadResult.Read -> bytes.takeIf { AnurRegistryPolicy.packageMismatch(read.pkg.manifest, entry) == null }
    }
}

/** 「已安装」页签的空态。 */
@Composable
private fun InstalledEmptyBlock(bottomClearance: Dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomClearance)
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader(title = "模块库")
        Text(
            "还没有模块",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Text(
            "点右上角「安装」选择 .anur 模块包",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            "或切到「模块仓库」在线安装",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Text(
            "格式：ANUR-1（纯 ZIP + Ed25519 作者签名）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
}

/** 「已安装」页签的列表。 */
@Composable
private fun InstalledList(
    modules: List<AnurModuleRecord>,
    repository: AnurModuleRepository,
    onOpenModule: (String) -> Unit,
    bottomClearance: Dp,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = bottomClearance),
    ) {
        item { SectionHeader(title = "模块库（${modules.size}）") }
        items(modules, key = { it.id }) { record ->
            // 读图标要开包（整包校验），放 IO 线程；模块升级后按新版本重读
            val icon by produceState<ByteArray?>(initialValue = null, record.id, record.version) {
                value = withContext(Dispatchers.IO) { runCatching { repository.icon(record.id) }.getOrNull() }
            }
            ModuleCard(
                record = record,
                icon = icon,
                onClick = { onOpenModule(record.id) },
                onToggle = { repository.enable(record.id, it) },
                onUninstall = { repository.uninstall(record.id) },
            )
        }
    }
}

@Composable
private fun ModuleCard(
    record: AnurModuleRecord,
    icon: ByteArray?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit,
) {
    var confirmUninstall by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModuleIcon(icon, record.name, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(record.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${record.version} · ${record.authorName}${if (record.builtin) " · 内置" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusChip(text = record.status.moduleState.label, tone = stateTone(record.status.moduleState))
                Spacer(Modifier.width(10.dp))
                Switch(checked = record.status.enabled, onCheckedChange = onToggle)
            }
            if (record.triggers.isNotEmpty()) {
                Text(
                    "触发：" + record.triggers.joinToString("，"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { confirmUninstall = true }) { Text("卸载") }
            }
        }
    }
    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("卸载 ${record.name}") },
            text = { Text("模块与它的本地数据都会删除") },
            confirmButton = {
                TextButton(onClick = {
                    onUninstall()
                    confirmUninstall = false
                }) { Text("卸载") }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text("取消") } },
        )
    }
}

internal fun stateTone(state: AnurModuleState) = when (state) {
    AnurModuleState.IDLE, AnurModuleState.VERIFIED -> com.abyss.tools.core.designsystem.component.ChipTone.OK
    AnurModuleState.RUNNING -> com.abyss.tools.core.designsystem.component.ChipTone.INFO
    AnurModuleState.CRASHED -> com.abyss.tools.core.designsystem.component.ChipTone.WARN
    else -> com.abyss.tools.core.designsystem.component.ChipTone.NEUTRAL
}
