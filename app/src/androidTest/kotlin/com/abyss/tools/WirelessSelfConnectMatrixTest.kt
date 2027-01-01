package com.abyss.tools

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.abyss.tools.backend.WirelessKeyStoreAssembly
import com.abyss.tools.core.shell.wireless.AdbKeyManager
import com.abyss.tools.core.shell.wireless.WirelessAdb
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.regex.Pattern
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DL-029 工作包 B · **Android 11–16 模拟器矩阵 · 无线调试本机自连全链往返**。
 *
 * 这是 C3 残留条件 ②（「模拟器本机自连往返」CI 自动化）的载体：在**真实 adbd**上执行
 * 真实协议——keystore 不可导出密钥（DL-029 工作包 A）→ SPAKE2 配对（真实六位码）→
 * TLS 连接 → `id` 读回断言（与 LADB 同构的本机自连形态）。
 *
 * **覆盖场景（B2 十项中的可自动化子集）**：① 正常配对 ② 正常连接 ③ 错误配对码
 * ④/⑤ 未授权连接与认证失败 ⑥ 断线（无线调试关闭）⑦ 重连（重开 + 端口变化观察）
 * ⑧ 撤销配对 ⑩ 能力边界（uid=2000 ≠ 0）。⑨ 凭据失效并入 ⑧（keystore 条目删除）。
 * **不在本测范围（如实登记于矩阵报告）**：mDNS 自动发现（仅证据性观察，不门禁——
 * 模拟器虚拟网络组播可靠性不足以作为协议判据）；设备重启链路（作业内双阶段重启编排
 * 未先行验证——登记理由，后续矩阵批迭代）。
 *
 * **观测与使能层设计（第三轮矩阵取证后的重做——全部为基建事实，非协议问题）**：
 *  - **观测**：`service.adb.tls.port` 属 `adbd_prop` SELinux 上下文，shell 域读取被
 *    硬拒（六腿 logcat avc denied 实证）——一切端口/状态观测改为无线调试页 UI 文本
 *    解析（地址行 IP:Port 即连接地址，仅开启时出现）；
 *  - **导航**：`android.settings.WIRELESS_DEBUGGING_SETTINGS` 动作在 Settings 清单中
 *    不存在（API 30 清单逐行核实）；开发者选项 activity manifest 默认
 *    `enabled="false"`（仅「7 次点版本号」旅程会 component-enable，settings 直写不
 *    翻转）→ setUp `pm enable` 组件后走开发者选项深链 + 列表导航；
 *  - **使能**：`adb_wifi_enabled` 直写是官方信号（how_adbd_starts.md；12+ 直接置
 *    property），但 secure 镜像经 AdbDebuggingManager **网络信任闸门**（未连 WiFi
 *    静默回写 0；未信任网络弹「允许在此网络进行无线调试？」对话框并同样回写 0 等
 *    用户允许）→ 直写后必有「真实用户旅程兜底」：拨开关 + 点允许对话框。
 *
 * **证据纪律**：每步 Log.i 进 logcat artifact；UI 自动化失败（[UI] 前缀）与协议断言失败
 * （[PROTO] 前缀）分别记录（B3：基础设施问题与代码问题分开）；配对码只记「已使用」不记值。
 * **口径**：模拟器通过 = 「该 API 版本 AOSP 镜像上协议与 keystore 链路成立」，≠ 真机通过；
 * 模拟器 keystore 为软件 KeyMint，**不是硬件安全模块验证**。
 */
@RunWith(AndroidJUnit4::class)
class WirelessSelfConnectMatrixTest {

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private val device: UiDevice get() = UiDevice.getInstance(instrumentation)

    private lateinit var wireless: WirelessAdb

