package com.abyss.tools.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.hud.HudThemeResolver
import com.abyss.tools.core.update.UpdateFailure
import com.abyss.tools.core.update.UpdateFailureReason
import com.abyss.tools.core.update.UpdateSessionSummary

/**
 * N-UPD-003 · 更新失败详情底部抽屉（M3 Expressive 重做）
 *
 * 展示：
 * - 原因分类（Material 图标 + 分级色板 + 人话标题，零 emoji）
 * - 具体说明与建议（可恢复性状态条 + 淡入转场）
 * - 本次会话统计（镜像、耗时、重试次数、下载字节）
 * - 复制诊断ID / 重试按钮
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateFailureSheet(
    summary: UpdateSessionSummary,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCopyDiagnostic: (String) -> Unit,
) {
    val failure = summary.error ?: return
    val cs = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val (categoryIcon, categoryTone) = when (failure.reason.category) {
        "security" -> Icons.Rounded.Security to ChipTone.ERROR
        "network" -> Icons.Rounded.Warning to ChipTone.WARN
        "storage" -> Icons.Rounded.Settings to ChipTone.INFO
        "install" -> Icons.Rounded.Apps to ChipTone.ULTRA
        "parse" -> Icons.Rounded.Warning to ChipTone.ERROR
        else -> Icons.Rounded.Info to ChipTone.NEUTRAL
    }
    val suggestion = suggestionFor(failure.reason)

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 拖拽条（HUD 态经解析器换直角，关闭态胶囊口径不变）
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .background(cs.outlineVariant, HudThemeResolver.shape(RectangleShape, CircleShape)),
                )
            }

            // 标题行：分级色板图标 + emphasized 标题 + 诊断 ID
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = categoryTone.container,
                    contentColor = categoryTone.content,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            tint = categoryTone.content,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = failure.formatUserMessage(),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = cs.onSurface,
                    )
                    Text(
                        text = "诊断ID：${summary.sessionId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // 建议卡片：可恢复性状态条随原因做淡入淡出
            Surface(color = cs.surfaceContainerLowest, shape = MaterialTheme.shapes.medium) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val recoverable = failure.reason.recoverable
                    val stateTone = if (recoverable) ChipTone.OK else ChipTone.ERROR
                    AnimatedContent(
                        targetState = recoverable,
                        transitionSpec = {
                            if (reduced) EnterTransition.None togetherWith ExitTransition.None
                            else fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec)
                        },
                        label = "update_failure_recoverable",
                    ) { ok ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = stateTone.content,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (ok) "通常可以自行恢复" else "需检查网络或联系开发者",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = stateTone.content,
                            )
                        }
                    }
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // 本次会话统计（M3 分隔线列表）
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = cs.surfaceContainerLowest,
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    val stats = listOf(
                        "镜像源" to (summary.mirrorId ?: "—"),
                        "重试次数" to "${summary.retries} 次",
                        "下载大小" to formatBytes(summary.totalBytes),
                        "总耗时" to "${summary.totalLatencyMs / 1000} 秒",
                        "事件数" to "${summary.eventCount}",
                    )
                    stats.forEachIndexed { index, (label, value) ->
                        if (index > 0) HorizontalDivider()
                        StatRow(label, value)
                    }
                }
            }

            // 操作按钮（M3 主操作 tonal + 次操作 outlined）
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { onCopyDiagnostic(summary.sessionId) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("复制诊断ID", modifier = Modifier.padding(start = 6.dp))
                }
                // NB-22：可恢复 → 重试；不可恢复 → 关闭（与下方「关闭」同语义）。
                FilledTonalButton(
                    onClick = { if (failure.reason.recoverable) onRetry() else onDismiss() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = if (failure.reason.recoverable) Icons.Rounded.Refresh else Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (failure.reason.recoverable) "重试更新" else "知道了",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("关闭")
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    else -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
}

// internal：28 分支穷尽映射，供同模块单测钉住全部失败原因的引导话术
internal fun suggestionFor(r: UpdateFailureReason): String = when (r) {
    UpdateFailureReason.NETWORK_UNREACHABLE,
    UpdateFailureReason.CONNECTION_TIMEOUT,
    UpdateFailureReason.DNS_LOOKUP_FAILED ->
        "建议切换 Wi-Fi/移动数据后重试；如仍失败请尝试开启 VPN 或切换 DNS。"
    UpdateFailureReason.MIRROR_ALL_UNREACHABLE,
    UpdateFailureReason.HTTP_5XX_SERVER ->
        "当前所有镜像均不可用，可能是服务器临时故障，建议 5–10 分钟后再试。"
    // N-UPD-004 v3（v0.12.20）· 实验下线裁决：SLOW_LINK / CHUNK_VERIFY_FAILED /
    // RESUME_STALE 三类实验失败引导随实验链移除（相关失败回归既有分类映射）。
    UpdateFailureReason.SSL_HANDSHAKE_FAILED,
    UpdateFailureReason.HTTP_REDIRECT_TO_UNTRUSTED_HOST ->
        "可能是网络被劫持、公司代理或证书异常，请先尝试切换到可信网络。如问题持续，勿继续安装。"
    UpdateFailureReason.SIGNATURE_VERIFICATION_FAILED,
    UpdateFailureReason.SIGNATURE_MISSING,
    UpdateFailureReason.PUBLISHER_KEY_MISMATCH ->
        "文件签名校验失败，可能是第三方篡改或网络劫持。请不要继续安装并将诊断ID发给开发者。"
    UpdateFailureReason.CHECKSUM_MISMATCH,
    UpdateFailureReason.PART_FILE_CORRUPTED ->
        "下载过程文件损坏，点击重试会自动重新下载。如多次失败请清理应用缓存后再试。"
    UpdateFailureReason.STORAGE_INSUFFICIENT,
    UpdateFailureReason.INSTALL_INSUFFICIENT_STORAGE ->
        "请清理系统存储空间，建议至少保留安装包大小 2 倍以上的空闲空间。"
    UpdateFailureReason.INSTALL_SIGNATURE_MISMATCH ->
        "设备上已安装签名不一致的版本，请先卸载旧版后再安装。"
    UpdateFailureReason.INSTALL_VERSION_DOWNGRADE ->
        "当前已安装更高版本，无需回退。如确需降级请先卸载。"
    UpdateFailureReason.INSTALL_USER_REJECTED ->
        "您取消了安装流程，可以随时点击「重试更新」再次触发安装。"
    UpdateFailureReason.INSTALL_BLOCKED ->
        "请在系统设置中允许 Abyss 安装未知来源应用，然后重试。"
    UpdateFailureReason.INDEX_PARSE_FAILED,
    UpdateFailureReason.MANIFEST_DRIFT ->
        "更新清单格式异常，可能是您当前版本过旧，请升级到最新版客户端。"
    UpdateFailureReason.PATCH_APPLY_FAILED,
    UpdateFailureReason.PATCH_PARSE_FAILED,
    UpdateFailureReason.PATCH_VERIFY_FAILED ->
        "增量补丁合成失败，下次重试会自动改为下载完整包。"
    UpdateFailureReason.WRITE_PERMISSION_DENIED ->
        "应用无法写入下载目录，请在系统设置中授予存储权限。"
    UpdateFailureReason.INSTALL_PARSE_APK_BAD,
    UpdateFailureReason.INSTALL_ABORTED ->
        "安装包格式异常或被系统中止，请重试。如多次失败请反馈。"
    UpdateFailureReason.HTTP_4XX_CLIENT ->
        "请求被服务器拒绝，可能是当前版本过旧或已被回滚。"
    UpdateFailureReason.UNKNOWN ->
        "未知错误，请将诊断ID发给开发者排查。"
}
