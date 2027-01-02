package com.abyss.tools.feature.disguise

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/**
 * 机型档案区（N-SBX-001 页面重排）：厂商过滤 + 26 款预置 chips + 自定义三件。
 * 选择结果同时服务下面两层 —— 系统层拿它当设备名缺省值，应用层拿它生成
 * Build 字段表。本区只负责「选哪个档案」，不声称任何生效。
 */
@Composable
internal fun ModelProfileSection(
    vendorFilter: Vendor?,
    onVendorFilter: (Vendor?) -> Unit,
    selectedProfileId: String?,
    onSelectProfile: (String?) -> Unit,
    customModel: String,
    onCustomModel: (String) -> Unit,
    customBrand: String,
    onCustomBrand: (String) -> Unit,
    customFingerprint: String,
    onCustomFingerprint: (String) -> Unit,
) {
    val visibleProfiles = remember(vendorFilter) {
        vendorFilter?.let { f -> DeviceProfiles.presets.filter { it.vendor == f } }
            ?: DeviceProfiles.presets
    }
    SectionCard {
        SectionTitle("机型档案（${DeviceProfiles.presets.size} 款）")
        Spacer(Modifier.size(8.dp))
        // 厂商过滤
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(1 + Vendor.entries.size) { index ->
                if (index == 0) {
                    SelectableChip(
                        text = "全部",
                        selected = vendorFilter == null,
                        onClick = { onVendorFilter(null) },
                    )
                } else {
                    val vendor = Vendor.entries[index - 1]
                    SelectableChip(
                        text = vendor.label,
                        selected = vendorFilter == vendor,
                        onClick = { onVendorFilter(vendor) },
                    )
                }
            }
        }
        Spacer(Modifier.size(10.dp))
        visibleProfiles.chunked(3).forEach { rowProfiles ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 3.dp),
            ) {
                rowProfiles.forEach { profile ->
                    SelectableChip(
                        text = profile.name,
                        selected = selectedProfileId == profile.id,
                        onClick = {
                            onSelectProfile(if (selectedProfileId == profile.id) null else profile.id)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                // 补位（chunked 尾行不满 3 个时对齐）
                repeat(3 - rowProfiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = "自定义档案（不选预置时生效）：",
            style = MaterialTheme.typography.labelLarge,
            // N-UI-002 FR-003：分区标签显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(6.dp))
        AbyssOutlinedTextField(
            value = customModel,
            onValueChange = onCustomModel,
            label = { Text("自定义型号（如 Pixel 10 Pro）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(6.dp))
        AbyssOutlinedTextField(
            value = customBrand,
            onValueChange = onCustomBrand,
            label = { Text("自定义品牌（如 google）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(6.dp))
        AbyssOutlinedTextField(
            value = customFingerprint,
            onValueChange = onCustomFingerprint,
            label = { Text("自定义构建指纹 FINGERPRINT") },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 机型伪装页各分区的统一卡片容器（与本模块其它页同款圆角 + 半透明 surfaceVariant）。 */
@Composable
internal fun SectionCard(content: @Composable () -> Unit) {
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

/** 卡片内小标题（显式取色 —— 本页 Text 一律不依赖 LocalContentColor 缺省值）。 */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        // N-UI-002 FR-003：分区标题显式取色（onSurface）
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}
