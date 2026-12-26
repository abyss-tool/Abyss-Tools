package com.abyss.tools.feature.disguise

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import java.util.Locale

/**
 * 伪装功能页共享弹层（功能页改版）：
 *
 *  - [ModelPickerSheet] 机型档案库选择弹层（搜索 + 厂商过滤 + 全量列表）；
 *  - [CustomProfileSheet] 自定义机型档案弹层（型号 / 品牌 / 指纹三件）；
 *  - [CityPickerSheet] 定位伪装常用城市选择弹层（搜索 + 收藏夹分组）。
 *
 * 弹层统一走 designsystem 的 HudModalBottomSheet（HUD 档自动换装，默认档
 * 原生 M3 ModalBottomSheet），替代旧版页内 chip 网格 ——「选择」类交互收进
 * 弹层，「配置」留在页面。城市清单（[cityPresets]）由本文件持有，定位页
 * 与弹层共用同一事实源。
 */

/** 定位伪装常用城市预设（名称 + 坐标；弹层与页面共用）。 */
internal data class CityPreset(val name: String, val lat: Double, val lng: Double)

internal val cityPresets = listOf(
    CityPreset("北京", 39.9042, 116.4074),
    CityPreset("上海", 31.2304, 121.4737),
    CityPreset("广州", 23.1291, 113.2644),
    CityPreset("深圳", 22.5431, 114.0579),
    CityPreset("杭州", 30.2741, 120.1551),
    CityPreset("成都", 30.5728, 104.0668),
    CityPreset("重庆", 29.5630, 106.5516),
    CityPreset("武汉", 30.5928, 114.3055),
    CityPreset("西安", 34.3416, 108.9398),
    CityPreset("南京", 32.0603, 118.7969),
    CityPreset("香港", 22.3193, 114.1694),
    CityPreset("台北", 25.0330, 121.5654),
    CityPreset("拉萨", 29.6520, 91.1721),
    CityPreset("乌鲁木齐", 43.8256, 87.6168),
    CityPreset("哈尔滨", 45.8038, 126.5349),
    CityPreset("纽约", 40.7128, -74.0060),
    CityPreset("旧金山", 37.7749, -122.4194),
    CityPreset("东京", 35.6762, 139.6503),
    CityPreset("首尔", 37.5665, 126.9780),
    CityPreset("新加坡", 1.3521, 103.8198),
    CityPreset("悉尼", -33.8688, 151.2093),
    CityPreset("伦敦", 51.5074, -0.1278),
    CityPreset("巴黎", 48.8566, 2.3522),
    CityPreset("柏林", 52.5200, 13.4050),
    CityPreset("莫斯科", 55.7558, 37.6173),
    CityPreset("迪拜", 25.2048, 55.2708),
)

