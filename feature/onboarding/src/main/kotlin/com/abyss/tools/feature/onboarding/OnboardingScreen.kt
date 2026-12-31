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
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.shell.ShizukuStatus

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
