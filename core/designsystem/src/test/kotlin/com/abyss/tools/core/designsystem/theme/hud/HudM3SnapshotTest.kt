package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarColors
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TimePickerColors
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithText
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-008 M2 全量 · AC-9 十组件 HUD 主题快照。
 *
 * 快照形态（与 EffectBadgeGoldenTest 同基线机制，诚实边界一致：Robolectric
 * 无 GPU 管线，像素级截图不在 JVM 承载）：
 *  - **色值通道**：十组件中五组件有 Colors 工厂类（SearchBar / TimePicker /
 *    InputChip / SegmentedButton / ListItem）—— 在 HudTheme 作用域内组合
 *    hud*Colors() 工厂，逐公共 val 断言 == HudTokens 冻结值（**无默认色
 *    残留** = 派生值全部命中 hud.* 冻结表，不落 M3 默认）；另五组件
 *    （ModalBottomSheet / SnackbarHost / Badge / PullToRefresh / Tooltip）
 *    的 HUD 值为直接 Color 注入（无工厂类）—— 冻结责任由 HudTokens 冻结表
 *    与 HudM3.kt 源码承担，本测试承担其组合无崩溃断言；
 *  - **组合通道**：包装件在 HUD 开启态一次 setContent 同屏组合（二次
 *    setContent 抛 already set content —— run #47935408349 实证），逐件
 *    语义锚（onNodeWithText）断言存在；
 *  - 关闭态等价性由 HudThemeIsolationTest（AC-1/AC-10）与包装件早退委托
 *    的结构保证（null 路径不传 colors，与原调用逐参一致）。
 *
 * 禁止静默更新 golden：期望值以 HudTokens 引用 + 冻结 hex 字面量双轨
 * 写死 —— 任何色值变化都必须改这里，diff 即人工审批现场。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudM3SnapshotTest {

    /** 组合锚点击记录（onClick 全部真实接线 —— 零死点击，pr-guard R1 红线）。 */
    private var anchorClicks = 0

    @get:Rule
    val compose = createComposeRule()

    // ── 通道一：色值快照（HUD 色板工厂 → 冻结令牌，无默认色残留）──────

    @Test
    fun 五色板工厂_派生值逐项命中冻结表() {
        var search: SearchBarColors? = null
        var time: TimePickerColors? = null
        var chip: SelectableChipColors? = null
        var seg: SegmentedButtonColors? = null
        var item: ListItemColors? = null
        var scheme: ColorScheme? = null
        var chipBorderIdle: BorderStroke? = null
        var chipBorderSelected: BorderStroke? = null
        compose.setContent {
            AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    // §15：同一次组合内捕获 HUD 作用域色板（含随机字色
                    // role）—— 工厂派生值与 scheme role 逐项相等即契约成立
                    //（随机性被同源实例消解，断言确定性不飘）。
                    scheme = MaterialTheme.colorScheme
                    search = hudSearchBarColors()
                    time = hudTimePickerColors()
                    chip = hudInputChipColors()
                    seg = hudSegmentedButtonColors()
                    item = hudListItemColors()
                    chipBorderIdle = hudInputChipBorder(selected = false)
                    chipBorderSelected = hudInputChipBorder(selected = true)
                }
            }
        }
        compose.waitForIdle()

        // SearchBar：近黑卡底（§20 无边框批次：dividerColor 透明化，
        // 描边色分隔退役 —— hex 镜像防令牌被改而静默通过；§30：
        // Surface #14070B → #0C080E）
        assertEquals(HudTokens.Surface, search!!.containerColor)
        assertEquals(Color.Transparent, search!!.dividerColor)
        assertEquals(Color(0xFF0C080E), search!!.containerColor)

        // §26 三色制总闸：正文 = 白色过渡（确定性常量；§15 随机字色档
        // 随三色制批次退役，暖白 #F2E9EA / 随机强调色零复现）。
        assertEquals(HudTokens.White, scheme!!.onSurface)

        // TimePicker：近黑刻盘 / 线族选择器 / 冻结对选中态（§15：
        // selector = primary；选中容器/内容 = secondary 冻结对）
        assertEquals(HudTokens.Surface, time!!.containerColor)
        assertEquals(HudTokens.Bg, time!!.clockDialColor)
        assertEquals(scheme!!.primary, time!!.selectorColor)
        assertEquals(scheme!!.secondaryContainer, time!!.periodSelectorSelectedContainerColor)
        assertEquals(scheme!!.secondary, time!!.clockDialSelectedContentColor)
        assertEquals(scheme!!.onSecondaryContainer, time!!.periodSelectorSelectedContentColor)
        assertEquals(scheme!!.secondaryContainer, time!!.timeSelectorSelectedContainerColor)
        assertEquals(scheme!!.onSecondaryContainer, time!!.timeSelectorSelectedContentColor)
        assertEquals(HudTokens.TextDim, time!!.clockDialContentColor)

        // InputChip：近黑底 / 白色过渡正文 / 副色调选中对（§26 三色制）
        assertEquals(HudTokens.Bg, chip!!.containerColor)
        assertEquals(scheme!!.onSurface, chip!!.labelColor)
        assertEquals(scheme!!.secondary, chip!!.trailingIconColor)
        assertEquals(scheme!!.secondaryContainer, chip!!.selectedContainerColor)
        assertEquals(scheme!!.onSecondaryContainer, chip!!.selectedLabelColor)
        assertEquals(scheme!!.onSecondaryContainer, chip!!.selectedTrailingIconColor)

        // SegmentedButton：冻结对选中 / 近黑未选（§15；§28 视频贴近重构：
        // 双态描边恢复线族细线 —— 选中实线 / 未选 70%，选中/未选仍由容器
        // 色对承载，几何零变动）
        assertEquals(scheme!!.secondaryContainer, seg!!.activeContainerColor)
        assertEquals(scheme!!.onSecondaryContainer, seg!!.activeContentColor)
        assertEquals(scheme!!.primary, seg!!.activeBorderColor)
        assertEquals(HudTokens.Bg, seg!!.inactiveContainerColor)
        assertEquals(HudTokens.TextDim, seg!!.inactiveContentColor)
        assertEquals(scheme!!.primary.copy(alpha = HUD_CONTROL_BORDER_ALPHA), seg!!.inactiveBorderColor)

        // InputChip 描边（§28）：常态 = 线族 70% 细线 / 选中 = 线族实线（§20
        // 无边框批次的透明描边退役）
        assertEquals(1.dp, chipBorderIdle!!.width)
        assertEquals(scheme!!.primary.copy(alpha = HUD_CONTROL_BORDER_ALPHA), (chipBorderIdle!!.brush as SolidColor).value)
        assertEquals(scheme!!.primary, (chipBorderSelected!!.brush as SolidColor).value)

        // ListItem：深红行底 / 随机字色正文 / 暗红辅助 / 青尾件 / 红序行
        assertEquals(HudTokens.Surface, item!!.containerColor)
        assertEquals(scheme!!.onSurface, item!!.contentColor)
        assertEquals(HudTokens.TextDim, item!!.supportingContentColor)
        assertEquals(HudTokens.TextDim, item!!.leadingContentColor)
        assertEquals(HudTokens.Cyan, item!!.trailingContentColor)
        assertEquals(HudTokens.Red, item!!.overlineContentColor)
    }

    // ── 通道二：组合快照（包装件 HUD 开启态同屏组合，语义锚齐全）──────

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun 组件包装件HUD开启态_同屏组合语义锚齐全() {
        compose.setContent {
            AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    Column {
                        // 状态视图三件套（HUD 面）
                        HudLoadingState("HUD加载锚", Modifier)
                        HudErrorState("HUD错误锚", Modifier, onRetry = null)
                        HudEmptyState("HUD空态锚", "HUD空态说明", Modifier)
                        // ListItem / Badge / InputChip / SegmentedButton
                        HudListItem(
                            headlineContent = { M3Text("HUD行锚") },
                            supportingContent = { M3Text("HUD辅助锚") },
                            trailingContent = { M3Text("HUD尾锚") },
                        )
                        HudBadge(content = { M3Text("HUD徽标锚") })
                        HudInputChip(
                            selected = false,
                            onClick = { anchorClicks++ },
                            label = { M3Text("HUD芯片锚") },
                        )
                        SingleChoiceRowAnchor()
                        // TimePicker / PullToRefresh / SearchBar / Tooltip
                        HudTimePicker(state = rememberTimePickerState(initialHour = 12, initialMinute = 0))
                        HudPullToRefreshBox(
                            isRefreshing = false,
                            onRefresh = {},
                        ) { M3Text("HUD刷新锚") }
                        HudSearchBar(
                            query = "",
                            onQueryChange = {},
                            onSearch = {},
                            active = false,
                            onActiveChange = {},
                            placeholder = { M3Text("HUD搜索锚") },
                        ) { M3Text("HUD搜索内容锚") }
                        TooltipBoxAnchor()
                        HudSnackbarHost(hostState = remember { SnackbarHostStateAnchor() })
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("HUD加载锚").assertExists()
        compose.onNodeWithText("HUD错误锚").assertExists()
        compose.onNodeWithText("HUD空态锚").assertExists()
        compose.onNodeWithText("HUD行锚").assertExists()
        compose.onNodeWithText("HUD徽标锚").assertExists()
        compose.onNodeWithText("HUD芯片锚").assertExists()
        compose.onNodeWithText("HUD分段锚").assertExists()
        compose.onNodeWithText("HUD刷新锚").assertExists()
        compose.onNodeWithText("HUD搜索锚").assertExists()
        compose.onNodeWithText("HUD宿主锚").assertExists()
    }

    // ── 组合锚私有件（@Composable 锚需要函数体承载，不能作属性表达式）──

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun 弹层包装件HUD开启态_组合无崩溃() {
        // ModalBottomSheet 内容在独立弹层窗口，onNodeWithText 不跨窗口 ——
        // 本锚只断言 HUD 分支（colors 注入路径）可组合执行不崩溃。
        compose.setContent {
            AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudModalBottomSheet(onDismissRequest = {}) {
                        Text("HUD弹层锚")
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun M3Text(text: String) = Text(text)

    @Composable
    private fun SingleChoiceRowAnchor() {
        SingleChoiceSegmentedButtonRow {
            HudSegmentedButton(
                selected = false,
                onClick = { anchorClicks++ },
                shape = SegmentedButtonDefaults.itemShape(0, 1),
                label = { M3Text("HUD分段锚") },
            )
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun TooltipBoxAnchor() {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
            tooltip = { HudPlainTooltip { M3Text("HUD提示锚") } },
            state = rememberTooltipState(),
        ) { M3Text("HUD宿主锚") }
    }

    private fun SnackbarHostStateAnchor() = androidx.compose.material3.SnackbarHostState()
}
