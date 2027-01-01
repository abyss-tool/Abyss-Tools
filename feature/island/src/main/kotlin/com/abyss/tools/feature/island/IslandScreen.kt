package com.abyss.tools.feature.island

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand

/**
 * 灵动岛功能页：授权门禁（悬浮窗 + 通知访问）+ 悬浮球开关 + 显示内容 / 手势 /
 * 外观（含贴边半隐藏）+ 使用提示 + 样张预览。
 *
 * 数据流：配置写 SharedPreferences("island_prefs")（单一数据源），运行中的
 * FloatingBallService 监听同源实时重绘 —— 页面与悬浮球之间不做内存直通，
 * 服务冷热启动都拿得到完整配置。
 *
 * 媒体 / 通知摘要依赖系统「通知访问」授权（通知监听组件），页面只如实展示
 * 授权状态与用途，不冒称未授权时也能工作。
 */
@Composable
fun IslandScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    // ── 实时状态：授权 + 服务运行 ──────────────────────────────────────────
    var overlayGranted by remember { mutableStateOf(OverlayPerm.canDrawOverlays(context)) }
    var listenerGranted by remember { mutableStateOf(ListenerPerm.isGranted(context)) }
    var running by remember { mutableStateOf(FloatingBallService.running) }
    var overlayHint by remember { mutableStateOf<String?>(null) }
    var listenerHint by remember { mutableStateOf<String?>(null) }
    val listenerConnected by MediaNowBus.connected.collectAsState()

    // ON_RESUME 刷新：从系统授权页 / 服务开关返回时同步真实状态（生命周期
    // 事件感知，不做时间轮询）。LocalLifecycleOwner 用 compose.ui.platform
    // 旧位置 —— 新位置在 lifecycle-runtime-compose（额外依赖），此处不引入，
    // 旧位置仅为弃用警告，行为一致。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = OverlayPerm.canDrawOverlays(context)
                listenerGranted = ListenerPerm.isGranted(context)
                running = FloatingBallService.running
                overlayHint = null
                listenerHint = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ── 配置（写同源 SharedPreferences，Service 侧实时重绘）────────────────
    var prefs by remember { mutableStateOf(IslandPrefs.read(context)) }

    val updatePrefs: ((IslandPrefs) -> IslandPrefs) -> Unit = { transform ->
        val next = transform(prefs)
        prefs = next
        IslandPrefs.write(context, next)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        IslandHeader(onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.size(4.dp))

            // ── 授权状态卡：悬浮窗 ──────────────────────────────────────────
            IslandCard(tone = if (overlayGranted) ChipTone.OK else ChipTone.WARN) {
                if (overlayGranted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "悬浮窗权限已授予",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ChipTone.OK.content,
                            modifier = Modifier.weight(1f),
                        )
                        StatusChip(text = "已授权", tone = ChipTone.OK)
                    }
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = "悬浮球已可在其他应用上层绘制",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "缺少悬浮窗权限",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ChipTone.WARN.content,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = "悬浮球需要「显示在其他应用上层」的授权，各系统路径略有不同：\n" +
                            "· 原生 Android：设置 → 应用 → 深渊工具 → 显示在其他应用上层\n" +
                            "· MIUI / EMUI 等定制系统：多在「特殊权限」或「其他权限」内",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(10.dp))
                    Button(
                        modifier = Modifier.hudRightHand(),
                        onClick = {
                            runCatching { context.startActivity(OverlayPerm.overlaySettingsIntent()) }
                                .onFailure {
                                    overlayHint = "该系统未提供直达授权页，请到 设置 → 应用 → 深渊工具 → " +
                                        "「显示在其他应用上层」手动开启"
                                }
                        },
                    ) {
                        Text(text = "授予悬浮窗权限")
                    }
                    overlayHint?.let { hint ->
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChipTone.WARN.content,
                        )
                    }
                }
            }

            // ── 授权状态卡：通知访问（媒体控制 + 通知摘要的前提）────────────
            IslandCard(tone = if (listenerGranted) ChipTone.OK else ChipTone.WARN) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (listenerGranted) "通知访问已授权" else "需要通知访问权限",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (listenerGranted) ChipTone.OK.content else ChipTone.WARN.content,
                        modifier = Modifier.weight(1f),
                    )
                    StatusChip(
                        text = if (listenerConnected) "已连接" else if (listenerGranted) "已授权" else "未授权",
                        tone = if (listenerGranted) ChipTone.OK else ChipTone.WARN,
                    )
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "用途：读取媒体会话（播放控制）与通知摘要",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "隐私：内容只在内存短暂停留，不落盘、不联网",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "系统可能列出两个监听条目（歌词 / 灵动岛），建议都开启",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!listenerGranted) {
                    Spacer(Modifier.size(10.dp))
                    Button(
                        modifier = Modifier.hudRightHand(),
                        onClick = {
                            runCatching { context.startActivity(ListenerPerm.settingsIntent()) }
                                .onFailure {
                                    listenerHint = "该系统未提供通知访问设置页，请到 设置 → 应用 → " +
                                        "特殊应用权限 → 通知访问 手动开启"
                                }
                        },
                    ) {
                        Text(text = "去开启通知访问")
                    }
                    listenerHint?.let { hint ->
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChipTone.WARN.content,
                        )
                    }
                }
            }

            // ── 悬浮球开关卡 ────────────────────────────────────────────────
            IslandCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "悬浮球",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            // N-UI-002 FR-003：标题显式取色（onSurface）
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = when {
                                !overlayGranted -> "先授予悬浮窗权限"
                                running -> "运行中 · 网速 · 媒体 · 通知摘要"
                                else -> "已停止"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = running,
                        enabled = overlayGranted,
                        onCheckedChange = { want ->
                            // 乐观更新即时反馈；若启动异常（如权限运行中被收回），
                            // ON_RESUME 时以 Service 真实状态兜底校正
                            running = want
                            if (want) FloatingBallService.start(context)
                            else FloatingBallService.stop(context)
                        },
                    )
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "「隐藏悬浮球」后在此页重新打开开关即可恢复",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ContentModeCard(prefs = prefs, onChange = updatePrefs)
            GestureCard(prefs = prefs, onChange = updatePrefs)
            AppearanceCard(prefs = prefs, onChange = updatePrefs)

            // ── 使用提示卡（短要点，替代原长说明）────────────────────────────
            IslandCard {
                IslandCardTitle("使用提示")
                Spacer(Modifier.size(6.dp))
                listOf(
                    "拖动移动，松手自动吸附到屏幕左右边缘",
                    "贴边半隐藏时触摸球体即可完全展开",
                    "面板里的网速、电量、媒体均为系统实时读数",
                    "点击面板以外区域可收起面板",
                ).forEach { tip ->
                    Text(
                        text = "· $tip",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }

            PreviewCard(prefs = prefs)

            Spacer(Modifier.size(24.dp))
        }
    }
}

/** 页头（返回 + 标题 + 徽章；与 appmgr / shizukukit 的页头同构）。 */
@Composable
private fun IslandHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = "灵动岛 · 悬浮球",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StatusChip(text = "实时读数", tone = ChipTone.INFO)
        if (backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

/** 通用卡容器（视觉对齐 disguise / appmgr 卡片家族：tone 为空时 surfaceVariant 半透明）。 */
@Composable
internal fun IslandCard(
    modifier: Modifier = Modifier,
    tone: ChipTone? = null,
    content: @Composable () -> Unit,
) {
    val containerColor = if (tone != null) {
        tone.container.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(containerColor)
            .padding(16.dp),
    ) {
        content()
    }
}

/** 卡内区块标题。 */
@Composable
internal fun IslandCardTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        // N-UI-002 FR-003：区块标题显式取色（onSurface）
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}
