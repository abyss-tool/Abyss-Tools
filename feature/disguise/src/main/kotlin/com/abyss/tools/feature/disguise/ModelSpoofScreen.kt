package com.abyss.tools.feature.disguise

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.VerifiedShellActions
import java.io.File
import kotlinx.coroutines.launch

/** 导出档案的落盘文件名（本应用私有目录）。 */
private const val EXPORT_FILE_NAME = "disguise-model-profile.json"

/**
 * 机型伪装 —— 两层生效路径，边界明示（N-SBX-001 重排）：
 *
 *  ✅ ① 系统层（Shizuku，即刻生效，读回断言）：设备名 / 蓝牙名 —— 系统界面可见，
 *     **不改 Build 字段，第三方 App 读不到**；
 *  ◻ ② 应用层（Build 字段注入）：把档案字段经 Xposed 模块写进**目标应用自己的进程**，
 *     让它读到伪装值。前置条件是 LSPatch（免 Root，修补目标应用）或 LSPosed（Root）；
 *     本应用只负责「下发档案 + 引擎自检 + 如实展示模块心跳」，不代为修补或安装任何
 *     应用。**没有目标进程的读回一致心跳就绝不显示「已生效」**。
 *
 *  原「伪装程度 L1 / L2 / L3」三选一已删除 —— 它把「仅导出档案」包装成档位，是
 *  「用不了」的根因；导出保留为次要动作（仅生成文件，≠ 任何应用已读到伪装值）。
 */
