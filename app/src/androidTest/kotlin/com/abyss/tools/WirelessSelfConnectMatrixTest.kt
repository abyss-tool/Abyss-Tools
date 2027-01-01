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
        shellCommand("input keyevent KEYCODE_HOME")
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
        // ── 场景②前置：打开无线调试（设置直写优先，UI 开关兜底）──
        assertTrue("[UI] 无线调试应可开启", enableWirelessDebugging())
        val connectAddress = readConnectAddress() ?: error("[UI] 无线调试主界面应显示连接地址")

        // ── 场景④⑤：未配对（keystore 无钥）直连 → 认证失败（设备只认已配对公钥）──
        // 注：首次取钥遵循 AdbKeyManager.current() 设计（load()?:createNew()）——本阶段
        // 已在本地建身份钥（设备侧未配对不阻止本地建钥）；「未配对」语义由设备侧拒绝承担
        val unpaired = wireless.shell(connectAddress.first, connectAddress.second, ID)
        assertTrue("[PROTO] 未配对连接必须失败（实际 $unpaired）", unpaired is WirelessAdb.Outcome.Failed)
        log("场景④⑤ 未授权连接被拒 ✓：${(unpaired as WirelessAdb.Outcome.Failed).reason}")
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
        assertTrue("[UI] 应能取得无线调试连接端口（service.adb.tls.port）", connectPort > 0)
        val idResult = wireless.shell(connectAddress.first, connectPort, ID)
        assertTrue("[PROTO] 配对后连接应成功（实际 $idResult）", idResult is WirelessAdb.Outcome.Shell)
        idResult as WirelessAdb.Outcome.Shell
        assertEquals("[PROTO] id 读回应退出码 0", 0, idResult.exitCode)
        assertTrue("[PROTO] 身份应为 shell 域 uid=2000（能力边界：恒非 root）", idResult.stdout.contains("uid=2000"))
        assertTrue("[PROTO] id 读回不得为 root（uid=0 即严重越界）", !idResult.stdout.contains("uid=0("))
        log("场景②⑩ 连接 + id 断言 ✓：${idResult.stdout.trim()}")

        // ── 场景⑥：关闭无线调试（系统侧）→ 命令必须失败（断线 fail-closed）──
        setWirelessDebugging(false)
        val disconnected = wireless.shell(connectAddress.first, connectPort, ID)
        assertTrue("[PROTO] 无线调试关闭后命令必须失败（实际 $disconnected）", disconnected is WirelessAdb.Outcome.Failed)
        log("场景⑥ 断线（无线调试关闭）✓：${(disconnected as WirelessAdb.Outcome.Failed).reason}")

        // ── 场景⑦：重开无线调试 → 端口变化观察（源码级预期：临时端口）→ 新端口重连 ──
        setWirelessDebugging(true)
        val newPort = currentConnectPort()
        assertTrue("[UI] 重开后应取得新连接端口", newPort > 0)
        log("端口随机化观察：旧 $connectPort → 新 $newPort（变化=${connectPort != newPort}）")
        val reconnected = wireless.shell(connectAddress.first, newPort, ID)
        assertTrue("[PROTO] 重连应成功（实际 $reconnected）", reconnected is WirelessAdb.Outcome.Shell)
        assertTrue("[PROTO] 重连后 id 仍为 shell 域", (reconnected as WirelessAdb.Outcome.Shell).stdout.contains("uid=2000"))
        log("场景⑦ 重连 ✓")

        // ── 场景⑧⑨：撤销配对（删 keystore 条目）→ 旧钥不得可用；须重新配对 ──
        WirelessKeyStoreAssembly.store(context).delete()
        assertEquals("[PROTO] 撤销后 keystore 应无钥", null, WirelessKeyStoreAssembly.store(context).load())
        val revoked = wireless.shell(connectAddress.first, newPort, ID)
        assertTrue("[PROTO] 撤销配对后旧钥不得可用（实际 $revoked）", revoked is WirelessAdb.Outcome.Failed)
        log("场景⑧⑨ 撤销配对闭环 ✓：${(revoked as WirelessAdb.Outcome.Failed).reason}")

        // ── 重新配对（新码）→ 恢复连接（用户重新授权路径）──
        val rePairInfo = openPairingDialogAndRead() ?: error("[UI] 重新打开配对弹窗应可读码（撤销后重配对路径）")
        val rePaired = wireless.pair(rePairInfo.first, rePairInfo.second, rePairInfo.third)
        assertTrue("[PROTO] 重新配对应成功（实际 $rePaired）", rePaired is WirelessAdb.Outcome.Paired)
        val finalId = wireless.shell(rePairInfo.first, currentConnectPort(), ID)
        assertTrue("[PROTO] 重配对后连接应恢复（实际 $finalId）", finalId is WirelessAdb.Outcome.Shell)
        assertTrue("[PROTO] 重配对后身份仍为 shell 域", (finalId as WirelessAdb.Outcome.Shell).stdout.contains("uid=2000"))
        log("场景⑧ 重新配对 → 恢复 ✓（全链完成）")
    }

    // ── 无线调试开关与端口（UiAutomation = shell uid 能力）────────────────

    /** 开无线调试：设置直写优先（快且无对话框），以 `service.adb.tls.port` 出现为生效判据；失败走 UI 兜底。 */
    private fun enableWirelessDebugging(): Boolean {
        shellCommand("settings put global adb_wifi_enabled 1")
        if (waitFor(15_000) { isWirelessUp() }) return true
        log("[UI] 设置直写未生效，走 UI 开关兜底")
        return setWirelessDebuggingViaUi(true)
    }

    /** 开/关无线调试：生效判据 = `service.adb.tls.port` 出现/消失。 */
    private fun setWirelessDebugging(enabled: Boolean): Boolean {
        shellCommand("settings put global adb_wifi_enabled ${if (enabled) "1" else "0"}")
        if (waitFor(15_000) { isWirelessUp() == enabled }) return true
        log("[UI] 设置直写未生效，走 UI 开关兜底（enabled=$enabled）")
        return setWirelessDebuggingViaUi(enabled)
    }

    private fun isWirelessUp(): Boolean = currentConnectPort() > 0

    private fun currentConnectPort(): Int =
        shellCommand("getprop service.adb.tls.port").trim().toIntOrNull() ?: 0

    /** UI 兜底：进无线调试页拨动开关（含首开「允许在当前网络」确认框处理）。 */
    private fun setWirelessDebuggingViaUi(enabled: Boolean): Boolean = try {
        openWirelessDebuggingSettings()
        val switch = device.findObject(By.res("com.android.settings", "switch_widget"))
            ?: device.findObject(By.clazz("android.widget.Switch"))
        if (switch != null && switch.isChecked != enabled) {
            switch.click()
            Thread.sleep(600)
            // 首开确认框：「允许在当前网络无线调试」→ 允许 / 始终允许
            runCatching {
                device.findObject(By.text("Allow"))?.click()
                device.findObject(By.text("Always allow"))?.click()
            }
            Thread.sleep(800)
        }
        waitFor(15_000) { isWirelessUp() == enabled }
    } catch (t: Throwable) {
        log("[UI] UI 开关兜底失败：${t.message}")
        dumpUiHierarchy("wireless-toggle-failed")
        false
    }

    /** 无线调试设置页：深链优先，逐版本回退到开发者选项内滚动导航。 */
    private fun openWirelessDebuggingSettings() {
        shellCommand("am start -a android.settings.WIRELESS_DEBUGGING_SETTINGS")
        Thread.sleep(1_500)
        if (onWirelessDebuggingScreen()) return
        log("[UI] 深链未命中该版本，回退开发者选项导航")
        shellCommand("am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
        Thread.sleep(1_500)
        if (!onWirelessDebuggingScreen()) {
            var entry = findWirelessDebuggingEntry()
            var attempts = 0
            while (entry == null && attempts < 10) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 40)
                Thread.sleep(400)
                entry = findWirelessDebuggingEntry()
                attempts++
            }
            entry?.click()
            Thread.sleep(1_200)
        }
    }

    private fun onWirelessDebuggingScreen(): Boolean =
        uiTexts().any { it.contains("Wireless debugging") || it.contains("无线调试") }

    private fun findWirelessDebuggingEntry() =
        device.findObject(By.textContains("Wireless debugging"))
            ?: device.findObject(By.textContains("无线调试"))

    /** 无线调试主界面连接地址（IP:Port 展示项；端口以 getprop 为权威、IP 取展示值）。 */
    private fun readConnectAddress(): Pair<String, Int>? {
        openWirelessDebuggingSettings()
        Thread.sleep(800)
        val address = firstAddressIn(uiTexts())
        if (address != null) return address
        // 回退：IP 从接口读（模拟器 wlan0/eth0 形态随版本），端口走系统属性
        val ip = shellCommand("ip -4 addr show wlan0").split("inet ").getOrNull(1)?.substringBefore("/")?.trim()
            ?: shellCommand("ip -4 addr show eth0").split("inet ").getOrNull(1)?.substringBefore("/")?.trim()
        return if (ip != null && ip.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))) ip to currentConnectPort() else null
    }

    // ── 配对弹窗：打开 + 读取（层级 dump 解析——版本无关）─────────────────

    /** 返回 (host, pairingPort, code)。 */
    private fun openPairingDialogAndRead(): Triple<String, Int, String>? {
        openWirelessDebuggingSettings()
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

    private fun findPairingEntry() =
        device.findObject(By.textContains("Pair device with pairing code"))
            ?: device.findObject(By.textContains("使用配对码配对设备"))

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
            log("[UI] 层级证据（$tag）：\n${output.toString("UTF-8").take(4000)}")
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

    /** 轮询取值：非空即返回；超时返回 null（配对弹窗内容轮询用）。 */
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
