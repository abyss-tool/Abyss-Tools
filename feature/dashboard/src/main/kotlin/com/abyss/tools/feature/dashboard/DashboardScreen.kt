package com.abyss.tools.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.abyss.tools.core.common.AppInfo
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeTier
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.badgeIcon
import com.abyss.tools.core.designsystem.component.GatedToolCard
import com.abyss.tools.core.designsystem.component.HelpIconButton
import com.abyss.tools.core.designsystem.component.InteractiveStatusChip
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.MonoSkeleton
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.PermissionCenterCard
import com.abyss.tools.core.designsystem.component.PrivilegeHeroCard
import com.abyss.tools.core.designsystem.component.TierBadge
import com.abyss.tools.core.designsystem.component.TierExplanationDialog
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.AbyssDisplayNum
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.plugin.PluginIndex
import com.abyss.tools.core.plugin.PluginRepository
import com.abyss.tools.core.update.UpdateCheckResult
import com.abyss.tools.core.update.UpdateManager
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch

/**
 * 仪表盘 —— 主界面第一 tab：状态总览 / 快捷入口 / 补丁更新 / 插件本机态。
 */

/** Shizuku 徽章语义（app 壳从 core:shell 状态映射，避免 dashboard 依赖 Shizuku AAR）。 */
sealed interface ShizukuUi {
    data object NotRunning : ShizukuUi
    data object RunningUnauthorized : ShizukuUi
    data object Authorized : ShizukuUi
}

/**
 * 仪表盘更新卡片状态（app 不直接消费 UpdateCheckResult，映射到此）。
 */
internal sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(
        val version: String,
        val notes: String?,
        val patchApplicable: Boolean,
    ) : UpdateUi

    data class Failed(val message: String) : UpdateUi
}

/**
 * 生效态四分类计数（U3，M3E 改版 §6.1「生效态概览」）：app 壳从
 * core:shell EffectStateStore 映射传入 —— dashboard 零 shell 依赖
 * （与 ShizukuUi 的「app 壳映射」模式同构）。null = 不渲染（旧调用零破坏）。
 */
data class EffectOverview(
    val applied: Int,
    val reverted: Int,
    val blocked: Int,
    val profileOnly: Int,
) {
    /** 登记总数（空态判定：全 0 不渲染概览行）。 */
    val total: Int get() = applied + reverted + blocked + profileOnly
}

