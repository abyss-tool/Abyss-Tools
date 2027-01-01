package com.abyss.tools.feature.disguise

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone

/** 自检单字段的结果三态。 */
internal enum class SelfCheckStatus(val label: String) {
    MATCH("读回一致"),
    MISMATCH("读回不一致"),
    WRITE_FAILED("写入失败"),
}

/** 自检表格的一行：字段 / 真值 / 注入值 / 结果。 */
internal data class SelfCheckRow(
    val field: String,
    /** 真值：apply 之前的快照。 */
    val truth: String,
    /** 注入值：期望写入的值。 */
    val injected: String,
    /** apply 之后在本进程内读回的值（读不到 = null）。 */
    val readBack: String?,
    val status: SelfCheckStatus,
    /** 写入失败原因（仅 WRITE_FAILED）。 */
    val detail: String? = null,
)

/** 一次自检的完整结果（含 restore 是否把真值放了回去）。 */
internal data class SelfCheckResult(
    val rows: List<SelfCheckRow>,
    /** restore 后仍未回到快照值的字段（非空 = 恢复失败，必须如实提示）。 */
    val restoreFailed: List<String>,
) {
    val matched: Int get() = rows.count { it.status == SelfCheckStatus.MATCH }
    val restoreOk: Boolean get() = restoreFailed.isEmpty()
}

/**
 * 自检结果表：每行「字段 | 真值 / 注入值 | 结果」。长值（指纹）单行省略，
 * 结果列三态着色 —— 只有「读回一致」用成功色。
 */
@Composable
internal fun SelfCheckTable(rows: List<SelfCheckRow>) {
    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = row.field,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(0.34f),
                )
                Column(modifier = Modifier.weight(0.46f)) {
                    Text(
                        text = "真 ${row.truth}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "注 ${row.injected}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    text = row.status.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when (row.status) {
                        SelfCheckStatus.MATCH -> ChipTone.OK.content
                        SelfCheckStatus.MISMATCH -> ChipTone.ERROR.content
                        SelfCheckStatus.WRITE_FAILED -> ChipTone.ERROR.content
                    },
                    modifier = Modifier.weight(0.2f),
                )
            }
            row.detail?.let { detail ->
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}
