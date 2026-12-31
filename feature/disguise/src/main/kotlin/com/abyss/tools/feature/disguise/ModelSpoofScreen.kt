package com.abyss.tools.feature.disguise

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.VerifiedShellActions
import java.io.File
import kotlinx.coroutines.launch

/**
 * 机型伪装 —— 三级程度 × 26 款档案，边界明示：
 *
 *  ✅ L1 轻度（即刻生效，读回断言）：系统设备名（Settings.Global.DEVICE_NAME）
 *     —— Shizuku 写入后读回逐字校验，部分系统界面（快速分享 / 投放 /
 *     关于手机）真实读取；**不改 Build.MODEL，第三方 App 读不到**；
 *  ◻ L2 标准（仅档案）：L1 + Build 指纹档案 → 导出 JSON
 *     （abyss-model-profile-v2），**无 Hook 消费方（N-SBX-001 未落地），
 *     UI 如实标注「仅导出」，绝不用「已生效」语气**（SHL-009）；
 *  ◻ L3 深度：L2 + 全量 Build 字段 + 蓝牙名同步改写（读回断言）——
 *     档案部分同样仅导出。
 *
 *  不装能：无 Root 无法全局改 ro.product.*（系统属性只读）—— 这是
 *  Android 的硬边界，应用级伪装只能走虚拟空间 Hook。
 */
