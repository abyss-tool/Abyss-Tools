package com.abyss.tools.feature.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.CapabilityGuide
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.TierBadge
import com.abyss.tools.core.designsystem.component.TierExplanationDialog
import com.abyss.tools.core.designsystem.component.capabilityLabels
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariant
import com.abyss.tools.core.shell.ShizukuVariants

/**
 * 首启新手引导 —— 权限一站式申请（完成前不进主界面）。
 *
 * M3 Expressive 重做（N-UI-002 体系延伸）：
 *  - 保留八步权限门与 UGRL 免责声明显式确认（同意勾选控件 shape-morph
 *    ToggleButton 保留并优化：图标 + 强调态字阶 + 确认态入场）；
 *  - 其余界面全量重构：M3E 波浪进度条 / 步进胶囊形变 / 分级色板卡 /
 *    ListItem 能力行 / 编号步骤条 / 响应式导航底栏；
 *  - 转场全部走 MaterialTheme.motionScheme（方向性横滑 + 淡入淡出 +
 *    图标 scale morph + 条件区展开/收起），rememberReducedMotion 直切；
 *  - 零 emoji：所有状态由 Material 图标 + 语义色 + 文案四通道承载。
 *
 * 权限不是一次性全要 —— 每一步讲清楚「干什么用 / 不给会怎样」；
 * 档位中心只展示真值与路径，无障碍与 ultra 都是可缺失档，不卡流程。
 */

@Composable
fun OnboardingScreen(
    shizukuStatus: ShizukuStatus,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onDone: () -> Unit,
    /** ARC-009 修订：权限快照（档位中心 / 就绪页消费；默认空 = 旧调用）。 */
    privilegeSnapshot: PrivilegeSnapshot = PrivilegeSnapshot(),
    onOpenCapability: (Capability) -> Unit = {},
) {
    val context = LocalContext.current

    // NB-20：旋转 / 进程重建丢步 —— 引导是八步门，step 存 saveable；
    // 免责声明保持非持久（重建后必须重新接受 —— 保守取向）。
    var step by rememberSaveable { mutableStateOf(0) }
    var disclaimerAccepted by remember { mutableStateOf(false) }

    // 步 3：安装未知应用（进入该步时重查真值）
    var installGranted by remember { mutableStateOf(false) }
    LaunchedEffect(step) {
        if (step == 3) {
            installGranted = runCatching {
                context.packageManager.canRequestPackageInstalls()
            }.getOrDefault(false)
        }
    }

    // 步 4：可选权限
    var locationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var notificationsEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(step) {
        if (step == 4) {
            locationGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            notificationsEnabled = runCatching {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }.getOrDefault(true)
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants -> locationGranted = grants.values.any { it } }

    val reducedMotion = rememberReducedMotion()
    // 组合期捕获 motionScheme spec（transitionSpec lambda 非组合上下文）
    val slideSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val progress by animateFloatAsState(
        targetValue = OnboardingNav.progress(step),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>(),
        label = "onboarding_progress",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        OnboardingTopBar(step = step)

        // M3E 波浪进度条：progress 关闭末端 stop indicator（N-UPD-005 单点收口）
        AbyssWavyProgress(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AbyssSpacing.Screen)
                .height(6.dp),
        )

        Spacer(Modifier.size(AbyssSpacing.S))
        StepPills(step = step)
        Spacer(Modifier.size(AbyssSpacing.S))

        // 固定步骤徽标：随步进做 M3E 图标 / 分级色板 scale morph
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AbyssSpacing.S),
            contentAlignment = Alignment.Center,
        ) {
            HeroBadge(step = step, fadeSpec = fadeSpec, scaleSpec = scaleSpec)
        }

        // ── 步骤内容：前进自右入，后退自左入；reduced motion 直切 ───────
        AnimatedContent(
            targetState = step,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val forward = targetState > initialState
                    (
                        slideInHorizontally(slideSpec) { if (forward) it / 6 else -it / 6 } +
                            fadeIn(fadeSpec)
                        ) togetherWith (
                        slideOutHorizontally(slideSpec) { if (forward) -it / 6 else it / 6 } +
                            fadeOut(fadeSpec)
                        )
                }
            },
            label = "onboarding_step",
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AbyssSpacing.Screen),
                verticalArrangement = Arrangement.spacedBy(AbyssSpacing.L),
            ) {
                when (currentStep) {
                    0 -> WelcomeStep(disclaimerAccepted) { disclaimerAccepted = it }

                    1 -> ShizukuExplainerStep(shizukuStatus = shizukuStatus)

                    2 -> ShizukuSetupStep(
                        shizukuStatus = shizukuStatus,
                        onRequestPermission = onRequestShizukuPermission,
                        onOpenShizuku = onOpenShizukuApp,
                    )

                    3 -> InstallPermStep(
                        granted = installGranted,
                        onOpenSettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }
                        },
                        onRefresh = {
                            installGranted = runCatching {
                                context.packageManager.canRequestPackageInstalls()
                            }.getOrDefault(false)
                        },
                    )

                    4 -> OptionalPermStep(
                        locationGranted = locationGranted,
                        onRequestLocation = {
                            locationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        notificationsEnabled = notificationsEnabled,
                        onOpenNotificationSettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            }
                        },
                    )

                    5 -> TierCenterStep(
                        snapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    6 -> FeatureTourStep()

                    7 -> ReadyStep(
                        shizukuStatus = shizukuStatus,
                        snapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )
                }
            }
        }

        OnboardingNavBar(
            step = step,
            canAdvance = OnboardingNav.canAdvance(step, disclaimerAccepted),
            fadeSpec = fadeSpec,
            onBack = { OnboardingNav.back(step)?.let { step = it } },
            onNext = { OnboardingNav.next(step)?.let { step = it } ?: onDone() },
            onSkip = { step = OnboardingNav.skipTo() },
        )
    }
}

