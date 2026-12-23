package com.abyss.tools.feature.clipboard

import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.shell.ClipboardChannelListener
import com.abyss.tools.core.shell.ClipboardChannelState
import com.abyss.tools.core.shell.ClipboardClipEvent
import com.abyss.tools.core.shell.ClipboardShellGateway
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * ClipboardHub 协调器契约（N-CLP-001）：前后台两路事件串行入史、开关启停通道、
 * 读档失败 fail-closed、落盘失败上屏。通道与偏好全部用假实现，虚拟时钟驱动。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClipboardHubTest {

    private companion object {
        const val EPOCH_BASE_MS = 1_769_558_400_000L
    }

    @get:Rule
    val folder = TemporaryFolder()

    private class FakePreference(initial: Boolean = false) : ClipboardCapturePreference {
        var stored = initial

        override val backgroundEnabled: Boolean get() = stored

        override fun setBackgroundEnabled(enabled: Boolean) {
            stored = enabled
        }
    }

    private class FakeChannel : ClipboardShellGateway {
        override val state = MutableStateFlow<ClipboardChannelState>(ClipboardChannelState.Idle)
        var listener: ClipboardChannelListener? = null
        var startCount = 0
        var stopCount = 0

        override fun start(listener: ClipboardChannelListener) {
            startCount++
            this.listener = listener
            state.value = ClipboardChannelState.Running(uid = 2000)
        }

        override fun stop() {
            stopCount++
            listener = null
            state.value = ClipboardChannelState.Idle
        }
    }

    /**
     * 在独立作用域里构造协调器：协调器内部有常驻的消费循环，不能挂在测试协程的
     * 子作用域上（否则 runTest 会等它结束），也不能挂在 backgroundScope 上
     * （advanceUntilIdle 不驱动只在后台排队的任务）。结束时在 finally 里取消。
     */
    private fun withHub(
        file: File = File(folder.root, "clipboard/history.json"),
        channel: FakeChannel = FakeChannel(),
        preference: ClipboardCapturePreference = FakePreference(),
        writeClipboard: (String) -> Unit = {},
        block: suspend TestScope.(hub: ClipboardHub, channel: FakeChannel) -> Unit,
    ) = runTest {
        val hubScope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        try {
            val hub = ClipboardHub(
                file = ClipboardHistoryFile(file),
                channel = channel,
                preference = preference,
                writeClipboard = writeClipboard,
                scope = hubScope,
                // 虚拟时间从 0 起步，这里平移到真实的纪元毫秒量级。
                clock = { EPOCH_BASE_MS + testScheduler.currentTime },
                ioDispatcher = StandardTestDispatcher(testScheduler),
            )
            block(hub, channel)
        } finally {
            hubScope.cancel()
        }
    }

    private fun FakeChannel.push(text: String, truncated: Boolean = false) {
        listener!!.onClip(ClipboardClipEvent(text = text, truncated = truncated, atEpochMs = 1L))
    }

    private fun items(hub: ClipboardHub): List<ClipboardItem> =
        (hub.history.value as UiState.Data).value

    @Test
    fun `记录后历史进入数据态并落盘`() = withHub { hub, _ ->
        assertEquals(UiState.Loading, hub.history.value)
        advanceUntilIdle()
        assertEquals(UiState.Data(emptyList<ClipboardItem>()), hub.history.value)

        hub.record("hello", truncated = false)
        hub.record("world", truncated = false)
        advanceUntilIdle()

        val stored = items(hub)
        assertEquals(setOf("hello", "world"), stored.map { it.text }.toSet())
        assertEquals(
            ClipboardHistoryStore.sorted(stored),
            ClipboardHistoryFile(File(folder.root, "clipboard/history.json")).load().getOrThrow(),
        )
        assertNull(hub.saveError.value)
    }

    @Test
    fun `前台与后台重复推送同一内容只保留一条`() = withHub(
        preference = FakePreference(initial = true),
    ) { hub, channel ->
        advanceUntilIdle()
        hub.record("a", truncated = false)
        channel.push("a")
        advanceUntilIdle()
        assertEquals(listOf("a"), items(hub).map { it.text })

        channel.push("b")
        channel.push("b")
        advanceUntilIdle()
        assertEquals(2, items(hub).size)
        assertEquals(1, items(hub).count { it.text == "b" })
    }

    @Test
    fun `后台事件按到达顺序入史`() = withHub(
        preference = FakePreference(initial = true),
    ) { hub, channel ->
        advanceUntilIdle()
        listOf("a", "b", "c").forEach { channel.push(it) }
        advanceUntilIdle()
        assertEquals(listOf("c", "b", "a"), ClipboardHistoryStore.sorted(items(hub)).map { it.text })
    }

    @Test
    fun `后台推送的截断标记随条目保留`() = withHub(
        preference = FakePreference(initial = true),
    ) { hub, channel ->
        advanceUntilIdle()
        channel.push("long", truncated = true)
        advanceUntilIdle()
        assertTrue(items(hub).single().truncated)
    }

    @Test
    fun `复制回剪贴板写入原文并把条目提前`(): TestResult {
        val written = mutableListOf<String>()
        return withHub(writeClipboard = { written += it }) { hub, _ ->
            advanceUntilIdle()
            hub.record("原文\n第二行", truncated = false)
            hub.record("b", truncated = false)
            advanceUntilIdle()
            val idA = items(hub).first { it.text.startsWith("原文") }.id

            assertTrue(hub.copyBack(idA))
            advanceUntilIdle()
            assertEquals(listOf("原文\n第二行"), written)
            assertEquals(
                listOf("原文\n第二行", "b"),
                ClipboardHistoryStore.sorted(items(hub)).map { it.text },
            )

            // 系统随后回调的同一内容不会产生重复条目
            hub.record("原文\n第二行", truncated = false)
            advanceUntilIdle()
            assertEquals(2, items(hub).size)

            assertFalse(hub.copyBack(Long.MIN_VALUE))
            assertEquals(1, written.size)
        }
    }

    @Test
    fun `写剪贴板失败时历史保持原样`() = withHub(
        writeClipboard = { throw SecurityException("denied") },
    ) { hub, _ ->
        advanceUntilIdle()
        hub.record("a", truncated = false)
        hub.record("b", truncated = false)
        advanceUntilIdle()
        val before = hub.history.value

        val idA = items(hub).first { it.text == "a" }.id
        val failure = runCatching { hub.copyBack(idA) }.exceptionOrNull()
        assertTrue(failure is SecurityException)
        assertEquals(before, hub.history.value)
    }

    @Test
    fun `后台记录开关持久化并启停通道`(): TestResult {
        val preference = FakePreference()
        return withHub(preference = preference) { hub, channel ->
            advanceUntilIdle()
            assertFalse(hub.backgroundEnabled.value)
            assertEquals(0, channel.startCount)

            hub.setBackgroundEnabled(true)
            assertTrue(preference.stored)
            assertTrue(hub.backgroundEnabled.value)
            assertEquals(1, channel.startCount)

            // 重复设置同一值不反复拉起通道
            hub.setBackgroundEnabled(true)
            assertEquals(1, channel.startCount)

            hub.setBackgroundEnabled(false)
            assertFalse(preference.stored)
            assertFalse(hub.backgroundEnabled.value)
            assertEquals(1, channel.stopCount)
        }
    }

    @Test
    fun `开关已开时构造即启动后台通道`() = withHub(
        preference = FakePreference(initial = true),
    ) { _, channel ->
        assertEquals(1, channel.startCount)
    }

    @Test
    fun `Shizuku 状态变化时仅在开关打开时重试后台通道`() = withHub { hub, channel ->
        advanceUntilIdle()
        hub.refreshBackgroundCapture()
        assertEquals(0, channel.startCount)

        hub.setBackgroundEnabled(true)
        hub.refreshBackgroundCapture()
        assertEquals(2, channel.startCount)
    }

    @Test
    fun `读档失败时拒绝记录并保留原文件，清空后自愈`(): TestResult {
        val target = File(folder.root, "clipboard/history.json")
        target.parentFile!!.mkdirs()
        target.writeText("{broken")
        return withHub(file = target) { hub, _ ->
            advanceUntilIdle()
            assertTrue(hub.history.value is UiState.Error)

            hub.record("a", truncated = false)
            advanceUntilIdle()
            assertTrue(hub.history.value is UiState.Error)
            assertEquals("{broken", target.readText())

            hub.clear()
            advanceUntilIdle()
            assertEquals(UiState.Data(emptyList<ClipboardItem>()), hub.history.value)
            assertFalse(target.exists())

            hub.record("a", truncated = false)
            advanceUntilIdle()
            assertEquals(listOf("a"), items(hub).map { it.text })
        }
    }

    @Test
    fun `落盘失败上屏而内存态不丢`(): TestResult {
        folder.newFile("blocked")
        return withHub(file = File(folder.root, "blocked/history.json")) { hub, _ ->
            advanceUntilIdle()

            hub.record("a", truncated = false)
            advanceUntilIdle()
            assertEquals(listOf("a"), items(hub).map { it.text })
            assertTrue(hub.saveError.value.orEmpty().contains("历史保存失败"))
        }
    }

    @Test
    fun `历史写满且全部置顶时拒收新内容并计数`(): TestResult {
        var full = emptyList<ClipboardItem>()
        repeat(ClipboardHistoryStore.MAX_ITEMS) { index ->
            full = ClipboardHistoryStore.record(full, "t$index", truncated = false, nowEpochMs = 1_000L + index).items
            full = ClipboardHistoryStore.togglePin(full, full.last().id, 5_000L + index)
        }
        val target = File(folder.root, "clipboard/history.json")
        ClipboardHistoryFile(target).save(full).getOrThrow()

        return withHub(file = target) { hub, _ ->
            advanceUntilIdle()

            hub.record("new", truncated = false)
            advanceUntilIdle()
            assertEquals(1, hub.rejectedWhileFull.value)
            assertEquals(ClipboardHistoryStore.MAX_ITEMS, items(hub).size)
            assertFalse(items(hub).any { it.text == "new" })

            hub.dismissRejectedNotice()
            assertEquals(0, hub.rejectedWhileFull.value)
        }
    }

    @Test
    fun `删除与置顶即时落盘`(): TestResult {
        val target = File(folder.root, "clipboard/history.json")
        return withHub(file = target) { hub, _ ->
            advanceUntilIdle()
            hub.record("a", truncated = false)
            hub.record("b", truncated = false)
            advanceUntilIdle()
            val idA = items(hub).first { it.text == "a" }.id
            val idB = items(hub).first { it.text == "b" }.id

            hub.delete(idA)
            advanceUntilIdle()
            assertEquals(listOf("b"), items(hub).map { it.text })
            assertEquals(listOf("b"), ClipboardHistoryFile(target).load().getOrThrow().map { it.text })

            hub.togglePin(idB)
            advanceUntilIdle()
            assertNotNull(items(hub).single().pinnedAt)
            assertNotNull(ClipboardHistoryFile(target).load().getOrThrow().single().pinnedAt)
        }
    }
}