    @Before
    fun setUp() {
        // 真机守卫（DeviceOwnerPathTest 同款纪律）：本用例销毁并重建本机无线配对状态——
        // 在真机上执行会破坏用户真实配对，必须跳过；真机的配对/连接行为见真机台账
        // M7-T1～T-9（恒 UNTESTED，DL-029 执行包）。
        assumeTrue(
            "本机自连矩阵仅在模拟器执行（当前设备非模拟器——跳过；真机行为见台账 M7-T1～T-9）",
            isEmulator(),
        )
        // 生产装配：真实迁移桥（AndroidKeyStore 安全存储 + 旧文件钥擦除路径）——
        // 全链走与用户完全相同的代码路径
        WirelessKeyStoreAssembly.store(context).delete() // 每轮从「未配对」身份开始
        wireless = WirelessAdb(AdbKeyManager(WirelessKeyStoreAssembly.store(context)))
        shellCommand("settings put global development_settings_enabled 1")
        // 开发者选项真身 activity 清单默认 enabled="false"（仅用户「7 次点版本号」旅程
        // 会翻转组件状态——API 30 Settings 清单实证；外部 settings 直写不翻转）。
        // shell 域持有 CHANGE_COMPONENT_ENABLED_STATE → pm enable 使深链解析到真身。
        // 尽力而为路径（主路径 = CI 预置步）：executeShellCommand 经 Runtime.exec
        // **不经 shell**（UiAutomationConnection 源码实证）——不加引号（引号会成
        // 组件名字面量，r5 实证）；$ 原样透传给 pm 恰为合法组件名。两轮矩阵实证
        // 此路径输出为空且组件未启用，故仅作诊断不依赖。
        val pmOut = shellCommand("pm enable com.android.settings/com.android.settings.Settings\$DevelopmentSettingsDashboardActivity")
        log("[UI] pm enable 开发者选项组件：${pmOut.trim()}")
        shellCommand("input keyevent KEYCODE_HOME")
    }

    @After
    fun tearDown() {
        // 复审 P3-3（卫生项）：收尾把无线调试恢复关闭态，减少对同腿后续用例的状态外溢；
        // 恢复失败不构成用例失败（测试判定已完成）——吞掉并如实记日志
        runCatching { shellCommand("settings put global adb_wifi_enabled 0") }
            .onFailure { log("[UI] 收尾关闭无线调试失败（不影响判定）：${it.message}") }
    }

    /**
     * 模拟器判定：DeviceOwnerPathTest 完整同源判据。首版矩阵只查指纹/型号，六个 API
     * 版本腿全部被误判为真机而 SKIP（新版模拟器镜像 FINGERPRINT/MODEL 均不含 generic/
     * Emulator 字样）——PRODUCT/HARDWARE 三条件是同一批镜像上 DeviceOwnerPathTest 能
     * 正确识别的关键，缺一不可。
     */
    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.PRODUCT.contains("sdk_gphone") || Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu")