// ── M3 页头 / 进度 / 导航 ──────────────────────────────────────────────

@Composable
private fun OnboardingTopBar(step: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AbyssSpacing.Screen, vertical = AbyssSpacing.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(42.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.size(AbyssSpacing.M))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "深渊工具",
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "首启配置",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Text(
                text = "第 ${step + 1} / ${OnboardingNav.TOTAL_STEPS} 步",
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** M3E 步进胶囊：当前步拉宽形变，已完成步走 tonal role，未到步走轨道灰。 */
@Composable
private fun StepPills(step: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AbyssSpacing.Screen),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.XS),
    ) {
        repeat(OnboardingNav.TOTAL_STEPS) { index ->
            val width by animateDpAsState(
                targetValue = if (index == step) 28.dp else 8.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>(),
                label = "step_pill_$index",
            )
            val container = when {
                index == step -> MaterialTheme.colorScheme.primary
                index < step -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            Box(
                modifier = Modifier
                    .size(width = width, height = 8.dp)
                    .background(container, MaterialTheme.shapes.small),
            )
        }
    }
}

@Composable
private fun OnboardingNavBar(
    step: Int,
    canAdvance: Boolean,
    fadeSpec: FiniteAnimationSpec<Float>,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val expandSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()
    val enter = if (reduced) {
        EnterTransition.None
    } else {
        fadeIn(fadeSpec) + expandVertically(expandSpec)
    }
    val exit = if (reduced) {
        ExitTransition.None
    } else {
        fadeOut(fadeSpec) + shrinkVertically(expandSpec)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = AbyssSpacing.Screen, vertical = AbyssSpacing.M),
            verticalArrangement = Arrangement.spacedBy(AbyssSpacing.XS),
        ) {
            AnimatedVisibility(visible = OnboardingNav.isSkippable(step), enter = enter, exit = exit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onSkip) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(AbyssSpacing.XS))
                        Text("跳过权限设置")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
            ) {
                AnimatedVisibility(visible = OnboardingNav.canGoBack(step), enter = enter, exit = exit) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(AbyssSpacing.XS))
                        Text("上一步")
                    }
                }
                Button(
                    onClick = onNext,
                    enabled = canAdvance,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        text = if (OnboardingNav.isLastStep(step)) "进入深渊工具" else "下一步",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                    Spacer(Modifier.size(AbyssSpacing.XS))
                    Icon(
                        imageVector = if (OnboardingNav.isLastStep(step)) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

// ── 步 0：欢迎 + 免责声明 ───────────────────────────────────────────────

@Composable
private fun WelcomeStep(disclaimerAccepted: Boolean, onDisclaimerChange: (Boolean) -> Unit) {
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    StepHeading(
        eyebrow = "欢迎使用",
        title = "深渊工具",
        subtitle = "免 Root 系统级工具箱",
    )
    SectionLabel("核心能力")
    Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
        FeatureTile(Icons.Rounded.Dashboard, "大内置化", "二十余项工具", ChipTone.INFO)
        FeatureTile(Icons.Rounded.Security, "免 Root 提权", "Shizuku 通道", ChipTone.OK)
    }
    Spacer(Modifier.size(AbyssSpacing.XS))
    Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
        FeatureTile(Icons.Rounded.Extension, "引擎级插件", "按需安装更新", ChipTone.ULTRA)
        FeatureTile(Icons.Rounded.Update, "补丁热更新", "小版本免重装", ChipTone.NEUTRAL)
    }

    PermissionCard(title = "免责声明", icon = Icons.Rounded.Warning, tone = ChipTone.WARN) {
        DisclaimerLine("本软件为受限许可（UGRL v1.0）：仅供个人学习与安全研究，禁止再分发与商业使用。") // keep-text: 免责声明：UGRL 许可摘要（首启必读）
        HorizontalDivider(modifier = Modifier.padding(vertical = AbyssSpacing.S))
        DisclaimerLine("内置系统级能力（Shell 执行 / 设备伪装 / 沙箱虚拟化），滥用可能违反你所在司法辖区的法律，风险由使用者独自承担。") // keep-text: 免责声明：系统级能力风险告知（首启必读）
    }

    // U3 保留并优化：M3E shape-morph ToggleButton 承担同意声明勾选，
    // 增加状态图标形变、强调态字阶与确认态标签，整行 56dp 触控目标。
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (disclaimerAccepted) ChipTone.OK.container else ChipTone.NEUTRAL.container,
    ) {
        ToggleButton(
            checked = disclaimerAccepted,
            onCheckedChange = onDisclaimerChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
            ) {
                AnimatedContent(
                    targetState = disclaimerAccepted,
                    transitionSpec = { fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec) },
                    label = "disclaimer_icon",
                ) { checked ->
                    Icon(
                        imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = "我已阅读并同意上述声明",
                    style = if (disclaimerAccepted) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(
                    visible = disclaimerAccepted,
                    enter = fadeIn(fadeSpec),
                    exit = fadeOut(fadeSpec),
                ) {
                    Text(
                        text = "已确认",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun DisclaimerLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = ChipTone.WARN.content,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = ChipTone.WARN.content,
            modifier = Modifier.weight(1f),
        )
    }
}

// ── 步 1：认识 Shizuku ─────────────────────────────────────────────────

@Composable
private fun ShizukuExplainerStep(shizukuStatus: ShizukuStatus) {
    val context = LocalContext.current
    val installedVariants = remember(shizukuStatus) { ShizukuVariants.installed(context) }
    StepHeading(
        eyebrow = "基础通道",
        title = "认识 Shizuku",
        subtitle = "免 Root 的系统级执行框架",
    )
    Text(
        text = "Shizuku 以 adb shell 权限运行服务端，应用经它执行系统级操作，无需解锁 Bootloader。", // keep-text: 授权引导：Shizuku 原理说明
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SectionLabel("深渊工具拿它做什么")
    Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
        FeatureTile(Icons.Rounded.Smartphone, "伪装四件套", "机型 电量 信号 定位", ChipTone.INFO)
        FeatureTile(Icons.Rounded.Settings, "系统控制中心", "深色 亮度 DPI 分辨率", ChipTone.NEUTRAL)
    }
    Spacer(Modifier.size(AbyssSpacing.XS))
    Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
        FeatureTile(Icons.Rounded.Apps, "应用管理器", "冻结 隐藏 强停 提取", ChipTone.ULTRA)
        FeatureTile(Icons.Rounded.Terminal, "终端与脚本", "真实 adb shell 上下文", ChipTone.OK)
    }

    SectionLabel("兼容实现（装其一即可）")
    ShizukuVariant.entries.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
            pair.forEach { variant ->
                val installed = installedVariants.contains(variant)
                val tone = if (installed) ChipTone.OK else ChipTone.NEUTRAL
                AbyssCard(
                    modifier = Modifier.weight(1f),
                    containerRole = tone.container,
                    contentPadding = AbyssSpacing.M,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (installed) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = tone.content,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(AbyssSpacing.XS))
                        Text(
                            text = variant.displayName,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = tone.content,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = variant.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.size(AbyssSpacing.M))
    }
    NoteLine("Sui 为 Root 集成形态，启动时自动接线；其余实现在下一步启动并授权。") // keep-text: 授权引导：Sui 变体说明
}

// ── 步 2：启动并授权 Shizuku ───────────────────────────────────────────

@Composable
private fun ShizukuSetupStep(
    shizukuStatus: ShizukuStatus,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    val context = LocalContext.current
    val running = shizukuStatus as? ShizukuStatus.Running
    val installedVariants = remember(shizukuStatus) { ShizukuVariants.installed(context) }
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val statusTone = when {
        running?.authorized == true -> ChipTone.OK
        running != null -> ChipTone.WARN
        else -> ChipTone.NEUTRAL
    }

    StepHeading(
        eyebrow = "步骤 02",
        title = "启动并授权",
        subtitle = "为系统级功能打开钥匙",
    )
    Text(
        text = "授权一次，之后一直有效。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PermissionCard(title = "当前状态", icon = Icons.Rounded.Speed, tone = statusTone) {
        StatusRow("服务端", if (running != null) "运行中 v${running.version ?: "?"}" else "未运行", running != null, fadeSpec)
        StatusRow(
            label = "授权状态",
            value = when {
                running?.authorized == true -> "已授权"
                running != null -> "未授权"
                else -> "等待服务端"
            },
            ready = running?.authorized == true,
            fadeSpec = fadeSpec,
        )
        StatusRow(
            label = "已装变体",
            value = if (installedVariants.isEmpty()) {
                "未检测到"
            } else {
                installedVariants.joinToString(" / ") { it.displayName }
            },
            ready = installedVariants.isNotEmpty(),
            fadeSpec = fadeSpec,
        )
    }

    AnimatedVisibility(
        visible = running?.authorized != true,
        enter = fadeIn(fadeSpec) + expandVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()),
        exit = fadeOut(fadeSpec) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
        ) {
            if (running == null) {
                FilledTonalButton(
                    onClick = onOpenShizuku,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(AbyssSpacing.XS))
                    Text(
                        if (installedVariants.isEmpty()) "获取 Shizuku"
                        else "打开 ${installedVariants.first().displayName}",
                    )
                }
            } else {
                Button(onClick = onRequestPermission, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(AbyssSpacing.XS))
                    Text("立即授权")
                }
                // NB-SH-001：曾勾过「拒绝且不再询问」时应用内请求不会再弹窗，
                // 保留一条永远可达的手动路径（Shizuku → 授权管理）。
                OutlinedButton(onClick = onOpenShizuku, modifier = Modifier.weight(1f)) {
                    Text("授权管理")
                }
            }
        }
    }
    if (running != null && !running.authorized) {
        NoteLine("授权无反应请点「授权管理」，旧版 Shizuku 请升级到 13.x。") // keep-text: 授权引导：Shizuku 授权异常降级说明
    }

    PermissionCard(title = "无线调试激活", icon = Icons.Rounded.Lan, tone = ChipTone.INFO) {
        NumberedStep(1, "设置 → 关于手机 → 连点「版本号」7 次开启开发者选项") // keep-text: 授权引导：无线调试步骤一
        NumberedStep(2, "开发者选项 → 无线调试 → 使用配对码配对设备") // keep-text: 授权引导：无线调试步骤二
        NumberedStep(3, "回到 Shizuku → 配对 → 通过无线调试启动") // keep-text: 授权引导：无线调试步骤三
        NumberedStep(4, "回到本页 → 点「立即授权」允许深渊工具") // keep-text: 授权引导：无线调试步骤四
    }
    NoteLine("有电脑可走 USB 启动，Root 用户走 Root 启动；也可稍后在功能页内授权。") // keep-text: 授权引导：Shizuku 备选启动路径
}

