package com.abyss.tools.feature.disguise

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.isActive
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
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 「一键恢复全部伪装」共享卡（FEAT-027 FR-002）—— 伪装四件套四个页面
 * 尾部共用同一实例语义：无论从哪页发起，恢复的都是同一组事实位。
 *
 * FR-002 两条硬要求在本卡的呈现：
 *  - 逐项执行：结果按固定顺序逐项列出（机型 → 电量 → 信号 → 定位 → 门限），
 *    每项独立裁决，单项失败不阻断其余项；
 *  - 如实报告：DONE 之外的语气绝不呈现成功（SKIPPED 是「无需恢复」，
 *    FAILED 展示人话原因），汇总行只数数、不改口径。
 *
 * 宿主页经 [onRestored] 刷新自己的运行态读数（各页自行决定读什么）。
 */
@Composable
internal fun DisguiseRestoreAllCard(
    gateway: ShellGateway,
    settings: DisguiseSettings,
    onRestored: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // SHL-009：与四件套各页同一断言执行器（诊断自动落诊断中心）。
    val runner = rememberVerifiedRunner()
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<RestoreItemResult>?>(null) }

    // 进入页面即预览「此刻会恢复哪些项」（事实位现场采集，零 shell）。
    var plan by remember {
        mutableStateOf(DisguiseRestorePlanner.plan(DisguiseRestoreCoordinator.collectFacts(settings)))
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            plan = DisguiseRestorePlanner.plan(DisguiseRestoreCoordinator.collectFacts(settings))
            delay(2000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "恢复全部伪装",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            LabeledStatusChip(text = "逐项如实报告", tone = ChipTone.NEUTRAL)
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = "信号 / 电量 / 机型 / 定位 / 门限一次恢复真实状态",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    results = DisguiseRestoreCoordinator.restoreAll(context, settings, gateway, runner)
                    // 恢复后立即刷新预览（事实位已被编排层更新）。
                    plan = DisguiseRestorePlanner.plan(DisguiseRestoreCoordinator.collectFacts(settings))
                    busy = false
                    onRestored()
                }
            },
            enabled = !busy,
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
            }
            Text("一键恢复全部")
        }
        if (plan.toExecute.size == 1 && results == null) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = "当前无活跃伪装（机型身份仍会核验一遍）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        results?.let { list ->
            Spacer(Modifier.size(12.dp))
            list.forEach { result ->
                RestoreResultRow(result)
                Spacer(Modifier.size(6.dp))
            }
            val done = list.count { it.outcome == RestoreOutcome.DONE }
            val skipped = list.count { it.outcome == RestoreOutcome.SKIPPED }
            val failed = list.count { it.outcome == RestoreOutcome.FAILED }
            Text(
                text = "共 ${list.size} 项：$done 项已恢复 · $skipped 项无需 · $failed 项失败",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 单项结果行：短名 + 结果徽章 + 人话说明（FAILED 的原因必须可见）。 */
@Composable
private fun RestoreResultRow(result: RestoreItemResult) {
    val (chipText, tone) = when (result.outcome) {
        RestoreOutcome.DONE -> "已恢复" to ChipTone.OK
        RestoreOutcome.SKIPPED -> "无需恢复" to ChipTone.NEUTRAL
        RestoreOutcome.FAILED -> "失败" to ChipTone.ERROR
    }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = DisguiseRestorePlanner.label(result.action),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            LabeledStatusChip(text = chipText, tone = tone)
        }
        Text(
            text = result.headline,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