    @Test
    fun wirelessSelfConnectFullLifecycleOnThisApiLevel() {
        // ── 场景②前置：打开无线调试（设置直写 + 用户旅程兜底），地址行即观测判据 ──
        assertTrue("[UI] 无线调试应可开启", setWirelessDebugging(enabled = true))
        val connectAddress = readConnectAddress() ?: error("[UI] 无线调试主界面应显示连接地址")

        // ── 场景④⑤：未配对（keystore 无钥）直连 → 认证失败（设备只认已配对公钥）──
        // 注：首次取钥遵循 AdbKeyManager.current() 设计（load()?:createNew()）——本阶段
        // 已在本地建身份钥（设备侧未配对不阻止本地建钥）；「未配对」语义由设备侧拒绝承担。
        // 平台事实分账（r13 logcat：`adbd_tls_verify_cert: auth not required`）：CI 所用
        // google_apis 镜像 adbd 不强制鉴权（ro.adb.secure=0）——设备侧拒绝在这类镜像上
        // 不可验证，按 DL-029 纪律如实记 N/A（不伪造通过；拒绝语义由本地假服务端测试
        // untrustedClientCertificateIsRejectedOnConnectionChannel 覆盖，真机项恒 UNTESTED）。
        val unpaired = wireless.shell(connectAddress.first, connectAddress.second, ID)
        if (unpaired is WirelessAdb.Outcome.Failed) {
            log("场景④⑤ 未授权连接被拒 ✓：${unpaired.reason}")
        } else {
            val posture = wireless.shell(connectAddress.first, connectAddress.second, "getprop ro.adb.secure")
            check(posture is WirelessAdb.Outcome.Shell && posture.stdout.trim() == "0") {
                "[PROTO] 未配对连接竟成功且镜像声称强制鉴权（posture=$posture）——须人工排查（测试隔离失效或设备侧语义异常）"
            }
            log("场景④ 模拟器平台限制：镜像 adbd 不强制鉴权（ro.adb.secure=0）——设备侧拒绝在本腿不可验证，如实记 N/A（非通过）；场景⑤连接功能性继续验证")
        }
        val identityAtFirstUse = WirelessKeyStoreAssembly.store(context).load()?.publicKeyString
            ?: error("[PROTO] 首次使用后本地应已建钥（current() 设计语义）")

        // ── 打开配对弹窗 → 读真实六位码与配对地址 ──
        val pairingInfo = openPairingDialogAndRead() ?: error("[UI] 配对弹窗应显示配对码与地址")

        // ── 场景③：先故意输错码（弹窗内码不变——服务端按同一码继续）──
        val wrong = wireless.pair(pairingInfo.first, pairingInfo.second, wrongCodeOf(pairingInfo.third))
        assertTrue("[PROTO] 错误配对码必须失败（实际 $wrong）", wrong is WirelessAdb.Outcome.Failed)
        log("场景③ 错误配对码被拒 ✓：${(wrong as WirelessAdb.Outcome.Failed).reason}")
        // 不变式修正：密钥在首次使用即建（设计语义）——配对失败须钉死的正确不变式是
        // 「失败不轮换/不重建身份」（用户可用同一身份重试），而非「无钥」
        assertEquals(
            "[PROTO] 配对失败不得轮换或重建密钥（身份须稳定，失败后同一身份可重试）",
            identityAtFirstUse,
            WirelessKeyStoreAssembly.store(context).load()?.publicKeyString,
        )

        // ── 场景①：真实六位码配对（keystore 密钥 → SPAKE2 → PeerInfo → 设备 GUID）──
        val paired = wireless.pair(pairingInfo.first, pairingInfo.second, pairingInfo.third)
        assertTrue("[PROTO] 正确配对码应配对成功（实际 $paired）", paired is WirelessAdb.Outcome.Paired)
        val guid = (paired as WirelessAdb.Outcome.Paired).deviceGuidHex
        if (guid == null) error("[PROTO] 配对结果应含设备配对标识")
        if (WirelessKeyStoreAssembly.store(context).load() == null) error("[PROTO] 配对成功后 keystore 应有条目")
        log("场景① 配对成功 ✓（设备配对标识已回显）")

        // （证据性观察，不门禁）配对弹窗开着时 mDNS 配对服务可发现性——逐版本记录进 logcat
        observeMdnsPairingService()

        // ── 场景②⑩：连接通道 → id 读回 = shell 域 uid 2000（恒非 root）──
        val connectPort = currentConnectPort()
        assertTrue("[UI] 应能从无线调试界面取得连接端口", connectPort > 0)
        log("[PROTO] 连接目标：${connectAddress.first}:$connectPort（与 adbd 侧 adbwifi 端口对账用）")
        val idResult = wireless.shell(connectAddress.first, connectPort, ID)
        assertTrue("[PROTO] 配对后连接应成功（实际 $idResult）", idResult is WirelessAdb.Outcome.Shell)
        idResult as WirelessAdb.Outcome.Shell
        assertEquals("[PROTO] id 读回应退出码 0", 0, idResult.exitCode)
        assertTrue("[PROTO] 身份应为 shell 域 uid=2000（能力边界：恒非 root）", idResult.stdout.contains("uid=2000"))
        assertTrue("[PROTO] id 读回不得为 root（uid=0 即严重越界）", !idResult.stdout.contains("uid=0("))
        log("场景②⑩ 连接 + id 断言 ✓：${idResult.stdout.trim()}")

        // ── 场景⑥：关闭无线调试（系统侧）→ 命令必须失败（断线 fail-closed）──
        // 门禁信号 = 连接层（版本无关）。r14 六腿取证：设置直写后 adbd 侧 `adb wifi
        // stopped` 同帧生效（x33 logcat），但设置界面地址行仅 API 30 关闭后消失、
        // 31+ 呈现不同/滞后——UI 观察跨版本脆弱，降级为证据注释；门禁即场景⑥设计
        // 验证点本身（关闭后命令必须失败）。轮询覆盖框架侧异步关闭窗口。
        shellCommand("settings put global adb_wifi_enabled 0")
        var disconnected: WirelessAdb.Outcome? = null
        assertTrue(
            "[PROTO] 无线调试关闭后命令必须失败（实际 $disconnected）",
            waitFor(15_000) {
                disconnected = wireless.shell(connectAddress.first, connectPort, ID)
                disconnected is WirelessAdb.Outcome.Failed
            },
        )
        log("场景⑥ 断线（无线调试关闭）✓：${(disconnected as WirelessAdb.Outcome.Failed).reason}")

        // ── 场景⑦：重开无线调试 → 端口变化观察（源码级预期：临时端口）→ 新端口重连 ──
        assertTrue("[UI] 无线调试应可重开", setWirelessDebugging(enabled = true))
        val newPort = currentConnectPort()
        assertTrue("[UI] 重开后应取得新连接端口", newPort > 0)
        log("端口随机化观察：旧 $connectPort → 新 $newPort（变化=${connectPort != newPort}）")
        val reconnected = wireless.shell(connectAddress.first, newPort, ID)
        assertTrue("[PROTO] 重连应成功（实际 $reconnected）", reconnected is WirelessAdb.Outcome.Shell)
        assertTrue("[PROTO] 重连后 id 仍为 shell 域", (reconnected as WirelessAdb.Outcome.Shell).stdout.contains("uid=2000"))
        log("场景⑦ 重连 ✓")

        // ── 场景⑧⑨：撤销配对（删 keystore 条目）→ 旧钥不得可用；须重新配对 ──
        // 平台事实分账同场景④：auth 不强制的镜像上撤销后旧钥仍可连（设备侧白名单不生效），
        // 如实记 N/A；本地撤销语义由 deleteClearsEntryAndRegenerationCreatesNewIdentity +
        // 未授权拒绝假服务端测试覆盖，真机项恒 UNTESTED。
        WirelessKeyStoreAssembly.store(context).delete()
        assertEquals("[PROTO] 撤销后 keystore 应无钥", null, WirelessKeyStoreAssembly.store(context).load())
        val revoked = wireless.shell(connectAddress.first, newPort, ID)
        if (revoked is WirelessAdb.Outcome.Failed) {
            log("场景⑧⑨ 撤销配对闭环 ✓：${revoked.reason}")
        } else {
            val posture = wireless.shell(connectAddress.first, newPort, "getprop ro.adb.secure")
            check(posture is WirelessAdb.Outcome.Shell && posture.stdout.trim() == "0") {
                "[PROTO] 撤销后旧钥竟可用且镜像声称强制鉴权（posture=$posture）——须人工排查（撤销语义或设备侧异常）"
            }
            log("场景⑧ 设备侧撤销拒绝在本腿不可验证（镜像 auth 不强制）——如实记 N/A（非通过）；重新配对路径继续验证")
        }

        // ── 重新配对（新码）→ 恢复连接（用户重新授权路径）──
        val rePairInfo = openPairingDialogAndRead() ?: error("[UI] 重新打开配对弹窗应可读码（撤销后重配对路径）")
        val rePaired = wireless.pair(rePairInfo.first, rePairInfo.second, rePairInfo.third)
        assertTrue("[PROTO] 重新配对应成功（实际 $rePaired）", rePaired is WirelessAdb.Outcome.Paired)
        val finalPort = currentConnectPort()
        assertTrue("[UI] 重配对后应取得连接端口（实际 port=$finalPort）", finalPort > 0)
        val finalId = wireless.shell(rePairInfo.first, finalPort, ID)
        assertTrue("[PROTO] 重配对后连接应恢复（实际 $finalId）", finalId is WirelessAdb.Outcome.Shell)
        assertTrue("[PROTO] 重配对后身份仍为 shell 域", (finalId as WirelessAdb.Outcome.Shell).stdout.contains("uid=2000"))
        log("场景⑧ 重新配对 → 恢复 ✓（全链完成）")
    }

