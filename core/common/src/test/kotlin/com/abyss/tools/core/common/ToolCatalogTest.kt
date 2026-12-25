package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ToolCatalog 数据契约测试（纯 JVM）。
 *
 * FEAT-034（v0.9.12）：插件分类（PLUGINS）与 plugin-hub 行项移除 ——
 * 引擎级插件能力由底部导航「插件」独立 tab 承载（AC-011）。
 *
 * UI-001（功能文案精简）：description / summary 字段已删除 ——
 * 目录不再持有装饰长文案，标题必须短（单行卡片语义）。
 */
class ToolCatalogTest {

    @Test
    fun `分类数 10（PLUGINS 分类已删除）`() {
        assertEquals(10, ToolCatalog.categories.size)
        assertTrue(ToolCatalog.categories.none { it.name == "PLUGINS" })
    }

    @Test
    fun `plugin-hub 行项已移除`() {
        assertNull(ToolCatalog.byId("plugin-hub"))
    }

    @Test
    fun `工具 id 全目录唯一`() {
        val ids = ToolCatalog.tools.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `插件承载条目必填 pluginId`() {
        ToolCatalog.tools
            .filter { it.status == ToolStatus.PLUGIN }
            .forEach { def ->
                assertTrue(
                    "PLUGIN 条目缺 pluginId: ${def.id}",
                    !def.pluginId.isNullOrBlank(),
                )
            }
    }

    @Test
    fun `首个分类为系统工具`() {
        assertEquals(ToolCategory.SYSTEM, ToolCatalog.categories.first())
    }

    // ── FEAT-039（v0.10.2）：权限矩阵数据契约 ───────────────────────────

    @Test
    fun `全部 51 条工具都登记了 access 且与权限矩阵一致`() {
        assertEquals(51, ToolCatalog.tools.size)
        val expected: Map<String, Set<Capability>> = mapOf(
            // N-DBL-001：预装应用清理（shell uid 执行 pm）
            "debloat" to setOf(Capability.SHIZUKU_SHELL),
            "app-builder" to setOf(Capability.SHIZUKU_SHELL, Capability.INSTALL_UNKNOWN),
            "linux-runtime" to setOf(Capability.SHIZUKU_SHELL, Capability.INSTALL_UNKNOWN),
            "app-manager" to setOf(Capability.SHIZUKU_SHELL),
            "system-control" to setOf(Capability.SHIZUKU_SHELL),
            "shizuku-kit" to setOf(Capability.SHIZUKU_SHELL),
            "battery-doctor" to emptySet(),
            "abyss-guard" to emptySet(),
            "provider-probe" to emptySet(),
            "scenario-engine" to emptySet(),
            "telemetry" to emptySet(),
            "virus-guard" to setOf(Capability.SHIZUKU_SHELL, Capability.INSTALL_UNKNOWN, Capability.APP_OBSERVE),
            "terminal" to setOf(Capability.SHIZUKU_SHELL),
            // N-CLN-001：存储清理（shell uid 扫描 / 删除）
            "storage-clean" to setOf(Capability.SHIZUKU_SHELL),
            // N-FM-001：文件管理器（SAF 浏览零权限；shell 全域为增强通道，不作整页门槛）
            "file-manager" to emptySet(),
            // N-PMON-001：进程监视器（ps / dumpsys / 强停均经 shell uid）
            "process-monitor" to setOf(Capability.SHIZUKU_SHELL),
            // N-SETE-001：SetEdit（settings 读写均经 shell uid）
            "settings-editor" to setOf(Capability.SHIZUKU_SHELL),
            // N-SQLV-001：SQLite 查看器（SAF / 文件管理器移交均零权限）
            "sqlite-viewer" to emptySet(),
            // N-ELF-001：ELF 检查器（纯 JVM 解析零权限）
            "elf-inspector" to emptySet(),
            // N-WPV-001：网页预览工作室（cacheDir 工作区本地预览零权限）
            "web-preview" to emptySet(),
            // N-HFS-001：HTTP 文件服务器（SAF 共享根 + 自服务零权限）
            "http-share" to emptySet(),
            // N-ENCR-001：文件加密（SAF 进出零权限）
            "file-crypt" to emptySet(),
            // N-UIA-001：UI 层级分析（dump 经 shell uid）
            "ui-analyzer" to setOf(Capability.SHIZUKU_SHELL),
            // N-COLP-001：取色器（图片取色零权限）
            "pick-color" to emptySet(),
            // N-MCP-001：MCP 能力服务（页面开启零权限）
            "mcp-service" to emptySet(),
            // N-CLP-001：剪贴板历史（前台记录零权限；后台记录为 Shizuku 增强，不作整页门槛）
            "clipboard-history" to emptySet(),
            // N-LOG-001：Logcat 查看器（shell uid 读 logcat）
            "logcat" to setOf(Capability.SHIZUKU_SHELL),
            // N-AUPD-001：应用更新跟踪器（检查更新零授权，安装经系统安装器确认）
            "app-update" to emptySet(),
            "task-blueprint" to setOf(Capability.SHIZUKU_SHELL),
            "sandbox-space" to setOf(Capability.SHIZUKU_SHELL),
            "dual-open" to setOf(Capability.SHIZUKU_SHELL),
            "battery-disguise" to setOf(Capability.SHIZUKU_SHELL),
            "location-disguise" to setOf(Capability.SHIZUKU_SHELL),
            "signal-disguise" to setOf(Capability.SHIZUKU_SHELL),
            "model-disguise" to setOf(Capability.SHIZUKU_SHELL),
            "privacy-guard" to emptySet(),
            "device-admin" to emptySet(),
            "media-lab" to emptySet(),
            "qr-craft" to emptySet(),
            // N-IMG-001：图像实验室（零能力门槛，纯平台 API 本地图片处理）
            "image-lab" to emptySet(),
            "automation" to setOf(Capability.SHIZUKU_SHELL),
            "widget-studio" to emptySet(),
            "dynamic-island" to setOf(Capability.OVERLAY),
            "live-wallpaper" to emptySet(),
            "network-audit" to emptySet(),
            "backup-master" to emptySet(),
            // N-ZIP-001：压缩档实验室（SAF 选档，零能力门槛）
            "archive-lab" to emptySet(),
            // N-DL-001：多线程下载器（零能力门槛，直链下载）
            "downloader" to emptySet(),
            // N-LSND-001：局域网互传（零能力门槛，LocalSend v2 兼容收发）
            "lan-transfer" to emptySet(),
            // FEAT-047：Polyglot 生成器（零能力门槛，本地文件操作）
            "polyglot" to emptySet(),
            // N-SBAR-001：状态栏调整控制（页面零门槛；覆盖层 / Shizuku 按启动方式逐个取权）
            "status-bar-tuning" to emptySet(),
        )
        assertEquals(expected.keys, ToolCatalog.tools.map { it.id }.toSet())
        ToolCatalog.tools.forEach { tool ->
            assertEquals("access.required 不符: ${tool.id}", expected.getValue(tool.id), tool.access.required)
        }
    }

    @Test
    fun `modes 命名唯一且说明非空`() {
        ToolCatalog.tools.forEach { tool ->
            val names = tool.access.modes.map { it.name }
            assertEquals("模式名重复: ${tool.id}", names.size, names.toSet().size)
            tool.access.modes.forEach { m ->
                assertTrue("模式 ${tool.id}/${m.name} 缺说明", m.note.isNotBlank())
                assertTrue("模式 ${tool.id}/${m.name} 名称空白", m.name.isNotBlank())
            }
        }
    }

    @Test
    fun `需 Shizuku 的工具都声明了零权限只读模式`() {
        // sandbox-space / dual-open 为「Shizuku 主力」组：多用户引擎本身即需 Shizuku，无零权限只读模式（FEAT-039 §3.1）
        val shizukuOnly = setOf("sandbox-space", "dual-open")
        ToolCatalog.tools
            .filter { it.access.required == setOf(Capability.SHIZUKU_SHELL) && it.id !in shizukuOnly }
            .forEach { tool ->
                assertTrue(
                    "${tool.id} 应有零权限只读 / 预览模式",
                    tool.access.modes.any { it.required.isEmpty() },
                )
            }
    }

    @Test
    fun `普通用户可直接打开的工具集精确匹配`() {
        val zero = ToolCatalog.tools.filter { it.access.required.isEmpty() }.map { it.id }.toSet()
        assertEquals(
            setOf(
                "qr-craft", "media-lab", "backup-master", "network-audit",
                "widget-studio", "live-wallpaper",
                "battery-doctor", "privacy-guard", "device-admin", "abyss-guard",
                "provider-probe", "scenario-engine", "telemetry", "downloader",
                "polyglot", "status-bar-tuning", "image-lab", "app-update", "lan-transfer", "archive-lab", "clipboard-history",
                "file-manager",
                "sqlite-viewer", "elf-inspector", "web-preview", "http-share", "file-crypt",
                "pick-color", "mcp-service",
            ),
            zero,
        )
    }

    /** N-NET-002：流量审计合并升级为「网络优化」—— 标题与模式名不得携带提速宣称（规格 §4.1）。 */
    @Test
    fun `网络优化工具标题与模式名不含提速宣称`() {
        val tool = ToolCatalog.byId("network-audit") ?: throw AssertionError("network-audit 条目缺失")
        assertEquals("网络优化", tool.title)
        val forbidden = Regex("提速|加速网络|Boost|Turbo|提升网速|带宽分配|优先供应")
        val texts = listOf(tool.title) + tool.access.modes.flatMap { listOf(it.name, it.note) }
        texts.forEach { text ->
            assertTrue("出现提速宣称：$text", !forbidden.containsMatchIn(text))
        }
    }

    @Test
    fun `快捷工具单一数据源全部可解析且 count 由列表推导`() {
        val quick = ToolCatalog.QUICK_TOOL_IDS.mapNotNull(ToolCatalog::byId)
        assertEquals(ToolCatalog.QUICK_TOOL_IDS.size, quick.size)
        assertEquals(4, quick.size)
    }

    @Test
    fun `占位词汇位已退役（FEAT-041 清零 → SHL-009 删除枚举）`() {
        // v0.10.16 目录内清零后，渲染层死分支与枚举词汇位于 SHL-009 P0
        // 一并删除 —— 「路线图中」占位卡不得回归（统一由能力门禁表达）。
        // battery-doctor 已于 v0.10.11 转正（N-BAT-001，PR #44），不在下线名单
        listOf("code-editor", "time-shift")
            .forEach { assertNull(ToolCatalog.byId(it)) }
        assertEquals(ToolStatus.BUILT_IN, ToolCatalog.byId("battery-doctor")?.status)
    }

    /** UI-001：目录不携带装饰长文案 —— 标题短句、无长文本标点。 */
    @Test
    fun `目录无长文案字段（UI-001 文案精简）`() {
        ToolCatalog.categories.forEach { category ->
            assertTrue(
                "分类标题超长（UI-001 违约）: ${category.title}",
                category.title.length <= 12,
            )
        }
        ToolCatalog.tools.forEach { tool ->
            assertTrue(
                "工具标题超长（UI-001 违约）: ${tool.title}",
                tool.title.length <= 12,
            )
            assertTrue(
                "工具标题含长文本标点（UI-001 违约）: ${tool.title}",
                tool.title.none { it in "。；——" },
            )
        }
    }

    // ── N-ACC-001（v0.12）：无障碍代点降级数据契约 ──────────────────────

    @Test
    fun `代点模式仅存在于两个已降级条目且均标记 deprecated`() {
        val deprecatedModes = ToolCatalog.tools.flatMap { tool ->
            tool.access.modes.filter { it.deprecated }.map { tool.id to it.name }
        }
        assertEquals(
            setOf("task-blueprint" to "自动确认", "automation" to "代点"),
            deprecatedModes.toSet(),
        )
    }

    @Test
    fun `无障碍能力不再作为整页执行门槛（仅残留在已降级模式内）`() {
        ToolCatalog.tools.forEach { tool ->
            assertTrue(
                "access.required 仍含 ACCESSIBILITY（N-ACC-001 违约）: ${tool.id}",
                Capability.ACCESSIBILITY !in tool.access.required,
            )
        }
        val accActiveModes = ToolCatalog.tools.flatMap { tool ->
            tool.access.modes
                .filter { !it.deprecated && Capability.ACCESSIBILITY in it.required }
                .map { tool.id to it.name }
        }
        assertTrue("仍有可用模式依赖无障碍: $accActiveModes", accActiveModes.isEmpty())
    }
}
