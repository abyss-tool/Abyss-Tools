package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessBackend
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.MatrixInput
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.ops.BackendOperationSpec
import com.abyss.tools.core.privilege.backend.ops.ChannelType
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend

/**
 * P11-B · 后端总览装配工厂（授权书第三步第 6 节：统一后端总览数据的纯函数面）。
 *
 * 职责：把六类后端的通道事实快照映射为五层 [BackendOverview]（S1~S3 通道
 * 事实 / S4 身份事实 / S5 操作事实）——**零推断**：每层只转发后端自身的
 * 只读事实；「具体操作真实可用」只信 S5（六轴矩阵判定），任何单层不越级。
 *
 * 消费面：`:app` PrivilegeCenterController（I-12：feature 零直连后端——
 * feature 只见值类型镜像）。
 */
object BackendOverviewFactory {

    // ── S1~S3 通道事实映射（逐后端类型——快照即事实，零推断）────────────────

    /** root-su：S1 = su 二进制存在；S2 = 探测可用（可调用）；S3 = 不适用（su 授权属 S4 执行时弹窗）。 */
    fun rootSuFacts(suPath: String?, probeUsable: Boolean): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = if (suPath != null) LayerFact.yes("su 位于 $suPath") else LayerFact.no("未找到 su 二进制"),
        s2Readiness = if (probeUsable) LayerFact.yes("su 可调用（探测通过）") else LayerFact.no("su 探测不可用"),
        s3Authorization = LayerFact.unknown("su 授权在执行时经管理器弹窗完成（无独立授权态可查）"),
    )

    /** shizuku-shell：S1 = 管理器已装；S2 = binder 在线；S3 = 本 App 已授权。 */
    fun shellFacts(s: ShellProviderBackend.ShellChannelSnapshot): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = if (s.managerInstalled) LayerFact.yes("已装 Shizuku 兼容管理器") else LayerFact.no("未检测到已装管理器"),
        s2Readiness = if (s.binderAlive) LayerFact.yes("binder 在线（服务端激活）") else LayerFact.no("binder 不在线（服务端未启动）"),
        s3Authorization = if (s.authorized) LayerFact.yes("本 App 已授权") else LayerFact.no("未授权本应用"),
    )

    /** dhizuku：S1 = DO 在位 ∧ 提供端已装；S2 = init 可连；S3 = 委托已授。 */
    fun dhizukuFacts(s: DhizukuBackend.DhizukuChannelSnapshot): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = if (s.deviceOwnerInPlace && s.providerInstalled) {
            LayerFact.yes("DO 在位 ∧ Dhizuku 提供端已装")
        } else {
            LayerFact.no(
                listOf("DO 在位" to s.deviceOwnerInPlace, "提供端已装" to s.providerInstalled)
                    .filter { !it.second }.joinToString("、") { it.first } + " 未满足",
            )
        },
        s2Readiness = if (s.initConnected) LayerFact.yes("Dhizuku init 可连") else LayerFact.no("init 不可连（提供端未激活 / 不可达）"),
        s3Authorization = if (s.permissionGranted) LayerFact.yes("已委托本应用") else LayerFact.no("未委托本应用"),
    )

    /** device-admin：S1 = 管理组件随 App 在位；S2 = 不适用（进程内系统调用无独立通道）；S3 = 用户激活。 */
    fun devAdminFacts(s: DeviceAdminBackend.DeviceAdminSnapshot): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = LayerFact.yes("管理员组件随 App 安装在位（manifest 静态注册）"),
        s2Readiness = LayerFact.unknown("无独立通道（DevicePolicyManager 进程内系统调用）"),
        s3Authorization = if (s.adminActive) LayerFact.yes("用户已激活（isAdminActive 系统真值）") else LayerFact.no("未激活"),
    )

    /** nexus-daemon：S1 = 启动通道存在（su 定位成功——启动通道事实）；S2 = binder 在线；S3 = 激活就绪。 */
    fun daemonFacts(s: NexusDaemonBackend.NexusDaemonSnapshot): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = if (s.startableChannelPresent) {
            LayerFact.yes("启动通道存在（Root / 无线调试 / 电脑 ADB 任一可用）")
        } else {
            LayerFact.no("启动通道不存在（无 Root、未配对无线调试、无电脑 ADB）")
        },
        s2Readiness = if (s.binderAlive) LayerFact.yes("daemon binder 在线") else LayerFact.no("daemon 未连接"),
        s3Authorization = if (s.activatedReady) LayerFact.yes("daemon 激活就绪（Ready ∧ 自报能力非空）") else LayerFact.no("daemon 未激活（登记存在 / 未激活两态的「未激活」侧）"),
    )

    /** adb-wireless-local：S1 = 已有配对密钥；S2 = 已连接；S3 = 断言缓存（ADR-025 真实实现）。 */
    fun wirelessFacts(s: AdbWirelessBackend.WirelessChannelSnapshot): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = if (s.pairedKeyPresent) LayerFact.yes("已有配对密钥") else LayerFact.no("尚未配对（需六位配对码）"),
        s2Readiness = if (s.connected) LayerFact.yes("已连接 ${s.endpoint ?: ""}".trim()) else LayerFact.no("未连接（需无线调试连接地址）"),
        s3Authorization = if (s.connected) LayerFact.yes("通道可用（shell 域，身份以 id 读回为准）") else LayerFact.no("通道未就绪"),
    )

    /** 占位 / 研究登记：三层事实全部不可判定（零可执行——如实，不猜）。 */
    fun placeholderFacts(note: String): ChannelLayerFacts = ChannelLayerFacts(
        s1Presence = LayerFact.unknown(note),
        s2Readiness = LayerFact.unknown(note),
        s3Authorization = LayerFact.unknown(note),
    )

    // ── S4 身份事实映射 ────────────────────────────────────────────────────

    /** root-su：S4 = 最近断言等级（进程生命周期内存态——重启清零，D2-3）。 */
    fun rootSuS4(lastAsserted: PrivilegeElevation?): LayerFact = when (lastAsserted) {
        null -> LayerFact.no("未断言（尚未执行身份验证——重启后亦清零）")
        else -> LayerFact.yes("最近断言：${lastAsserted.label}（进程生命周期内有效）")
    }

    /** shizuku-shell：S4 = 断言缓存（backend.asserted——通道事实翻转即失效）。 */
    fun shellS4(asserted: PrivilegeElevation?): LayerFact = when (asserted) {
        null -> LayerFact.no("未断言（P11-B 未接线断言执行入口——如实）")
        else -> LayerFact.yes("断言缓存：${asserted.label}")
    }

    /** dhizuku / device-admin：断言 = 委托链 / 激活真值（无进程身份——恒 NORMAL_APP）。 */
    fun policyS4(crossCheckPassed: Boolean, note: String): LayerFact =
        if (crossCheckPassed) LayerFact.yes("断言通过：$note（身份恒 NORMAL_APP——策略无进程身份）")
        else LayerFact.no("断言未通过：$note")

    /** adb-wireless-local：S4 = 经无线通道 `id` 读回的断言缓存（未断言如实标注）。 */
    fun wirelessS4(asserted: PrivilegeElevation?): LayerFact = when (asserted) {
        null -> LayerFact.no("未断言（尚未经无线通道读回身份——断开后亦清零）")
        else -> LayerFact.yes("读回断言：${asserted.label}（经无线调试通道 id 读回）")
    }

    /** nexus-daemon：S4 = 经归墟执行通道 `id` 读回的断言缓存（ADR-025 授权闭环；未断言如实标注）。 */
    fun daemonS4(asserted: PrivilegeElevation?): LayerFact = when (asserted) {
        null -> LayerFact.no("未断言（尚未经归墟执行通道读回身份——停用或断线后亦清零）")
        else -> LayerFact.yes("读回断言：${asserted.label}（经归墟执行通道 id 读回）")
    }

    // ── S5 操作事实（六轴矩阵逐操作——唯一可信的「该操作可用」来源）──────────

    /** 目录全集逐操作判定（矩阵 evaluate → 展示行）。 */
    fun s5Rows(
        backend: PrivilegeBackend,
        catalog: OperationCatalog,
        input: MatrixInput,
    ): List<OpReadiness> = catalog.all().map { op ->
        val verdict = BackendCapabilityMatrix.evaluate(backend, op, input)
        OpReadiness(
            operationId = op.operationId,
            state = verdict.state,
            note = verdict.axes.firstOrNull { !it.passed }?.reason
                ?: "六轴全过（S4 已断言 ∧ 前置齐备）",
        )
    }

    /**
     * root-su 现役声明面（装配如实传入——白名单轴输入）。
     *
     * P11-D（F-4 NOTE-4 目录化合流）：声明面**由目录派生**（channelType == ROOT_SU
     * 的全部条目），不再硬编码——`identity-probe` 与 `nexus-daemon-start` 均经
     * 现役引擎路径执行，S5 逐操作行（目录驱动）与矩阵文档行自此合流。
     * 单源纪律：引擎可执行集合（`RootOperation` 白名单）≡ 目录 ROOT_SU 条目；
     * `OperationCatalogTest.rootSuCatalogEntriesMirrorEngineWhitelist` 断言两侧一致。
     */
    fun rootSuDeclaredOperations(catalog: OperationCatalog): Set<String> =
        catalog.all().filter { it.channelType == ChannelType.ROOT_SU }.map { it.operationId }.toSet()

    /** 单操作 S5 判定便捷（矩阵直查——测试与总览共用同一判定面）。 */
    fun s5Of(
        backend: PrivilegeBackend,
        op: BackendOperationSpec,
        input: MatrixInput,
    ): OpReadiness {
        val verdict = BackendCapabilityMatrix.evaluate(backend, op, input)
        return OpReadiness(
            operationId = op.operationId,
            state = verdict.state,
            note = verdict.axes.firstOrNull { !it.passed }?.reason ?: "六轴全过",
        )
    }

    /** 研究占位 S5（零可执行——目录操作恒不可用，如实）。 */
    fun placeholderS5Rows(catalog: OperationCatalog): List<OpReadiness> =
        catalog.all().map { OpReadiness(it.operationId, BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, "研究占位零可执行（四关未过）") }

    /** adb 占位诚实标注（OPEN-2 未立项）。 */
    const val ADB_HONESTY_NOTE: String = "无线调试通道已接线（配对 / 连接 / id 读回断言）；工具命令经归墟常驻服务执行，本后端不是命令执行面"

    /** nexus-daemon 诚实标注（ADR-025：授权闭环已接线——激活 → id 读回断言 → AUTHORIZED；操作执行面仍冻结）。 */
    const val DAEMON_HONESTY_NOTE: String = "授权闭环已接线（激活 → id 读回断言 → AUTHORIZED，支持停用并撤销）；操作执行面按目录冻结未实现（P11-D）"
}
