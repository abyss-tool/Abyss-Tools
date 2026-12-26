package com.abyss.tools.feature.statusbar

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.statusbar.AbyssIconSlot
import com.abyss.tools.core.statusbar.BarPreset
import com.abyss.tools.core.statusbar.BatteryStyle
import com.abyss.tools.core.statusbar.ColorMode
import com.abyss.tools.core.statusbar.ContractDecode
import com.abyss.tools.core.statusbar.DateStyle
import com.abyss.tools.core.statusbar.FeatureId
import com.abyss.tools.core.statusbar.FeatureMethodChoice
import com.abyss.tools.core.statusbar.HorizAlign
import com.abyss.tools.core.statusbar.IconHidingMode
import com.abyss.tools.core.statusbar.IconSlot
import com.abyss.tools.core.statusbar.LaunchRegistry
import com.abyss.tools.core.statusbar.LaunchStrategy
import com.abyss.tools.core.statusbar.LyricPause
import com.abyss.tools.core.statusbar.LyricRender
import com.abyss.tools.core.statusbar.MarqueeSpeed
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.MethodProbe
import com.abyss.tools.core.statusbar.MetricItem
import com.abyss.tools.core.statusbar.NetArrow
import com.abyss.tools.core.statusbar.NetUnit
import com.abyss.tools.core.statusbar.OverlapMode
import com.abyss.tools.core.statusbar.OverlapReason
import com.abyss.tools.core.statusbar.OverlayOwnerGate
import com.abyss.tools.core.statusbar.OverlayOwnerState
import com.abyss.tools.core.statusbar.StatusBarGeometry
import com.abyss.tools.core.statusbar.TrustLevel
import com.abyss.tools.core.statusbar.ProbeKind
import com.abyss.tools.core.statusbar.ProbeReasons
import com.abyss.tools.core.statusbar.SignalStyle
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarContractCodec
import com.abyss.tools.core.statusbar.StatusBarPresets
import com.abyss.tools.core.statusbar.SystemIconId
import com.abyss.tools.core.statusbar.TextWeight
import com.abyss.tools.core.statusbar.ThemeTokens
import com.abyss.tools.core.statusbar.TokenBounds
import com.abyss.tools.core.statusbar.WifiStyle
import com.abyss.tools.core.statusbar.validateStatusBarContract
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// keep-text: ADR-021 诚实边界声明，必须完整可见（不拆行、不省略）
private const val SCOPE_BODY = "仅本应用覆盖层 / 通知 / 小组件 / 磁贴像素，非系统状态栏修改；与原状态栏图标重叠时避让或改用其它显示面；锁屏与下拉面板不显示"
// keep-text: 系统授权页缺失时的手动路径引导（OEM 裁剪设置项，路径长不可截短）
private const val LISTENER_MANUAL_PATH = "本机没有通知访问设置页，请到 设置 → 通知 → 设备和应用通知 手动开启"

private const val DARK_TINT = "#1B1C20"
private const val LIGHT_TINT = "#F4F5F7"

private val COLOR_MODES = listOf(
    ColorMode.AUTO to "自动", ColorMode.LIGHT to "浅底墨", ColorMode.DARK to "深底墨",
    ColorMode.HUD_DERIVED to "随 HUD", ColorMode.MONO_DERIVED to "随 Mono",
)
private val TINTS = listOf("不染色" to null, "染深色" to DARK_TINT, "染浅色" to LIGHT_TINT)
private val SECOND_ZONES = listOf("Asia/Tokyo" to "东京", "Europe/London" to "伦敦", "America/New_York" to "纽约", "Asia/Dubai" to "迪拜")
private val ALIGN_LABELS = mapOf(HorizAlign.AUTO to "自动", HorizAlign.LEFT to "左", HorizAlign.CENTER to "中", HorizAlign.RIGHT to "右")
private val WEIGHT_LABELS = mapOf(TextWeight.NORMAL to "常规", TextWeight.MEDIUM to "中等", TextWeight.SEMI_BOLD to "半粗")
private val DATE_LABELS = mapOf(DateStyle.MD to "月日", DateStyle.DM to "日月", DateStyle.YMD to "年月日")
private val SIGNAL_LABELS = mapOf(SignalStyle.ANDROID to "原生", SignalStyle.IOS_DOTS to "iOS 点阵", SignalStyle.VIVO_BARS to "vivo 格", SignalStyle.OPPO_BARS to "OPPO 格")
private val WIFI_LABELS = mapOf(WifiStyle.ANDROID to "原生", WifiStyle.IOS_ARC to "iOS 弧", WifiStyle.ROUNDED to "圆角")
private val LYRIC_RENDER_LABELS = mapOf(LyricRender.MARQUEE to "跑马灯", LyricRender.PER_CHAR to "逐字", LyricRender.STATIC to "静态")
private val STRATEGY_NOTES = mapOf(
    LaunchStrategy.MANUAL to "每项功能只用你指定的一种方式，失败不兜底",
    LaunchStrategy.AUTO_FALLBACK to "按顺序逐个尝试，成功即停（默认）",
    LaunchStrategy.ONLY_SPECIFIED to "所选方式全部同开（多显示面，更费电）",
)
private val FEATURE_NOTES = mapOf(
    FeatureId.NET_SPEED to "TrafficStats 差分，零权限，只落在安全空档",
    FeatureId.BATTERY to "系统电量图标在屏时不画，黑名单确认隐藏后才画在安全空档",
    FeatureId.LYRICS to "需通知访问授权，可导入本地 .lrc，只落在安全空档",
    FeatureId.ABYSS_ICON to "通知小图标与覆盖层自绘，通知小图标位在用时不重复画",
    FeatureId.BAR_SKIN to "预设的信号与 Wi-Fi 样式，系统图标在屏时不画自绘格",
    FeatureId.CLOCK to "系统时钟在屏时不画，遮罩对齐居中区或黑名单隐藏后才画",
    FeatureId.CALENDAR to "日期与农历（官方对照表）",
    FeatureId.METRICS to "可用内存、开机流量、温度、电压",
    FeatureId.CUSTOM_TEXT to "滚动文字与倒计时",
    FeatureId.ICON_HIDING to "遮罩本机像素或 Shizuku 黑名单（实验）",
)
private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")

/** 编辑入口：所有子组件经它写契约（先校验，坏了给人话；不静默回落默认）。 */
internal class ContractEditor(
    val current: StatusBarContract?,
    private val onWrite: (StatusBarContract) -> Boolean,
) {
    fun edit(transform: (StatusBarContract) -> StatusBarContract) {
        val base = current ?: return
        onWrite(transform(base))
    }

    /** 改 tokens 节（绝大多数配置只动这一节）。 */
    fun tokens(transform: (ThemeTokens) -> ThemeTokens) = edit { it.copy(tokens = transform(it.tokens)) }

    fun write(next: StatusBarContract): Boolean = onWrite(next)
}

