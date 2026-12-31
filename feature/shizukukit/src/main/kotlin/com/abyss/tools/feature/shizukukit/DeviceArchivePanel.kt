package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.device.archive.DeviceArchiveRecord
import com.abyss.tools.core.device.archive.StoreStatus
import com.abyss.tools.core.device.identification.EvidenceSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * P10 · 设备档案分区（DC-028 §2 / §7；N-DPR-001 0.7）：型号档案（稳定层）+ 最近一次观测摘要 + 存储状态。
 *
 * 展示纪律：每个稳定字段带证据来源标签（实测 / 声明 / 推断 / 未知）——不把声明值当硬件事实；
 * 验证级别只描述「被观测过几次」；权限环境观测只作说明，不写成任何授权事实；档案不参与放行判定。
 */
@Composable
fun DeviceArchiveCard(
    record: DeviceArchiveRecord?,
    status: StoreStatus,
    note: String?,
    archivable: Boolean = true,
) {
    val rows = remember(record) { record?.let(DeviceArchiveTexts::rows).orEmpty() }
    KitCard {
        KitCardTitle("设备档案（本机）")
        Spacer(Modifier.size(8.dp))
        if (record == null) {
            Text(
                text = DeviceArchiveTexts.emptyNote(archivable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val entry = record.entry
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LabeledStatusChip(
                    text = DeviceArchiveTexts.strengthLabel(entry.strength),
                    tone = if (entry.strength == com.abyss.tools.core.device.archive.IdentityStrength.FULL) ChipTone.OK else ChipTone.WARN,
                )
                LabeledStatusChip(
                    text = DeviceArchiveTexts.verificationLabel(entry.verification),
                    tone = if (entry.verification == com.abyss.tools.core.device.archive.VerificationLevel.REPEATED_OBSERVATION) ChipTone.OK else ChipTone.INFO,
                )
                LabeledStatusChip(
                    text = DeviceArchiveTexts.provenanceLabel(entry.provenance),
                    tone = ChipTone.NEUTRAL,
                )
            }
            Spacer(Modifier.size(6.dp))
            for (row in rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = row.value,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val source = row.source
                        if (source != null) {
                            Spacer(Modifier.width(4.dp))
                            LabeledStatusChip(
                                text = DeviceIdentityTexts.sourceLabel(source),
                                tone = when (source) {
                                    EvidenceSource.MEASURED -> ChipTone.OK
                                    EvidenceSource.DECLARED -> ChipTone.INFO
                                    EvidenceSource.INFERRED -> ChipTone.WARN
                                    EvidenceSource.UNKNOWN -> ChipTone.NEUTRAL
                                },
                            )
                        }
                    }
                }
            }
            if (entry.fieldConflicts.isNotEmpty()) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "字段冲突（已保留现值，仅更高可信读数可替换）：${entry.fieldConflicts.joinToString("；") { "${it.field}：${it.rejectedValue}" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val statusNote = DeviceArchiveTexts.statusNote(status, note, record != null)
        if (statusNote != null) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = statusNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 档案展示行（纯函数，可 JVM 单测）。 */
data class ArchiveRow(
    val label: String,
    val value: String,
    /** 该行所展示读数的证据来源；null = 档案元信息行（版本 / 时间），不显示来源标签。 */
    val source: EvidenceSource?,
)

object DeviceArchiveTexts {

    fun strengthLabel(strength: com.abyss.tools.core.device.archive.IdentityStrength): String = when (strength) {
        com.abyss.tools.core.device.archive.IdentityStrength.FULL -> "完整识别键"
        com.abyss.tools.core.device.archive.IdentityStrength.WEAK -> "弱识别键（SoC 未知）"
    }

    fun verificationLabel(level: com.abyss.tools.core.device.archive.VerificationLevel): String = when (level) {
        com.abyss.tools.core.device.archive.VerificationLevel.UNVERIFIED -> "未验证"
        com.abyss.tools.core.device.archive.VerificationLevel.SINGLE_OBSERVATION -> "单次观测"
        com.abyss.tools.core.device.archive.VerificationLevel.REPEATED_OBSERVATION -> "多次观测"
    }

    fun provenanceLabel(provenance: com.abyss.tools.core.device.archive.ArchiveProvenance): String = when (provenance) {
        com.abyss.tools.core.device.archive.ArchiveProvenance.LOCAL_OBSERVED -> "本机观测"
        com.abyss.tools.core.device.archive.ArchiveProvenance.EMULATOR_CI -> "CI 模拟器观测"
    }

    /** 存储状态提示：正常态只在尚无档案时显示说明；异常态直译注册表人话（含是否隔离成功），不自行补全。 */
    fun statusNote(status: StoreStatus, note: String?): String? = statusNote(status, note, hasRecord = false)

    fun statusNote(status: StoreStatus, note: String?, hasRecord: Boolean): String? = when (status) {
        StoreStatus.OK -> if (hasRecord) null else note
        StoreStatus.READ_FAILED -> "档案读取失败：本进程只读，重启应用后重试（${note ?: ""}）"
        StoreStatus.CORRUPT -> note?.let { "档案文件损坏：$it" } ?: "档案文件损坏，已以空库重建"
        StoreStatus.SCHEMA_TOO_NEW -> "档案由更高版本写入，当前版本只读（${note ?: ""}）"
    }

    /** 空态文案：可归档（探测后自动登记）与不可归档（读数不足）如实区分。 */
    fun emptyNote(archivable: Boolean): String =
        if (archivable) "尚无本机设备档案（探测后自动登记）" else "当前读数不足以归档（厂商 / 型号 / 设备代号缺失或尚未探测）"

    /** 识别结果非空且厂商 / 型号 / 代号齐全才可能归档（与注册表 IDENTITY_INCOMPLETE 口径一致）。 */
    fun isArchivable(profile: com.abyss.tools.core.device.model.DeviceProfile): Boolean =
        profile.identity != com.abyss.tools.core.device.identification.DeviceIdentity.EMPTY &&
            !profile.manufacturer.isNullOrBlank() && !profile.model.isNullOrBlank() && !profile.device.isNullOrBlank()

    fun formatTime(epochMs: Long): String =
        if (epochMs <= 0L) "—" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))

    private fun <T> value(r: com.abyss.tools.core.device.identification.FieldReading<T>, render: (T) -> String = { it.toString() }): String =
        r.value?.let(render) ?: "未知"

    /** 每行只展示一个读数（来源标签跟随该读数本身，不做跨来源合并）。 */
    fun rows(record: DeviceArchiveRecord): List<ArchiveRow> {
        val e = record.entry
        val latest = record.observations.firstOrNull()
        val rows = listOf(
            ArchiveRow("识别键", e.entryId, e.identityKey.source.takeIf { e.identityKey.isKnown } ?: EvidenceSource.INFERRED),
            ArchiveRow("厂商", value(e.manufacturer), e.manufacturer.source),
            ArchiveRow("品牌", value(e.brand), e.brand.source),
            ArchiveRow("型号", value(e.model), e.model.source),
            ArchiveRow("设备代号", value(e.device), e.device.source),
            ArchiveRow("SoC 家族", value(e.socFamily) { it.displayName }, e.socFamily.source),
            ArchiveRow("SoC 型号", value(e.socModel), e.socModel.source),
            ArchiveRow("CPU 架构", value(e.cpuArchitecture), e.cpuArchitecture.source),
            ArchiveRow("GPU 家族", value(e.gpuFamily) { it.displayName }, e.gpuFamily.source),
            ArchiveRow("GPU 渲染器", value(e.gpuRenderer), e.gpuRenderer.source),
            ArchiveRow("档案版本", "v${e.revision} · 观测 ${e.observationCount} 次", null),
            ArchiveRow("首末观测", "${formatTime(e.firstObservedAtEpochMs)} → ${formatTime(e.lastObservedAtEpochMs)}", null),
            ArchiveRow("Android 版本", latest?.let { value(it.androidBuild.release) } ?: "无", latest?.androidBuild?.release?.source),
            ArchiveRow("API 级别", latest?.let { o -> o.androidBuild.apiLevel.value?.let { "$it" } ?: "未知" } ?: "无", latest?.androidBuild?.apiLevel?.source),
            ArchiveRow(
                "模拟器线索",
                latest?.emulator?.let { r -> r.value?.let { if (it) "发现线索" else "未发现" } ?: "未知" } ?: "无",
                latest?.emulator?.source,
            ),
        )
        return rows
    }

}