@Composable
fun DashboardScreen(
    backdrop: Backdrop?,
    pluginRepository: PluginRepository,
    updateManager: UpdateManager,
    onOpenTool: (String) -> Unit,
    onOpenPlugins: () -> Unit,
    bottomClearance: Dp,
    installedPluginCount: Int = 0,
    autoCheckUpdates: Boolean = false,
    shizukuUi: ShizukuUi = ShizukuUi.NotRunning,
    installPermGranted: Boolean = false,
    /** ARC-011 / FEAT-038：权限能力快照；null = 旧调用（退回两枚圆点，零破坏）。 */
    snapshot: PrivilegeSnapshot? = null,
    /** 「去授权」统一落点（能力 → 系统页 / 请求）。 */
    onOpenCapability: (Capability) -> Unit = {},
    /** U3：生效态四分类计数；null = 不渲染概览行（旧调用零破坏）。 */
    effectOverview: EffectOverview? = null,
    /** U3 收口（M3E 改版 §6.1）：概览格点击 → 诊断中心（真实导航，非死点击）。 */
    onOpenDiagnostics: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var showTierDialog by remember { mutableStateOf(false) }

    // FEAT-039 FR-007：快捷工具单一数据源 —— count / key 全部由列表推导。
    // ARC-012 §7.4：行内两列（2×2 网格），行数 = ceil(size / 2)。
    val quickTools = remember { ToolCatalog.QUICK_TOOL_IDS.mapNotNull(ToolCatalog::byId) }
    val quickRows = remember(quickTools) { quickTools.chunked(2) }

    // ── 插件索引（仪表盘只取统计）────────────────────────────────────
    var indexState by remember { mutableStateOf<UiState<PluginIndex>>(UiState.Loading) }
    LaunchedEffect(Unit) {
        indexState = pluginRepository.fetchIndex().toUiState()
    }

    // ── 更新检查 ─────────────────────────────────────────────────────
    var updateUi by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }
    val checkUpdate: () -> Unit = {
        if (updateUi !is UpdateUi.Checking) {
            updateUi = UpdateUi.Checking
            scope.launch {
                updateUi = when (val r = updateManager.checkForUpdate(AppInfo.version)) {
                    is UpdateCheckResult.UpToDate -> UpdateUi.UpToDate
                    is UpdateCheckResult.Available -> UpdateUi.Available(
                        version = r.manifest.versionName,
                        notes = r.manifest.notes,
                        patchApplicable = r.patchApplicable,
                    )

                    is UpdateCheckResult.Failed -> UpdateUi.Failed(
                        r.error.message ?: r.error.javaClass.simpleName
                    )
                }
            }
        }
    }

    // ── 启动时自动检查（设置页开关接线）──────────────────────────────
    LaunchedEffect(autoCheckUpdates) {
        if (autoCheckUpdates && updateUi is UpdateUi.Idle) checkUpdate()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.size(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "深渊工具",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(10.dp))
                LabeledStatusChip(text = "v${AppInfo.VERSION_NAME}", tone = ChipTone.OK)
            }
            Text(
                text = "系统级超级工具箱 · 无 Root · Shizuku + 沙箱 + 脚本引擎",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                bottom = bottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // ── 状态区（FEAT-038）：档位徽章 + 小问号 + 五枚能力片 + 环境提示 ──
            // 快照为 null 的旧调用退回 v0.10.1 的两枚圆点（预览 / 旧测试零破坏）。
            // 错峰入场（v0.7.6）：包裹 Box 挂 entranceStagger，卡片零改动。
            item {
                Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                    if (snapshot == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val (shizukuLabel, shizukuTone) = when (shizukuUi) {
                                ShizukuUi.Authorized -> "Shizuku · 已授权" to ChipTone.OK
                                ShizukuUi.RunningUnauthorized -> "Shizuku · 未授权" to ChipTone.WARN
                                ShizukuUi.NotRunning -> "Shizuku · 未运行" to ChipTone.NEUTRAL
                            }
                            // 审查修正 0.7：旧调用回退分支的圆点只进 contentDescription，
                            // 肉眼不可见 —— 换 LabeledStatusChip 回补可见文字。
                            LabeledStatusChip(text = shizukuLabel, tone = shizukuTone)
                            LabeledStatusChip(
                                text = if (installPermGranted) "安装未知应用 · 已允许" else "安装未知应用 · 未允许",
                                tone = if (installPermGranted) ChipTone.OK else ChipTone.WARN,
                            )
                        }
                    } else {
                        Column {
                            PrivilegeHeroCard(
                                snapshot = snapshot,
                                onExplain = { showTierDialog = true },
                                // ARC-012 D-2：Hero 主按钮统一走 onOpenCapability
                                // → CapabilityGuideIntents.open()（SHL-009 生效态
                                // 断言：onResume 重探 = verify，引导仍在 = rollback）
                                onOpenCapability = onOpenCapability,
                            )
                            // U3（M3E 改版 §6.1）：生效态概览行 —— 四态计数紧跟档位卡；
                            // 空态（全 0）不渲染，避免首次启动多一行无信息卡。
                            if (effectOverview != null && effectOverview.total > 0) {
                                Spacer(Modifier.size(10.dp))
                                EffectOverviewRow(
                                    overview = effectOverview,
                                    onOpenDiagnostics = onOpenDiagnostics,
                                )
                            }
                        }
                    }
                }
            }

            // ── 权限中心（v0.11.17）：五类系统授权集中一处 ─────────────
            // 改造前：授权入口散落 18 个功能页的置顶棕色卡，进页面先被警告色
            // 拦一道。改造后：功能页只留一行中性提示，授权动作统一在这里完成。
            if (snapshot != null) {
                item {
                    Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                        PermissionCenterCard(
                            snapshot = snapshot,
                            onOpenCapability = onOpenCapability,
                        )
                    }
                }
            }

            if (snapshot != null && showTierDialog) {
                item {
                    TierExplanationDialog(
                        snapshot = snapshot,
                        onDismiss = { showTierDialog = false },
                        onOpenCapability = { cap ->
                            showTierDialog = false
                            onOpenCapability(cap)
                        },
                    )
                }
            }

            // ── 统计卡（ARC-012 D-5 / §7.3）─────────────────────────────
            item {
                Box(Modifier.fillMaxWidth().entranceStagger(2)) {
                    StatsRow(
                        indexState = indexState,
                        updateUi = updateUi,
                    )
                }
            }

            // ── 版本更新卡（液态玻璃件：采样主内容）────────────────────
            item {
                Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                    UpdateCard(
                        backdrop = backdrop,
                        updateUi = updateUi,
                        onCheck = checkUpdate,
                    )
                }
            }

            // ── 快捷工具（ARC-012 §7.4：2×2 网格）─────────────────────
            item {
                Box(Modifier.fillMaxWidth().entranceStagger(4)) {
                    SectionHeader(title = "快捷工具")
                }
            }
            // §7.4：行内两列、间距 12dp；卡片数量仍由 QUICK_TOOL_IDS
            // 单一数据源推导（FEAT-039 FR-007），奇数尾行不补空卡。
            items(
                count = quickRows.size,
                key = { row -> "quick-row-" + quickRows[row].joinToString("-") { it.id } },
            ) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    quickRows[row].forEachIndexed { col, tool ->
                        Box(
                            Modifier
                                .weight(1f)
                                .entranceStagger(5 + row * 2 + col),
                        ) {
                            // 锁定 / 解锁由同一份快照裁决；点击统一交给
                            // onOpenTool（AbyssRoot 裁决：门禁说明页 / 真实页）
                            GatedToolCard(
                                tool = tool,
                                snapshot = snapshot,
                                onOpen = { onOpenTool(tool.id) },
                            )
                        }
                    }
                }
            }

            // ── 插件生态入口 ──────────────────────────────────────────
            item {
                // 标题在错峰 Box 外（Box 子项堆叠会让标题与半透明卡面重叠）
                Column {
                    SectionHeader(title = "插件生态")
                    Spacer(Modifier.size(6.dp))
                    Box(Modifier.fillMaxWidth().entranceStagger(9)) {
                        PluginEntryCard(
                            indexState = indexState,
                            installedPluginCount = installedPluginCount,
                            onOpen = onOpenPlugins,
                        )
                    }
                }
            }

            // ── 路线图 ────────────────────────────────────────────────
            item {
                Column {
                    SectionHeader(title = "框架路线图")
                    Box(Modifier.fillMaxWidth().entranceStagger(10)) {
                        RoadmapCard()
                    }
                }
            }
        }
    }
}

