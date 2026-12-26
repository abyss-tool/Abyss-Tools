@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.abyss.tools.feature.anur

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurAuditEntry
import com.abyss.tools.core.anur.AnurCapabilities
import com.abyss.tools.core.anur.AnurCapAvailability
import com.abyss.tools.core.anur.AnurCapState
import com.abyss.tools.core.anur.AnurCapStatus
import com.abyss.tools.core.anur.AnurCard
import com.abyss.tools.core.anur.AnurCardFile
import com.abyss.tools.core.anur.AnurCardFiles
import com.abyss.tools.core.anur.AnurCardItem
import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.core.anur.AnurInstance
import com.abyss.tools.core.anur.AnurLinks
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurModuleState
import com.abyss.tools.core.anur.AnurParam
import com.abyss.tools.core.anur.AnurParamValues
import com.abyss.tools.core.anur.AnurPlanAction
import com.abyss.tools.core.anur.AnurRisk
import com.abyss.tools.core.anur.AnurRunPlan
import com.abyss.tools.core.anur.AnurScriptResult
import com.abyss.tools.core.anur.AnurTriggerPresets
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 模块库（FEAT-048 · 第 5 个 tab「脚本」的根页）：已装模块列表 + .anur 安装
 * （SAF 选择 → 安装 → L1 同意对话）+ 审计入口。文案纪律（UI-001）：短句、
 * 无句号长文案；解释性长文本一律进注释。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnurScreen(
    repository: AnurModuleRepository,
    onOpenModule: (String) -> Unit,
    onOpenAudit: () -> Unit,
    bottomClearance: Dp,
    onBack: (() -> Unit)?,
) {
    val modules by repository.modules.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installNote by remember { mutableStateOf<String?>(null) }
    var pendingL1Module by remember { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf(false) }

    /**
     * 安装一个模块包。读文件、验签、自检都可能要几秒，全部放后台线程（自检上限 5 秒，
     * 在主线程上跑会卡住界面）；结果回主线程弹提示。来源有两个：SAF 选的文件，以及
     * 文件管理器「打开方式」送来的包 —— 两条路在这里汇成一条。
     */
    val installPackage: (ByteArray?) -> Unit = { bytes ->
        installing = true
        scope.launch(Dispatchers.IO) {
            val result = bytes?.let(repository::install)
            withContext(Dispatchers.Main) {
                installing = false
                when {
                    bytes == null -> installNote = "读取文件失败"
                    result is AnurInstallResult.Installed -> {
                        installNote = if (result.replaced) "已升级到 ${result.record.version}" else "已安装 ${result.record.name}"
                        pendingL1Module = result.record.id
                    }
                    result is AnurInstallResult.Rejected -> installNote = "拒绝安装：${result.detail}"
                    result is AnurInstallResult.Failed -> installNote = "安装失败：${result.message}"
                }
            }
        }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("脚本", color = MaterialTheme.colorScheme.onSurface) },
                actions = {
                    TextButton(onClick = onOpenAudit) { Text("审计") }
                    // 文件管理器给 .anur 报的 MIME 五花八门（zip / octet-stream / 空），放开过滤靠安装器自己验
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !installing) { Text("安装") }
                },
            )
        },
    ) { padding ->
        if (modules.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(bottom = bottomClearance)
                    .verticalScroll(rememberScrollState()),
            ) {
                SectionHeader(title = "模块库")
                EmptyState(
                    title = "还没有模块",
                    message = "点右上角「安装」选择 .anur 模块包（ANUR-1 · 纯 ZIP · Ed25519 作者签名）",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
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
    }
    if (installNote != null) {
        AlertDialog(
            onDismissRequest = { installNote = null },
            confirmButton = { TextButton(onClick = { installNote = null }) { Text("知道了") } },
            title = { Text("安装结果") },
            text = { Text(installNote ?: "") },
        )
    }
    pendingL1Module?.let { moduleId ->
        // 有 L1 标签且尚未同意才弹（装完即问，拒绝不拦安装 —— 用的时候才拦）
        val l1Tags = repository.describe(moduleId)
            ?.let { (record, manifest) -> manifest.capabilities.filter { it !in record.l1Consented && AnurRiskTags.isL1(it) } }
            .orEmpty()
        if (l1Tags.isEmpty()) {
            pendingL1Module = null
        } else {
            AlertDialog(
                onDismissRequest = { pendingL1Module = null },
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
                        pendingL1Module = null
                    }) { Text("允许") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingL1Module = null }) { Text("先不要") }
                },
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

private fun stateTone(state: AnurModuleState) = when (state) {
    AnurModuleState.IDLE, AnurModuleState.VERIFIED -> com.abyss.tools.core.designsystem.component.ChipTone.OK
    AnurModuleState.RUNNING -> com.abyss.tools.core.designsystem.component.ChipTone.INFO
    AnurModuleState.CRASHED -> com.abyss.tools.core.designsystem.component.ChipTone.WARN
    else -> com.abyss.tools.core.designsystem.component.ChipTone.NEUTRAL
}

/**
 * 模块详情与运行容器：清单信息（能力 / 风险）、动作按钮、L1 / L2 同意链路、
 * 容器（卡片 DSL 渲染 + 状态补丁）与 Playground。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnurDetailScreen(
    moduleId: String,
    registry: AnurRegistry,
    onBack: () -> Unit,
) {
    val repository = registry.repository
    // 清单只读一次；装机记录跟仓库流走（授权、启停之后页面立刻跟着变）
    val described = remember(moduleId) { repository.describe(moduleId) }
    val records by repository.modules.collectAsState()
    var sessionActions by remember(moduleId) { mutableStateOf(setOf<String>()) }
    var lastResult by remember { mutableStateOf<AnurScriptResult?>(null) }
    // 容器初始卡片 = 清单声明（ui.card），脚本渲染后覆盖
    var cardJson by remember(moduleId) { mutableStateOf(described?.second?.ui?.card?.toString()) }
    var patchJson by remember { mutableStateOf<String?>(null) }
    var consentAsk by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var consentContinuation by remember { mutableStateOf<kotlinx.coroutines.CancellableContinuation<Boolean>?>(null) }
    var playgroundSource by remember { mutableStateOf("anur.ui.toast({ text: 'hello' });\n({ ok: true })") }
    var playgroundBusy by remember { mutableStateOf(false) }
    // 会话入口与生效参数：卡片控件回写、深链 / 卡片都会带着新值重开会话
    var faceId by remember(moduleId) { mutableStateOf(described?.second?.sessionFace()?.id ?: "default") }
    var paramValues by remember(moduleId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var paramBusy by remember { mutableStateOf(false) }
    var openNote by remember { mutableStateOf<String?>(null) }
    var sessionOpened by remember(moduleId) { mutableStateOf(false) }
    var shareOpen by remember { mutableStateOf(false) }
    var presetOpen by remember { mutableStateOf(false) }
    // 这次运行实际采用的方案与实际在跑的入口（降级方案换了入口时，用户点开的入口不变）
    var sessionPlan by remember(moduleId) { mutableStateOf<AnurRunPlan?>(null) }
    var runningFace by remember(moduleId) { mutableStateOf<String?>(null) }
    // 这个模块还没恢复的系统修改：跟着登记簿版本走，到期自动恢复后这一块同步消失
    val revertVersion by registry.reverts.version.collectAsState()
    val pendingReverts = remember(moduleId, revertVersion) { registry.reverts.forModule(moduleId) }
    var revertBusy by remember { mutableStateOf(false) }
    val pendingOpen by AnurRuntimeHub.pendingOpen.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // 导出 .anurcard：模块 + 当前入口的参数快照（SAF 选位置，默认文件名 <模块 id>.anurcard）
    val exportCard = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ANUR_CARD_MIME)) { uri ->
        val record = described?.first ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val card = AnurCardFile(
            module = moduleId,
            version = record.version,
            name = record.name,
            face = faceId,
            params = paramValues,
        )
        val text = AnurCardFiles.encode(card)
        scope.launch(Dispatchers.IO) {
            val written = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            }.isSuccess
            openNote = if (written) "卡带已导出" else "卡带导出失败"
        }
    }

    // 本页对该模块的仓库调用排成一条队：回写参数会重开会话，不能与跑动作交错
    val calls = remember { Dispatchers.Default.limitedParallelism(1) }
    val runAction: (String) -> Unit = { action ->
        scope.launch(calls) {
            lastResult = repository.runAction(moduleId, action)
            paramValues = repository.sessionOf(moduleId)?.host?.params ?: paramValues
        }
    }
    // 会话开起来之后同步页面状态：动作、生效参数，以及这次实际采用的方案与入口
    val adopt: (AnurSessionResult.Opened) -> Unit = { opened ->
        sessionActions = opened.session.actions
        paramValues = opened.session.host.params
        sessionPlan = opened.session.plan
        runningFace = opened.session.faceId
    }
    val applyParam: (String, String) -> Unit = { name, value ->
        paramBusy = true
        scope.launch(calls) {
            val result = repository.applyCardParam(moduleId, faceId, name, value)
            paramBusy = false
            when (result) {
                is AnurSessionResult.Opened -> adopt(result)
                is AnurSessionResult.Failed -> openNote = result.reason
            }
        }
    }
    /** 套用清单里的一组预设（instances[]）：整组参数写入当前入口后重开会话。 */
    val applyInstance: (String) -> Unit = { instanceId ->
        paramBusy = true
        scope.launch(calls) {
            val result = repository.applyInstance(moduleId, faceId, instanceId)
            paramBusy = false
            when (result) {
                is AnurSessionResult.Opened -> adopt(result)
                is AnurSessionResult.Failed -> openNote = result.reason
            }
        }
    }
    /** 不等到期，现在就把这个模块改过的系统设置恢复回去。 */
    val restoreNow: () -> Unit = {
        revertBusy = true
        scope.launch(calls) {
            val count = repository.restoreNow(moduleId)
            revertBusy = false
            openNote = if (count > 0) "已恢复 $count 项修改" else "没有恢复成功：确认 Shizuku 已连接后重试"
        }
    }

    // 会话：进页打开，离页关闭。外部打开请求（anur:// 深链 / .anurcard 卡带）到了就
    // 带着入口与参数重开 —— 只重开，不替用户点任何动作。授权后同理重开（旧会话
    // 带的同意集合已经过期）。
    val openSession: (AnurOpenRequest?) -> Unit = { request ->
        scope.launch(calls) {
            request?.faceId?.let { faceId = it }
            val result = if (request != null) {
                repository.applyParams(moduleId, faceId, request.params)
            } else {
                repository.openSession(moduleId, faceId)
            }
            sessionOpened = true
            when (result) {
                is AnurSessionResult.Opened -> {
                    adopt(result)
                    request?.cardName?.let { openNote = "已打开卡片「$it」" }
                }
                is AnurSessionResult.Failed -> openNote = result.reason
            }
        }
    }
    LaunchedEffect(moduleId, pendingOpen) {
        val request = AnurRuntimeHub.claimOpen(moduleId)
        if (request == null && sessionOpened) return@LaunchedEffect
        openSession(request)
    }
    // 容器事件（只看本模块当前在跑的入口）
    LaunchedEffect(moduleId) {
        repository.uiEvents.collect { event ->
            if (event.moduleId != moduleId) return@collect
            // 降级换了入口时，出卡片的是那个入口，不是用户点开的那个
            val current = runningFace ?: faceId
            when (event) {
                is AnurUiEvent.Card -> if (event.faceId == current) cardJson = event.json
                is AnurUiEvent.State -> if (event.faceId == current) patchJson = event.json
            }
        }
    }
    // L2 逐次确认桥：网关问 → 弹对话 → 用户点
    LaunchedEffect(moduleId) {
        registry.consent.attach { id, tag, summary ->
            suspendCancellableCoroutine { cont ->
                consentContinuation = cont
                consentAsk = Triple(id, tag, summary)
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(moduleId) {
        onDispose {
            registry.consent.detach()
            repository.closeSession(moduleId)
        }
    }

    if (described == null) {
        Scaffold(topBar = { TopAppBar(title = { Text("模块", color = MaterialTheme.colorScheme.onSurface) }, navigationIcon = { TextButton(onClick = onBack) { Text("返回") } }) }) { padding ->
            Text("模块不存在", Modifier.padding(padding).padding(16.dp), color = MaterialTheme.colorScheme.onSurface)
        }
        return
    }
    val manifest = described.second
    // 装机记录取流里的最新值：授权、启停之后「待授权」区与状态立刻跟着变，不用退出重进
    val record = records.firstOrNull { it.id == moduleId } ?: described.first
    val l1Pending = manifest.capabilities.filter { it !in record.l1Consented && AnurRiskTags.isL1(it) }
    // 本机可用性：会话每开一次重估一遍（权限源可能刚连上），逐条能力打勾
    val capStatuses = remember(manifest, sessionPlan, faceId) {
        AnurCapAvailability.forManifest(manifest, AnurCapabilities, registry.executor.availability)
    }
    // 运行方案：会话开着就看它实际采用的；还没开就按当前入口与参数预判 —— 页面写的和真跑的一致
    val previewPlan = remember(manifest, faceId, paramValues) {
        repository.plan(manifest, faceId, AnurParamValues.resolve(manifest, base = paramValues))
    }
    val plan = sessionPlan ?: previewPlan
    val icon by produceState<ByteArray?>(initialValue = null, moduleId, record.version) {
        value = withContext(Dispatchers.IO) { runCatching { repository.icon(moduleId) }.getOrNull() }
    }
    val actualFace = runningFace
    val instances = manifest.instances.orEmpty()
    // 预设写到的每个参数都等于当前生效值，才算「正用着这组预设」
    val activeInstance = instances.firstOrNull { instance ->
        instance.params.isNotEmpty() &&
            instance.params.all { (name, value) -> paramValues[name] == manifest.params[name]?.coerce(value) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(record.name, color = MaterialTheme.colorScheme.onSurface) },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                actions = {
                    TextButton(onClick = { shareOpen = true }) { Text("分享") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                SectionHeader(title = "信息")
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ModuleIcon(icon, record.name, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(record.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${record.version} · ${manifest.kindLabel} · ${record.authorName}${if (record.builtin) "（内置）" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                InfoLine("模块", manifest.id)
                record.selftest?.let { InfoLine("自检", it.summary) }
                InfoLine("入口", faceId)
                if (actualFace != null && actualFace != faceId) InfoLine("运行入口", actualFace)
            }
            if (l1Pending.isNotEmpty()) {
                item {
                    SectionHeader(title = "待授权")
                    Text(
                        "模块声明了写系统状态的能力",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    l1Pending.forEach { tag ->
                        Text(
                            "· $tag（${AnurRiskTags.summaryOf(tag)}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    TextButton(onClick = {
                        // 同意后旧会话作废（它带的同意集合已经过期）：立刻按新的同意重开
                        repository.grantL1(moduleId, l1Pending)
                        openSession(null)
                    }) { Text("允许这些修改") }
                }
            }
            item { SectionHeader(title = "能力（${manifest.capabilities.size}）") }
            items(capStatuses, key = { it.tag }) { status ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            status.state.mark,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (status.usable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            status.tag,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            AnurRiskTags.riskLabel(status.tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    status.deviceNote(record)?.let { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp),
                        )
                    }
                }
            }
            if (plan.action != AnurPlanAction.RUN) {
                // 降级 / 换入口 / 停止：原因用规划器的人话，和真跑起来之后的提示是同一句
                item {
                    Text(
                        plan.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (plan.action == AnurPlanAction.ABORT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (instances.isNotEmpty()) {
                item { SectionHeader(title = "预设") }
                item {
                    PresetRow(
                        activeName = activeInstance?.name,
                        onOpen = { presetOpen = true },
                    )
                }
            }
            item { SectionHeader(title = "运行") }
            if (sessionActions.isEmpty()) {
                item {
                    Text(
                        "入口没有注册动作",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            } else {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sessionActions.forEach { action ->
                            OutlinedButton(onClick = { runAction(action) }, enabled = !paramBusy) { Text(action) }
                        }
                    }
                }
            }
            lastResult?.let { result ->
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(
                            if (result.ok) "返回：${result.value ?: "（无返回值）"}" else "出错：${result.error}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            if (pendingReverts.isNotEmpty()) {
                item(key = "reverts") {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "有 ${pendingReverts.size} 项系统修改待恢复",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            pendingReverts.forEach { ticket ->
                                Text(
                                    "${ticket.kindLabel} · ${formatTime(ticket.dueAtMs)} 自动恢复",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = restoreNow, enabled = !revertBusy) { Text("立即恢复") }
                        }
                    }
                }
            }
            item { SectionHeader(title = "容器") }
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        if (cardJson == null) {
                            Text("模块还没有渲染卡片", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            AnurCardPreview(
                                json = cardJson!!,
                                patch = patchJson,
                                host = AnurCardHost(
                                    params = paramValues,
                                    schemas = manifest.params,
                                    enabled = !paramBusy,
                                    onParam = applyParam,
                                    onAction = runAction,
                                ),
                            )
                        }
                    }
                }
            }
            item { SectionHeader(title = "Playground") }
            item {
                OutlinedTextField(
                    value = playgroundSource,
                    onValueChange = { playgroundSource = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(140.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    label = { Text("JS 片段") },
                )
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            playgroundBusy = true
                            scope.launch(calls) {
                                lastResult = repository.runSnippet(moduleId, playgroundSource)
                                paramValues = repository.sessionOf(moduleId)?.host?.params ?: paramValues
                                playgroundBusy = false
                            }
                        },
                        enabled = !playgroundBusy,
                    ) { Text("运行") }
                    Spacer(Modifier.width(12.dp))
                    if (playgroundBusy) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp))
                }
            }
        }
    }

    if (instances.isNotEmpty() && presetOpen) {
        PresetSheet(
            instances = instances,
            activeId = activeInstance?.id,
            busy = paramBusy,
            onApply = applyInstance,
            onDismiss = { presetOpen = false },
        )
    }

    consentAsk?.let { (id, tag, summary) ->
        AlertDialog(
            onDismissRequest = {
                consentContinuation?.resumeWith(Result.success(false))
                consentContinuation = null
                consentAsk = null
            },
            title = { Text("模块请求敏感操作") },
            text = {
                Column {
                    Text("模块：$id")
                    Text("能力：$tag")
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    consentContinuation?.resumeWith(Result.success(true))
                    consentContinuation = null
                    consentAsk = null
                }) { Text("允许一次") }
            },
            dismissButton = {
                TextButton(onClick = {
                    consentContinuation?.resumeWith(Result.success(false))
                    consentContinuation = null
                    consentAsk = null
                }) { Text("拒绝") }
            },
        )
    }
    if (shareOpen) {
        AlertDialog(
            onDismissRequest = { shareOpen = false },
            title = { Text("分享当前玩法") },
            text = {
                Text(
                    "链接只含模块 id 与参数，收到的人需已安装「${manifest.id}」",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    // 参数值里带逗号的进不了链接（链接以逗号分项），宁可少带也不带出坏链接
                    val link = AnurLinks.build(moduleId, paramValues.filterValues { ',' !in it }, faceId)
                    clipboard.setText(AnnotatedString(link))
                    shareOpen = false
                    openNote = "链接已复制"
                }) { Text("复制链接") }
            },
            dismissButton = {
                TextButton(onClick = {
                    shareOpen = false
                    exportCard.launch("$moduleId.anurcard")
                }) { Text("导出卡带") }
            },
        )
    }
    if (openNote != null) {
        AlertDialog(
            onDismissRequest = { openNote = null },
            confirmButton = { TextButton(onClick = { openNote = null }) { Text("知道了") } },
            text = { Text(openNote ?: "") },
        )
    }
}

/** 预设摘要行：当前套用的预设名 + 展开箭头（点击进弹层）。 */
@Composable
private fun PresetRow(
    activeName: String?,
    onOpen: () -> Unit,
) {
    val summary = if (activeName != null) "正用「$activeName」" else "还没套用预设"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable { onOpen() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "预设",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = AbyssIcons.icon("tune"),
            contentDescription = "打开预设",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 预设弹层：instances[] 单选分段（点选即套用并关闭）。 */
@Composable
private fun PresetSheet(
    instances: List<AnurInstance>,
    activeId: String?,
    busy: Boolean,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "预设",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            SectionHeader(title = "选一组参数")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                instances.forEachIndexed { index, instance ->
                    HudSegmentedButton(
                        selected = instance.id == activeId,
                        onClick = {
                            if (!busy) {
                                onApply(instance.id)
                                onDismiss()
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = instances.size),
                    ) {
                        Text(instance.name)
                    }
                }
            }
            Text(
                text = "套用会整组写入参数并重开会话",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
        Text(
            label,
            Modifier.width(56.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** 能力行下面的补充说明：能用且不用授权的不解释；其余写清差在哪（待授权 / 缺权限源 / 系统版本 / 宿主不支持）。 */
private fun AnurCapStatus.deviceNote(record: AnurModuleRecord): String? = when (state) {
    AnurCapState.AVAILABLE -> null
    AnurCapState.CONSENTED -> if (tag in record.l1Consented) null else "待授权：$summary"
    AnurCapState.NEED_PROVIDER, AnurCapState.NEED_SDK, AnurCapState.UNKNOWN -> state.label + (note?.let { "：$it" } ?: "")
}

/** 模块图标：包内 PNG（解码前先看尺寸，见 AnurIcons.kt）；没有图标就画模块名首字。 */
@Composable
private fun ModuleIcon(bytes: ByteArray?, name: String, size: Dp) {
    val bitmap = remember(bytes) { bytes?.let(::decodeModuleIcon) }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(name.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 卡片的交互出口：参数回写与动作触发。没接（只读预览）时控件照常显示、不可操作。 */
class AnurCardHost(
    val params: Map<String, String> = emptyMap(),
    val schemas: Map<String, AnurParam> = emptyMap(),
    val enabled: Boolean = false,
    val onParam: ((name: String, value: String) -> Unit)? = null,
    val onAction: ((action: String) -> Unit)? = null,
)

/** .anurcard 的 MIME 类型（导出用；清单里的文件入口按它和扩展名两头认）。 */
const val ANUR_CARD_MIME = "application/vnd.anur.card+json"

/**
 * 卡片 DSL 渲染（10 种控件的呈现层，控件模型来自 AnurCard.parse）：
 *  - `bind` 模板用状态补丁（anur.ui.state）渲染，变量缺失显示「—」；
 *  - slider / switch / select 绑定清单参数，改动经 [AnurCardHost.onParam] 回写；
 *  - button 经 [AnurCardHost.onAction] 触发脚本注册的动作。
 * 没接 host 时只读呈现（默认值 / 当前值照常显示）。
 */
@Composable
fun AnurCardPreview(json: String, patch: String?, host: AnurCardHost = AnurCardHost()) {
    val items = remember(json) {
        runCatching { AnurCard.parse(Json.parseToJsonElement(json)) }.getOrDefault(emptyList())
    }
    val state = remember(patch) { cardState(patch) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { AnurCardItemView(it, state, host) }
    }
}

/** 状态补丁 JSON → 模板变量表：布尔、数字还原成原生类型（AnurCard.format 据此排版）。 */
private fun cardState(patch: String?): Map<String, Any?> =
    patch
        ?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        ?.mapValues { (_, value) -> cardValue(value) }
        .orEmpty()

private fun cardValue(value: JsonElement): Any? = when (value) {
    is JsonNull -> null
    is JsonPrimitive -> when {
        value.isString -> value.content
        value.booleanOrNull != null -> value.booleanOrNull
        value.doubleOrNull != null -> value.doubleOrNull
        else -> value.content
    }
    else -> value.toString()
}

@Composable
private fun AnurCardItemView(item: AnurCardItem, state: Map<String, Any?>, host: AnurCardHost) {
    val colors = MaterialTheme.colorScheme
    when (item) {
        is AnurCardItem.Divider -> HorizontalDivider()
        is AnurCardItem.Status -> Row(verticalAlignment = Alignment.CenterVertically) {
            item.label?.let {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Text(AnurCard.render(item.bind, state), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        }
        is AnurCardItem.Note -> Text(
            AnurCard.render(item.text ?: item.bind.orEmpty(), state),
            style = MaterialTheme.typography.bodySmall,
            color = if (item.tone == "warn") colors.error else colors.onSurfaceVariant,
        )
        is AnurCardItem.Text -> Text(
            AnurCard.render(item.bind, state),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        is AnurCardItem.Progress -> Row(verticalAlignment = Alignment.CenterVertically) {
            item.label?.let {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
            }
            val raw = AnurCard.render(item.bind, state).toDoubleOrNull() ?: 0.0
            val fraction = if (raw <= 1.0) raw.toFloat() else (raw / 100.0).toFloat()
            // 卡片进度条：确定态显式关闭 stop indicator（N-UPD-005 P0 禁令）
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier.width(96.dp),
                drawStopIndicator = {},
            )
        }
        is AnurCardItem.Button -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            val enabled = host.enabled && host.onAction != null
            val fire: () -> Unit = { host.onAction?.invoke(item.action) }
            when (item.tone) {
                "secondary" -> OutlinedButton(onClick = fire, enabled = enabled) { Text(item.label) }
                "danger" -> TextButton(onClick = fire, enabled = enabled) { Text(item.label, color = colors.error) }
                else -> Button(onClick = fire, enabled = enabled) { Text(item.label) }
            }
        }
        is AnurCardItem.Row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item.items.forEach { child ->
                Box(Modifier.weight(1f)) { AnurCardItemView(child, state, host) }
            }
        }
        is AnurCardItem.Slider -> AnurSliderRow(item, host)
        is AnurCardItem.Switch -> AnurSwitchRow(item, host)
        is AnurCardItem.Select -> AnurSelectRow(item, host)
    }
}

/** 滑块：范围与步长取清单 schema；拖动期间只动本地草稿，松手才回写（不拖一下重开一次会话）。 */
@Composable
private fun AnurSliderRow(item: AnurCardItem.Slider, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val min = schema?.intMin() ?: 0
    val max = (schema?.intMax() ?: 100).coerceAtLeast(min)
    val step = (schema?.intStep() ?: 1).coerceAtLeast(1)
    val current = host.params[item.param]?.toIntOrNull() ?: schema?.defaultText()?.toIntOrNull() ?: min
    var draft by remember(item.param) { mutableStateOf<Float?>(null) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.label ?: item.param,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val unit = schema?.unit?.let { " $it" } ?: ""
            Text(
                (draft?.toInt() ?: current).toString() + unit,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = (draft ?: current.toFloat()).coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth(),
            valueRange = min.toFloat()..max.toFloat(),
            steps = (((max - min) / step) - 1).coerceAtLeast(0),
            onValueChangeFinished = {
                val raw = draft?.toDouble() ?: current.toDouble()
                val snapped = (min + Math.round((raw - min) / step) * step).toInt().coerceIn(min, max)
                draft = null
                if (snapped != current) host.onParam?.invoke(item.param, snapped.toString())
            },
            enabled = host.enabled && host.onParam != null && schema != null,
        )
    }
}

@Composable
private fun AnurSwitchRow(item: AnurCardItem.Switch, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val checked = host.params[item.param]?.toBooleanStrictOrNull() ?: (schema?.defaultText() == "true")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.label ?: item.param,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = { host.onParam?.invoke(item.param, it.toString()) },
            enabled = host.enabled && host.onParam != null && schema != null,
        )
    }
}

@Composable
private fun AnurSelectRow(item: AnurCardItem.Select, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val current = host.params[item.param] ?: schema?.defaultText() ?: ""
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.label ?: item.param,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = host.enabled && host.onParam != null) {
                Text(current.ifEmpty { "请选择" })
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                schema?.values.orEmpty().forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option, color = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            expanded = false
                            if (option != current) host.onParam?.invoke(item.param, option)
                        },
                    )
                }
            }
        }
    }
}

/** 审计页的裁决过滤：全部 / 只看被拒 / 只看放行。 */
internal enum class AnurAuditFilter(val label: String) {
    ALL("全部"),
    DENIED("被拒"),
    ALLOWED("放行"),
    ;

    fun matches(entry: AnurAuditEntry): Boolean = when (this) {
        ALL -> true
        DENIED -> !entry.decision.allowed
        ALLOWED -> entry.decision.allowed
    }
}

/** 审计与接线台：能力调用流水（裁决 / 权限源 / 结果）+ 总线连线图 + 待恢复票。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnurAuditScreen(
    registry: AnurRegistry,
    onBack: () -> Unit,
) {
    // 三份数据各带版本号：页面开着时有新调用、新连线、新回滚票，列表当场跟着变
    val auditVersion by registry.audit.version.collectAsState()
    val busVersion by registry.bus.version.collectAsState()
    val revertVersion by registry.reverts.version.collectAsState()
    val entries = remember(auditVersion) { registry.audit.entries() }
    val links = remember(busVersion) { registry.bus.links() }
    val tickets = remember(revertVersion) { registry.reverts.all() }
    var filter by remember { mutableStateOf(AnurAuditFilter.ALL) }
    var confirmClear by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val shown = remember(entries, filter) { entries.filter(filter::matches) }
    val denied = entries.count { !it.decision.allowed }

    // 流水导出为制表符分隔文本（SAF 选保存位置，表格软件可直接打开）
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = registry.audit.exportText()
        scope.launch(Dispatchers.IO) {
            val written = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            }.isSuccess
            note = if (written) "流水已导出" else "流水导出失败"
        }
    }
    /** 不等到期，现在就把全部待恢复的系统修改恢复回去。 */
    val restoreAll: () -> Unit = {
        restoreBusy = true
        scope.launch(Dispatchers.IO) {
            val count = registry.repository.restoreAll()
            restoreBusy = false
            note = if (count > 0) "已恢复 $count 项修改" else "没有恢复成功：确认 Shizuku 已连接后重试"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("审计与接线台", color = MaterialTheme.colorScheme.onSurface) },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                actions = {
                    TextButton(onClick = { export.launch("anur-audit.tsv") }, enabled = entries.isNotEmpty()) { Text("导出") }
                    TextButton(onClick = { confirmClear = true }, enabled = entries.isNotEmpty()) { Text("清空") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item { SectionHeader(title = "能力流水（${entries.size} 条${if (denied > 0) "，$denied 条被拒" else ""}）") }
            item {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    AnurAuditFilter.entries.forEachIndexed { index, option ->
                        HudSegmentedButton(
                            selected = filter == option,
                            onClick = { filter = option },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = AnurAuditFilter.entries.size),
                        ) {
                            Text(option.label)
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (entries.isEmpty()) "还没有调用记录" else "没有这一类的调用记录",
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 流水没有稳定的身份（同一毫秒同一标签可能连着好几条），所以不设 key，按位置复用
            items(shown) { entry ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            formatTime(entry.atMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(entry.moduleId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text(entry.tag, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            entry.decision.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (entry.decision.allowed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                    val meta = listOfNotNull(
                        entry.argSummary.takeIf { it.isNotBlank() },
                        entry.provider?.label,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    entry.detail.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionHeader(title = "总线连线（${links.size}）") }
            if (links.isEmpty()) {
                item { Text("还没有事件流", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(links, key = { it.event }) { link ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Text(link.event, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        (if (link.publishers.isEmpty()) "无发布方" else link.publishers.joinToString("，")) +
                            " → " +
                            (if (link.subscribers.isEmpty()) "无订阅方" else link.subscribers.joinToString("，")) +
                            if (link.dangling) "（虚线）" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionHeader(
                    title = "待恢复（${tickets.size}）",
                    trailing = if (tickets.isEmpty()) null else {
                        { TextButton(onClick = restoreAll, enabled = !restoreBusy) { Text("全部恢复") } }
                    },
                )
            }
            if (tickets.isEmpty()) {
                item { Text("没有待恢复的修改", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(tickets, key = { it.id }) { ticket ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Text("${ticket.kindLabel} · ${ticket.moduleId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        ticket.restoreCommands.joinToString("；"),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // N-ANG-001：触发器预设库（点击复制 broadcast:… 字符串，供模块清单接线参考）。
            item { SectionHeader(title = "触发器预设（${AnurTriggerPresets.all.size}）") }
            items(AnurTriggerPresets.all, key = { "preset:" + it.id }) { preset ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            clipboard.setText(AnnotatedString(preset.trigger))
                            note = "已复制触发器：" + preset.trigger
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(preset.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(preset.trigger, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                    Text(preset.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (note != null) {
        AlertDialog(
            onDismissRequest = { note = null },
            confirmButton = { TextButton(onClick = { note = null }) { Text("知道了") } },
            text = { Text(note ?: "") },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空能力流水") },
            text = { Text("只清这 ${entries.size} 条调用记录，待恢复的修改不受影响") },
            confirmButton = {
                TextButton(onClick = {
                    registry.audit.clear()
                    confirmClear = false
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}

private fun formatTime(ms: Long): String =
    runCatching { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(java.time.ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms)) }
        .getOrDefault(ms.toString())

/** UI 侧能力风险小抄（展示用，裁决仍在网关）。 */
object AnurRiskTags {

    fun isL1(tag: String): Boolean =
        com.abyss.tools.core.anur.AnurCapabilities.byRisk(AnurRisk.L1).any { it.tag == tag }

    fun summaryOf(tag: String): String =
        com.abyss.tools.core.anur.AnurCapabilities.find(tag)?.summary ?: "宿主未实现"

    fun riskLabel(tag: String): String = when (com.abyss.tools.core.anur.AnurCapabilities.find(tag)?.risk) {
        AnurRisk.L0 -> "L0 只读"
        AnurRisk.L1 -> "L1 写 · 自动回滚"
        AnurRisk.L2 -> "L2 敏感 · 每次确认"
        AnurRisk.L3 -> "L3 禁用"
        null -> "宿主未实现"
    }
}
