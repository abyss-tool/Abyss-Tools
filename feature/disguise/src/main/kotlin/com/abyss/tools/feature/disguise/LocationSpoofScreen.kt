package com.abyss.tools.feature.disguise

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.shell.MockLocationCommands
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 定位伪装 v2 —— Fake GPS 官方通道（免 Root，全系统生效）。
 *
 * 重构（功能页改版）：旧版城市选择是 LazyRow 26 枚 chip 平铺；新版按
 * 「选择位置 → 移动方式 → 执行」流程分级：
 *
 *  ① 选择位置 —— 坐标 / 备注输入 + 「城市列表」弹层（搜索 + 收藏夹 +
 *     国内 / 海外分组，替代 26 枚 chip）+ 当前位置带入 + 收藏当前坐标；
 *  ② 移动方式 —— 静止 / 微漂移 / 步行 / 骑行 / 驾车（漂移幅度三档）；
 *  ③ 执行 —— 授权模拟位置资格 → 开始 / 停止 / 撤销资格。
 *
 * 链路语义逐字保留：Shizuku 授权 appops mock_location → 前台服务对
 * gps / network / fused 三源注入测试坐标 → 任何读取定位的 App 都拿到
 * 伪装位置。
 */
/** 漂移幅度三档（米）。 */
private val driftOptions = listOf(1, 3, 10)

