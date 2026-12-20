package com.abyss.tools.feature.dashboard

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.update.HttpTransport
import com.abyss.tools.core.update.UpdateManager
import java.io.File
import java.io.IOException
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 仪表盘首屏组合冒烟：星月夜视觉卡（含真实 drawable 解码）与权限指示灯条四态。
 * 守护「首帧组合异常 → 开机闪退」类回归；不替代真机 GPU 渲染验收。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DashboardHeroSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    private object NoopTransport : HttpTransport {
        override fun get(url: String): String = throw IOException("smoke test transport")
        override fun download(
            url: String,
            dest: File,
            onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
        ) {
            throw IOException("smoke test transport")
        }
    }

    private fun updateManager() = UpdateManager(
        transport = NoopTransport,
        versionJsonUrl = "https://example.invalid/version.json",
        cacheDir = File("/tmp"),
    )

    private val allGrants = setOf(
        Capability.SHIZUKU_SHELL,
        Capability.ACCESSIBILITY,
        Capability.DEVICE_ADMIN_ACTIVE,
        Capability.INSTALL_UNKNOWN,
        Capability.OVERLAY,
    )

    private enum class ThemeCase {
        DEFAULT, MONO, HUD, STOMPBOX, TUFT, POSY, EMBER, IVORY, TIDE_LAMP, CANDY_WHEEL,
    }

    private fun render(
        snapshot: PrivilegeSnapshot,
        expectedPulse: String,
        theme: ThemeCase = ThemeCase.DEFAULT,
    ) {
        // 权限指示灯条在 GRANTED 态带无限呼吸动画：关闭自动推进，手动推进若干帧，
        // 避免 waitForIdle 等待无限动画。
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AbyssTheme(
                darkTheme = true,
                mono = theme == ThemeCase.MONO,
                cyberpunk = theme == ThemeCase.HUD,
                stompbox = theme == ThemeCase.STOMPBOX,
                tuft = theme == ThemeCase.TUFT,
                posy = theme == ThemeCase.POSY,
                ember = theme == ThemeCase.EMBER,
                ivory = theme == ThemeCase.IVORY,
                tideLamp = theme == ThemeCase.TIDE_LAMP,
                candyWheel = theme == ThemeCase.CANDY_WHEEL,
            ) {
                DashboardScreen(
                    backdrop = null,
                    updateManager = updateManager(),
                    onOpenTool = {},
                    bottomClearance = 0.dp,
                    quickToolIds = emptyList(),
                    onQuickToolsChange = {},
                    autoCheckUpdates = false,
                    shizukuUi = ShizukuUi.Authorized,
                    installPermGranted = true,
                    snapshot = snapshot,
                )
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("星月夜").assertExists()
        compose.onNodeWithContentDescription("权限状态：$expectedPulse").assertExists()
    }

    @Test
    fun `granted state renders hero and green pulse bar`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常")
    }

    @Test
    fun `limited state renders yellow pulse bar`() {
        render(
            PrivilegeSnapshot(capabilities = setOf(Capability.SHIZUKU_SHELL), probedAtEpochMs = 1L),
            "权限受限",
        )
    }

    @Test
    fun `missing state renders red pulse bar`() {
        render(PrivilegeSnapshot(probedAtEpochMs = 1L), "权限缺失")
    }

    @Test
    fun `unprobed state renders gray pulse bar`() {
        render(PrivilegeSnapshot(), "未激活")
    }

    @Test
    fun `mono theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.MONO)
    }

    @Test
    fun `hud theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.HUD)
    }

    @Test
    fun `stompbox theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.STOMPBOX)
    }

    @Test
    fun `tuft theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.TUFT)
    }

    @Test
    fun `posy theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.POSY)
    }

    @Test
    fun `ember theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.EMBER)
    }

    @Test
    fun `ivory theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.IVORY)
    }

    @Test
    fun `tidelamp theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.TIDE_LAMP)
    }

    @Test
    fun `candywheel theme renders hero`() {
        render(PrivilegeSnapshot(capabilities = allGrants, probedAtEpochMs = 1L), "权限正常", ThemeCase.CANDY_WHEEL)
    }
}
