package com.abyss.tools.feature.battery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.coroutines.launch

/**
 * 性能优化分区。
 *
 * 每个开关都真实下发命令：状态取自设备读回，切换后再读一次确认生效；
 * 没有生效就恢复原值并在这里写明原因。每一步的真实输出都可以展开查看
 * （执行输出小窗里也有完整流水）。
 */
@Composable
internal fun PerfTunePanel(
    gateway: ShellGateway,
    apps: List<InstalledApp>?,
) {
    val scope = rememberCoroutineScope()
    val engine = remember(gateway) { PerfTuneEngine(gateway) }

    var pkg by rememberSaveable { mutableStateOf<String?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var appState by remember { mutableStateOf<AppPerfState?>(null) }
    var appBusy by remember { mutableStateOf(false) }
    var appFeedback by remember { mutableStateOf<TuneOutcome?>(null) }

    var animation by remember { mutableStateOf<AnimationState?>(null) }
    var animationBusy by remember { mutableStateOf(false) }
    var animationFeedback by remember { mutableStateOf<TuneOutcome?>(null) }

    var releaseBusy by remember { mutableStateOf(false) }
    var releaseFeedback by remember { mutableStateOf<TuneOutcome?>(null) }

    LaunchedEffect(engine) {
        animation = engine.probeAnimation()
    }
    LaunchedEffect(pkg) {
        val target = pkg ?: return@LaunchedEffect
        appFeedback = null
        appState = engine.probeApp(target)
    }

    fun runApp(restrict: Boolean?, rare: Boolean?) {
        val target = pkg ?: return
        if (appBusy) return
        appBusy = true
        scope.launch {
            appFeedback = if (restrict != null) {
                engine.restrictBackground(target, restrict)
            } else {
                engine.pinRare(target, rare == true)
            }
            appState = engine.probeApp(target)
            appBusy = false
        }
    }

    fun runAnimation(fast: Boolean) {
        if (animationBusy) return
        animationBusy = true
        scope.launch {
            animationFeedback = engine.setAnimationFast(fast)
            animation = engine.probeAnimation()
            animationBusy = false
        }
    }

    fun releaseMemory() {
        if (releaseBusy) return
        releaseBusy = true
        scope.launch {
            releaseFeedback = engine.releaseMemory()
            releaseBusy = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        SectionHeader(title = "按应用优化")
        PerfCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "目标应用",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = pkg ?: "尚未选择",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = { showPicker = true }, enabled = !appBusy) {
                    Text(text = if (pkg == null) "选择应用" else "更换")
                }
            }
            val state = appState
            if (pkg != null && state == null) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "正在读取设备上的当前状态",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state != null) {
                Spacer(Modifier.size(8.dp))
                PerfSwitchRow(
                    title = "后台限制",
                    detail = when (state.background) {
                        null -> "读不到当前状态"
                        else -> "当前：${state.background.cli} · 限制所选应用在后台运行"
                    },
                    checked = state.backgroundRestricted == true,
                    enabled = !appBusy && state.background != null,
                    onCheckedChange = { checked -> runApp(restrict = checked, rare = null) },
                )
                PerfSwitchRow(
                    title = "待机极少",
                    detail = when (state.bucket) {
                        null -> "读不到当前状态"
                        else -> "当前：${state.bucket.label} · 把应用钉到极少运行分档"
                    },
                    checked = state.bucket == StandbyBucket.RARE,
                    enabled = !appBusy && state.bucket != null,
                    onCheckedChange = { checked -> runApp(restrict = null, rare = checked) },
                )
                Text(
                    text = "系统会按使用情况重新归档",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutcomeBlock(outcome = appFeedback)
        }

        Spacer(Modifier.size(16.dp))
        SectionHeader(title = "整机")
        PerfCard {
            val state = animation
            PerfSwitchRow(
                title = "动画加速",
                detail = when {
                    state == null -> "正在读取三项动画时长"
                    state.fast == null -> "有设置项读不到，暂不可切换"
                    else -> "三项动画时长缩放为 0.5，关闭后恢复为 1.0"
                },
                checked = state?.fast == true,
                enabled = !animationBusy && state?.fast != null,
                onCheckedChange = { checked -> runAnimation(checked) },
            )
            OutcomeBlock(outcome = animationFeedback)
        }

        Spacer(Modifier.size(16.dp))
        SectionHeader(title = "内存")
        PerfCard {
            Text(
                text = "释放后台内存",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "系统只回收可安全结束的后台进程",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))
            Button(onClick = { releaseMemory() }, enabled = !releaseBusy) {
                Text(text = if (releaseBusy) "正在清理" else "立即释放")
            }
            OutcomeBlock(outcome = releaseFeedback)
        }
        Spacer(Modifier.size(32.dp))
    }

    if (showPicker) {
        AppPickerSheet(
            title = "选择要优化的应用",
            entries = apps.orEmpty(),
            onSelect = { selected ->
                showPicker = false
                pkg = selected
            },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun PerfCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        content()
    }
}

@Composable
private fun PerfSwitchRow(
    title: String,
    detail: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** 一次操作的结果：一句话结论，可展开查看每条命令的真实输出。 */
@Composable
private fun OutcomeBlock(outcome: TuneOutcome?) {
    if (outcome == null) return
    var showOutput by remember(outcome) { mutableStateOf(false) }
    Spacer(Modifier.size(8.dp))
    Text(
        text = outcome.summary,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = if (outcome.ok) ChipTone.OK.content else ChipTone.ERROR.content,
    )
    if (outcome.output.isNotEmpty()) {
        TextButton(onClick = { showOutput = !showOutput }) {
            Text(text = if (showOutput) "收起输出" else "查看输出")
        }
        if (showOutput) {
            Text(
                text = outcome.output.joinToString("\n\n"),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}