/**
 * 状态栏调整控制功能页（N-SBAR-001）：实时预览（应用内条）→ 一键启动 / 全部关闭 →
 * 皮肤预设 → 十项功能开关与配置 → 启动方式（策略 + 排序 + 可用性原因）→ 图标顺序 →
 * 导入导出 → 恢复默认 / 回滚。
 *
 * 数据流：每次编辑整份契约经 [validateStatusBarContract] 后落 [StatusBarPrefs]（单一数据源）；
 * 覆盖层服务监听同一文件实时重算 —— 页面与覆盖层之间不做内存直通。
 */
@Composable
fun StatusBarTuningScreen(
    gateway: ShellGateway,
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val controller = remember { StatusBarLaunchController(app, gateway) }
    val shizukuReady = SurfaceProbes.shizukuReady(shizukuStatus)

    var prefs by remember { mutableStateOf(StatusBarPrefs.read(app)) }
    var enabled by remember { mutableStateOf(StatusBarPrefs.enabled(app)) }
    var surfaces by remember { mutableStateOf(StatusBarPrefs.activeSurfaces(app)) }
    var running by remember { mutableStateOf(StatusBarOverlayService.running) }
    var attached by remember { mutableStateOf(StatusBarOverlayService.attached) }
    var error by remember { mutableStateOf<String?>(null) }
    var launching by remember { mutableStateOf(false) }
    var lastOutcome by remember { mutableStateOf<StatusBarLaunchController.Outcome.Done?>(null) }
    var probeTick by remember { mutableIntStateOf(0) }
    var probes by remember { mutableStateOf<Map<MethodId, MethodProbe>>(emptyMap()) }

    // N-SBAR-002：最近一次重叠裁决的人话 / 覆盖层所有权 / 校准对话框
    var overlapReasons by remember { mutableStateOf(StatusBarPrefs.readOverlapReasons(app)) }
    var migratedNote by remember { mutableStateOf(prefs.migrated) }
    var guardGeometry by remember { mutableStateOf(StatusBarOverlapGuard.geometry) }
    var owner by remember { mutableStateOf(OverlayOwnerGate.current()) }
    var calibrating by remember { mutableStateOf<CalibrationFacts?>(null) }
    var handing by remember { mutableStateOf(false) }
    // v3 收纳：「整体皮肤」段体收进弹层
    var showSkin by remember { mutableStateOf(false) }

    fun refresh() {
        prefs = StatusBarPrefs.read(app)
        enabled = StatusBarPrefs.enabled(app)
        surfaces = StatusBarPrefs.activeSurfaces(app)
        running = StatusBarOverlayService.running
        attached = StatusBarOverlayService.attached
        overlapReasons = StatusBarPrefs.readOverlapReasons(app)
        guardGeometry = StatusBarOverlapGuard.geometry
        owner = OverlayOwnerGate.current()
        // 1.0.x 存量配置被补齐成 v1.1.0：回显一次（`read` 已把迁移结果落盘）
        migratedNote = prefs.migrated
    }

    /** 当前显示几何指纹（采不到返回 null：只做结构校验，运行时探测仍会兜底）。 */
    fun currentFingerprint(): String? =
        runCatching { StatusBarGeometryProbe.probe(app, StatusBarContract()).fingerprint }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun commit(next: StatusBarContract): Boolean {
        // 带指纹校验：校准区必须与当前显示几何一致（旋转 / 换机后旧校准不落盘）
        val violation = validateStatusBarContract(next, currentFingerprint()).firstOrNull()
        if (violation != null) {
            error = violation.message
            return false
        }
        StatusBarPrefs.write(app, next)
        prefs = PrefsState(next, null)
        error = null
        return true
    }

    val openListener: () -> Unit = {
        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { error = LISTENER_MANUAL_PATH }
    }

    /** 打开校准：覆盖层在屏会挡住原状态栏，先全部关闭（保存后需重新启动）。 */
    fun startCalibration() {
        // `contract` 在下方才声明：局部函数先于它，取同一真相源的 prefs
        val current = prefs.contract ?: return
        scope.launch {
            if (StatusBarOverlayService.running) {
                withContext(Dispatchers.Default) { controller.stop(current) }
            }
            val geometry = StatusBarGeometryProbe.probe(app, current)
            calibrating = CalibrationFacts(
                fingerprint = geometry.fingerprint,
                widthPx = geometry.widthPx,
                widthDp = geometry.widthPx / geometry.density,
                trust = geometry.trust,
                note = geometry.note.orEmpty(),
            )
            refresh()
        }
    }

    /** 显式交接（§5.5）：请信号显示伪装让贤，再把本功能的显示面启动起来。 */
    fun handOffOverlay() {
        val current = prefs.contract ?: return
        scope.launch {
            handing = true
            if (StatusBarOverlapGuard.handoffFromSignalDisguise()) {
                lastOutcome = withContext(Dispatchers.Default) {
                    controller.launch(current, privilegeSnapshot.capabilities, shizukuReady)
                } as? StatusBarLaunchController.Outcome.Done
                error = if (StatusBarOverlapGuard.attached) null else "覆盖层未挂载，原因见下方「重叠裁决」"
            } else {
                error = "信号显示伪装未让出覆盖层，请先在它的功能页关闭"
            }
            handing = false
            refresh()
        }
    }

    // ON_RESUME 重读真值：从系统授权页 / 小组件 / 磁贴添加返回时同步（事件感知，不轮询）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
                probeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val contract = prefs.contract
    val preview = contract ?: StatusBarContract()
    val editor = remember(contract) { ContractEditor(contract) { next -> commit(next) } }

    // 应用内实时条自带采样（引擎关着也能看效果）
    val feeds = remember { BarFeeds(app, scope, intervalMs = BarFeeds.DEFAULT_INTERVAL_MS) }
    DisposableEffect(feeds) {
        feeds.start()
        onDispose { feeds.close() }
    }
    LaunchedEffect(preview) { feeds.metricsIntervalSec = preview.tokens.metrics.intervalSec }

    LaunchedEffect(preview, probeTick, shizukuReady) {
        probes = withContext(Dispatchers.Default) { SurfaceProbes.probe(app, preview, shizukuReady) }
    }

    // 未挂窗时没有守卫几何：就地探测一份给裁决卡回显（只读平台事实）
    val probedGeometry = remember(preview, probeTick) {
        runCatching { StatusBarGeometryProbe.probe(app, preview) }.getOrNull()
    }
    // `owner` 是快照状态：refresh() 改它才会重算（闸门本身不是 Compose 状态）
    val ownerTaken = owner == OverlayOwnerState.SIGNAL_DISGUISE ||
        (owner != OverlayOwnerState.SBAR_TUNING && StatusBarOverlapGuard.disguiseHoldsOverlay(app))

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val current = contract
        if (uri != null && current != null) {
            error = if (ContractFiles.write(app, uri, current)) null else "导出失败（目标不可写）"
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) { ContractFiles.read(app, uri) }
                when (decoded) {
                    is ContractDecode.Ok -> {
                        StatusBarPrefs.write(app, decoded.contract)
                        prefs = PrefsState(decoded.contract, null)
                        error = null
                    }
                    is ContractDecode.Rejected -> error = "导入被拒：${decoded.message}"
                }
            }
        }
    }
    val clipboard = LocalClipboardManager.current

    Column(modifier = Modifier.fillMaxSize()) {
        StatusBarHeader(onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.size(4.dp))
            InlineNotice(title = "生效范围", body = SCOPE_BODY, tone = ChipTone.INFO)

            // ── 实时预览 + 启动控制 ─────────────────────────────────────
            SectionCard(
                title = "实时预览（应用内条）",
                trailing = {
                    StatusChip(
                        text = if (running) "引擎运行中" else "未启动",
                        tone = if (running) ChipTone.OK else ChipTone.NEUTRAL,
                    )
                },
            ) {
                InAppStatusBar(contract = preview, feeds = feeds)
                Spacer(Modifier.size(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val current = contract
                            if (current == null) {
                                error = "配置无法识别，请先恢复默认"
                            } else {
                                scope.launch {
                                    launching = true
                                    val outcome = withContext(Dispatchers.Default) {
                                        controller.launch(current, privilegeSnapshot.capabilities, shizukuReady)
                                    }
                                    launching = false
                                    lastOutcome = outcome as? StatusBarLaunchController.Outcome.Done
                                    if (outcome is StatusBarLaunchController.Outcome.Busy) error = "正在启动，请稍候再点"
                                    refresh()
                                }
                            }
                        },
                        enabled = !launching && contract != null,
                    ) {
                        Text(if (launching) "启动中…" else "一键启动")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.Default) { controller.stop(preview) }
                                lastOutcome = null
                                refresh()
                            }
                        },
                        enabled = enabled || running,
                    ) {
                        Text("全部关闭")
                    }
                }
                ValueRow(
                    label = "悬浮窗覆盖层",
                    value = if (attached) "已挂载" else if (running) "未挂载" else "引擎未运行",
                    trailing = {
                        if (!Settings.canDrawOverlays(app)) {
                            TextButton(onClick = { onOpenCapability(Capability.OVERLAY) }) { Text("去授权") }
                        }
                    },
                )
                if (migratedNote) {
                    NoteText("已从旧版配置补齐避让策略（契约 v1.1.0），可在「恢复」里回滚上一份", ChipTone.INFO)
                }
                if (surfaces.isNotEmpty()) {
                    NoteText("已点亮：${surfaces.joinToString("、") { LaunchRegistry.method(it).label }}", ChipTone.OK)
                }
                StatusBarOverlayService.lastError?.let { NoteText(it, ChipTone.WARN) }
                error?.let { NoteText(it, ChipTone.ERROR) }
            }

            if (contract == null) {
                SectionCard(title = "配置无法识别") {
                    InlineNotice(
                        title = "已保存的配置被拒",
                        body = prefs.rejection?.message ?: "未知原因",
                        tone = ChipTone.ERROR,
                    )
                    Spacer(Modifier.size(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { prefs = StatusBarPrefs.reset(app); error = null }) { Text("恢复默认") }
                        TextButton(onClick = { prefs = StatusBarPrefs.restorePrevious(app) }) { Text("回滚上一份") }
                    }
                }
            }

            lastOutcome?.let { outcome -> LaunchResultCard(outcome) }

            if (contract != null) {
                OverlapVerdictCard(
                    contract = contract,
                    editor = editor,
                    reasons = overlapReasons,
                    geometry = guardGeometry ?: probedGeometry,
                    ownerTaken = ownerTaken,
                    handing = handing,
                    onCalibrate = ::startCalibration,
                    onHandoff = ::handOffOverlay,
                )
            }

            calibrating?.let { facts ->
                if (facts.usable) {
                    CalibrationDialog(
                        facts = facts,
                        zones = preview.overlap.calibratedZones.filter { it.geometryFingerprint == facts.fingerprint },
                        onSave = { zones ->
                            val current = contract ?: return@CalibrationDialog
                            if (commit(current.copy(overlap = current.overlap.copy(calibratedZones = zones)))) calibrating = null
                        },
                        onDismiss = { calibrating = null },
                    )
                } else {
                    AlertDialog(
                        onDismissRequest = { calibrating = null },
                        confirmButton = { TextButton(onClick = { calibrating = null }) { Text("知道了") } },
                        title = { Text("暂时无法校准") },
                        text = { Text("显示尺寸或状态栏高度不可得，请全屏打开本页后再试") },
                    )
                }
            }

            if (contract != null && StatusBarPrefs.blacklistPrevious(app) != null &&
                MethodId.SHIZUKU_ICON_BLACKLIST !in surfaces
            ) {
                StaleBlacklistCard(gateway = gateway, onDone = { message -> error = message; refresh() })
            }

            // ── 皮肤：摘要行（v3 收纳，皮肤段体进弹层）──────────────
            SkinConfigRow(
                preview = preview,
                onOpen = { showSkin = true },
            )

            // ── 十项功能 ───────────────────────────────────────────────
            FeatureId.entries.forEach { feature ->
                FeatureCard(feature = feature, contract = preview, editor = editor, probes = probes, onOpenListener = openListener)
            }

            // ── 启动方式 ────────────────────────────────────────────────
            SectionCard(title = "启动方式") {
                ChipRow(
                    options = LaunchStrategy.entries,
                    selected = { it == preview.launch.strategy },
                    label = { it.label },
                    onSelect = { strategy -> editor.edit { withStrategy(it, strategy) } },
                )
                NoteText(STRATEGY_NOTES[preview.launch.strategy] ?: "")
                FeatureId.entries.filter { preview.features.isEnabled(it) }.forEach { feature ->
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = feature.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LaunchMethodEditor(feature = feature, contract = preview, probes = probes, edit = editor::edit)
                }
                SliderRow(
                    title = "启动冷却",
                    valueText = "${preview.launch.cooldownMs / 1000} 秒",
                    value = preview.launch.cooldownMs / 1000f,
                    range = 0f..60f,
                    steps = 59,
                    onCommit = { v -> editor.edit { it.copy(launch = it.launch.copy(cooldownMs = (v * 1000).toLong())) } },
                )
                SliderRow(
                    title = "单方式重试上限",
                    valueText = "${preview.launch.maxRetries} 次",
                    value = preview.launch.maxRetries.toFloat(),
                    range = TokenBounds.MAX_RETRIES_MIN.toFloat()..TokenBounds.MAX_RETRIES_MAX.toFloat(),
                    steps = TokenBounds.MAX_RETRIES_MAX - TokenBounds.MAX_RETRIES_MIN - 1,
                    onCommit = { v -> editor.edit { it.copy(launch = it.launch.copy(maxRetries = v.toInt())) } },
                )
            }

            // ── 图标槽位顺序 ────────────────────────────────────────────
            SectionCard(title = "右侧图标顺序") {
                IconOrderEditor(contract = preview, editor = editor)
            }

            // ── 导入 / 导出 ────────────────────────────────────────────
            SectionCard(title = "导入 / 导出") {
                Text(
                    text = "一份 JSON 即一份配置（与持久化同一编解码）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportLauncher.launch("abyss-statusbar.json") }, enabled = contract != null) { Text("导出") }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    ) { Text("导入") }
                    TextButton(
                        enabled = contract != null,
                        onClick = {
                            val current = contract ?: return@TextButton
                            clipboard.setText(AnnotatedString(StatusBarContractCodec.encode(current)))
                        },
                    ) { Text("复制 JSON") }
                }
            }

            // ── 恢复 ───────────────────────────────────────────────────
            SectionCard(title = "恢复") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { prefs = StatusBarPrefs.restorePrevious(app) }) { Text("回滚上一份") }
                    TextButton(onClick = { prefs = StatusBarPrefs.reset(app); error = null }) { Text("恢复默认") }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    // v3 收纳：整体皮肤段体在弹层内平铺（editor 直写契约，数据流零改动）
    if (showSkin) {
        SkinConfigSheet(
            preview = preview,
            editor = editor,
            onDismiss = { showSkin = false },
        )
    }
}

