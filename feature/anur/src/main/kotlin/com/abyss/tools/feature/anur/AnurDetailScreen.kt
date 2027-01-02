@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.abyss.tools.feature.anur
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurCapabilities
import com.abyss.tools.core.anur.AnurCapAvailability
import com.abyss.tools.core.anur.AnurCapState
import com.abyss.tools.core.anur.AnurCapStatus
import com.abyss.tools.core.anur.AnurCardFile
import com.abyss.tools.core.anur.AnurCardFiles
import com.abyss.tools.core.anur.AnurLinks
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurParamValues
import com.abyss.tools.core.anur.AnurPlanAction
import com.abyss.tools.core.anur.AnurRunPlan
import com.abyss.tools.core.anur.AnurScriptResult
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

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
            val instances = manifest.instances.orEmpty()
            if (instances.isNotEmpty()) {
                item { SectionHeader(title = "预设") }
                item {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        instances.forEach { instance ->
                            // 预设写到的每个参数都等于当前生效值，才算「正用着这组预设」
                            val active = instance.params.isNotEmpty() &&
                                instance.params.all { (name, value) -> paramValues[name] == manifest.params[name]?.coerce(value) }
                            FilterChip(
                                selected = active,
                                onClick = { applyInstance(instance.id) },
                                label = { Text(instance.name) },
                                enabled = !paramBusy,
                            )
                        }
                    }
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
                AbyssOutlinedTextField(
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
internal fun ModuleIcon(bytes: ByteArray?, name: String, size: Dp) {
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
