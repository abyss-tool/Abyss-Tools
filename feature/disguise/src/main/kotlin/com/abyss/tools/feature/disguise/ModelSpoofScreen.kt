package com.abyss.tools.feature.disguise

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.pressScale
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.VerifiedShellActions
import java.io.File
import kotlinx.coroutines.launch

/**
 * 机型伪装 v2 —— 「选择 → 方式 → 程度」三步流程页。
 *
 * 重构（功能页改版）：旧版是 9 张卡片平铺的单页长列表，机型选择是 26 枚
 * chip 三列网格塞在卡片里；新版按实际操作流程分级：
 *
 *  ① 选择机型 —— 已选机型卡 + 「档案库选择」弹层（搜索 + 厂商过滤 +
 *     全量列表）+ 自定义档案弹层；
 *  ② 伪装方式 —— 五级模式卡（FEAT-000 原样保留，能力真值标注）；
 *  ③ 伪装程度 —— L1/L2/L3 行式单选 + 每档对应输入字段。
 *
 * 引擎语义逐字保留（SHL-009）：L1 设备名写入读回断言；L2/L3 档案仅
 * 导出（ProfileOnly，无 Hook 消费方，绝不用「已生效」语气）；L3 蓝牙名
 * 同步读回断言；恢复 = 删覆写 + 清档案。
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

    // NB-32：用户输入 rememberSaveable —— 旋转 / 深浅色切换重建不回退表单；
    // busy / feedback 为瞬态执行态保持 remember（重建后如实回待执行态）。
    var level by rememberSaveable { mutableStateOf(settings.modelSpoofLevel) }
    var disguiseMode by rememberSaveable { mutableStateOf(settings.disguiseMode) }
    val modeSnapshot = privilegeSnapshot ?: PrivilegeSnapshot()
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

    // ── 弹层状态：机型选择 / 自定义档案 ──────────────────────────────
    var showPicker by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }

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
            feedback = "先选择机型档案，或填写自定义型号"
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

    /** 弹层选档案：写入选中态并预填名称字段（空位才填，不覆盖已输入）。 */
    fun onPickProfile(profile: ModelProfile) {
        selectedProfileId = if (selectedProfileId == profile.id) null else profile.id
        if (deviceName.isBlank()) deviceName = profile.name
        if (bluetoothName.isBlank()) bluetoothName = profile.name
    }

    val selectedProfile = effectiveProfile()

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

            // ── N-DSG-004：策略路由预览入口（能力取自权限快照）──────────
            item {
                DisguiseStrategyEntry(
                    suite = DisguiseSuite.MODEL,
                    capabilities = (privilegeSnapshot ?: PrivilegeSnapshot()).capabilities,
                    gateway = gateway,
                    runner = runner,
                    deviceName = deviceName.ifBlank { effectiveProfile()?.name.orEmpty() },
                )
            }

            // ── ① 选择机型（弹层选择 + 已选摘要）───────────────────────
            item {
                SectionHeader(title = "第一步 · 选择机型")
                SelectedModelCard(
                    profile = selectedProfile,
                    profileId = selectedProfileId,
                    customModel = customModel,
                    onOpenPicker = { showPicker = true },
                    onOpenCustom = { showCustom = true },
                    onClear = {
                        selectedProfileId = null
                        customModel = ""
                        customBrand = ""
                        customFingerprint = ""
                        settings.customModel = ""
                        settings.customBrand = ""
                        settings.customFingerprint = ""
                    },
                )
            }

            // ── ② 伪装方式（五级模式）──────────────────────────────────
            item {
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
            }

            // ── ③ 伪装程度（L1/L2/L3 行式单选 + 对应输入）──────────────
            item {
                SectionHeader(title = "第三步 · 伪装程度")
                SpoofLevelCard(
                    level = level,
                    onLevel = { level = it },
                    deviceName = deviceName,
                    onDeviceName = { deviceName = it },
                    bluetoothName = bluetoothName,
                    onBluetoothName = { bluetoothName = it },
                    selectedProfileName = selectedProfile?.name,
                )
            }

            // ── 真机信息（默认收起，伪装基线对照用）────────────────────
            item {
                DisclosureCard(title = "真机信息（伪装基线）") {
                    InfoRow(label = "品牌 BRAND", value = Build.BRAND)
                    InfoRow(label = "型号 MODEL", value = Build.MODEL)
                    InfoRow(label = "设备 DEVICE", value = Build.DEVICE)
                    InfoRow(label = "指纹 FINGERPRINT", value = Build.FINGERPRINT)
                    InfoRow(label = "系统版本", value = "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
                }
            }

            // ── 动作 ───────────────────────────────────────────────────
            item { ExecFeedback(feedback, feedbackError, feedbackDetail) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { applySpoof() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (busy) {
                            AbyssLoadingIndicator(modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(
                            "应用伪装（L${level.ordinal + 1}）",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                    OutlinedButton(
                        onClick = { resetSpoof() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("恢复真实身份") }
                }
            }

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
        }
    }

    // ── 机型档案库弹层（搜索 + 厂商过滤 + 全量列表 + 自定义入口）────────
    if (showPicker) {
        ModelPickerSheet(
            selectedProfileId = selectedProfileId,
            onPick = { profile ->
                onPickProfile(profile)
                showPicker = false
            },
            onOpenCustom = {
                showPicker = false
                showCustom = true
            },
            onDismiss = { showPicker = false },
        )
    }

    // ── 自定义档案弹层（型号 / 品牌 / 指纹三件）────────────────────────
    if (showCustom) {
        CustomProfileSheet(
            model = customModel,
            brand = customBrand,
            fingerprint = customFingerprint,
            onSave = { model, brand, fingerprint ->
                customModel = model
                customBrand = brand
                customFingerprint = fingerprint
                settings.customModel = model
                settings.customBrand = brand
                settings.customFingerprint = fingerprint
                // 自定义档案生效前提：不选预置档案
                selectedProfileId = null
                if (deviceName.isBlank()) deviceName = model
                if (bluetoothName.isBlank()) bluetoothName = model
                showCustom = false
            },
            onDismiss = { showCustom = false },
        )
    }
}

/**
 * 已选机型卡：未选 = 空态引导（两入口按钮）；已选 = 厂商徽章 + 机型名 +
 * 型号 / 指纹摘要 + 更换 / 清除动作（v2：取代旧版 26 枚 chip 三列网格）。
 */
@Composable
private fun SelectedModelCard(
    profile: ModelProfile?,
    profileId: String?,
    customModel: String,
    onOpenPicker: () -> Unit,
    onOpenCustom: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        if (profile == null) {
            Text(
                text = "尚未选择机型",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = "从档案库选择，或自定义型号指纹",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenPicker, modifier = Modifier.weight(1f)) {
                    Text("从档案库选择")
                }
                OutlinedButton(onClick = onOpenCustom, modifier = Modifier.weight(1f)) {
                    Text("自定义档案")
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(8.dp))
                        // 厂商徽章（自定义档案 = CUSTOM）
                        val vendorLabel = if (profile.id == "custom") {
                            "自定义"
                        } else {
                            profile.vendor.label
                        }
                        Text(
                            text = vendorLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = "型号 ${profile.model} · 代号 ${profile.device}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = profile.fingerprint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onOpenPicker, modifier = Modifier.weight(1f)) {
                    Text(if (profileId != null || customModel.isBlank()) "更换机型" else "选择预置档案")
                }
                TextButton(onClick = onClear) { Text("清除") }
            }
        }
    }
}

