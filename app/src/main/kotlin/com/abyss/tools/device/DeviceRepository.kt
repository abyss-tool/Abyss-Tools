package com.abyss.tools.device

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.AdaptationRecordQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.DeviceProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * U8 · 设备读数单一事实源（N-DPR-001 FR-008，P3 装配批）。
 *
 * `StateFlow<DeviceProfile?>` 去重扇出（data class 同值不触发重组）；null = 尚未
 * 探测（fail-closed 空窗，UI 不得把不完整读数展示为「设备不支持」）。
 *
 * 刷新时机 = 特权通道可用性变化（[shellAvailability] collect）+ 用户手动刷新
 * （[refresh]；页面进入由宿主调用）。**不跨会话缓存**：每次刷新全量重探。
 *
 * 兼容性组合（N-DCP-001 §3.6 强制句②）：同仓库伴生 `compatibility` 流——UI 只读
 * 组合层输出，不得绕过直读裁决器。P3 运行时事实源为空注册表 / 空档案集 / 空执行
 * 记录库（P2-B / P5 / P4 落地前），组合结果如实 UNKNOWN(NO_PROFILE)——诚实态而非缺陷。
 */
class DeviceRepository(
    private val probe: DeviceProbe,
    private val shellAvailability: Flow<Boolean>,
    private val records: () -> List<CompatProfile> = { emptyList() },
    private val registry: AdapterRegistryQuery = AdapterRegistryQuery { false },
    private val history: AdaptationRecordQuery = AdaptationRecordQuery { _, _ -> false },
    private val dataSource: () -> DataSource = { DataSource.None },
    /** P10：设备档案仓库（null = 未装配——既有测试 / 调用方零改动）。每次成功探测后登记一条观测。 */
    private val archive: com.abyss.tools.core.device.archive.DeviceArchiveRegistry? = null,
) {
    private val _profile = MutableStateFlow<DeviceProfile?>(null)
    val profile: StateFlow<DeviceProfile?> = _profile.asStateFlow()

    private val _compatibility = MutableStateFlow<List<CompatVerdict>>(emptyList())
    val compatibility: StateFlow<List<CompatVerdict>> = _compatibility.asStateFlow()

    /** 探测协程域：SupervisorJob —— 单次探测失败不杀死域，后续 refresh 照常。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val lastShellAvailable = MutableStateFlow(false)

    init {
        // 归墟状态变化（特权通道可用性改变）→ 自动重探（FR-008）
        scope.launch {
            shellAvailability.collect { available ->
                if (available != lastShellAvailable.value) {
                    lastShellAvailable.value = available
                    refresh()
                }
            }
        }
    }

    /** 当前特权通道可用性（手动刷新入口沿用最近一次判定）。 */
    val shellAvailable: Boolean get() = lastShellAvailable.value

    /** P10：设备档案仓库（权限中心档案分区读取；null = 未装配）。 */
    val deviceArchive: com.abyss.tools.core.device.archive.DeviceArchiveRegistry? get() = archive

    /** 全量重探（手动 / 页面触发；探测在途时上一次结果照常展示）。 */
    fun refresh() {
        val available = lastShellAvailable.value
        scope.launch {
            // 理由（吞没注释）：探测整体失败收敛为「读数缺失」态 + 人话原因——绝不
            // 抛到 UI、也绝不保留伪装完整的历史读数充当本次结果
            val profile = runCatching { probe.probe(available) }.getOrElse { e ->
                DeviceProfile(
                    manufacturer = null, model = null, device = null, product = null, brand = null,
                    socManufacturer = null, socModel = null, abis = emptyList(), apiLevel = 0,
                    releaseVersion = null, fingerprint = null, kernelVersion = null,
                    securityPatch = null, selinux = com.abyss.tools.core.device.model.SelinuxState.UNKNOWN,
                    bootloaderLocked = null, probedAtEpochMs = 0L,
                    fieldNotes = mapOf("probe" to "探测失败：${e.message ?: e.javaClass.simpleName}"),
                )
            }
            _profile.value = profile
            _compatibility.value = CompatComposer.compose(
                profile,
                records(),
                dataSource(),
                registry,
                history,
            )
            // P10（DC-028 §7）：两路事实源扇出完成后再登记观测（登记含磁盘写入，不得拖慢读数 / 兼容性扇出）。
            // 探测失败收敛路径（identity 为空）由注册表按 IDENTITY_INCOMPLETE 拒收，不会把失败态写成档案。
            // 注册表契约不抛异常，此处兜底只为防御装配缺陷——档案登记失败绝不影响读数与兼容性扇出。
            archive?.let { reg ->
                runCatching { reg.recordObservation(profile) } // 理由：档案登记是旁路能力，任何意外都不得反噬设备读数事实源
                    .onFailure { e ->
                        com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
                            com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
                            subject = "device-archive",
                            message = "设备档案登记异常：${e.message ?: e.javaClass.simpleName}",
                        )
                    }
            }
        }
    }
}