/** 皮肤摘要行：当前 预设 / 色彩 / 色调 一句话 + 展开箭头（点击进弹层）。 */
@Composable
private fun SkinConfigRow(preview: StatusBarContract, onOpen: () -> Unit) {
    val colorLabel = COLOR_MODES.firstOrNull { it.first == preview.tokens.color.mode }?.second ?: ""
    val tintLabel = TINTS.firstOrNull { it.second == preview.tokens.color.tintHex }?.first ?: ""
    val summary = "${preview.preset.label} · $colorLabel · $tintLabel"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable { onOpen() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "整体皮肤",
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
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "打开皮肤设置",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 整体皮肤弹层（v3 收纳）：预设 / 色彩 / 色调三段控件原样平铺，尾部「完成」收口。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkinConfigSheet(
    preview: StatusBarContract,
    editor: ContractEditor,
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
                text = "整体皮肤",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ChipRow(
                options = BarPreset.entries,
                selected = { it == preview.preset },
                label = { it.label },
                onSelect = { preset -> editor.edit { StatusBarPresets.applyPreset(it, preset) } },
            )
            NoteText(StatusBarPresets.summary(preview.preset))
            Spacer(Modifier.size(6.dp))
            ChipRow(
                options = COLOR_MODES,
                selected = { it.first == preview.tokens.color.mode },
                label = { it.second },
                onSelect = { choice -> editor.tokens { it.copy(color = it.color.copy(mode = choice.first)) } },
            )
            ChipRow(
                options = TINTS,
                selected = { it.second == preview.tokens.color.tintHex },
                label = { it.first },
                onSelect = { choice -> editor.tokens { it.copy(color = it.color.copy(tintHex = choice.second)) } },
            )
            if (preview.iconHiding.mode == IconHidingMode.OVERLAY_MASK) {
                NoteText("遮罩染色须与状态栏底色一致", ChipTone.WARN)
            }
            SliderRow(
                title = "文字不透明度",
                valueText = "${(preview.tokens.color.opacity * 100).toInt()}%",
                value = preview.tokens.color.opacity.toFloat(),
                range = 0.2f..1f,
                steps = 7,
                onCommit = { v -> editor.tokens { it.copy(color = it.color.copy(opacity = v.toDouble())) } },
            )
            SliderRow(
                title = "栏高",
                valueText = "${preview.tokens.barHeightDp} dp",
                value = preview.tokens.barHeightDp.toFloat(),
                range = TokenBounds.BAR_HEIGHT_DP_MIN.toFloat()..TokenBounds.BAR_HEIGHT_DP_MAX.toFloat(),
                steps = TokenBounds.BAR_HEIGHT_DP_MAX - TokenBounds.BAR_HEIGHT_DP_MIN - 1,
                onCommit = { v -> editor.tokens { it.copy(barHeightDp = v.toInt()) } },
            )
            ToggleRow(
                title = "跟随系统减少动态效果",
                checked = preview.tokens.motion.followReduceMotion,
                onChange = { v -> editor.tokens { it.copy(motion = it.motion.copy(followReduceMotion = v)) } },
            )
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("完成")
            }
        }
    }
}

