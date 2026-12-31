package com.abyss.tools.feature.syspower

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 场景性能引擎 v2 页（N-SCN-002 UI 落点，DC-025 `abyss-scenario-v2`）。
 *
 * 五个区：状态条 / 温控（只读）/ 全局六轴面板 / 单应用列表与详情 / 预览 · 报告 ·
 * 自动套用。纪律：预览只走 [ScenarioPlannerV2]（纯函数零 gateway），确认后才经
 * [ScenarioEngineV2] 逐字段下发；全局键的单应用能力如实写成「切换应用时改写、
 * 退出还原」，绝不冒称系统原生的单应用刷新率或分辨率。
 */
@Composable
internal fun ScenarioScreenV2(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    foregroundSource: ScenarioForegroundSource,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onBack: () -> Unit,
    onV2EnabledChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val runner = remember { ActionRunner() }
    val store = remember { ScenarioStoreV2.create(context) }
    val authorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true

    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var customProfiles by remember { mutableStateOf<List<ScenarioProfileV2>>(emptyList()) }
    var activeId by remember { mutableStateOf(ScenarioV2Prefs.activeProfileId(context) ?: ScenarioTemplatesV2.daily().id) }
    val activeProfile = remember(customProfiles, activeId) {
        customProfiles.firstOrNull { it.id == activeId }
            ?: ScenarioTemplatesV2.BUILT_INS.firstOrNull { it.id == activeId }
            ?: ScenarioTemplatesV2.daily()
    }
    var draft by remember(activeProfile) { mutableStateOf(activeProfile) }
    var probe by remember { mutableStateOf(ScenarioProbeResult.EMPTY) }
    var probing by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<InstalledAppInfo>?>(null) }
    var showProfilePicker by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var editingPkg by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<ScenarioPlannerV2.Preview?>(null) }
    var previewEntry by remember { mutableStateOf<ScenarioPerAppV2?>(null) }
    var report by remember { mutableStateOf<ScenarioEngineV2.Report?>(null) }
    var autoApply by remember { mutableStateOf(ScenarioV2Prefs.autoApplyEnabled(context)) }
    var confirmAuto by remember { mutableStateOf(false) }
    var autoNote by remember { mutableStateOf<String?>(null) }
    var thermalGuard by remember { mutableStateOf(ScenarioV2Prefs.thermalGuardEnabled(context)) }
    var thermalThreshold by remember { mutableStateOf(ScenarioV2Prefs.thermalThresholdC(context)) }
    var session by remember { mutableStateOf(ScenarioV2Prefs.loadSession(context)) }
    var batteryTemp by remember { mutableStateOf<Double?>(null) }
    var zoneTemp by remember { mutableStateOf<Double?>(null) }
    var exportTarget by remember { mutableStateOf<ScenarioProfileV2?>(null) }

    LaunchedEffect(Unit) {
        // v1 → v2 一次性迁移（旧档只读保留；失败不阻断页面，反馈给用户）
        store.migrateFromV1(ScenarioStoreV2.legacyFile(context)).onFailure {
            feedback = "v1 档位迁移失败，旧档已保留：${it.message ?: "未知原因"}"
        }
        customProfiles = store.load().getOrDefault(emptyList())
        if (ScenarioV2Prefs.activeProfileId(context) == null) {
            ScenarioV2Prefs.setActiveProfileId(context, activeProfile.id)
        }
        apps = withContext(Dispatchers.IO) { loadInstalledApps(context) }
        while (true) {
            batteryTemp = withContext(Dispatchers.IO) { readBatteryTempC(context) }
            zoneTemp = withContext(Dispatchers.IO) { readHottestZoneTempC() }
            delay(5000)
        }
    }

    // 能力探测（只读）：进入页面探测全局字段；未授权不探测（不显示假数据）
    LaunchedEffect(authorized) {
        if (authorized) {
            probing = true
            probe = runCatching { ScenarioProbe.probeGlobal(gateway) }.getOrDefault(ScenarioProbeResult.EMPTY)
            probing = false
        } else {
            probe = ScenarioProbeResult.EMPTY
        }
    }

    val currentSession by rememberUpdatedState(session)
    val currentProfile by rememberUpdatedState(activeProfile)
    val currentProbe by rememberUpdatedState(probe)

    // 自动套用：页面在前台时拉取前台快照（无常驻线程、无 FGS）
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun uidOf(pkg: String): Int? = ScenarioPackageLookup.uidOf(context, pkg)

    suspend fun restoreSession(tokens: Map<String, String>): Boolean {
        if (tokens.isEmpty()) return true
        val state = currentSession
        val restored = ScenarioEngineV2.restore(
            currentProfile,
            ScenarioAutoApplyPlanner.tokensToFields(tokens),
            gateway,
            runner,
            currentProbe::capability,
        )
        val failed = restored.outcomes.filter { it.state !is EffectState.Applied<*> }
        session = if (failed.isEmpty()) {
            state.cleared()
        } else {
            // 还原失败：保留未还原字段的旧态，告警常驻直到读回断言显示已回全局档
            val remaining = failed.mapNotNull { outcome ->
                state.priorTokens[outcome.field.name]?.let { outcome.field.name to it }
            }
            state.copy(priorTokens = remaining.toMap())
        }
        ScenarioV2Prefs.saveSession(context, session)
        return failed.isEmpty()
    }

    suspend fun applySwitch(decision: ScenarioAutoDecision.Switch, state: ScenarioSessionState) {
        // 还原失败就不套用：宁可停在全局档，也不把上一应用的旧态留给下一个应用
        if (!restoreSession(decision.restoreTokens)) return
        val entry = decision.entry
        val outcome = ScenarioEngineV2.apply(
            currentProfile,
            entry,
            gateway,
            runner,
            ::uidOf,
            currentProbe::capability,
            onlyFields = setOf(ScenarioFieldV2.REFRESH_RATE, ScenarioFieldV2.RESOLUTION, ScenarioFieldV2.DENSITY),
        )
        val next = ScenarioAutoApplyPlanner.afterSwitch(state, entry.pkg, outcome, System.currentTimeMillis())
        session = next
        ScenarioV2Prefs.saveSession(context, next)
        autoNote = if (next.hasOverride) {
            "已为 ${appLabel(apps, entry.pkg)} 套用会话覆写"
        } else {
            "会话覆写未能下发，请查看能力探测与授权状态"
        }
    }

    LaunchedEffect(autoApply, authorized, resumed) {
        if (!autoApply || !authorized || !resumed) return@LaunchedEffect
        while (true) {
            val foreground = withContext(Dispatchers.IO) { runCatching { foregroundSource.latestForeground() }.getOrNull() }
            val state = currentSession.copy(activeProfileId = currentProfile.id)
            when (val decision = ScenarioAutoApplyPlanner.onForeground(state, currentProfile, foreground, System.currentTimeMillis())) {
                is ScenarioAutoDecision.Noop -> autoNote = decision.reason
                is ScenarioAutoDecision.RestoreGlobal -> if (!busy) {
                    busy = true
                    try {
                        val ok = restoreSession(decision.restoreTokens)
                        autoNote = if (ok) decision.reason else "${decision.reason}，部分字段未还原，可能残留全局键"
                    } finally {
                        busy = false
                    }
                }
                is ScenarioAutoDecision.Switch -> if (!busy) {
                    busy = true
                    try {
                        applySwitch(decision, state)
                    } finally {
                        busy = false
                    }
                }
            }
            delay(ScenarioAutoApplyPlanner.POLL_INTERVAL_MS)
        }
    }

    // 温度守护：只触发还原，不写温控
    LaunchedEffect(thermalGuard, zoneTemp, batteryTemp) {
        if (!thermalGuard || busy) return@LaunchedEffect
        val temp = listOfNotNull(zoneTemp, batteryTemp).maxOrNull()
        val decision = ScenarioAutoApplyPlanner.onThermal(currentSession, temp, thermalThreshold, enabled = true)
        if (decision is ScenarioAutoDecision.RestoreGlobal && !busy) {
            busy = true
            try {
                restoreSession(decision.restoreTokens)
                autoNote = decision.reason
            } finally {
                busy = false
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val profile = exportTarget
        if (uri != null && profile != null) {
            scope.launch {
                val content = runCatching { ScenarioCodecV2.export(profile) }.getOrNull()
                val ok = content != null && withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("导出流不可用")
                    }.isSuccess
                }
                feedback = if (ok) "已导出 ${profile.title.ifBlank { profile.id }}" else "导出失败（未写入）"
            }
        }
        exportTarget = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.readBytes().toString(Charsets.UTF_8)
                        } ?: throw IllegalStateException("导入流不可用")
                    }.mapCatching { raw -> ScenarioCodecV2.import(raw).getOrThrow() }
                }
                imported.fold(
                    onSuccess = { profile ->
                        store.upsert(profile).fold(
                            onSuccess = { next ->
                                customProfiles = next
                                feedback = "已导入 ${profile.title.ifBlank { profile.id }}"
                            },
                            onFailure = { feedback = "导入失败：${it.message ?: "存储写入失败"}" },
                        )
                    },
                    onFailure = { feedback = "导入失败：${it.message ?: "文件不可读"}" },
                )
            }
        }
    }

    fun applyGlobal() {
        if (busy || !authorized) return
        // 预览展示的是草稿，下发也必须按草稿（两者同源），不合规的草稿就地拒收
        ScenarioValidationV2.validate(draft)?.let { reason ->
            feedback = "当前参数不合规：$reason"
            return
        }
        busy = true
        feedback = null
        scope.launch {
            // 全局档下发前先还原残留的会话覆写，避免旧态把新全局档改回去
            if (session.hasOverride) restoreSession(session.priorTokens)
            report = ScenarioEngineV2.apply(draft, gateway = gateway, runner = runner, capability = probe::capability)
            busy = false
        }
    }

    fun applyEntry(entry: ScenarioPerAppV2) {
        if (busy || !authorized) return
        busy = true
        feedback = null
        scope.launch {
            if (session.hasOverride && session.overriddenPkg != entry.pkg) restoreSession(session.priorTokens)
            val outcome = ScenarioEngineV2.apply(draft, entry, gateway, runner, ::uidOf, probe::capability)
            if (outcome.priorTokens().keys.any { it.scope == ScenarioScope.GLOBAL_OVERRIDABLE }) {
                val next = ScenarioAutoApplyPlanner.afterSwitch(session, entry.pkg, outcome, System.currentTimeMillis())
                session = next
                ScenarioV2Prefs.saveSession(context, next)
            }
            report = outcome
            busy = false
        }
    }

    fun restoreNow() {
        if (busy) return
        busy = true
        scope.launch {
            val ok = restoreSession(session.priorTokens)
            feedback = if (ok) "已还原到全局档" else "部分全局键未还原，可能残留"
            busy = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScenarioHeader(onBack = onBack)
        ScenarioV2StatusStrip(authorized = authorized, busy = busy, probing = probing, probe = probe)
        ShizukuGateCard(
            shizukuStatus = shizukuStatus,
            onRequestPermission = onRequestShizukuPermission,
            onOpenShizuku = onOpenShizuku,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionHeader(title = "温控（只读）") }
            item {
                SectionCard {
                    ThermalCard(batteryTemp = batteryTemp, zoneTemp = zoneTemp)
                    Spacer(Modifier.size(8.dp))
                    ToggleRow(
                        title = "温度阈值自动回全局档",
                        caption = "达到阈值只触发还原，不写温控",
                        checked = thermalGuard,
                        onCheckedChange = { next ->
                            thermalGuard = next
                            ScenarioV2Prefs.setThermalGuardEnabled(context, next)
                        },
                    )
                    if (thermalGuard) {
                        SliderRow(
                            title = "温度阈值",
                            value = thermalThreshold.toFloat(),
                            range = ScenarioAutoApplyPlanner.THERMAL_MIN_C.toFloat()..ScenarioAutoApplyPlanner.THERMAL_MAX_C.toFloat(),
                            steps = ScenarioAutoApplyPlanner.THERMAL_MAX_C - ScenarioAutoApplyPlanner.THERMAL_MIN_C - 1,
                            valueLabel = "${thermalThreshold}℃",
                            enabled = !busy,
                            onChange = { value ->
                                thermalThreshold = value.toInt()
                                ScenarioV2Prefs.setThermalThresholdC(context, value.toInt())
                            },
                        )
                    }
                }
            }

            item { SectionHeader(title = "生效档位") }
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = activeProfile.title.ifBlank { activeProfile.id },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = ScenarioLabelsV2.summary(activeProfile),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(enabled = !busy, onClick = { showProfilePicker = true }) { Text("切换档位", color = MaterialTheme.colorScheme.primary) }
                    }
                    if (draft != activeProfile) {
                        Text(
                            text = "参数已修改，预览与下发按修改后的值执行",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            item { SectionHeader(title = "全局参数（六轴）") }
            item {
                SectionCard {
                    GlobalSixAxisPanel(profile = draft, enabled = !busy, onChange = { draft = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = !busy && draft != activeProfile, onClick = { draft = activeProfile }) {
                            Text("放弃修改", color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(
                            enabled = !busy && draft != activeProfile,
                            onClick = {
                                val id = "custom-" + System.currentTimeMillis().toString(36)
                                val candidate = ScenarioValidationV2.normalizeGuard(
                                    draft.copy(id = id, title = draft.title.ifBlank { "自定义档" }, version = "2.0.0"),
                                )
                                store.upsert(candidate).fold(
                                    onSuccess = { next ->
                                        customProfiles = next
                                        activeId = id
                                        ScenarioV2Prefs.setActiveProfileId(context, id)
                                        feedback = "已另存为自定义档"
                                    },
                                    onFailure = { feedback = "保存失败：${it.message}" },
                                )
                            },
                        ) { Text("另存为自定义档", color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }

            item { SectionHeader(title = "单应用覆写") }
            item {
                SectionCard {
                    Text(
                        text = "已为 ${draft.perApp.size} 个应用单独配置",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "刷新率、分辨率、屏幕密度是系统全局键，切换应用时改写，退出还原",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    draft.perApp.forEach { entry ->
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        PerAppRow(
                            entry = entry,
                            label = appLabel(apps, entry.pkg),
                            sessionActive = session.overriddenPkg == entry.pkg,
                            enabled = !busy,
                            onEdit = { editingPkg = entry.pkg },
                            onRemove = { draft = draft.copy(perApp = draft.perApp.filterNot { it.pkg == entry.pkg }) },
                        )
                    }
                    TextButton(enabled = !busy, onClick = { showAppPicker = true }) { Text("添加应用", color = MaterialTheme.colorScheme.primary) }
                }
            }

            item { SectionHeader(title = "下发") }
            item {
                SectionCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            enabled = !busy && authorized && !probing,
                            onClick = {
                                preview = ScenarioPlannerV2.preview(draft, uidOf = ::uidOf, capability = probe::capability)
                                previewEntry = null
                            },
                        ) { Text("差异预览") }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                exportTarget = draft
                                exportLauncher.launch("abyss-scenario-v2-${draft.id}.json")
                            },
                        ) { Text("导出当前档", color = MaterialTheme.colorScheme.primary) }
                        TextButton(
                            enabled = !busy,
                            onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        ) { Text("导入档位", color = MaterialTheme.colorScheme.primary) }
                    }
                    if (session.hasOverride) {
                        Text(
                            text = "会话覆写生效中：${appLabel(apps, session.overriddenPkg)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(enabled = !busy, onClick = { restoreNow() }) { Text("立即还原到全局档", color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }

            report?.let { r ->
                item { SectionHeader(title = "上次应用 · ${r.profileTitle}") }
                item { ReportCardV2(report = r) }
            }

            item { SectionHeader(title = "自动套用") }
            item {
                SectionCard {
                    ToggleRow(
                        title = "场景自动套用",
                        caption = "需使用情况访问权限，无权限时不套用也不猜测前台应用",
                        checked = autoApply,
                        onCheckedChange = { next ->
                            if (next) {
                                confirmAuto = true
                            } else {
                                ScenarioV2Prefs.setAutoApplyEnabled(context, false)
                                ScenarioReconcileScheduler.disable(context)
                                autoApply = false
                            }
                        },
                    )
                    autoNote?.let {
                        Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "本页打开期间生效，离开后由 15 分钟周期核验兜底，无前台服务",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { SectionHeader(title = "版本") }
            item {
                SectionCard {
                    ToggleRow(
                        title = "场景引擎 v2（灰度）",
                        caption = "关闭即回退 v1 全链路，档位文件互不改写",
                        checked = true,
                        onCheckedChange = { next ->
                            ScenarioV2Prefs.setV2Enabled(context, next)
                            onV2EnabledChange(next)
                        },
                    )
                }
            }

            feedback?.let { msg ->
                item {
                    Text(text = msg, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showProfilePicker) {
        ProfilePickerDialog(
            profiles = ScenarioTemplatesV2.BUILT_INS + customProfiles,
            selectedId = activeId,
            onPick = { profile ->
                activeId = profile.id
                ScenarioV2Prefs.setActiveProfileId(context, profile.id)
                showProfilePicker = false
            },
            onDismiss = { showProfilePicker = false },
        )
    }
    if (showAppPicker) {
        AppPickerDialog(
            apps = apps,
            excluded = draft.perApp.map { it.pkg }.toSet(),
            onPick = { app ->
                showAppPicker = false
                editingPkg = app.packageName
            },
            onDismiss = { showAppPicker = false },
        )
    }
    editingPkg?.let { pkg ->
        val existing = draft.perApp.firstOrNull { it.pkg == pkg } ?: ScenarioPerAppV2(pkg = pkg)
        PerAppEditorDialog(
            entry = existing,
            label = appLabel(apps, pkg),
            sessionActive = session.overriddenPkg == pkg,
            probe = probe,
            enabled = !busy,
            canApply = authorized,
            onProbe = { sampleUid ->
                scope.launch {
                    val perApp = runCatching { ScenarioProbe.probePerApp(gateway, pkg, sampleUid) }.getOrDefault(ScenarioProbeResult.EMPTY)
                    probe = probe.merge(perApp)
                }
            },
            onPreview = { entry ->
                preview = ScenarioPlannerV2.preview(draft, entry, ::uidOf, probe::capability)
                previewEntry = entry
            },
            onApply = { entry -> applyEntry(entry) },
            onRestore = { restoreNow() },
            onExport = { entry ->
                exportTarget = draft.copy(
                    perApp = listOf(entry),
                    title = "${draft.title.ifBlank { draft.id }} · ${appLabel(apps, pkg)}",
                )
                exportLauncher.launch("abyss-scenario-v2-app.json")
            },
            onSave = { entry ->
                draft = draft.copy(perApp = draft.perApp.filterNot { it.pkg == entry.pkg } + entry)
                editingPkg = null
            },
            onDismiss = { editingPkg = null },
        )
    }
    preview?.let { data ->
        PreviewDialogV2(
            preview = data,
            authorized = authorized,
            busy = busy,
            onConfirm = {
                preview = null
                val entry = previewEntry
                previewEntry = null
                if (entry != null) applyEntry(entry) else applyGlobal()
            },
            onDismiss = {
                preview = null
                previewEntry = null
            },
        )
    }
    if (confirmAuto) {
        AlertDialog(
            onDismissRequest = { confirmAuto = false },
            title = { Text(text = "开启自动套用？", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "需使用情况访问权限，无权限或无数据时不套用，也不会猜测前台应用",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ScenarioV2Prefs.setAutoApplyEnabled(context, true)
                    ScenarioReconcileScheduler.enable(context)
                    autoApply = true
                    confirmAuto = false
                }) { Text("确认开启") }
            },
            dismissButton = { TextButton(onClick = { confirmAuto = false }) { Text("取消") } },
        )
    }
}

internal fun appLabel(apps: List<InstalledAppInfo>?, pkg: String?): String =
    apps?.firstOrNull { it.packageName == pkg }?.label ?: (pkg ?: "未知应用")

// ── 状态条 ────────────────────────────────────────────────────────────

@Composable
private fun ScenarioV2StatusStrip(
    authorized: Boolean,
    busy: Boolean,
    probing: Boolean,
    probe: ScenarioProbeResult,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LabeledStatusChip(
            text = if (authorized) "已授权" else "未授权",
            tone = if (authorized) ChipTone.OK else ChipTone.NEUTRAL,
        )
        Spacer(Modifier.size(8.dp))
        if (probing) {
            LabeledStatusChip(text = "能力探测中", tone = ChipTone.INFO)
        } else {
            LabeledStatusChip(
                text = "能力探测 ${probe.supportedCount()}/${probe.probedCount()} 可用",
                tone = if (probe.probedCount() == 0) ChipTone.NEUTRAL else ChipTone.INFO,
            )
        }
        Spacer(Modifier.weight(1f))
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(6.dp))
        }
        Text(
            text = if (busy) "执行中" else "预览零下发",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── 通用小件 ──────────────────────────────────────────────────────────

@Composable
internal fun ToggleRow(
    title: String,
    caption: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(text = caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(text = valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled)
    }
}

/** 选项片（每行最多 3 个；value 为 null = 不触碰 / 继承）。 */
@Composable
internal fun ChoiceChips(
    options: List<Pair<String?, String>>,
    selected: String?,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // GH #395：每组最多 3 档，单选收敛为 M3 SegmentedButton
        options.chunked(3).forEach { rowOptions ->
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                rowOptions.forEachIndexed { index, (value, label) ->
                    HudSegmentedButton(
                        selected = selected == value,
                        // HudSegmentedButton 无 enabled 参数：点击侧保留原门禁
                        onClick = { if (enabled) onSelect(value) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = rowOptions.size),
                        label = {
                            Text(
                                text = label,
                                style = if (selected == value) {
                                    MaterialTheme.typography.labelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AxisDivider() {
    Spacer(Modifier.size(8.dp))
    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
    Spacer(Modifier.size(4.dp))
}
