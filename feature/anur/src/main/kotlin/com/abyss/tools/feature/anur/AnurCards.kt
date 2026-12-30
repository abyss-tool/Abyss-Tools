@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.abyss.tools.feature.anur
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurAuditEntry
import com.abyss.tools.core.anur.AnurCard
import com.abyss.tools.core.anur.AnurCardItem
import com.abyss.tools.core.anur.AnurParam
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

class AnurCardHost(
    val params: Map<String, String> = emptyMap(),
    val schemas: Map<String, AnurParam> = emptyMap(),
    val enabled: Boolean = false,
    val onParam: ((name: String, value: String) -> Unit)? = null,
    val onAction: ((action: String) -> Unit)? = null,
)

/** .anurcard 的 MIME 类型（导出用；清单里的文件入口按它和扩展名两头认）。 */
const val ANUR_CARD_MIME = "application/vnd.anur.card+json"

/**
 * 卡片 DSL 渲染（10 种控件的呈现层，控件模型来自 AnurCard.parse）：
 *  - `bind` 模板用状态补丁（anur.ui.state）渲染，变量缺失显示「—」；
 *  - slider / switch / select 绑定清单参数，改动经 [AnurCardHost.onParam] 回写；
 *  - button 经 [AnurCardHost.onAction] 触发脚本注册的动作。
 * 没接 host 时只读呈现（默认值 / 当前值照常显示）。
 */
@Composable
fun AnurCardPreview(json: String, patch: String?, host: AnurCardHost = AnurCardHost()) {
    val items = remember(json) {
        runCatching { AnurCard.parse(Json.parseToJsonElement(json)) }.getOrDefault(emptyList())
    }
    val state = remember(patch) { cardState(patch) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { AnurCardItemView(it, state, host) }
    }
}

/** 状态补丁 JSON → 模板变量表：布尔、数字还原成原生类型（AnurCard.format 据此排版）。 */
internal fun cardState(patch: String?): Map<String, Any?> =
    patch
        ?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        ?.mapValues { (_, value) -> cardValue(value) }
        .orEmpty()

internal fun cardValue(value: JsonElement): Any? = when (value) {
    is JsonNull -> null
    is JsonPrimitive -> when {
        value.isString -> value.content
        value.booleanOrNull != null -> value.booleanOrNull
        value.doubleOrNull != null -> value.doubleOrNull
        else -> value.content
    }
    else -> value.toString()
}

@Composable
private fun AnurCardItemView(item: AnurCardItem, state: Map<String, Any?>, host: AnurCardHost) {
    val colors = MaterialTheme.colorScheme
    when (item) {
        is AnurCardItem.Divider -> HorizontalDivider()
        is AnurCardItem.Status -> Row(verticalAlignment = Alignment.CenterVertically) {
            item.label?.let {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Text(AnurCard.render(item.bind, state), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        }
        is AnurCardItem.Note -> Text(
            AnurCard.render(item.text ?: item.bind.orEmpty(), state),
            style = MaterialTheme.typography.bodySmall,
            color = if (item.tone == "warn") colors.error else colors.onSurfaceVariant,
        )
        is AnurCardItem.Text -> Text(
            AnurCard.render(item.bind, state),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        is AnurCardItem.Progress -> Row(verticalAlignment = Alignment.CenterVertically) {
            item.label?.let {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
            }
            val raw = AnurCard.render(item.bind, state).toDoubleOrNull() ?: 0.0
            val fraction = if (raw <= 1.0) raw.toFloat() else (raw / 100.0).toFloat()
            // 卡片进度条：确定态显式关闭 stop indicator（N-UPD-005 P0 禁令）
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                modifier = Modifier.width(96.dp),
                drawStopIndicator = {},
            )
        }
        is AnurCardItem.Button -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            val enabled = host.enabled && host.onAction != null
            val fire: () -> Unit = { host.onAction?.invoke(item.action) }
            when (item.tone) {
                "secondary" -> OutlinedButton(onClick = fire, enabled = enabled) { Text(item.label) }
                "danger" -> TextButton(onClick = fire, enabled = enabled) { Text(item.label, color = colors.error) }
                else -> Button(onClick = fire, enabled = enabled) { Text(item.label) }
            }
        }
        is AnurCardItem.Row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item.items.forEach { child ->
                Box(Modifier.weight(1f)) { AnurCardItemView(child, state, host) }
            }
        }
        is AnurCardItem.Slider -> AnurSliderRow(item, host)
        is AnurCardItem.Switch -> AnurSwitchRow(item, host)
        is AnurCardItem.Select -> AnurSelectRow(item, host)
    }
}

/** 滑块：范围与步长取清单 schema；拖动期间只动本地草稿，松手才回写（不拖一下重开一次会话）。 */
@Composable
private fun AnurSliderRow(item: AnurCardItem.Slider, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val min = schema?.intMin() ?: 0
    val max = (schema?.intMax() ?: 100).coerceAtLeast(min)
    val step = (schema?.intStep() ?: 1).coerceAtLeast(1)
    val current = host.params[item.param]?.toIntOrNull() ?: schema?.defaultText()?.toIntOrNull() ?: min
    var draft by remember(item.param) { mutableStateOf<Float?>(null) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.label ?: item.param,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val unit = schema?.unit?.let { " $it" } ?: ""
            Text(
                (draft?.toInt() ?: current).toString() + unit,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = (draft ?: current.toFloat()).coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth(),
            valueRange = min.toFloat()..max.toFloat(),
            steps = (((max - min) / step) - 1).coerceAtLeast(0),
            onValueChangeFinished = {
                val raw = draft?.toDouble() ?: current.toDouble()
                val snapped = (min + Math.round((raw - min) / step) * step).toInt().coerceIn(min, max)
                draft = null
                if (snapped != current) host.onParam?.invoke(item.param, snapped.toString())
            },
            enabled = host.enabled && host.onParam != null && schema != null,
        )
    }
}

@Composable
private fun AnurSwitchRow(item: AnurCardItem.Switch, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val checked = host.params[item.param]?.toBooleanStrictOrNull() ?: (schema?.defaultText() == "true")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.label ?: item.param,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = { host.onParam?.invoke(item.param, it.toString()) },
            enabled = host.enabled && host.onParam != null && schema != null,
        )
    }
}

@Composable
private fun AnurSelectRow(item: AnurCardItem.Select, host: AnurCardHost) {
    val schema = host.schemas[item.param]
    val current = host.params[item.param] ?: schema?.defaultText() ?: ""
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            item.label ?: item.param,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = host.enabled && host.onParam != null) {
                Text(current.ifEmpty { "请选择" })
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                schema?.values.orEmpty().forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option, color = MaterialTheme.colorScheme.onSurface) },
                        onClick = {
                            expanded = false
                            if (option != current) host.onParam?.invoke(item.param, option)
                        },
                    )
                }
            }
        }
    }
}

/** 审计页的裁决过滤：全部 / 只看被拒 / 只看放行。 */
internal enum class AnurAuditFilter(val label: String) {
    ALL("全部"),
    DENIED("被拒"),
    ALLOWED("放行"),
    ;

    fun matches(entry: AnurAuditEntry): Boolean = when (this) {
        ALL -> true
        DENIED -> !entry.decision.allowed
        ALLOWED -> entry.decision.allowed
    }
}

/** 审计与接线台：能力调用流水（裁决 / 权限源 / 结果）+ 总线连线图 + 待恢复票。 */