/** 切换策略：切到「手动指定」时给每项已开启功能补一个默认选择（校验要求逐项指定）。 */
private fun withStrategy(current: StatusBarContract, strategy: LaunchStrategy): StatusBarContract {
    val launch = current.launch
    val base = launch.copy(strategy = strategy)
    return if (strategy == LaunchStrategy.MANUAL) {
        val choices = current.features.enabled().map { feature ->
            FeatureMethodChoice(feature, selectedMethods(current, feature).firstOrNull() ?: LaunchRegistry.defaultOrder(feature).first())
        }
        current.copy(launch = base.copy(manualChoice = choices))
    } else {
        current.copy(launch = base)
    }
}

/** 功能开关：开启时补齐该功能的必需项（校验会拦「开了但没内容」的半成品）。 */
private fun withFeature(current: StatusBarContract, feature: FeatureId, value: Boolean): StatusBarContract {
    val flags = current.features.with(feature, value)
    return when {
        !value -> current.copy(features = flags)
        feature == FeatureId.CUSTOM_TEXT && current.customText.text.isBlank() && current.customText.countdown.targetDate == null ->
            current.copy(features = flags, customText = current.customText.copy(text = "深渊工具"))
        feature == FeatureId.ICON_HIDING -> {
            val mode = if (current.iconHiding.mode == IconHidingMode.NONE) IconHidingMode.OVERLAY_MASK else current.iconHiding.mode
            current.copy(
                features = flags,
                overlap = current.overlap.copy(mode = overlapModeFor(mode)),
                iconHiding = current.iconHiding.copy(
                    mode = mode,
                    systemIcons = current.iconHiding.systemIcons.ifEmpty { listOf(SystemIconId.BATTERY) },
                ),
                tokens = if (mode == IconHidingMode.OVERLAY_MASK && current.tokens.color.tintHex == null) {
                    current.tokens.copy(color = current.tokens.color.copy(tintHex = DARK_TINT))
                } else {
                    current.tokens
                },
            )
        }
        else -> current.copy(features = flags)
    }
}

/** 图标隐藏模式 → 避让策略：同一件事的两面，契约校验要求两者一致。 */
private fun overlapModeFor(hiding: IconHidingMode): OverlapMode = when (hiding) {
    IconHidingMode.OVERLAY_MASK -> OverlapMode.MASK
    IconHidingMode.SHIZUKU_BLACKLIST -> OverlapMode.BLACKLIST
    IconHidingMode.NONE -> OverlapMode.STRICT_AVOID
}