@OptIn(ExperimentalMaterial3Api::class)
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

    // NB-32（深挖第三轮）：用户输入改 rememberSaveable —— 旋转 / 深浅色切换
    // 触发 Activity 重建时，未应用的表单（档位 / 厂商筛选 / 档案 / 设备名 /
    // 蓝牙名 / 自定义三件）不再回退到上次「应用」时的旧值；枚举可序列化
    // （java.io.Serializable）由 autoSaver 直接落 Bundle。busy / feedback 为
    // 瞬态执行态，保持 remember（重建后如实回到待执行态）。
    var level by rememberSaveable { mutableStateOf(settings.modelSpoofLevel) }
    var disguiseMode by rememberSaveable { mutableStateOf(settings.disguiseMode) }
    val modeSnapshot = privilegeSnapshot ?: PrivilegeSnapshot()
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
    /** SHL-009：设备名（L1）与档案（L2/L3）分开记生效态 —— 档案是 ProfileOnly。 */
    var nameEffectTone by remember { mutableStateOf<EffectBadgeTone?>(null) }
    var nameVerifiedAt by remember { mutableStateOf<Long?>(null) }
    var profileEffectTone by remember { mutableStateOf<EffectBadgeTone?>(null) }

    /** 当前生效档案（预置优先，其次自定义字段）。 */
    fun effectiveProfile(): ModelProfile? {
        DeviceProfiles.byId(selectedProfileId ?: "")?.let { return it }
        if (customModel.isBlank()) return null
        return ModelProfile(
            id = "custom",
            name = customModel,
            brand = customBrand.ifBlank { "custom" },
            manufacturer = customBrand.ifBlank { "custom" },
            model = customModel,
            device = "custom",
            product = "custom",
            fingerprint = customFingerprint.ifBlank { "custom/build/build:15/AB:1/user/release-keys" },
        )
    }

    /** 依档位执行动作序列（SHL-009：settings 部分读回断言，档案部分仅导出）。 */
    fun applySpoof() {
        val profile = effectiveProfile()
        if (profile == null) {
            feedbackError = true
            feedback = "先选择预置档案，或填写自定义型号"
            feedbackDetail = null
            return
        }
        val name = deviceName.ifBlank { profile.name }
        if (busy) return
        busy = true
        scope.launch {
            // ① 设备名（L1 起）：下发 → 读回逐字相等 → 不一致自动回滚原值
            val nameState = VerifiedShellActions.deviceName(runner, gateway, name)
            if (nameState !is EffectState.Applied) {
                busy = false
                feedbackError = true
                feedback = "设备名${nameState.failureHeadline() ?: " 未生效"}"
                feedbackDetail = nameState.failureDetail()
                nameEffectTone = nameState.badgeTone()
                nameVerifiedAt = null
                return@launch
            }
            nameEffectTone = EffectBadgeTone.APPLIED
            nameVerifiedAt = nameState.verifiedAtMs

            // ② L3 深度：蓝牙名（同样读回断言）
            if (level == SpoofLevel.DEEP) {
                val btState = VerifiedShellActions.bluetoothName(
                    runner, gateway, bluetoothName.ifBlank { name },
                )
                if (btState !is EffectState.Applied) {
                    busy = false
                    feedbackError = true
                    feedback = "蓝牙名${btState.failureHeadline() ?: " 未生效"}"
                    feedbackDetail = btState.failureDetail()
                    return@launch
                }
            }

            // ③ 档案导出（L2 / L3）：仅导出，无 Hook 消费方 —— ProfileOnly，
            //    绝不与「已生效」混在同一排状态里（SHL-009）。
            var exportNote: String? = null
            if (level != SpoofLevel.NAME_ONLY) {
                val json = DeviceProfiles.exportJson(profile, level)
                val dest = File(context.filesDir, "disguise-model-profile.json")
                runCatching {
                    dest.parentFile?.mkdirs()
                    dest.writeText(json)
                }.onSuccess {
                    exportedPath = dest.absolutePath
                    profileEffectTone = EffectBadgeTone.PROFILE_ONLY
                    exportNote = "档案已导出（仅档案，不影响其他 App 读到的 Build.*）"
                }
            } else {
                File(context.filesDir, "disguise-model-profile.json").delete()
                exportedPath = null
                profileEffectTone = null
            }

            settings.modelSpoofLevel = level
            settings.modelProfileId = selectedProfileId
            settings.deviceName = name
            busy = false
            feedbackError = false
            feedback = "设备名已生效（读回一致）：$name" +
                (if (level == SpoofLevel.DEEP) " · 蓝牙名已生效" else "") +
                (exportNote?.let { " · $it" } ?: "")
            feedbackDetail = exportedPath
        }
    }

    /** 恢复真实身份：删除全部覆写项（读回断言）+ 清掉导出档案。 */
    fun resetSpoof() {
        if (busy) return
        busy = true
        scope.launch {
            val devState = VerifiedShellActions.deviceNameReset(runner, gateway)
            val btState = VerifiedShellActions.bluetoothNameReset(runner, gateway)
            val allApplied = devState is EffectState.Applied && btState is EffectState.Applied
            File(context.filesDir, "disguise-model-profile.json").delete()
            exportedPath = null
            busy = false
            feedbackError = !allApplied
            feedback = if (allApplied) {
                "已恢复真实身份（读回确认：覆写项已删除，档案已清理）"
            } else {
                val failed = listOf(devState, btState).firstOrNull { it !is EffectState.Applied }
                "恢复未完成：${failed?.failureHeadline() ?: "未知原因"}"
            }
            feedbackDetail = if (allApplied) null else {
                listOf(devState, btState).firstOrNull { it !is EffectState.Applied }?.failureDetail()
            }
            nameEffectTone = devState.badgeTone()
            nameVerifiedAt = (devState as? EffectState.Applied)?.verifiedAtMs
            profileEffectTone = null
        }
    }

    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var pickerQuery by rememberSaveable { mutableStateOf("") }
    var customExpanded by rememberSaveable { mutableStateOf(customModel.isNotBlank()) }

    val visibleProfiles = remember(vendorFilter, pickerQuery) {
        DeviceProfiles.presets
            .filter { p -> vendorFilter?.let { p.vendor == it } ?: true }
            .filter { p ->
                pickerQuery.isBlank() || p.name.contains(pickerQuery, ignoreCase = true) ||
                    p.brand.contains(pickerQuery, ignoreCase = true)
            }
    }
    // 已选预置档案（null = 自定义 / 未选）
    val selectedProfile = remember(selectedProfileId) { DeviceProfiles.byId(selectedProfileId ?: "") }
    val hasSelection = selectedProfile != null || customModel.isNotBlank()
    val pickerLabel = when {
        selectedProfile != null -> selectedProfile.name
        customModel.isNotBlank() -> customModel
        else -> "尚未选择机型"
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
                // FEAT-040 FR-006：泛化守卫 —— 本页只需 Shizuku，行为与旧横幅一致
                CapabilityGuardBanner(
                    required = setOf(Capability.SHIZUKU_SHELL),
                    snapshot = privilegeSnapshot,
                    shizukuStatus = shizukuStatus,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizuku,
                    onOpenCapability = onOpenCapability,
                )
            }

            // ── 第一步：选择机型（弹列表）──────────────────────────────────
            item {
                SectionHeader(title = "第一步 · 选择机型")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = pickerLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = selectedProfile?.let { "${it.vendor.label} · Android ${it.androidRelease}" }
                                    ?: if (customModel.isNotBlank()) "自定义档案" else "从 ${DeviceProfiles.presets.size} 款预置档案中选择",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // #468：每次打开弹层都从完整列表开始（上次搜索词不残留）
                        Button(onClick = {
                            pickerQuery = ""
                            pickerOpen = true
                        }) {
                            Text("选择机型", color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    TextButton(onClick = { customExpanded = !customExpanded }) {
                        Text(
                            text = if (customExpanded) "收起自定义档案" else "手动填写自定义档案",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    AnimatedVisibility(visible = customExpanded, enter = fadeIn() + expandVertically()) {
                        Column {
                            OutlinedTextField(
                                value = customModel,
                                onValueChange = {
                                    customModel = it
                                    settings.customModel = it
                                },
                                label = { Text("自定义型号（如 Pixel 10 Pro）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.size(6.dp))
                            OutlinedTextField(
                                value = customBrand,
                                onValueChange = {
                                    customBrand = it
                                    settings.customBrand = it
                                },
                                label = { Text("自定义品牌（如 google）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.size(6.dp))
                            OutlinedTextField(
                                value = customFingerprint,
                                onValueChange = {
                                    customFingerprint = it
                                    settings.customFingerprint = it
                                },
                                label = { Text("自定义构建指纹 FINGERPRINT") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // ── 第二步 / 第三步：伪装方式与程度（选机型后展示）────────────
            item {
                AnimatedVisibility(visible = hasSelection, enter = fadeIn() + expandVertically()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = "第二步 · 伪装方式")
                        DisguiseModeCard(
                            snapshot = modeSnapshot,
                            preferred = disguiseMode,
                            onPrefer = { mode ->
                                disguiseMode = mode
                                settings.disguiseMode = mode
                            },
                            onOpenCapability = onOpenCapability,
                        )
                        SectionHeader(title = "第三步 · 伪装程度")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .padding(16.dp),
                        ) {
                            SpoofLevel.entries.forEach { l ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                ) {
                                    SelectableChip(
                                        text = "L${l.ordinal + 1} ${l.label}",
                                        selected = level == l,
                                        onClick = { level = l },
                                    )
                                    Spacer(Modifier.size(10.dp))
                                    Text(
                                        text = l.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            Spacer(Modifier.size(8.dp))
                            when (level) {
                                SpoofLevel.NAME_ONLY -> OutlinedTextField(
                                    value = deviceName,
                                    onValueChange = { deviceName = it },
                                    label = { Text("系统设备名（如 Xiaomi 15 Ultra）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SpoofLevel.STANDARD -> OutlinedTextField(
                                    value = deviceName,
                                    onValueChange = { deviceName = it },
                                    label = { Text("系统设备名（留空 = 档案名）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SpoofLevel.DEEP -> {
                                    OutlinedTextField(
                                        value = deviceName,
                                        onValueChange = { deviceName = it },
                                        label = { Text("系统设备名（留空 = 档案名）") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    OutlinedTextField(
                                        value = bluetoothName,
                                        onValueChange = { bluetoothName = it },
                                        label = { Text("蓝牙名（留空 = 同设备名）") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!hasSelection) {
                item {
                    Text(
                        text = "先选择机型，再配置伪装方式与程度",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── 策略路由预览入口（能力取自权限快照）────────────────────────
            item {
                DisguiseStrategyEntry(
                    suite = DisguiseSuite.MODEL,
                    capabilities = (privilegeSnapshot ?: PrivilegeSnapshot()).capabilities,
                    gateway = gateway,
                    runner = runner,
                )
            }

            // ── 真机信息（伪装基线）────────────────────────────────────────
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

            // ── 动作 ─────────────────────────────────────────────────────
            item { ExecFeedback(feedback, feedbackError, feedbackDetail) }

            // ── 生效态徽章 + 生效范围（SHL-009：settings 与档案分开陈述）──
            item {
                nameEffectTone?.let { tone ->
                    EffectBadge(
                        tone = tone,
                        honestLabel = VerifiedShellActions.DEVICE_NAME_SCOPE.honestLabel,
                        verifiedAtText = nameVerifiedAt?.let(::formatVerifiedAt),
                    )
                }
            }
            item {
                profileEffectTone?.let { tone ->
                    EffectBadge(
                        tone = tone,
                        honestLabel = VerifiedShellActions.MODEL_PROFILE_SCOPE.honestLabel,
                    )
                }
            }
            item { VerifiedScopeCard(VerifiedShellActions.DEVICE_NAME_SCOPE) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { applySpoof() },
                        enabled = !busy && hasSelection,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (busy) {
                            // U2（M3E 改版 §5）：读回断言短等待 → shape-morphing
                            // LoadingIndicator（reduced motion 自动降级静态确定态）
                            AbyssLoadingIndicator(modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(
                            "应用伪装（L${level.ordinal + 1}）",
                            // U1（M3E 改版 §4.2 主操作按钮行）：主 CTA 文字换
                            // emphasized 档（labelLarge 官方 emphasized 派生）。
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    OutlinedButton(
                        onClick = { resetSpoof() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("恢复真实身份", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    // ── 机型选择弹层：搜索 + 厂商筛选 + 列表（点选即回填并关闭）────────
    if (pickerOpen) {
        HudModalBottomSheet(onDismissRequest = { pickerOpen = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "选择机型",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(10.dp))
                OutlinedTextField(
                    value = pickerQuery,
                    onValueChange = { pickerQuery = it },
                    placeholder = { Text("搜索品牌或型号") },
                    leadingIcon = { Icon(AbyssIcons.icon("search"), contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(1 + Vendor.entries.size) { index ->
                        if (index == 0) {
                            SelectableChip(
                                text = "全部",
                                selected = vendorFilter == null,
                                onClick = { vendorFilter = null },
                            )
                        } else {
                            val vendor = Vendor.entries[index - 1]
                            SelectableChip(
                                text = vendor.label,
                                selected = vendorFilter == vendor,
                                onClick = { vendorFilter = vendor },
                            )
                        }
                    }
                }
                Spacer(Modifier.size(6.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(visibleProfiles.size, key = { visibleProfiles[it].id }) { index ->
                        val profile = visibleProfiles[index]
                        val selected = selectedProfileId == profile.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                )
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "选择${profile.name}",
                                ) {
                                    selectedProfileId = profile.id
                                    if (deviceName.isBlank()) deviceName = profile.name
                                    if (bluetoothName.isBlank()) bluetoothName = profile.name
                                    customExpanded = false
                                    pickerOpen = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${profile.vendor.label} · ${profile.brand} · Android ${profile.androidRelease}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = AbyssIcons.icon("check"),
                                    contentDescription = "已选",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    if (visibleProfiles.isEmpty()) {
                        item {
                            Text(
                                text = "没有匹配的机型",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.size(16.dp))
            }
        }
    }
}