    // ── 使能/关闭与观测（第三轮矩阵重做：观测一律 UI 文本解析）────────────────

    /**
     * 开/关无线调试。**开** = 官方设置信号（AdbSettingsObserver → AdbService；12+ 直接置
     * `persist.adb.tls_server.enable`）+ 真实用户旅程兜底（secure 镜像网络信任闸门：
     * 未信任网络弹「允许在此网络进行无线调试？」并回写设置等用户允许）。**关** = 设置
     * 直写（AdbService 关闭分支无 secure 闸门，全版本生效）。判据 = 无线调试界面地址行。
     */
    private fun setWirelessDebugging(enabled: Boolean): Boolean {
        shellCommand("settings put global adb_wifi_enabled ${if (enabled) "1" else "0"}")
        if (enabled) {
            // r4 实证：secure 网络信任对话框由设置直写**异步**触发（约 1～2s 后弹出），模态
            // 遮挡一切导航目标——必须先消化对话框再导航，否则入口搜索必然落空
            digestNetworkConsentDialogs()
        }
        if (!openWirelessDebuggingScreen()) return false
        if (!enabled) {
            return waitFor(15_000) { wirelessAddressOnScreen() == null }
        }
        if (waitForValue(10_000) { wirelessAddressOnScreen() } != null) return true
        log("[UI] 设置直写未生效（secure 网络信任闸门或旧版组件未接链），走用户旅程兜底")
        if (!uiJourneyEnable()) return false
        return openWirelessDebuggingScreen() && waitForValue(20_000) { wirelessAddressOnScreen() } != null
    }