/** 图标槽位增删（最多 6 个且不重复）。 */
private fun toggleIconSlot(tokens: ThemeTokens, slot: IconSlot): ThemeTokens {
    val order = tokens.icons.order
    val next = if (slot in order) order - slot else if (order.size >= TokenBounds.ICON_ORDER_MAX) order else order + slot
    return tokens.copy(icons = tokens.icons.copy(order = next))
}

/** 启动结果卡：已生效面 + 每项功能被拦截的人话原因（逐条展示，不折叠成一句「失败」）。 */
@Composable
private fun LaunchResultCard(outcome: StatusBarLaunchController.Outcome.Done) {
    SectionCard(title = "启动结果") {
        if (outcome.summary.applied.isEmpty()) {
            NoteText("没有任何显示面生效", ChipTone.ERROR)
        } else {
            NoteText(
                text = "已生效：${outcome.summary.applied.joinToString("、") { "${it.feature.label}→${LaunchRegistry.method(it.method).label}" }}",
                tone = ChipTone.OK,
            )
        }
        outcome.summary.blocked.forEach { (feature, reasons) ->
            reasons.forEach { reason -> NoteText("${feature.label}：$reason", ChipTone.WARN) }
        }
        outcome.summary.overlap.forEach { NoteText("覆盖层：$it", ChipTone.WARN) }
        outcome.plan.features.filter { !it.runnable && it.reasons.isEmpty() }.forEach { planned ->
            NoteText("${planned.feature.label}：未选择任何显示面", ChipTone.WARN)
        }
        if (outcome.rolledBackAll) NoteText("全部显示面均未生效，已整体回滚", ChipTone.ERROR)
    }
}

private val OVERLAP_MODE_LABELS = mapOf(
    OverlapMode.STRICT_AVOID to "严格避让",
    OverlapMode.MASK to "校准遮罩",
    OverlapMode.BLACKLIST to "黑名单腾空",
)

/** 裁决人话的语义色：摘窗 / 回滚类用错误色，裁项 / 失效 / 降级用警告色，其余中性。 */
private fun reasonTone(reason: OverlapReason): ChipTone = when {
    reason.detail?.startsWith("R0") == true || reason.detail?.startsWith("R8") == true -> ChipTone.ERROR
    listOf("已不画", "放不下", "失效", "不一致", "不足信", "拒绝", "不画", "未采用", "需先", "请先").any { it in reason.message } -> ChipTone.WARN
    else -> ChipTone.NEUTRAL
}

/**
 * 重叠裁决卡（N-SBAR-002 R9）：最近一次裁决的人话逐条回显（不折叠成一句「失败」），
 * 并给出校准 / 清除校准 / 覆盖层交接入口。避让策略随「图标隐藏」的模式，不单独可选。
 */
@Composable
private fun OverlapVerdictCard(
    contract: StatusBarContract,
    editor: ContractEditor,
    reasons: List<OverlapReason>,
    geometry: StatusBarGeometry?,
    ownerTaken: Boolean,
    handing: Boolean,
    onCalibrate: () -> Unit,
    onHandoff: () -> Unit,
) {
    val trust = geometry?.takeIf { it.valid }?.trust
    val calibrated = contract.overlap.calibratedZones
    SectionCard(
        title = "重叠裁决",
        trailing = { StatusChip(text = OVERLAP_MODE_LABELS.getValue(contract.overlap.mode), tone = ChipTone.NEUTRAL) },
    ) {
        NoteText(
            text = when (trust) {
                TrustLevel.L0_CALIBRATED -> "几何可信度：已按你的校准精确避让原状态栏"
                TrustLevel.L1_PLATFORM -> "几何可信度：平台挖孔真值加保守估算，校准后可精确避让"
                TrustLevel.L2_ESTIMATED -> "几何可信度：占用区只能估算，自绘的系统图标不再绘制"
                TrustLevel.L3_UNKNOWN -> "几何可信度：状态栏几何不可得，自绘的系统图标不再绘制"
                null -> "几何可信度：尚未探测，启动覆盖层时探测"
            },
            tone = when (trust) {
                TrustLevel.L0_CALIBRATED -> ChipTone.OK
                TrustLevel.L1_PLATFORM -> ChipTone.INFO
                else -> ChipTone.WARN
            },
        )
        geometry?.takeIf { it.valid }?.fingerprint?.takeIf { fp -> fp.isNotEmpty() }?.let { fp ->
            NoteText("几何指纹 ${fp.take(8)}")
        }
        if (calibrated.isNotEmpty() && trust != TrustLevel.L0_CALIBRATED && trust != null) {
            NoteText("已存的校准与当前显示几何不符，重新校准或清除", ChipTone.ERROR)
        }
        if (reasons.isEmpty()) {
            NoteText("尚无裁决记录：点「一键启动」后在此回显覆盖层的取舍")
        }
        reasons.forEach { NoteText(it.message, reasonTone(it)) }
        Spacer(Modifier.size(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onCalibrate) { Text("去校准") }
            TextButton(
                enabled = calibrated.isNotEmpty(),
                onClick = { editor.edit { it.copy(overlap = it.overlap.copy(calibratedZones = emptyList())) } },
            ) { Text("清除校准") }
        }
        NoteText("打开校准会先「全部关闭」覆盖层，保存后重新启动即按校准区避让")
        if (ownerTaken) {
            Spacer(Modifier.size(6.dp))
            InlineNotice(
                title = "状态栏覆盖层被信号显示伪装占用",
                body = "两者同区域只能单活，可请它让贤后把本功能的覆盖层挂上",
                tone = ChipTone.WARN,
            )
            Spacer(Modifier.size(6.dp))
            Button(enabled = !handing, onClick = onHandoff) {
                Text(if (handing) "交接中…" else "切换到状态栏调整覆盖层")
            }
        }
    }
}

/** 未恢复的实验性黑名单：上次关闭时没有 shell —— 给一个显式「恢复」入口，不静默留着。 */
@Composable
private fun StaleBlacklistCard(gateway: ShellGateway?, onDone: (String?) -> Unit) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    SectionCard(title = "实验性图标黑名单") {
        InlineNotice(
            title = "系统 icon_blacklist 仍是上次改动值",
            body = "上次关闭时没有 Shizuku 连接，未能恢复系统图标",
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(8.dp))
        Button(onClick = {
            scope.launch {
                val restored = withContext(Dispatchers.Default) { StatusBarLaunchController(app, gateway).restoreStaleBlacklist() }
                onDone(if (restored) null else "恢复失败：需要 Shizuku，请到功能页连接后再试")
            }
        }) { Text("恢复系统图标") }
    }
}