/**
 * 伪装程度卡 v2：L1/L2/L3 行式单选（整行可点 + 选中态 + 每档说明），
 * 取代旧版「chip + 右侧说明」两栏错位布局；档位说明与输入字段随选中态
 * 展开（AnimatedVisibility），对应关系一眼可见。
 */
@Composable
private fun SpoofLevelCard(
    level: SpoofLevel,
    onLevel: (SpoofLevel) -> Unit,
    deviceName: String,
    onDeviceName: (String) -> Unit,
    bluetoothName: String,
    onBluetoothName: (String) -> Unit,
    selectedProfileName: String?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        SpoofLevel.entries.forEach { l ->
            val selected = level == l
            val interaction = remember { MutableInteractionSource() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(interaction)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)
                        },
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                    ) { onLevel(l) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                // 单选标记：● 选中 / ○ 未选（形状 + 文案双通道，不依赖颜色）
                Text(
                    text = if (selected) "●" else "○",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "L${l.ordinal + 1} ${l.label}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = l.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                Spacer(Modifier.size(8.dp))
            }
        }

        // ── 选中档位的输入字段（L3 追加蓝牙名）───────────────────────
        OutlinedTextField(
            value = deviceName,
            onValueChange = onDeviceName,
            label = {
                Text(
                    if (selectedProfileName != null && deviceName.isBlank()) {
                        "系统设备名（留空 = $selectedProfileName）"
                    } else {
                        "系统设备名"
                    },
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (level == SpoofLevel.DEEP) {
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = bluetoothName,
                onValueChange = onBluetoothName,
                label = { Text("蓝牙名（留空 = 同设备名）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 折叠卡（v2 新增共享件）：标题行点击展开 / 收起，默认收起 —— 真机信息
 * 这类对照性内容不再常驻占屏。图标 + 文案双通道表达展开态。
 */
@Composable
internal fun DisclosureCard(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        val interaction = remember { MutableInteractionSource() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(interaction)
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                ) { expanded = !expanded }
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                Spacer(Modifier.size(8.dp))
                content()
            }
        }
    }
}
