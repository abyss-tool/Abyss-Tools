// 关于分区页（版本 / 许可证 / 启动器图标卡）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.LauncherIcon
import com.abyss.tools.core.common.LauncherIconGateway
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * N-UPD-004 v2（v0.12.17）：更新加速实验开关卡已删除 ── 加速内置到补丁
 * 更新流程，每次更新自动检测最佳下载方案（批量并发验签 / 镜像竞速 /
 * 条件分片 / 聚合直达增量 / WiFi 预热），用户侧无需任何手动设置。
 * 自动选型结果可通过「诊断导出」的 update 链路事件查看（autoScheme 字段）。
 */

@Composable
internal fun AboutSectionPage(versionName: String) {
    var showLicense by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "关于")
        Box(Modifier.fillMaxWidth().entranceStagger(0)) {
            AboutCard(
                versionName = versionName,
                onShowLicense = { showLicense = true },
            )
        }
        // 诊断（v0.7.0：崩溃防护网本地取证）—— 关于区副项（FEAT-035 归组）
        SectionHeader(title = "诊断")
        Box(Modifier.fillMaxWidth().entranceStagger(1)) {
            DiagnosticsCard()
        }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("许可与免责声明") },
            text = {
                Text(
                    // keep-text: 免责声明（UGRL 许可全文，用户主动展开阅读）
                    text = "深渊工具为受限许可（UGRL）软件：仅供个人学习与安全研究，" +
                        "在你拥有全部控制权或已获书面授权的设备上编译、运行与测试。\n\n" +
                        "禁止再分发、商业使用与未授权测试。本软件内置系统级能力（Shell 执行、" +
                        "沙箱虚拟化、设备伪装），滥用可能违反你所在司法辖区的法律 —— 由此产生" +
                        "的一切风险与合规义务由使用者独自承担。\n\n" +
                        "完整协议见仓库根目录 LICENSE。",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicense = false }) { Text("我已阅读") }
            },
        )
    }
}

/**
 * 应用图标卡（FEAT-036 + N-ICON-002 精简版）：选择网格只保留「少女」+
 * 「自定义图片」两选项；切换走 LauncherIconGateway（PackageManager 别名
 * 互斥启停，阻塞调用切 IO 线程），成功才写偏好，失败人话回执不崩。
 *
 * N-ICON-002（2026-12-10）：
 *  - 档位精简：旧四档（少年/碧眼/绯眼/隐眼）UI 下线，legacy 组件态由
 *    启动自愈线程迁回默认档（本卡只呈现 selectable 档）；
 *  - 自定义图片：SAF 选图 → 居中裁方落盘 → 全别名 DISABLED +
 *    ShortcutManager 钉图标（确认对话框先行，FR-004）；
 *  - 场景化自动切换整体下线（UI / 键位 / 引擎删除，FR-003）；
 *  - 隐匿模式零改动（N-ICON-001 双确认 + 深链恢复，FR-007）—— 自定义
 *    模式与其共享「全部别名 DISABLED」底层态，恢复三入口共用。
 */