// ── 步 3：安装未知应用 ─────────────────────────────────────────────────

@Composable
private fun InstallPermStep(
    granted: Boolean,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val tone = if (granted) ChipTone.OK else ChipTone.WARN
    StepHeading(
        eyebrow = "安装通道",
        title = "允许安装应用",
        subtitle = "插件与自更新走系统安装器",
    )
    Text(
        text = "系统开关，只需授权一次。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PermissionCard(title = "安装未知应用", icon = Icons.Rounded.Security, tone = tone) {
        StatusRow("当前状态", if (granted) "已允许" else "未允许", granted, fadeSpec)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
    ) {
        if (!granted) {
            FilledTonalButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(AbyssSpacing.XS))
                Text("前往设置")
            }
        }
        TextButton(onClick = onRefresh) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(AbyssSpacing.XS))
            Text("刷新状态")
        }
    }
}

// ── 步 4：可选权限 ─────────────────────────────────────────────────────

@Composable
private fun OptionalPermStep(
    locationGranted: Boolean,
    onRequestLocation: () -> Unit,
    notificationsEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
) {
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    StepHeading(
        eyebrow = "按需授权",
        title = "可选权限",
        subtitle = "不影响核心功能",
    )
    Text(
        text = "关闭也完全可用，用到时随时在功能页内授权。", // keep-text: 授权引导：可选权限降级说明
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PermissionCard(
        title = "精确定位",
        icon = Icons.Rounded.LocationOn,
        tone = if (locationGranted) ChipTone.OK else ChipTone.NEUTRAL,
    ) {
        Text(
            text = "用途：定位伪装的一键带入当前坐标",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StatusRow("状态", if (locationGranted) "已授权" else "未授权", locationGranted, fadeSpec)
        if (!locationGranted) {
            OutlinedButton(onClick = onRequestLocation, modifier = Modifier.fillMaxWidth()) {
                Text("授权定位")
            }
        }
    }
    PermissionCard(
        title = "通知",
        icon = Icons.Rounded.Info,
        tone = if (notificationsEnabled) ChipTone.OK else ChipTone.NEUTRAL,
    ) {
        Text(
            text = "用途：前台服务状态与更新进度提示",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StatusRow("状态", if (notificationsEnabled) "已开启" else "已关闭", notificationsEnabled, fadeSpec)
        if (!notificationsEnabled) {
            OutlinedButton(onClick = onOpenNotificationSettings, modifier = Modifier.fillMaxWidth()) {
                Text("前往通知设置")
            }
        }
    }
}

// ── 步 5：权限档位中心（ARC-009 修订 / FEAT-038）──────────────────────

@Composable
private fun TierCenterStep(
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
) {
    var showExplain by remember { mutableStateOf(false) }
    StepHeading(
        eyebrow = "权限档位",
        title = "能力分级",
        subtitle = "五档由已授权能力自动判定",
    )
    PermissionCard(title = "当前档位", icon = Icons.Rounded.Shield, tone = ChipTone.INFO) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TierBadge(snapshot = snapshot, onClick = { showExplain = true })
            Spacer(Modifier.size(2.dp))
            IconButton(onClick = { showExplain = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.HelpOutline,
                    contentDescription = "权限说明",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        val next = snapshot.toNextTier
        Text(
            text = when {
                next == null -> "已是最高档"
                next.second.isEmpty() -> "「${next.first.label}」已达成"
                else -> "距 ${next.first.label} 还差 ${capabilityLabels(next.second)}"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (showExplain) {
        TierExplanationDialog(
            snapshot = snapshot,
            onDismiss = { showExplain = false },
            onOpenCapability = { cap ->
                showExplain = false
                onOpenCapability(cap)
            },
        )
    }
    AbyssCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        TierCapability.entries.forEachIndexed { index, entry ->
            val cap = entry.capability
            val has = snapshot.has(cap)
            val tone = if (has) ChipTone.OK else ChipTone.NEUTRAL
            HudListItem(
                headlineContent = {
                    Text(
                        text = "${cap.label} · ${if (has) "已就绪" else "未就绪"}",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = tone.content,
                    )
                },
                supportingContent = {
                    Column {
                        Text(
                            text = entry.purpose,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = entry.boundary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingContent = {
                    Icon(
                        imageVector = if (has) Icons.Rounded.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = tone.content,
                        modifier = Modifier.size(22.dp),
                    )
                },
                trailingContent = if (!has && cap.guide != CapabilityGuide.NONE) {
                    {
                        TextButton(onClick = { onOpenCapability(cap) }) {
                            Text(entry.action)
                        }
                    }
                } else {
                    null
                },
            )
            if (index < TierCapability.entries.lastIndex) {
                HorizontalDivider()
            }
        }
    }
    snapshot.environmentNotes.forEach { note ->
        NoteLine(note)
    }
}

/** 档位中心的能力条目（用途 / 边界 / 按钮动作）。 */
private enum class TierCapability(
    val capability: Capability,
    val purpose: String,
    val boundary: String,
    val action: String,
) {
    // N-ACC-001（v0.12）：代点已下线 —— 该档位仅剩兼容期只读残留描述
    ACCESS(Capability.ACCESSIBILITY, "兼容期前台感知残留", "代点已于 v0.12 下线，可跳过授予", "前往设置"),
    ADMIN(Capability.DEVICE_ADMIN_ACTIVE, "设备策略能力（ultra 档）", "占用设备管理员槽位，可随时取消", "激活管理员"),
    DHIZUKU(Capability.DHIZUKU_ACTIVE, "共享设备所有者身份（ultra 档）", "需提供端已是设备所有者", "打开授权"),
    OVERLAY(Capability.OVERLAY, "悬浮球与状态栏覆盖层", "仅影响显示，可随时关闭", "前往设置"),
    INSTALL(Capability.INSTALL_UNKNOWN, "插件安装与自更新", "仅允许本应用安装", "前往设置"),
}

// ── 步 6：功能导览 ─────────────────────────────────────────────────────

@Composable
private fun FeatureTourStep() {
    StepHeading(
        eyebrow = "功能导览",
        title = "主界面一览",
        subtitle = "${ToolCatalog.tools.size} 项工具 · ${ToolCatalog.categories.size} 个分类",
    )
    SectionLabel("工具分类")
    ToolCatalog.categories.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M)) {
            pair.forEach { category ->
                AbyssCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = AbyssSpacing.M,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Widgets,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(AbyssSpacing.XS))
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = "${ToolCatalog.toolsOf(category).size} 项工具",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.size(AbyssSpacing.M))
    }
    PermissionCard(title = "插件中心", icon = Icons.Rounded.Extension, tone = ChipTone.INFO) {
        Text(
            text = "独立 tab：应用构建器 / 深渊守护 / 虚拟机，按需安装", // keep-text: 功能导览：插件中心说明
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    NoteLine("在 设置 → 权限与新手引导 里可随时重跑本引导。") // keep-text: 功能导览：重跑引导提示
}

// ── 步 7：一切就绪 ─────────────────────────────────────────────────────

@Composable
private fun ReadyStep(
    shizukuStatus: ShizukuStatus,
    snapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
) {
    val running = shizukuStatus as? ShizukuStatus.Running
    val next = snapshot.toNextTier
    var showExplain by remember { mutableStateOf(false) }
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    StepHeading(
        eyebrow = "准备完成",
        title = "一切就绪",
        subtitle = "主界面实时显示通道与插件状态",
    )
    PermissionCard(title = "权限档位", icon = Icons.Rounded.Verified, tone = ChipTone.INFO) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TierBadge(snapshot = snapshot, onClick = { showExplain = true })
            Spacer(Modifier.size(AbyssSpacing.M))
            Text(
                text = when {
                    next == null -> "已是最高档"
                    next.second.isEmpty() -> "「${next.first.label}」已达成"
                    else -> "到 ${next.first.label} 还差 ${capabilityLabels(next.second)}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (showExplain) {
        TierExplanationDialog(
            snapshot = snapshot,
            onDismiss = { showExplain = false },
            onOpenCapability = { cap ->
                showExplain = false
                onOpenCapability(cap)
            },
        )
    }
    PermissionCard(
        title = "状态回顾",
        icon = Icons.Rounded.Checklist,
        tone = if (running?.authorized == true) ChipTone.OK else ChipTone.NEUTRAL,
    ) {
        StatusRow("免责声明", "已同意", true, fadeSpec)
        StatusRow("权限档位", "${snapshot.tier.label} · 已就绪 ${snapshot.capabilities.size} 项能力", true, fadeSpec)
        StatusRow(
            label = "Shizuku 通道",
            value = when {
                running?.authorized == true -> "已就绪"
                running != null -> "待授权"
                else -> "未启动"
            },
            ready = running?.authorized == true,
            fadeSpec = fadeSpec,
        )
        StatusRow(
            label = "无障碍",
            value = if (snapshot.has(Capability.ACCESSIBILITY)) "已开启" else "进阶档可缺失",
            ready = snapshot.has(Capability.ACCESSIBILITY),
            fadeSpec = fadeSpec,
        )
        StatusRow(
            label = "设备管理 · Dhizuku",
            value = if (snapshot.has(Capability.DEVICE_ADMIN_ACTIVE) && snapshot.has(Capability.DHIZUKU_ACTIVE)) {
                "已就绪"
            } else {
                "ultra 档可缺失"
            },
            ready = snapshot.has(Capability.DEVICE_ADMIN_ACTIVE) && snapshot.has(Capability.DHIZUKU_ACTIVE),
            fadeSpec = fadeSpec,
        )
    }
    PermissionCard(title = "上手贴士", icon = Icons.Rounded.Bolt, tone = ChipTone.INFO) {
        TipLine("补丁更新", "设置 → 检查更新，小版本免重装")
        TipLine("新手引导", "设置 → 权限与新手引导 → 重新运行")
        TipLine("安全模式", "渲染闪退自动降级玻璃，诊断可查现场")
    }
}

// ── M3 通用组件 ────────────────────────────────────────────────────────

/** M3E 分区标题。 */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 每步的徽标图标与分级色板（与步骤语义一一对应，无 emoji）。internal：供同模块单测钉步序徽标。 */
internal data class HeroVisual(val icon: ImageVector, val tone: ChipTone)

internal fun heroFor(step: Int): HeroVisual = when (step) {
    0 -> HeroVisual(Icons.Rounded.Layers, ChipTone.OK)
    1 -> HeroVisual(Icons.Rounded.Key, ChipTone.INFO)
    2 -> HeroVisual(Icons.Rounded.Power, ChipTone.WARN)
    3 -> HeroVisual(Icons.Rounded.Apps, ChipTone.INFO)
    4 -> HeroVisual(Icons.Rounded.Tune, ChipTone.INFO)
    5 -> HeroVisual(Icons.Rounded.Verified, ChipTone.ULTRA)
    6 -> HeroVisual(Icons.Rounded.Explore, ChipTone.INFO)
    else -> HeroVisual(Icons.Rounded.CheckCircle, ChipTone.OK)
}

/** M3E 步骤徽标：图标与色板随步进做 scale morph；reduced motion 直切。 */
@Composable
private fun HeroBadge(
    step: Int,
    fadeSpec: FiniteAnimationSpec<Float>,
    scaleSpec: FiniteAnimationSpec<Float>,
) {
    val reduced = rememberReducedMotion()
    val enter = if (reduced) {
        EnterTransition.None
    } else {
        fadeIn(fadeSpec) + scaleIn(scaleSpec)
    }
    val exit = if (reduced) {
        ExitTransition.None
    } else {
        fadeOut(fadeSpec) + scaleOut(scaleSpec)
    }
    AnimatedContent(
        targetState = step,
        transitionSpec = { enter togetherWith exit },
        label = "onboarding_hero_badge",
    ) { current ->
        val visual = heroFor(current)
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = visual.tone.container,
            contentColor = visual.tone.content,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = null,
                    tint = visual.tone.content,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
    }
}

/** M3E 步骤标题组（与固定徽标配合，随内容横滑入场）。 */
@Composable
private fun StepHeading(
    eyebrow: String,
    title: String,
    subtitle: String,
) {
    Text(
        text = eyebrow,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMediumEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 双列能力磁贴（M3 分级色板表达功能域）。 */
@Composable
private fun RowScope.FeatureTile(
    icon: ImageVector,
    title: String,
    description: String,
    tone: ChipTone,
) {
    AbyssCard(
        modifier = Modifier.weight(1f),
        containerRole = MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = AbyssSpacing.M,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * N-ENG-011 地标保留 + M3 重做：引导页统一卡片。
 *
 * 由 core:designsystem 的 [AbyssCard] 承接 HUD 切角 / Mono / 各风格档分支，
 * 默认 M3 档按 [ChipTone] 取主题色板；标题以图标 + 分级色 + 文案呈现。
 */
@Composable
private fun PermissionCard(
    title: String,
    icon: ImageVector,
    tone: ChipTone = ChipTone.NEUTRAL,
    content: @Composable ColumnScope.() -> Unit,
) {
    AbyssCard(
        modifier = Modifier.fillMaxWidth(),
        containerRole = tone.container,
        contentPadding = AbyssSpacing.Card,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = tone.content.copy(alpha = 0.14f),
                contentColor = tone.content,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tone.content,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = tone.content,
            )
        }
        Spacer(Modifier.size(AbyssSpacing.M))
        content()
    }
}

/** 四通道状态行：图标 + 语义色 + 标签 + 取值（取值变化走淡入淡出）。 */
@Composable
private fun StatusRow(
    label: String,
    value: String,
    ready: Boolean,
    fadeSpec: FiniteAnimationSpec<Float>,
    modifier: Modifier = Modifier,
) {
    val tone = if (ready) ChipTone.OK else ChipTone.WARN
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(AbyssSpacing.S))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        AnimatedContent(
            targetState = value,
            transitionSpec = { fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec) },
            label = "status_value",
        ) { current ->
            Text(
                text = current,
                style = MaterialTheme.typography.labelLarge,
                color = tone.content,
            )
        }
    }
}

/** 编号步骤条（替代 circled-number 字符，M3 胶囊序号 + 连接文案）。 */
@Composable
private fun NumberedStep(number: Int, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.M),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = ChipTone.INFO.container,
            contentColor = ChipTone.INFO.content,
            modifier = Modifier.size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$number",
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = ChipTone.INFO.content,
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(top = AbyssSpacing.XS),
        )
    }
}

@Composable
private fun NoteLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TipLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AbyssSpacing.XS),
        horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = ChipTone.INFO.content,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