@Composable
fun LocationSpoofScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    settings: DisguiseSettings,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onBack: () -> Unit,
    /** 审查修正 0.7：四件套统一接线 —— 快照驱动泛化守卫横幅 + 五级模式卡。 */
    privilegeSnapshot: PrivilegeSnapshot? = null,
    onOpenCapability: (Capability) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var appopAllowed by remember { mutableStateOf<Boolean?>(null) }
    var spoofing by remember { mutableStateOf(false) }
    var serviceError by remember { mutableStateOf<String?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }
    var feedbackDetail by remember { mutableStateOf<String?>(null) }
    var spotName by remember { mutableStateOf(settings.locationLabel) }
    var showCityPicker by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        hasLocationPermission = grants.values.any { it }
    }

    /** 进入页面：查 appop 真实状态（Shizuku 可用时）。 */
    LaunchedEffect(Unit) {
        gateway.exec(MockLocationCommands.query(context.packageName))
            .onSuccess { result ->
                if (result.isSuccess) {
                    appopAllowed = MockLocationCommands.parseAllowed(result.stdout)
                }
            }
    }

    /** 运行态轮询（前台服务的 volatile 快照 → Compose 状态）。 */
    LaunchedEffect(Unit) {
        while (isActive) {
            spoofing = LocationSpoofService.isSpoofing
            serviceError = LocationSpoofService.lastError
            if (serviceError != null) {
                feedbackError = true
                feedback = serviceError
                feedbackDetail = null
            }
            delay(800)
        }
    }

    fun execThen(label: String, command: String, onOk: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            gateway.exec(command)
                .onSuccess { result ->
                    if (result.isSuccess) {
                        onOk()
                        feedbackError = false
                        feedback = label
                        feedbackDetail = null
                    } else {
                        feedbackError = true
                        feedback = "命令被系统拒绝"
                        feedbackDetail = result.stderr.ifBlank { result.stdout }.trim().takeIf { it.isNotBlank() }
                    }
                }
                .onFailure { e ->
                    feedbackError = true
                    feedback = e.message ?: e.javaClass.simpleName
                    feedbackDetail = null
                }
            busy = false
        }
    }

    fun parseCoordinates(): Pair<Double, Double>? {
        val lat = settings.latText.trim().toDoubleOrNull()
        val lng = settings.lngText.trim().toDoubleOrNull()
        if (lat == null || lat !in -90.0..90.0) {
            feedbackError = true
            feedback = "纬度必须是 -90 ~ 90 之间的数字"
            feedbackDetail = null
            return null
        }
        if (lng == null || lng !in -180.0..180.0) {
            feedbackError = true
            feedback = "经度必须是 -180 ~ 180 之间的数字"
            feedbackDetail = null
            return null
        }
        return lat to lng
    }

    /** 城市弹层选中：落盘坐标 + 备注，并给人话反馈。 */
    fun onPickCity(name: String, lat: Double, lng: Double) {
        settings.latText = String.format(Locale.US, "%.6f", lat)
        settings.lngText = String.format(Locale.US, "%.6f", lng)
        spotName = name
        settings.locationLabel = name
        showCityPicker = false
        feedbackError = false
        feedback = "已带入「$name」"
        feedbackDetail = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        SpoofHeader(title = "定位伪装", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                // 审查修正 0.7：四件套统一接快照 —— 泛化守卫（本页仅需 Shizuku）。
                CapabilityGuardBanner(
                    required = setOf(Capability.SHIZUKU_SHELL),
                    snapshot = privilegeSnapshot,
                    shizukuStatus = shizukuStatus,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizuku,
                    onOpenCapability = onOpenCapability,
                )
            }

            // ── 伪装模式（审查修正 0.7：四件套统一接五级模式卡）──────
            item {
                SectionHeader(title = "伪装模式")
                DisguiseModeCard(
                    snapshot = privilegeSnapshot ?: PrivilegeSnapshot(),
                    preferred = settings.disguiseMode,
                    onPrefer = { settings.disguiseMode = it },
                    onOpenCapability = onOpenCapability,
                )
            }

            // ── 引擎状态卡 ─────────────────────────────────────────────
            item {
                KeyValueCard(
                    title = "引擎状态",
                    rows = listOf(
                        "模拟位置资格" to when (appopAllowed) {
                            true -> "已授权（本 App 是合法模拟位置源）"
                            false -> "未授权（需 Shizuku 一键授予）"
                            null -> "未知（Shizuku 就绪后可查询）"
                        },
                        "注入引擎" to if (spoofing) "运行中 · 每秒供给伪装坐标" else "未运行",
                        "当前模式" to if (spoofing) {
                            LocationSpoofService.movementMode.let { m ->
                                m.label + if (m == MovementMode.JITTER) "（±${LocationSpoofService.driftMeters}米）" else ""
                            }
                        } else {
                            "—"
                        },
                        "注入源" to if (spoofing) "gps / network / fused 三源" else "—",
                    ),
                )
            }

            // ── ① 选择位置（坐标 + 城市弹层 + 当前位置 + 收藏）────────
            item {
                SectionHeader(title = "第一步 · 选择位置")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = settings.latText,
                            onValueChange = { settings.latText = it },
                            label = { Text("纬度") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = settings.lngText,
                            onValueChange = { settings.lngText = it },
                            label = { Text("经度") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(
                        value = spotName,
                        onValueChange = {
                            spotName = it
                            settings.locationLabel = it
                        },
                        label = { Text("位置备注（如「公司打卡点」，收藏时用作名称）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.size(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { showCityPicker = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("从城市列表选择")
                        }
                        OutlinedButton(
                            onClick = {
                                if (!hasLocationPermission) {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                } else {
                                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                                    val providers = runCatching { lm.getProviders(true) }
                                        .getOrDefault(emptyList())
                                    val lastLocation = providers.firstNotNullOfOrNull { provider ->
                                        runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                                    }
                                    if (lastLocation != null) {
                                        settings.latText = String.format(Locale.US, "%.6f", lastLocation.latitude)
                                        settings.lngText = String.format(Locale.US, "%.6f", lastLocation.longitude)
                                        feedbackError = false
                                        feedback = "已带入当前位置为基准坐标"
                                        feedbackDetail = null
                                    } else {
                                        feedbackError = true
                                        feedback = "暂无已知位置（打开系统地图 App 刷一次定位再试）"
                                        feedbackDetail = null
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (hasLocationPermission) "以当前位置为基准" else "授权定位并带入") }
                    }
                    Spacer(Modifier.size(10.dp))
                    OutlinedButton(
                        onClick = {
                            val coords = parseCoordinates() ?: return@OutlinedButton
                            if (spotName.isBlank()) {
                                feedbackError = true
                                feedback = "先填位置备注作为收藏名（如「公司打卡点」）"
                                feedbackDetail = null
                                return@OutlinedButton
                            }
                            settings.savedSpots = settings.savedSpots +
                                SavedSpot(spotName.trim(), coords.first, coords.second)
                            feedbackError = false
                            feedback = "已收藏「${spotName.trim()}」"
                            feedbackDetail = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("收藏当前坐标")
                    }
                }
            }

            // ── 坐标收藏夹（折叠卡：行点击带入 + 删除）─────────────────
            if (settings.savedSpots.isNotEmpty()) {
                item {
                    DisclosureCard(title = "坐标收藏夹（${settings.savedSpots.size}）") {
                        settings.savedSpots.forEach { spot ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = spot.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.6f, %.6f", spot.lat, spot.lng),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // 行点击带入坐标
                                OutlinedButton(onClick = { onPickCity(spot.name, spot.lat, spot.lng) }) {
                                    Text("带入")
                                }
                                IconButton(
                                    onClick = {
                                        settings.savedSpots = settings.savedSpots - spot
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "删除收藏 ${spot.name}",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.size(6.dp))
                        }
                    }
                }
            }

            // ── ② 移动模式 ───────────────────────────────────────────
            item {
                SectionHeader(title = "第二步 · 移动模式")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(16.dp),
                ) {
                    MovementMode.entries.chunked(3).forEach { rowModes ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 3.dp),
                        ) {
                            rowModes.forEach { m ->
                                SelectableChip(
                                    text = m.label,
                                    selected = settings.movementMode == m,
                                    onClick = { settings.movementMode = m },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    when (settings.movementMode) {
                        MovementMode.STATIC -> Text(
                            text = "固定坐标注入（speed=0，适合打卡）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MovementMode.JITTER -> {
                            Text(
                                text = "微漂移幅度（随机游走半径）：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.size(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                driftOptions.forEach { meters ->
                                    SelectableChip(
                                        text = "±${meters}米",
                                        selected = settings.driftMeters == meters,
                                        onClick = { settings.driftMeters = meters },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                        MovementMode.WALK, MovementMode.RIDE, MovementMode.DRIVE -> Text(
                            text = "以 ${settings.movementMode.speedMps} m/s 持续前进（停止后从停点继续）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ── 动作区 ─────────────────────────────────────────────────
            item { ExecFeedback(feedback, feedbackError, feedbackDetail) }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                execThen(
                                    "模拟位置资格已授予（Android 12+ 通道）",
                                    MockLocationCommands.allow(context.packageName),
                                ) { appopAllowed = true }
                            },
                            enabled = !busy && appopAllowed != true,
                            modifier = Modifier.weight(1f),
                        ) { Text("① 授权模拟位置") }
                        OutlinedButton(
                            onClick = {
                                execThen(
                                    "模拟位置资格已授予（旧系统通道）",
                                    MockLocationCommands.allowLegacy(context.packageName),
                                ) { appopAllowed = true }
                            },
                            enabled = !busy && appopAllowed != true,
                            modifier = Modifier.weight(1f),
                        ) { Text("旧系统回退") }
                    }
                    Spacer(Modifier.size(10.dp))
                    Button(
                        onClick = {
                            val coords = parseCoordinates() ?: return@Button
                            LocationSpoofService.start(
                                context,
                                coords.first,
                                coords.second,
                                settings.movementMode,
                                settings.driftMeters,
                            )
                            feedbackError = false
                            feedback = if (spoofing) {
                                "坐标已热更新（引擎不重启 · ${settings.movementMode.label}）"
                            } else {
                                "注入引擎已启动（${settings.movementMode.label}）"
                            }
                            feedbackDetail = "lat=${coords.first}, lng=${coords.second}"
                        },
                        enabled = appopAllowed == true,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (spoofing) "② 更新坐标与模式（引擎运行中）" else "② 开始伪装",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                LocationSpoofService.stop(context)
                                feedbackError = false
                                feedback = "注入引擎已停止，测试源归还系统"
                                feedbackDetail = null
                            },
                            enabled = spoofing,
                            modifier = Modifier.weight(1f),
                        ) { Text("停止伪装") }
                        OutlinedButton(
                            onClick = {
                                execThen(
                                    "模拟位置资格已撤销（隐私回收）",
                                    MockLocationCommands.reset(context.packageName),
                                ) {
                                    appopAllowed = false
                                    LocationSpoofService.stop(context)
                                }
                            },
                            enabled = !busy && appopAllowed == true,
                            modifier = Modifier.weight(1f),
                        ) { Text("撤销资格") }
                    }
                }
            }
        }
    }

    // ── 城市选择弹层（搜索 + 收藏夹 + 国内 / 海外分组）──────────────
    if (showCityPicker) {
        CityPickerSheet(
            savedSpots = settings.savedSpots,
            onPick = ::onPickCity,
            onDismiss = { showCityPicker = false },
        )
    }
}