    /** 真实用户旅程：处理网络确认对话框 → 拨无线调试开关（子页主开关或列表行内开关）。 */
    private fun uiJourneyEnable(): Boolean = try {
        handleNetworkConsentDialog()
        openWirelessDebuggingScreen()
        if (wirelessAddressOnScreen() != null) return true
        tryToggleWirelessDebuggingSwitch()
        Thread.sleep(600)
        handleNetworkConsentDialog()
        Thread.sleep(400)
        true
    } catch (t: Throwable) {
        log("[UI] 用户旅程兜底失败：${t.message}")
        dumpUiHierarchy("ui-journey-enable-failed")
        false
    }

    /**
     * secure 镜像网络信任闸门的确认对话框（「允许在此网络进行无线调试？」）。
     * 点「始终允许」优先（信任该网络后，场景⑦ 重开不再弹窗）。
     */
    private fun handleNetworkConsentDialog() {
        // 理由：对话框可能不出现（已信任网络 / 非 secure 构建使能不走闸门）——找不到即 no-op，
        // 多策略点击彼此独立，任何单项失败都不应中断旅程
        runCatching {
            // 「Always allow」是复选框而非按钮（SystemUI WifiDebuggingActivity 源码：
            // always_use_checkbox → android:id/alwaysUse）——先拨勾选（信任该网络，
            // 场景⑦ 重开不再弹窗），再按积极键。r5 实证：按文本找「Always allow」
            // 会命中复选框且 ?.click() 短路跳过真正的 Allow 键 → 对话框 onDestroy
            // 自动 deny → 无线调试静默关闭。
            if (consentDialogPresent()) {
                if (device.findObject(By.res("android", "alwaysUse"))?.isChecked != true) {
                    device.findObject(By.res("android", "alwaysUse"))?.click()
                }
                // AlertDialog 契约：BUTTON_POSITIVE → android:id/button1
                device.findObject(By.res("android", "button1"))?.click()
                    ?: device.findObject(By.text("Allow"))?.click()
                    ?: device.findObject(By.text("允许"))?.click()
            }
        }
    }

    /** 网络信任确认对话框在场判定（标题匹配——r4 dump 实证标题文本）。 */
    private fun consentDialogPresent(): Boolean =
        device.findObject(By.textContains("Allow wireless debugging")) != null ||
            device.findObject(By.textContains("在此网络进行无线调试")) != null

    /** 设置直写后异步弹出的确认对话框轮询消化（出现即点允许；窗口内无对话框即自然通过）。 */
    private fun digestNetworkConsentDialogs() {
        repeat(4) {
            handleNetworkConsentDialog()
            Thread.sleep(700)
        }
    }