@Composable
fun ModelSpoofScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    settings: DisguiseSettings,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onBack: () -> Unit,
    /** FEAT-040：权限快照（null = 旧调用，模式卡按「仅 low 生效」保守渲染）。 */
    privilegeSnapshot: PrivilegeSnapshot? = null,
    onOpenCapability: (Capability) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // SHL-009：生效态断言执行器（诊断自动落诊断中心）
    val runner = rememberVerifiedRunner()

    // NB-32：用户输入改 rememberSaveable —— 旋转 / 深浅色切换触发 Activity 重建时，
    // 未应用的表单不再回退到上次「应用」时的旧值；busy / feedback 为瞬态执行态，保持 remember。
    var disguiseMode by rememberSaveable { mutableStateOf(settings.disguiseMode) }
    var vendorFilter by rememberSaveable { mutableStateOf<Vendor?>(null) }
    var selectedProfileId by rememberSaveable { mutableStateOf(settings.modelProfileId) }
    var deviceName by rememberSaveable { mutableStateOf(settings.deviceName) }
    var bluetoothName by rememberSaveable { mutableStateOf(settings.deviceName) }
    var customModel by rememberSaveable { mutableStateOf(settings.customModel) }
    var customBrand by rememberSaveable { mutableStateOf(settings.customBrand) }
    var customFingerprint by rememberSaveable { mutableStateOf(settings.customFingerprint) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }
    var feedbackDetail by remember { mutableStateOf<String?>(null) }
    var exportedPath by remember { mutableStateOf<String?>(null) }
    /** SHL-009：系统层（设备名 / 蓝牙名）与导出档案分开记生效态 —— 档案是 ProfileOnly。 */
    var nameEffectTone by remember { mutableStateOf<EffectBadgeTone?>(null) }
    var nameVerifiedAt by remember { mutableStateOf<Long?>(null) }
    var bluetoothEffectTone by remember { mutableStateOf<EffectBadgeTone?>(null) }
    var bluetoothVerifiedAt by remember { mutableStateOf<Long?>(null) }
    var profileEffectTone by remember { mutableStateOf<EffectBadgeTone?>(null) }
    /** 应用层：应用选择对话框开关 / 自检结果 / 心跳重读计数（SharedPreferences 非响应式）。 */
    var showAppPicker by rememberSaveable { mutableStateOf(false) }
    var selfCheck by remember { mutableStateOf<SelfCheckResult?>(null) }
    var heartbeatTick by remember { mutableIntStateOf(0) }

    /** 当前档案（预置优先，其次自定义三件）—— 两层共用同一选择。 */
    val currentProfile: ModelProfile? = remember(selectedProfileId, customModel, customBrand, customFingerprint) {
        DeviceProfiles.byId(selectedProfileId ?: "")
            ?: ModelProfileResolver.custom(customModel, customBrand, customFingerprint)
    }

    fun requireProfile(): ModelProfile? {
        val profile = currentProfile
        if (profile == null) {
            feedbackError = true
            feedback = "先选择预置档案，或填写自定义型号"
            feedbackDetail = null
        }
        return profile
    }

    /** ① 系统层：设备名 → 蓝牙名，各自下发 → 读回逐字相等（不一致自动回滚原值）。 */
    fun applySystemLayer() {
        if (busy) return
        val name = deviceName.trim().ifBlank { currentProfile?.name ?: "" }
        if (name.isEmpty()) {
            feedbackError = true
            feedback = "请输入设备名，或先选择档案"
            feedbackDetail = null
            return
        }
        busy = true
        scope.launch {
            val nameState = VerifiedShellActions.deviceName(runner, gateway, name)
            nameEffectTone = nameState.badgeTone()
            nameVerifiedAt = (nameState as? EffectState.Applied)?.verifiedAtMs
            if (nameState !is EffectState.Applied) {
                busy = false
                feedbackError = true
                feedback = "设备名${nameState.failureHeadline() ?: " 未生效"}"
                feedbackDetail = nameState.failureDetail()
                return@launch
            }
            val btName = bluetoothName.trim().ifBlank { name }
            val btState = VerifiedShellActions.bluetoothName(runner, gateway, btName)
            bluetoothEffectTone = btState.badgeTone()
            bluetoothVerifiedAt = (btState as? EffectState.Applied)?.verifiedAtMs
            settings.deviceName = name
            busy = false
            if (btState is EffectState.Applied) {
                feedbackError = false
                feedback = "设备名与蓝牙名已生效（读回一致）：$name"
                feedbackDetail = null
            } else {
                feedbackError = true
                feedback = "设备名已生效（读回一致）：$name · 蓝牙名${btState.failureHeadline() ?: " 未生效"}"
                feedbackDetail = btState.failureDetail()
            }
        }
    }

    /**
     * 恢复真实身份：删除设备名 / 蓝牙名覆写项（读回断言）+ 撤销应用层下发 +
     * 清心跳账本 + 清导出文件 —— 页面改过的东西一次全部收回，否则「恢复」名不副实。
     */
    fun resetIdentity() {
        if (busy) return
        busy = true
        scope.launch {
            val devState = VerifiedShellActions.deviceNameReset(runner, gateway)
            val btState = VerifiedShellActions.bluetoothNameReset(runner, gateway)
            val allApplied = devState is EffectState.Applied && btState is EffectState.Applied
            settings.activeInjectProfileId = ""
            InjectHeartbeatStore(context).clear()
            File(context.filesDir, EXPORT_FILE_NAME).delete()
            exportedPath = null
            profileEffectTone = null
            selfCheck = null
            heartbeatTick++
            nameEffectTone = devState.badgeTone()
            nameVerifiedAt = (devState as? EffectState.Applied)?.verifiedAtMs
            bluetoothEffectTone = btState.badgeTone()
            bluetoothVerifiedAt = (btState as? EffectState.Applied)?.verifiedAtMs
            busy = false
            val failed = listOf(devState, btState).firstOrNull { it !is EffectState.Applied }
            feedbackError = !allApplied
            feedback = when {
                allApplied -> "已恢复真实身份：设备名 / 蓝牙名覆写已删除（读回确认），应用层下发已撤销"
                else -> "恢复未完成：${failed?.failureHeadline() ?: "未知原因"}"
            }
            feedbackDetail = when {
                allApplied -> "已运行的目标应用需重启后才会读到真值"
                else -> failed?.failureDetail()
            }
        }
    }

    /** 导出档案 JSON（供其它工具使用）—— 仅生成文件，不代表任何应用已读到伪装值。 */
    fun exportProfile() {
        val profile = requireProfile() ?: return
        val json = DeviceProfiles.exportJson(profile, settings.modelSpoofLevel)
        val dest = File(context.filesDir, EXPORT_FILE_NAME)
        try {
            dest.parentFile?.mkdirs()
            dest.writeText(json)
        } catch (e: java.io.IOException) {
            feedbackError = true
            feedback = "档案导出失败：${e.message ?: e.javaClass.simpleName}"
            feedbackDetail = dest.absolutePath
            return
        }
        exportedPath = dest.absolutePath
        profileEffectTone = EffectBadgeTone.PROFILE_ONLY
        feedbackError = false
        feedback = "档案已导出（仅文件，不代表任何应用已读到伪装值）"
        feedbackDetail = dest.absolutePath
    }

    /** ② 下发：把当前档案 id 与目标白名单交给 Provider；下发 ≠ 生效，生效以心跳为准。 */
    fun dispatchInject() {
        val profile = requireProfile() ?: return
        if (settings.injectTargets.isEmpty()) {
            feedbackError = true
            feedback = "请先添加至少一个目标应用"
            feedbackDetail = null
            return
        }
        settings.modelProfileId = selectedProfileId
        settings.activeInjectProfileId = profile.id
        heartbeatTick++
        feedbackError = false
        feedback = "已下发，下一步需在 LSPatch 中修补目标应用，或在 LSPosed 中启用本模块并勾选作用域"
        feedbackDetail = "下发不等于生效：注入状态以目标进程回报的心跳为准"
    }

    fun revokeInject() {
        settings.activeInjectProfileId = ""
        feedbackError = false
        feedback = "已撤销下发（已运行的目标应用需重启后才恢复真值）"
        feedbackDetail = null
    }

    /**
     * 注入引擎自检（本机真实执行）：snapshot → apply → 逐字段读回 → restore（try/finally
     * 保证恢复）。它证明「反射写入 Build 字段在本机可行」，不代表任何目标应用已被注入。
     */
    fun runSelfCheck() {
        val profile = requireProfile() ?: return
        val expected = BuildFieldOverride.fieldMap(profile, deep = true)
        val keys = expected.keys.toList()
        val snapshot = BuildFieldOverride.snapshot(keys)
        val rows = ArrayList<SelfCheckRow>()
        var restoreFailed: List<String> = emptyList()
        try {
            val report = BuildFieldOverride.apply(expected)
            val readBack = BuildFieldOverride.snapshot(keys)
            keys.forEach { name ->
                val value = expected[name]
                val failure = report.failed[name]
                val status = when {
                    failure != null -> SelfCheckStatus.WRITE_FAILED
                    readBack[name] != value -> SelfCheckStatus.MISMATCH
                    else -> SelfCheckStatus.MATCH
                }
                rows += SelfCheckRow(
                    field = name,
                    truth = snapshot[name] ?: "（读不到）",
                    injected = value.orEmpty(),
                    readBack = readBack[name],
                    status = status,
                    detail = failure,
                )
            }
        } finally {
            val restoreReport = BuildFieldOverride.restore(snapshot)
            restoreFailed = (restoreReport.failed.keys + BuildFieldOverride.mismatches(snapshot)).distinct()
        }
        selfCheck = SelfCheckResult(rows = rows, restoreFailed = restoreFailed)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        SpoofHeader(title = "机型伪装", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                // FEAT-040 FR-006：泛化守卫 —— 系统层只需 Shizuku；应用层不依赖 Shizuku
                CapabilityGuardBanner(
                    required = setOf(Capability.SHIZUKU_SHELL),
                    snapshot = privilegeSnapshot,
                    shizukuStatus = shizukuStatus,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizuku,
                    onOpenCapability = onOpenCapability,
                )
            }

            // ── N-DSG-004：策略路由预览入口（能力取自权限快照）──────────
            item {
                DisguiseStrategyEntry(
                    suite = DisguiseSuite.MODEL,
                    capabilities = (privilegeSnapshot ?: PrivilegeSnapshot()).capabilities,
                    gateway = gateway,
                    runner = runner,
                )
            }

            // ── 伪装模式（FEAT-040 五级，与四件套其它页面对齐）────────────
            item {
                SectionHeader(title = "伪装模式")
                DisguiseModeCard(
                    snapshot = privilegeSnapshot ?: PrivilegeSnapshot(),
                    preferred = disguiseMode,
                    onPrefer = { mode ->
                        disguiseMode = mode
                        settings.disguiseMode = mode
                    },
                    onOpenCapability = onOpenCapability,
                )
            }

            // ── 真机信息 ───────────────────────────────────────────────
            item {
                KeyValueCard(
                    title = "真机信息（伪装基线）",
                    rows = listOf(
                        "品牌 BRAND" to Build.BRAND,
                        "厂商 MANUFACTURER" to Build.MANUFACTURER,
                        "型号 MODEL" to Build.MODEL,
                        "设备 DEVICE" to Build.DEVICE,
                        "产品 PRODUCT" to Build.PRODUCT,
                        "指纹 FINGERPRINT" to Build.FINGERPRINT,
                        "系统版本" to "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
                    ),
                )
            }

            // ── 机型档案（两层共用）───────────────────────────────────────
            item {
                ModelProfileSection(
                    vendorFilter = vendorFilter,
                    onVendorFilter = { vendorFilter = it },
                    selectedProfileId = selectedProfileId,
                    onSelectProfile = { id ->
                        selectedProfileId = id
                        DeviceProfiles.byId(id ?: "")?.let { profile ->
                            if (deviceName.isBlank()) deviceName = profile.name
                            if (bluetoothName.isBlank()) bluetoothName = profile.name
                        }
                    },
                    customModel = customModel,
                    onCustomModel = {
                        customModel = it
                        settings.customModel = it
                    },
                    customBrand = customBrand,
                    onCustomBrand = {
                        customBrand = it
                        settings.customBrand = it
                    },
                    customFingerprint = customFingerprint,
                    onCustomFingerprint = {
                        customFingerprint = it
                        settings.customFingerprint = it
                    },
                )
            }

            item { ExecFeedback(feedback, feedbackError, feedbackDetail) }

            // ── ① 系统层 ───────────────────────────────────────────────
            item {
                SystemLayerSection(
                    deviceName = deviceName,
                    onDeviceName = { deviceName = it },
                    bluetoothName = bluetoothName,
                    onBluetoothName = { bluetoothName = it },
                    busy = busy,
                    onApply = { applySystemLayer() },
                    onReset = { resetIdentity() },
                    nameBadge = nameEffectTone?.let {
                        BadgeState(it, nameVerifiedAt, VerifiedShellActions.DEVICE_NAME_SCOPE.honestLabel)
                    },
                    bluetoothBadge = bluetoothEffectTone?.let {
                        BadgeState(it, bluetoothVerifiedAt, VerifiedShellActions.BLUETOOTH_NAME_SCOPE.honestLabel)
                    },
                )
            }

            // ── ② 应用层 ───────────────────────────────────────────────
            item {
                AppLayerSection(
                    context = context,
                    settings = settings,
                    heartbeatTick = heartbeatTick,
                    selfCheck = selfCheck,
                    hasProfile = currentProfile != null,
                    onOpenAppPicker = { showAppPicker = true },
                    onRemoveTarget = { pkg -> settings.injectTargets = settings.injectTargets - pkg },
                    onDispatch = { dispatchInject() },
                    onRevoke = { revokeInject() },
                    onRunSelfCheck = { runSelfCheck() },
                    onRefreshHeartbeats = { heartbeatTick++ },
                )
            }

            // ── 导出（次要动作）─────────────────────────────────────────
            item {
                SectionHeader(title = "导出")
                SectionCard {
                    Text(
                        text = "导出档案 JSON 供其它工具使用，只是生成文件，不等于任何应用已读到伪装值",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    OutlinedButton(onClick = { exportProfile() }, modifier = Modifier.fillMaxWidth()) {
                        Text("导出档案 JSON")
                    }
                    profileEffectTone?.let { tone ->
                        Spacer(Modifier.size(8.dp))
                        EffectBadge(
                            tone = tone,
                            honestLabel = VerifiedShellActions.MODEL_PROFILE_SCOPE.honestLabel,
                        )
                    }
                    exportedPath?.let { path ->
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = path,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerDialog(
            selected = settings.injectTargets,
            onToggle = { pkg ->
                settings.injectTargets =
                    if (pkg in settings.injectTargets) settings.injectTargets - pkg else settings.injectTargets + pkg
            },
            onDismiss = { showAppPicker = false },
        )
    }
}