/** 一项功能卡：开关 + 开启后的配置。 */
@Composable
private fun FeatureCard(
    feature: FeatureId,
    contract: StatusBarContract,
    editor: ContractEditor,
    probes: Map<MethodId, MethodProbe>,
    onOpenListener: () -> Unit,
) {
    val on = contract.features.isEnabled(feature)
    SectionCard(
        title = feature.label,
        trailing = {
            Switch(checked = on, onCheckedChange = { value -> editor.edit { withFeature(it, feature, value) } })
        },
    ) {
        NoteText(FEATURE_NOTES[feature] ?: "")
        if (on) {
            Spacer(Modifier.size(6.dp))
            when (feature) {
                FeatureId.NET_SPEED -> NetSpeedConfig(contract, editor)
                FeatureId.BATTERY -> BatteryConfig(contract, editor)
                FeatureId.LYRICS -> LyricsControls(contract, probes, editor, onOpenListener)
                FeatureId.ABYSS_ICON -> ChipRow(
                    options = AbyssIconSlot.entries,
                    selected = { it == contract.icon.slot },
                    label = { it.label },
                    onSelect = { slot -> editor.edit { it.copy(icon = it.icon.copy(slot = slot)) } },
                )
                FeatureId.BAR_SKIN -> BarSkinConfig(contract, editor)
                FeatureId.CLOCK -> ClockConfig(contract, editor)
                FeatureId.CALENDAR -> CalendarConfig(contract, editor)
                FeatureId.METRICS -> MetricsConfig(contract, editor)
                FeatureId.CUSTOM_TEXT -> CustomTextConfig(contract, editor)
                FeatureId.ICON_HIDING -> IconHidingConfig(contract, probes, editor)
            }
        }
    }
}

@Composable
private fun NetSpeedConfig(contract: StatusBarContract, editor: ContractEditor) {
    val net = contract.tokens.netSpeed
    ChipRow(
        options = NetUnit.entries,
        selected = { it == net.unit },
        label = { UNIT_LABELS.getValue(it) },
        onSelect = { unit -> editor.tokens { it.copy(netSpeed = it.netSpeed.copy(unit = unit)) } },
    )
    ChipRow(
        options = NetArrow.entries,
        selected = { it == net.arrow },
        label = { ARROW_LABELS.getValue(it) },
        onSelect = { arrow -> editor.tokens { it.copy(netSpeed = it.netSpeed.copy(arrow = arrow)) } },
    )
    ChipRow(
        options = HorizAlign.entries,
        selected = { it == net.align },
        label = { ALIGN_LABELS.getValue(it) },
        onSelect = { align -> editor.tokens { it.copy(netSpeed = it.netSpeed.copy(align = align)) } },
    )
    ToggleRow(
        title = "空闲时隐藏",
        checked = net.hideWhenIdle,
        onChange = { v -> editor.tokens { it.copy(netSpeed = it.netSpeed.copy(hideWhenIdle = v)) } },
    )
    SliderRow(
        title = "字号",
        valueText = "${net.sizeSp} sp",
        value = net.sizeSp.toFloat(),
        range = TokenBounds.SP_MIN.toFloat()..TokenBounds.SP_MAX.toFloat(),
        steps = TokenBounds.SP_MAX - TokenBounds.SP_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(netSpeed = it.netSpeed.copy(sizeSp = v.toInt())) } },
    )
}

private val UNIT_LABELS = mapOf(NetUnit.AUTO to "自动", NetUnit.KBPS to "KB/s", NetUnit.MBPS to "MB/s")
private val ARROW_LABELS = mapOf(NetArrow.UP_DOWN to "上下箭头", NetArrow.CHEVRON to "单箭头", NetArrow.NONE to "无箭头")

@Composable
private fun BatteryConfig(contract: StatusBarContract, editor: ContractEditor) {
    val battery = contract.tokens.battery
    ChipRow(
        options = BatteryStyle.entries,
        selected = { it == battery.style },
        label = { it.label },
        onSelect = { style -> editor.tokens { it.copy(battery = it.battery.copy(style = style)) } },
    )
    ToggleRow(
        title = "显示百分比",
        checked = battery.percent,
        onChange = { v -> editor.tokens { it.copy(battery = it.battery.copy(percent = v)) } },
    )
    ToggleRow(
        title = "百分比画在胶囊内",
        checked = battery.percentInside,
        enabled = battery.percent,
        onChange = { v -> editor.tokens { it.copy(battery = it.battery.copy(percentInside = v)) } },
    )
    ToggleRow(
        title = "充电闪电",
        checked = battery.chargingBolt,
        onChange = { v -> editor.tokens { it.copy(battery = it.battery.copy(chargingBolt = v)) } },
    )
    ToggleRow(
        title = "电池温度",
        checked = battery.showTemp,
        onChange = { v -> editor.tokens { it.copy(battery = it.battery.copy(showTemp = v)) } },
    )
    SliderRow(
        title = "低电量阈值",
        valueText = "${battery.lowThreshold}%",
        value = battery.lowThreshold.toFloat(),
        range = TokenBounds.LOW_BATTERY_MIN.toFloat()..TokenBounds.LOW_BATTERY_MAX.toFloat(),
        steps = TokenBounds.LOW_BATTERY_MAX - TokenBounds.LOW_BATTERY_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(battery = it.battery.copy(lowThreshold = v.toInt())) } },
    )
}

/** 歌词：通知访问授权（媒体会话）+ 本地 .lrc 导入（SAF）+ 渲染方式。 */
@Composable
private fun LyricsControls(
    contract: StatusBarContract,
    probes: Map<MethodId, MethodProbe>,
    editor: ContractEditor,
    onOpenListener: () -> Unit,
) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val lyrics = contract.lyrics
    var message by remember { mutableStateOf<String?>(null) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { LyricsStore.import(app, uri) }
                when (result) {
                    is LyricsStore.Import.Done -> {
                        val current = editor.current ?: return@launch
                        val decoded = LyricsStore.contractWithLyrics(current, result.value)
                        when (decoded) {
                            is ContractDecode.Ok -> {
                                editor.write(decoded.contract)
                                message = "已导入：${result.value.fileName}"
                            }
                            is ContractDecode.Rejected -> message = decoded.message
                        }
                    }
                    is LyricsStore.Import.Failed -> message = result.message
                }
            }
        }
    }
    val listenerOk = probes[MethodId.MEDIA_SESSION]?.ok == true
    ValueRow(
        label = "媒体会话（标题 / 进度）",
        value = if (listenerOk) "已授权" else "未授权",
        trailing = { if (!listenerOk) TextButton(onClick = onOpenListener) { Text("去授权") } },
    )
    NoteText(if (listenerOk) "可读取正在播放的标题与进度" else ProbeReasons.text(ProbeKind.LISTENER_ENABLED))
    Spacer(Modifier.size(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("导入 .lrc") }
        if (lyrics.localFileSha256 != null) {
            TextButton(onClick = {
                val current = editor.current ?: return@TextButton
                val decoded = LyricsStore.clear(app, current)
                if (decoded is ContractDecode.Ok) {
                    editor.write(decoded.contract)
                    message = "已清除歌词"
                } else {
                    message = (decoded as? ContractDecode.Rejected)?.message ?: "清除失败"
                }
            }) { Text("清除歌词") }
        }
    }
    NoteText(lyrics.localFileName?.let { "已登记：$it" } ?: "未导入本地歌词，播放时只滚动标题")
    message?.let { NoteText(it, ChipTone.INFO) }
    ChipRow(
        options = LyricRender.entries,
        selected = { it == lyrics.render },
        label = { LYRIC_RENDER_LABELS.getValue(it) },
        onSelect = { render -> editor.edit { it.copy(lyrics = it.lyrics.copy(render = render)) } },
    )
    ChipRow(
        options = LyricPause.entries,
        selected = { it in lyrics.pauseWhen },
        label = { it.label },
        onSelect = { pause ->
            editor.edit { current ->
                val next = if (pause in current.lyrics.pauseWhen) current.lyrics.pauseWhen - pause else current.lyrics.pauseWhen + pause
                current.copy(lyrics = current.lyrics.copy(pauseWhen = next))
            }
        },
    )
    SliderRow(
        title = "歌词行最长",
        valueText = "${lyrics.maxChars} 字",
        value = lyrics.maxChars.toFloat(),
        range = TokenBounds.LYRIC_MAX_CHARS_MIN.toFloat()..TokenBounds.LYRIC_MAX_CHARS_MAX.toFloat(),
        steps = TokenBounds.LYRIC_MAX_CHARS_MAX - TokenBounds.LYRIC_MAX_CHARS_MIN - 1,
        onCommit = { v -> editor.edit { it.copy(lyrics = it.lyrics.copy(maxChars = v.toInt())) } },
    )
}