    /**
     * 拨无线调试开关：33+ 子页形态恰好一个主开关；API 30 对话框形态无开关——回开发者
     * 选项列表找「Wireless debugging」行内开关（行内作用域搜索，避免误触 USB 调试等他行）。
     */
    private fun tryToggleWirelessDebuggingSwitch(): Boolean {
        if (onWirelessDebuggingScreen()) {
            val mainSwitch = device.findObject(By.res("com.android.settings", "switch_widget"))
                ?: device.findObject(By.clazz("android.widget.Switch"))
            if (mainSwitch != null) {
                if (!mainSwitch.isChecked) mainSwitch.click() else log("[UI] 主开关已处于开态")
                return true
            }
        }
        // API 30 形态：开发者选项列表的行内开关
        openDevOptions()
        val entry = findWirelessDebuggingEntry() ?: return false
        val rowSwitch = entry.parent?.findObject(By.clazz("android.widget.Switch")) ?: return false
        if (!rowSwitch.isChecked) rowSwitch.click() else log("[UI] 行内开关已处于开态")
        return true
    }

    // ── 导航（WIRELESS_DEBUGGING_SETTINGS 深链不存在——清单实证；组件 pm enable）──

    /** 打开无线调试界面（API 30 = 全屏对话框形态；33+ = 子页形态；文本判据两者通吃）。 */
    private fun openWirelessDebuggingScreen(): Boolean {
        if (onWirelessDebuggingScreen()) return true
        // 导航分流（r16/r17 双向取证收敛）：
        //  - 开发者选项已启用（本测试前置已走过 7 击旅程；重配对/⑦ 重开等后续调用）→
        //    直接 am start 开发者选项从列表取入口（r16 实证：About 旅程在配对弹窗结算的
        //    深回退栈窗口内不可靠）；
        //  - 尚未启用（首次调用）→ **必须** About 7 击旅程先行——r17 三腿实证：对禁用组件
        //    am start 开发者选项瞬失（落启动器）且会把禁用占位 Activity 留在任务栈，后续
        //    同 intent 被 Settings 任务重定向到陈旧占位页（31/35/36 dump 全证）。
        // 判据 = development_settings_enabled（shell 可读；读取失败按未启用处理 = 老路径）。
        val devEnabled = shellCommand("settings get global development_settings_enabled").trim() == "1"
        if (!devEnabled) {
            if (!ensureDeveloperOptionsViaBuildNumber()) return false
        }
        openDevOptions()
        var entry = findWirelessDebuggingEntry()
        if (entry == null && devEnabled) {
            // 兜底：设置声称已启用但列表无入口（异常态）——重走 About 旅程
            if (!ensureDeveloperOptionsViaBuildNumber()) return false
            openDevOptions()
            entry = findWirelessDebuggingEntry()
        }
        var attempts = 0
        while (entry == null && attempts < 12) {
            handleNetworkConsentDialog() // 防御：确认对话框可能遮挡入口（r4 实证）
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 40)
            Thread.sleep(400)
            entry = findWirelessDebuggingEntry()
            attempts++
        }
        if (entry == null) {
            dumpUiHierarchy("wireless-entry-missing")
            log("[UI] 开发者选项中未找到「Wireless debugging」条目")
            return false
        }
        entry.click()
        // r18 三腿实证：入口点击后子页渲染偶发 >1.2s（r14 同代码通过 = 纯时序 flake）——
        // 固定睡 + 单查改为轮询；超时后再找一次入口补击（防节点失效静默无效点击）。
        if (!waitFor(8_000) { onWirelessDebuggingScreen() }) {
            findWirelessDebuggingEntry()?.click()
            if (!waitFor(8_000) { onWirelessDebuggingScreen() }) {
                dumpUiHierarchy("wireless-screen-not-opened")
                return false
            }
        }
        return true
    }

    /**
     * 真实用户旅程启用开发者选项：About 页点「版本号」7 次（r4～r6 三轮矩阵实证的唯一
     * 合法路径——shell 两条 pm enable 路线分别死于「不经 shell 的 Runtime.exec」与
     * user 构建的 SecurityException）。由 Settings 应用自身完成 component-enable；
     * 已启用状态下重复点击为 no-op（多击无害）。锁屏确认仅真机 PIN 场景，模拟器无。
     */
    private fun ensureDeveloperOptionsViaBuildNumber(): Boolean = try {
        shellCommand("am start -a android.settings.DEVICE_INFO_SETTINGS")
        Thread.sleep(1_500)
        var buildNumber = findBuildNumberEntry()
        var scrolls = 0
        while (buildNumber == null && scrolls < 8) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 40)
            Thread.sleep(300)
            buildNumber = findBuildNumberEntry()
            scrolls++
        }
        if (buildNumber == null) {
            dumpUiHierarchy("build-number-missing")
            log("[UI] About 页未找到「Build number」条目")
            return false
        }
        repeat(7) {
            // 点击后节点可能失效（toast/滚动），逐击重取；找不到即提前收手由后续断言兜底
            runCatching { buildNumber.click() }.onFailure { buildNumber = findBuildNumberEntry() ?: return@repeat }
            Thread.sleep(300)
            buildNumber = findBuildNumberEntry() ?: return@repeat
        }
        Thread.sleep(800)
        true
    } catch (t: Throwable) {
        log("[UI] 版本号旅程失败：${t.message}")
        dumpUiHierarchy("build-number-journey-failed")
        false
    }

    private fun findBuildNumberEntry() =
        device.findObject(By.textContains("Build number"))
            ?: device.findObject(By.descContains("Build number"))
            ?: device.findObject(By.textContains("版本号"))

    /** 开发者选项深链（组件启用经 ensureDeveloperOptionsViaBuildNumber 旅程完成）。 */
    private fun openDevOptions() {
        shellCommand("am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
        Thread.sleep(1_500)
    }

    /** 无线调试界面判据：配对入口文本（两种形态都在本界面；开发者选项列表不含它）。 */
    private fun onWirelessDebuggingScreen(): Boolean = findPairingEntry() != null

    private fun findWirelessDebuggingEntry() =
        device.findObject(By.textContains("Wireless debugging"))
            ?: device.findObject(By.textContains("无线调试"))

    private fun findPairingEntry() =
        device.findObject(By.textContains("Pair device with pairing code"))
            ?: device.findObject(By.textContains("使用配对码配对设备"))

    // ── 观测层：无线调试界面地址行（对 shell 域唯一可见的端口观测面）────────────

    /** 连接地址：无线调试界面地址行 IP:Port（仅开启时出现）。 */
    private fun readConnectAddress(): Pair<String, Int>? {
        if (!openWirelessDebuggingScreen()) return null
        return waitForValue(10_000) { wirelessAddressOnScreen() }
    }

    private fun currentConnectPort(): Int {
        // r7 六腿实证：配对成功后配对码弹窗仍在前台，其标题命中在屏判据 → 地址行读到的是
        // **配对端口**——含 6 位码文本即在配对弹窗，先 BACK 退出再取连接地址。
        // r15/r16 实证：配对成功后的 UI 结算窗口内，屏幕可能停在任意中间态（弹窗残留 /
        // 无线调试子页被连带弹掉 / 落在开发者选项列表——r16 x33 dump 逐字可见）——单次
        // 「导航 + 读取」任一步落空即 0。复合探测整体轮询：每轮 = 退弹窗 → 已在页直读 →
        // 导航重试（导航内部先从当前列表直接找入口，About 旅程仅兜底）。
        val address = waitForValue(15_000) {
            when {
                uiTexts().any { it.matches(Regex("\\d{6}")) } -> {
                    shellCommand("input keyevent KEYCODE_BACK")
                    Thread.sleep(600)
                    null
                }
                onWirelessDebuggingScreen() -> wirelessAddressOnScreen()
                else -> {
                    openWirelessDebuggingScreen()
                    null
                }
            }
        }
        return address?.second ?: 0
    }

    private fun wirelessAddressOnScreen(): Pair<String, Int>? = firstAddressIn(uiTexts())

    /** 配对弹窗：打开 + 读取（层级 dump 解析——版本无关；返回 (host, pairingPort, code)）。 */
    private fun openPairingDialogAndRead(): Triple<String, Int, String>? {
        if (!openWirelessDebuggingScreen()) return null
        var entry = findPairingEntry()
        if (entry == null) {
            repeat(4) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 40)
                Thread.sleep(300)
            }
            entry = findPairingEntry()
        }
        if (entry == null) {
            dumpUiHierarchy("pairing-entry-missing")
            log("[UI] 未找到「使用配对码配对设备」入口")
            return null
        }
        entry.click()
        Thread.sleep(1_200)
        val info = waitForValue(15_000) { readPairingInfoFromScreen() }
        if (info == null) dumpUiHierarchy("pairing-dialog-unreadable")
        return info
    }

    private fun readPairingInfoFromScreen(): Triple<String, Int, String>? {
        val texts = uiTexts()
        val address = firstAddressIn(texts) ?: return null
        val code = texts.firstNotNullOfOrNull { text ->
            Pattern.compile("\\b(\\d{6})\\b").matcher(text).takeIf { it.find() }?.group(1)
        } ?: return null
        return Triple(address.first, address.second, code)
    }

    private fun firstAddressIn(texts: List<String>): Pair<String, Int>? {
        val addressPattern = Pattern.compile("(\\d{1,3}(?:\\.\\d{1,3}){3}):(\\d{1,5})")
        for (text in texts) {
            val matcher = addressPattern.matcher(text)
            if (matcher.find()) return matcher.group(1) to matcher.group(2).toInt()
        }
        return null
    }

    // ── 工具 ────────────────────────────────────────────────────────────

    private fun wrongCodeOf(code: String): String =
        (((code[0] - '0' + 1) % 10)).toString() + code.substring(1) // 首位 +1：必然与真码不同

    private fun shellCommand(command: String): String = try {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    } catch (t: Throwable) {
        log("[UI] shell 命令失败（$command）：${t.message}")
        ""
    }

    private fun uiTexts(): List<String> = try {
        val output = ByteArrayOutputStream()
        device.dumpWindowHierarchy(output) // uiautomator 2.3.0 API：直接输出到流
        val xml = output.toString("UTF-8")
        val texts = mutableListOf<String>()
        val matcher = Pattern.compile("(?:text|content-desc)=\"([^\"]+)\"").matcher(xml)
        while (matcher.find()) texts.add(matcher.group(1))
        texts
    } catch (t: Throwable) {
        log("[UI] 层级 dump 失败：${t.message}")
        emptyList()
    }

    private fun dumpUiHierarchy(tag: String) {
        try {
            val output = ByteArrayOutputStream()
            device.dumpWindowHierarchy(output)
            log("[UI] 层级证据（$tag）：\n${output.toString("UTF-8").take(12000)}")
        } catch (t: Throwable) {
            log("[UI] 层级证据采集失败（$tag）：${t.message}")
        }
    }

    /** 证据性观察（不门禁）：配对弹窗开启期间 mDNS `_adb-tls-pairing._tcp` 可发现性——逐版本记录。 */
    private fun observeMdnsPairingService() {
        try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val discovery = NsdDiscovery()
            nsd.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery)
            Thread.sleep(8_000)
            // 理由：观察收尾的清理失败不影响判据（发现与否已记录）——吞掉并如实记日志
            runCatching { nsd.stopServiceDiscovery(discovery) }
                .onFailure { log("mDNS 停止发现失败（不影响判据）：${it.message}") }
            log("mDNS 观察（不门禁，逐版本记录）：pairing 服务可发现=${discovery.found}")
        } catch (t: Throwable) {
            log("mDNS 观察异常（不门禁）：${t.message}")
        }
    }

    private class NsdDiscovery : NsdManager.DiscoveryListener {
        var found = false

        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            found = true
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(500)
        }
        return false
    }

    /** 轮询取值：非空即返回；超时返回 null（地址行/配对弹窗内容轮询用）。 */
    private fun <T> waitForValue(timeoutMs: Long, probe: () -> T?): T? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            probe()?.let { return it }
            Thread.sleep(500)
        }
        return null
    }

    private fun log(message: String) {
        android.util.Log.i(TAG, message)
    }

    companion object {
        private const val TAG: String = "WirelessSelfConnect"
        private const val ID: String = "id"

        // Locale 钉英文：CI 模拟器镜像默认 en-US，文本匹配不受宿主环境影响
        init {
            Locale.setDefault(Locale.US)
        }
    }
}