/**
 * 机型档案库弹层：搜索框（名称 / 型号 / 品牌模糊匹配）+ 厂商过滤 chips +
 * 26 款档案列表（行卡：机型名 + 型号 + 指纹摘要），选中即回调并关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelPickerSheet(
    selectedProfileId: String?,
    onPick: (ModelProfile) -> Unit,
    onOpenCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var vendorFilter by remember { mutableStateOf<Vendor?>(null) }

    val visible = remember(query, vendorFilter) {
        DeviceProfiles.presets.filter { profile ->
            (vendorFilter == null || profile.vendor == vendorFilter) &&
                (query.isBlank() || profile.run {
                    name.contains(query, true) ||
                        model.contains(query, true) ||
                        brand.contains(query, true)
                })
        }
    }

    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "选择机型",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "档案库 ${DeviceProfiles.presets.size} 款 · 选中后可再调伪装程度",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))

            // 搜索框（名称 / 型号 / 品牌模糊匹配）
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("搜索机型 / 型号 / 品牌") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(10.dp))

            // 厂商过滤
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SelectableChip(
                        text = "全部",
                        selected = vendorFilter == null,
                        onClick = { vendorFilter = null },
                    )
                }
                items(Vendor.entries) { vendor ->
                    SelectableChip(
                        text = vendor.label,
                        selected = vendorFilter == vendor,
                        onClick = { vendorFilter = vendor },
                    )
                }
            }
            Spacer(Modifier.size(10.dp))

            // 档案列表（弹层内独立滚动）
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visible, key = { it.id }) { profile ->
                    val selected = selectedProfileId == profile.id
                    PickerRow(
                        title = profile.name,
                        subtitle = "型号 ${profile.model} · ${profile.vendor.label}",
                        detail = profile.fingerprint,
                        selected = selected,
                        onClick = { onPick(profile) },
                    )
                }
                if (visible.isEmpty()) {
                    item {
                        Text(
                            text = "无匹配档案（可改用自定义档案）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.size(12.dp))

            // 自定义档案入口（预置库覆盖不到的机型）
            OutlinedButton(onClick = onOpenCustom, modifier = Modifier.fillMaxWidth()) {
                Text("没有想要的机型？自定义档案")
            }
        }
    }
}

/** 自定义机型档案弹层：型号 / 品牌 / 指纹三件（保存即生效为当前档案）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomProfileSheet(
    model: String,
    brand: String,
    fingerprint: String,
    onSave: (model: String, brand: String, fingerprint: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var modelInput by remember { mutableStateOf(model) }
    var brandInput by remember { mutableStateOf(brand) }
    var fingerprintInput by remember { mutableStateOf(fingerprint) }

    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "自定义档案",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "不选预置档案时生效（指纹格式 brand/product/device:release/id/…）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = modelInput,
                onValueChange = { modelInput = it },
                label = { Text("自定义型号（如 Pixel 10 Pro）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = brandInput,
                onValueChange = { brandInput = it },
                label = { Text("自定义品牌（如 google）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = fingerprintInput,
                onValueChange = { fingerprintInput = it },
                label = { Text("自定义构建指纹 FINGERPRINT") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onSave(modelInput, brandInput, fingerprintInput) },
                enabled = modelInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存自定义档案") }
        }
    }
}

/**
 * 定位伪装城市选择弹层：搜索 + 国内 / 海外分组 + 收藏夹分组置顶。
 * 选中回调城市（坐标 + 名称），由页面落盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CityPickerSheet(
    savedSpots: List<SavedSpot>,
    onPick: (name: String, lat: Double, lng: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matched = remember(query) {
        if (query.isBlank()) cityPresets else cityPresets.filter {
            it.name.contains(query, true)
        }
    }
    val domestic = matched.filter { it.lat in 3.0..54.0 && it.lng in 73.0..135.0 }
    val overseas = matched.filter { it !in domestic }

    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "选择位置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("搜索城市名") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (savedSpots.isNotEmpty()) {
                    item(key = "fav-header") {
                        PickerGroupLabel("坐标收藏夹")
                    }
                    items(savedSpots, key = { "fav-${it.name}" }) { spot ->
                        PickerRow(
                            title = spot.name,
                            subtitle = "收藏点位",
                            detail = String.format(Locale.US, "%.6f, %.6f", spot.lat, spot.lng),
                            selected = false,
                            onClick = { onPick(spot.name, spot.lat, spot.lng) },
                        )
                    }
                }
                if (domestic.isNotEmpty()) {
                    item(key = "domestic-header") {
                        PickerGroupLabel("常用城市 · 国内")
                    }
                    items(domestic, key = { it.name }) { city ->
                        PickerRow(
                            title = city.name,
                            subtitle = "国内城市",
                            detail = String.format(Locale.US, "%.4f, %.4f", city.lat, city.lng),
                            selected = false,
                            onClick = { onPick(city.name, city.lat, city.lng) },
                        )
                    }
                }
                if (overseas.isNotEmpty()) {
                    item(key = "overseas-header") {
                        PickerGroupLabel("常用城市 · 海外")
                    }
                    items(overseas, key = { it.name }) { city ->
                        PickerRow(
                            title = city.name,
                            subtitle = "海外城市",
                            detail = String.format(Locale.US, "%.4f, %.4f", city.lat, city.lng),
                            selected = false,
                            onClick = { onPick(city.name, city.lat, city.lng) },
                        )
                    }
                }
                if (matched.isEmpty() && savedSpots.isEmpty()) {
                    item {
                        Text(
                            text = "无匹配城市（可直接手输坐标）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 弹层分组标签（收藏夹 / 国内 / 海外）。 */
@Composable
private fun PickerGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** 弹层列表行：标题 + 副题 + 摘要 + 选中态标记（● / ○ 形状 + 文案双通道）。 */
@Composable
private fun PickerRow(
    title: String,
    subtitle: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (selected) 1f else 0.92f)
            .clip(MaterialTheme.shapes.medium)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                },
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (selected) "● " else "○ ",
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.semantics {
                    contentDescription = if (selected) "已选中" else "未选中"
                },
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