@Composable
private fun BarSkinConfig(contract: StatusBarContract, editor: ContractEditor) {
    val signal = contract.tokens.signal
    ChipRow(
        options = SignalStyle.entries,
        selected = { it == signal.style },
        label = { SIGNAL_LABELS.getValue(it) },
        onSelect = { style -> editor.tokens { it.copy(signal = it.signal.copy(style = style)) } },
    )
    ChipRow(
        options = WifiStyle.entries,
        selected = { it == contract.tokens.wifi.style },
        label = { WIFI_LABELS.getValue(it) },
        onSelect = { style -> editor.tokens { it.copy(wifi = it.wifi.copy(style = style)) } },
    )
    SliderRow(
        title = "信号格数",
        valueText = "${signal.bars} 格",
        value = signal.bars.toFloat(),
        range = TokenBounds.SIGNAL_BARS_MIN.toFloat()..TokenBounds.SIGNAL_BARS_MAX.toFloat(),
        steps = TokenBounds.SIGNAL_BARS_MAX - TokenBounds.SIGNAL_BARS_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(signal = it.signal.copy(bars = v.toInt())) } },
    )
}

@Composable
private fun ClockConfig(contract: StatusBarContract, editor: ContractEditor) {
    val clock = contract.tokens.clock
    ChipRow(
        options = HorizAlign.entries,
        selected = { it == clock.align },
        label = { ALIGN_LABELS.getValue(it) },
        onSelect = { align -> editor.tokens { it.copy(clock = it.clock.copy(align = align)) } },
    )
    ToggleRow(
        title = "12 小时制",
        checked = clock.hour12,
        onChange = { v -> editor.tokens { it.copy(clock = it.clock.copy(hour12 = v)) } },
    )
    ToggleRow(
        title = "显示秒",
        checked = clock.showSeconds,
        onChange = { v -> editor.tokens { it.copy(clock = it.clock.copy(showSeconds = v)) } },
    )
    ToggleRow(
        title = "冒号闪烁",
        checked = clock.blinkColon,
        onChange = { v -> editor.tokens { it.copy(clock = it.clock.copy(blinkColon = v)) } },
    )
    ChipRow(
        options = TextWeight.entries,
        selected = { it == clock.weight },
        label = { WEIGHT_LABELS.getValue(it) },
        onSelect = { weight -> editor.tokens { it.copy(clock = it.clock.copy(weight = weight)) } },
    )
    SliderRow(
        title = "字号",
        valueText = "${clock.sizeSp} sp",
        value = clock.sizeSp.toFloat(),
        range = TokenBounds.SP_MIN.toFloat()..TokenBounds.SP_MAX.toFloat(),
        steps = TokenBounds.SP_MAX - TokenBounds.SP_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(clock = it.clock.copy(sizeSp = v.toInt())) } },
    )
    val zoneOptions = listOf<String?>(null) + SECOND_ZONES.map { it.first }
    ChipRow(
        options = zoneOptions,
        selected = { it == clock.secondZone },
        label = { zone -> if (zone == null) "无第二时区" else SECOND_ZONES.firstOrNull { z -> z.first == zone }?.second ?: zone },
        onSelect = { zone -> editor.tokens { it.copy(clock = it.clock.copy(secondZone = zone)) } },
    )
}

@Composable
private fun CalendarConfig(contract: StatusBarContract, editor: ContractEditor) {
    val calendar = contract.tokens.calendar
    ToggleRow(
        title = "显示日期",
        checked = calendar.showDate,
        onChange = { v -> editor.tokens { it.copy(calendar = it.calendar.copy(showDate = v)) } },
    )
    ToggleRow(
        title = "显示星期",
        checked = calendar.showWeekday,
        onChange = { v -> editor.tokens { it.copy(calendar = it.calendar.copy(showWeekday = v)) } },
    )
    ToggleRow(
        title = "显示农历",
        checked = calendar.lunar,
        onChange = { v -> editor.tokens { it.copy(calendar = it.calendar.copy(lunar = v)) } },
    )
    ChipRow(
        options = DateStyle.entries,
        selected = { it == calendar.dateStyle },
        label = { DATE_LABELS.getValue(it) },
        onSelect = { style -> editor.tokens { it.copy(calendar = it.calendar.copy(dateStyle = style)) } },
    )
}

@Composable
private fun MetricsConfig(contract: StatusBarContract, editor: ContractEditor) {
    val metrics = contract.tokens.metrics
    ChipRow(
        options = MetricItem.entries,
        selected = { it in metrics.items },
        label = { it.label },
        onSelect = { item ->
            editor.tokens { tokens ->
                val items = if (item in tokens.metrics.items) tokens.metrics.items - item else tokens.metrics.items + item
                tokens.copy(metrics = tokens.metrics.copy(items = items))
            }
        },
    )
    SliderRow(
        title = "采样间隔",
        valueText = "${metrics.intervalSec} 秒",
        value = metrics.intervalSec.toFloat(),
        range = TokenBounds.METRICS_INTERVAL_SEC_MIN.toFloat()..TokenBounds.METRICS_INTERVAL_SEC_MAX.toFloat(),
        steps = TokenBounds.METRICS_INTERVAL_SEC_MAX - TokenBounds.METRICS_INTERVAL_SEC_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(metrics = it.metrics.copy(intervalSec = v.toInt())) } },
    )
}