/**
 * ARC-012 §7.3 · 数据卡取值四态：数字 / 骨架 / 「—」不适用 / 不可用。
 *
 * D-5 裁决：「—」仅表示「该项不适用」；加载中一律骨架（禁缓存值 /
 * 禁假数字，NB-19 纪律不变）；拉取失败诚实显示「不可用」。
 */
private sealed interface StatValue {
    data class Known(val value: Int) : StatValue
    data object Skeleton : StatValue
    data object NotApplicable : StatValue
    data object Unavailable : StatValue
}

@Composable
private fun StatsRow(indexState: UiState<PluginIndex>, updateUi: UpdateUi) {
    // ARC-012 D-5 / §7.3：三卡绑定 builtInCount / 插件索引 / UpdateChecker
    // 待更新数 —— 数值禁止写死，全部实时统计（FEAT-001 FR-001 单一事实源）。
    val pluginStat: StatValue = when (indexState) {
        is UiState.Data -> StatValue.Known(indexState.value.plugins.size)
        is UiState.Loading -> StatValue.Skeleton
        is UiState.Error -> StatValue.Unavailable
    }
    val updateStat: StatValue = when (updateUi) {
        is UpdateUi.Available -> StatValue.Known(1)
        UpdateUi.UpToDate -> StatValue.Known(0)
        UpdateUi.Checking -> StatValue.Skeleton
        // 未检查时待更新数不适用 →「—」（D-5：「—」仅此一处语义）
        UpdateUi.Idle -> StatValue.NotApplicable
        is UpdateUi.Failed -> StatValue.Unavailable
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard(
            value = StatValue.Known(ToolCatalog.builtInCount),
            label = "内置功能",
            modifier = Modifier.weight(1f),
        )
        StatCard(
            value = pluginStat,
            label = "引擎插件",
            modifier = Modifier.weight(1f),
        )
        StatCard(
            value = updateStat,
            label = "待更新",
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 单张统计卡（ARC-012 §7.3）：40sp 等宽大数字（AbyssDisplayNum）+
 * 11sp 说明；背景 surfaceContainerLow（Mono 档 #161616，比卡片更暗、
 * 降低存在感）。已知值沿用 0→目标值滚动动画（v0.7.6 仪式感），目标值
 * 变化时从当前值续动；reduced motion 直切。
 */
@Composable
private fun StatCard(value: StatValue, label: String, modifier: Modifier = Modifier) {
    val reducedMotion = rememberReducedMotion()
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (value) {
            is StatValue.Known -> {
                val target = value.value
                val count = remember { Animatable(if (reducedMotion) target.toFloat() else 0f) }
                // N-UI-002 FR-005（D-04）：环形进度数值自写 tween（900/220）→
                // motionScheme.defaultEffectsSpec（物理弹簧统一供给）；220ms 步进
                // 延迟改由 kotlinx delay 承载（spring 无 delayMillis，语义等价，
                // 与 entranceStagger 同款裁决）。
                val countSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                LaunchedEffect(target) {
                    if (reducedMotion) {
                        count.snapTo(target.toFloat())
                    } else {
                        delay(220)
                        count.animateTo(
                            targetValue = target.toFloat(),
                            animationSpec = countSpec,
                        )
                    }
                }
                Text(
                    text = "${count.value.roundToInt()}",
                    style = AbyssDisplayNum,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            // ARC-007 / D-5：加载中一律骨架，禁止显示缓存数值或「—」
            StatValue.Skeleton -> MonoSkeleton(
                modifier = Modifier
                    .width(36.dp)
                    .height(40.dp),
            )
            // D-5：「—」仅表示「不适用」（装饰层明度，不承载信息）
            StatValue.NotApplicable -> Text(
                text = "—",
                style = AbyssDisplayNum,
                color = MaterialTheme.colorScheme.outline,
            )
            StatValue.Unavailable -> Text(
                text = "不可用",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Spacer(Modifier.size(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun UpdateCard(
    backdrop: Backdrop?,
    updateUi: UpdateUi,
    onCheck: () -> Unit,
) {
    AbyssGlassSurface(
        backdrop = backdrop,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "版本更新",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                when (updateUi) {
                    is UpdateUi.Checking -> AbyssLoadingIndicator(
                        modifier = Modifier.size(18.dp),
                    )

                    is UpdateUi.UpToDate -> LabeledStatusChip("已是最新", ChipTone.OK)
                    is UpdateUi.Available -> LabeledStatusChip(
                        if (updateUi.patchApplicable) "增量可用" else "新版本",
                        ChipTone.WARN,
                    )

                    is UpdateUi.Failed -> LabeledStatusChip("检查失败", ChipTone.ERROR)
                    UpdateUi.Idle -> LabeledStatusChip("待检查", ChipTone.NEUTRAL)
                }
            }
            Spacer(Modifier.size(8.dp))
            val statusText = when (updateUi) {
                UpdateUi.Idle -> "渠道：Abyss-Tools-Release · version.json（GitHub Raw）"
                UpdateUi.Checking -> "正在读取发布仓清单…"
                UpdateUi.UpToDate -> "当前 v${AppInfo.VERSION_NAME} 已是通道最新"
                is UpdateUi.Available -> buildString {
                    append("发现 v")
                    append(updateUi.version)
                    append("：")
                    append(updateUi.notes ?: "（未附说明）")
                    append(" · ")
                    append(
                        if (updateUi.patchApplicable) "含增量补丁资产，将优先合成后安装"
                        else "本次为整包更新（通道暂无增量补丁资产）"
                    )
                }

                is UpdateUi.Failed -> "更新通道不可达：${updateUi.message}"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Button(onClick = onCheck, enabled = updateUi !is UpdateUi.Checking) {
                Text("检查更新")
            }
        }
    }
}

@Composable
private fun PluginEntryCard(
    indexState: UiState<PluginIndex>,
    installedPluginCount: Int,
    onOpen: () -> Unit,
) {
    // NB-19：三态如实 —— 不再用 `?: 13` 假计数。
    val countText = when (indexState) {
        is UiState.Data -> "插件中心 · ${indexState.value.plugins.size} 个引擎级插件"
        is UiState.Loading -> "插件中心 · 读取中"
        is UiState.Error -> "插件中心 · 索引不可用"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = countText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            if (installedPluginCount > 0) {
                LabeledStatusChip("本机已装 $installedPluginCount", ChipTone.OK)
            }
        }
        Spacer(Modifier.size(10.dp))
        Button(onClick = onOpen) { Text("进入插件中心") }
    }
}

@Composable
private fun RoadmapCard() {
    val phases = listOf(
        "Phase 1 框架与终端成型" to "三栏主界面 / 分类导航 / 插件框架 / 补丁更新引擎",
        "Phase 2 任务系统与插件内核" to "任务→模块→特征调用链 · DexClassLoader 插件加载",
        "Phase 3 硬核功能接入" to "沙箱双开 · Python 引擎 · 悬浮球与灵动岛",
        "Phase 4 完善与结项" to "Web 控制台 · 设备管理器 · 图标伪装",
        "v0.8.0 大内置化（已落地）" to "六插件内置化 · 系统控制中心 · 黑洞时钟组件 · M3 全面进化",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        phases.forEachIndexed { index, (title, desc) ->
            Row {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (index == 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        // N-UI-002 FR-003：标题显式取色（onSurface）
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}


/**
 * 生效态概览行（U3，M3E 改版 §6.1）：四态计数紧跟档位 hero 卡 ——
 * 「● 已生效 12 ▲ 已回滚 1 ▣ 未就绪 3 ◇ 仅档案 2」。
 *
 * D-2 四通道冗余（色觉 / 灰度 / TalkBack 下均能区分）：
 *  - 颜色 role：APPLIED→primary / REVERTED→error / BLOCKED→outline /
 *    PROFILE_ONLY→tertiary（仅档案不是成功，不用主色绿系语义）；
 *  - 图标：check_circle / undo / lock / description（与 EffectBadge 同源）；
 *  - 数字 + 文案：状态词直接可见；
 *  - contentDescription：整行完整语义（不只朗读数字）。
 *
 * U3 收口（M3E 改版 §6.1）：每格可点 → 诊断中心（此前注释「点击跳诊断中心
 * 为后续 —— 诊断筛选器是未有能力」的欠账在本轮补上：诊断中心已随 U3 落地，
 * 四态级筛选属后续批次，先落「点开可看全量时间线」的真实导航 —— R1 纪律
 * 不变：没有真实目的地的点击不接线）。
 */
@Composable
private fun EffectOverviewRow(overview: EffectOverview, onOpenDiagnostics: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EffectOverviewCell(
                icon = EffectBadgeTone.APPLIED.badgeIcon(),
                label = "已生效",
                count = overview.applied,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
                onClick = onOpenDiagnostics,
            )
            EffectOverviewCell(
                icon = EffectBadgeTone.REVERTED.badgeIcon(),
                label = "已回滚",
                count = overview.reverted,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
                onClick = onOpenDiagnostics,
            )
            EffectOverviewCell(
                icon = EffectBadgeTone.BLOCKED.badgeIcon(),
                label = "未就绪",
                count = overview.blocked,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f),
                onClick = onOpenDiagnostics,
            )
            EffectOverviewCell(
                icon = EffectBadgeTone.PROFILE_ONLY.badgeIcon(),
                label = "仅档案",
                count = overview.profileOnly,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f),
                onClick = onOpenDiagnostics,
            )
        }
    }
}

@Composable
private fun EffectOverviewCell(
    icon: ImageVector,
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$label $count 项，点开诊断中心" }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：大数字显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