@Composable
internal fun LauncherIconCard(
    settings: SettingsRepository,
    launcherIcons: LauncherIconGateway,
    onFeedback: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 真值源：gateway 组件态（切换成功后本地刷新 —— 组件态非 Compose state，
    // 用本地快照驱动选中描边重绘）。
    var currentIcon by remember { mutableStateOf(launcherIcons.current()) }
    val busy = remember { mutableStateOf(false) }
    var hiddenNow by remember { mutableStateOf(launcherIcons.currentHidden()) }

    // N-ICON-002：自定义图预览（已落盘图 / 刚选图共用）+ 桌面钉图支持探测
    var customPreview by remember { mutableStateOf<Bitmap?>(null) }
    var pinSupported by remember { mutableStateOf(true) }
    var customConfirm by remember { mutableStateOf(false) }
    var hideConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        pinSupported = CustomIconPinner.isSupported(context)
        customPreview = withContext(Dispatchers.IO) { CustomIconPinner.loadSaved(context) }
    }
    val customActive = settings.iconCustomMode && hiddenNow

    // SAF 图片选择（与背景选图同款纪律：免存储权限；取消保持安静）
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy.value = true
            val decoded = withContext(Dispatchers.IO) { CustomIconPinner.decodeAndSave(context, uri) }
            busy.value = false
            decoded.fold(
                onSuccess = { bitmap ->
                    customPreview = bitmap
                    customConfirm = true
                },
                onFailure = { onFeedback(it.message ?: "这张图片无法读取，请换一张") },
            )
        }
    }

    AbyssGlassSurface(
        backdrop = null,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "应用图标",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = if (customActive) "自定义" else if (hiddenNow) "隐匿" else currentIcon.label,
                    tone = ChipTone.INFO,
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "图标随选随换（刷新可能延迟数秒）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            // N-ICON-002 两选项：少女（selectable 档唯一）+ 自定义图片
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // ── 少女（默认档；点按 = 立即应用，FR-002 裁决沿承 FEAT-036）──
                val girlSelected = !hiddenNow && !customActive && currentIcon == LauncherIcon.GIRL
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !busy.value && !girlSelected) {
                            if (busy.value || girlSelected) return@clickable
                            busy.value = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    launcherIcons.apply(LauncherIcon.GIRL)
                                }
                                busy.value = false
                                result
                                    .onSuccess {
                                        currentIcon = LauncherIcon.GIRL
                                        settings.launcherIcon = LauncherIcon.GIRL
                                        settings.iconCustomMode = false
                                        hiddenNow = false
                                        onFeedback("已切换为「少女」，桌面图标稍后刷新")
                                    }
                                    .onFailure {
                                        onFeedback(it.message ?: "图标切换失败")
                                    }
                            }
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (girlSelected) {
                                    Modifier.border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = MaterialTheme.shapes.large,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(
                                com.abyss.tools.core.designsystem.R.drawable.ic_launcher_foreground_girl,
                            ),
                            contentDescription = LauncherIcon.GIRL.label,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = LauncherIcon.GIRL.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (girlSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                // ── 自定义图片（选图 → 确认 → 钉到桌面 + 原图标隐匿）──
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !busy.value) {
                            if (busy.value) return@clickable
                            if (!pinSupported) {
                                onFeedback("当前桌面不支持添加自定义图标")
                                return@clickable
                            }
                            runCatching { pickImage.launch(arrayOf("image/*")) }
                                .onFailure { onFeedback("无法打开系统选图器") }
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (customActive) {
                                    Modifier.border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = MaterialTheme.shapes.large,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val preview = customPreview
                        if (preview != null) {
                            Image(
                                bitmap = preview.asImageBitmap(),
                                contentDescription = "自定义图片",
                                modifier = Modifier.size(48.dp),
                            )
                        } else {
                            Icon(
                                imageVector = AbyssIcons.icon("image"),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "自定义图片",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (customActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // ── N-ICON-001：隐匿模式（hide）+ 深链恢复入口 ──────────
            Spacer(Modifier.size(14.dp))
            HorizontalDivider()
            Spacer(Modifier.size(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "隐匿模式",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = hiddenNow,
                    enabled = !busy.value,
                    onCheckedChange = { want ->
                        if (want) hideConfirm = true
                        else scope.launch {
                            busy.value = true
                            val result = withContext(Dispatchers.IO) { launcherIcons.restore() }
                            busy.value = false
                            result.onSuccess {
                                hiddenNow = false
                                currentIcon = LauncherIcon.DEFAULT
                                settings.launcherIcon = LauncherIcon.DEFAULT
                                settings.iconCustomMode = false
                                onFeedback("已恢复默认图标")
                            }.onFailure { onFeedback(it.message ?: "恢复失败") }
                        }
                    },
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "桌面图标全部隐藏，深链 abyss://restore 一键恢复（先记下该链接）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // 自定义图标确认（FR-004：影响 + 恢复路径先行告知，与隐匿双确认同纪律）
    if (customConfirm) {
        AlertDialog(
            onDismissRequest = { customConfirm = false },
            title = { Text("钉自定义图标？") },
            text = {
                Column {
                    Text("选好的图片将钉到桌面作为图标，原图标同时隐藏")
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "图片按桌面默认形状裁边显示，桌面弹窗若取消可经深链恢复",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "abyss://restore",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    customConfirm = false
                    if (busy.value) return@TextButton
                    busy.value = true
                    scope.launch {
                        // 先隐匿原图标（与隐匿模式同一底层态），再请求钉图
                        //（系统弹窗由用户最终决定；取消即隐匿态，恢复三入口可达）
                        val hidden = withContext(Dispatchers.IO) { launcherIcons.hide() }
                        hidden.fold(
                            onSuccess = {
                                hiddenNow = true
                                settings.iconCustomMode = true
                                val pinned = CustomIconPinner.requestPin(context)
                                pinned.fold(
                                    onSuccess = {
                                        onFeedback("已发起添加，请在桌面弹窗中确认")
                                    },
                                    onFailure = { onFeedback(it.message ?: "钉图标失败") },
                                )
                            },
                            onFailure = { onFeedback(it.message ?: "隐匿失败") },
                        )
                        busy.value = false
                    }
                }) { Text("钉到桌面") }
            },
            dismissButton = {
                TextButton(onClick = { customConfirm = false }) { Text("取消") }
            },
        )
    }

    // 隐匿双确认（FR-002：影响 + 恢复路径先行告知；不可达恢复 = 拒绝隐匿）
    if (hideConfirm) {
        AlertDialog(
            onDismissRequest = { hideConfirm = false },
            title = { Text("隐匿桌面图标？") },
            text = {
                Column {
                    Text("隐藏后桌面与本页都将成为无图标状态，只能经深链恢复：")
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "abyss://restore",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "请先把该链接保存到笔记或浏览器书签（浏览器地址栏直输会被当搜索，须从可点击链接进入）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    hideConfirm = false
                    if (busy.value) return@TextButton
                    busy.value = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { launcherIcons.hide() }
                        busy.value = false
                        result.onSuccess {
                            hiddenNow = true
                            onFeedback("已隐匿，深链 abyss://restore 可恢复")
                        }.onFailure { onFeedback(it.message ?: "隐匿失败") }
                    }
                }) { Text("确认隐匿") }
            },
            dismissButton = {
                TextButton(onClick = { hideConfirm = false }) { Text("取消") }
            },
        )
    }
}