/** 自定义文字（防抖落盘）+ 速度 + 倒计时。 */
@Composable
private fun CustomTextConfig(contract: StatusBarContract, editor: ContractEditor) {
    val custom = contract.customText
    var text by remember(custom.text) { mutableStateOf(custom.text) }
    LaunchedEffect(text) {
        delay(400)
        if (text != custom.text) {
            editor.edit { current ->
                val flags = if (text.isBlank() && current.customText.countdown.targetDate == null) {
                    current.features.with(FeatureId.CUSTOM_TEXT, false)
                } else {
                    current.features
                }
                current.copy(features = flags, customText = current.customText.copy(text = text))
            }
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { next -> if (next.length <= TokenBounds.CUSTOM_TEXT_MAX) text = next },
        label = { Text("自定义文字（最多 64 字，清空即关闭本功能）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.size(6.dp))
    ChipRow(
        options = MarqueeSpeed.entries,
        selected = { it == custom.speed },
        label = { it.label },
        onSelect = { speed -> editor.edit { it.copy(customText = it.customText.copy(speed = speed)) } },
    )
    OutlinedTextField(
        value = custom.countdown.label,
        onValueChange = { label -> if (label.length <= TokenBounds.COUNTDOWN_LABEL_MAX) editor.edit { it.copy(customText = it.customText.copy(countdown = it.customText.countdown.copy(label = label))) } },
        label = { Text("倒计时名（最多 8 字，留空不显示标签）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    var dateText by remember(custom.countdown.targetDate) { mutableStateOf(custom.countdown.targetDate.orEmpty()) }
    LaunchedEffect(dateText) {
        delay(600)
        val parsed = runCatching { LocalDate.parse(dateText) }.getOrNull()
        if (parsed != null && dateText != custom.countdown.targetDate) {
            editor.edit { it.copy(customText = it.customText.copy(countdown = it.customText.countdown.copy(targetDate = dateText))) }
        }
    }
    OutlinedTextField(
        value = dateText,
        onValueChange = { raw ->
            val cleaned = raw.filter { it.isDigit() || it == '-' }.take(10)
            if (DATE_PATTERN.matches(cleaned) || cleaned.length < 10) dateText = cleaned
        },
        label = { Text("倒计时日期 YYYY-MM-DD（留空不倒计时）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun IconHidingConfig(
    contract: StatusBarContract,
    probes: Map<MethodId, MethodProbe>,
    editor: ContractEditor,
) {
    val hiding = contract.iconHiding
    ChipRow(
        options = IconHidingMode.entries,
        selected = { it == hiding.mode },
        label = { it.label },
        onSelect = { mode ->
            // 避让策略随图标隐藏模式走（契约校验要求一致），用户不必在两处各选一遍
            editor.edit { current ->
                current.copy(
                    overlap = current.overlap.copy(mode = overlapModeFor(mode)),
                    iconHiding = current.iconHiding.copy(
                        mode = mode,
                        systemIcons = if (mode != IconHidingMode.NONE && current.iconHiding.systemIcons.isEmpty()) {
                            listOf(SystemIconId.BATTERY)
                        } else {
                            current.iconHiding.systemIcons
                        },
                    ),
                    tokens = if (mode == IconHidingMode.OVERLAY_MASK && current.tokens.color.tintHex == null) {
                        current.tokens.copy(color = current.tokens.color.copy(tintHex = DARK_TINT))
                    } else {
                        current.tokens
                    },
                )
            }
        },
    )
    val blacklistProbe = probes[MethodId.SHIZUKU_ICON_BLACKLIST]
    if (hiding.mode == IconHidingMode.SHIZUKU_BLACKLIST) {
        NoteText(
            text = if (blacklistProbe?.ok == true) "Shizuku 已就绪，下次启动时下发" else (blacklistProbe?.reason?.ifBlank { null } ?: "Shizuku 未运行或未授权"),
            tone = if (blacklistProbe?.ok == true) ChipTone.OK else ChipTone.WARN,
        )
    }
    ChipRow(
        options = SystemIconId.entries,
        selected = { it in hiding.systemIcons },
        label = { it.label },
        onSelect = { icon -> editor.edit { current -> toggleSystemIcon(current, icon) } },
        enabled = { hiding.mode != IconHidingMode.NONE },
    )
}

private fun toggleSystemIcon(current: StatusBarContract, icon: SystemIconId): StatusBarContract {
    val icons = current.iconHiding.systemIcons
    val next = if (icon in icons) icons - icon else icons + icon
    // 至少留一个：校验会拦「开了隐藏但没选图标」
    return current.copy(iconHiding = current.iconHiding.copy(systemIcons = next.ifEmpty { listOf(SystemIconId.BATTERY) }))
}

/** 右侧图标槽位：开关 + 上下移动（顺序即右起排布）。 */
@Composable
private fun IconOrderEditor(contract: StatusBarContract, editor: ContractEditor) {
    val order = contract.tokens.icons.order
    IconSlot.entries.forEach { slot ->
        val selectedSlot = slot in order
        val index = order.indexOf(slot)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = selectedSlot,
                onClick = { editor.tokens { toggleIconSlot(it, slot) } },
                label = { Text(slot.label) },
            )
            if (selectedSlot) {
                IconButton(enabled = index > 0, onClick = { editor.tokens { moveSlot(it, slot, -1) } }) {
                    Icon(imageVector = Icons.Rounded.KeyboardArrowUp, contentDescription = "上移${slot.label}")
                }
                IconButton(enabled = index in 0 until order.lastIndex, onClick = { editor.tokens { moveSlot(it, slot, +1) } }) {
                    Icon(imageVector = Icons.Rounded.KeyboardArrowDown, contentDescription = "下移${slot.label}")
                }
            }
        }
    }
    Spacer(Modifier.size(4.dp))
    SliderRow(
        title = "图标间距",
        valueText = "${contract.tokens.icons.gapDp} dp",
        value = contract.tokens.icons.gapDp.toFloat(),
        range = TokenBounds.GAP_DP_MIN.toFloat()..TokenBounds.GAP_DP_MAX.toFloat(),
        steps = TokenBounds.GAP_DP_MAX - TokenBounds.GAP_DP_MIN - 1,
        onCommit = { v -> editor.tokens { it.copy(icons = it.icons.copy(gapDp = v.toInt())) } },
    )
}

private fun moveSlot(tokens: ThemeTokens, slot: IconSlot, delta: Int): ThemeTokens {
    val order = tokens.icons.order
    val index = order.indexOf(slot)
    if (index < 0) return tokens
    val target = index + delta
    if (target !in order.indices) return tokens
    val moved = order.toMutableList().apply { removeAt(index); add(target, slot) }
    return tokens.copy(icons = tokens.icons.copy(order = moved))
}
