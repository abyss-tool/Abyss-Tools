package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgeDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarColors
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.SheetState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerColors
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.TooltipScope
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/**
 * N-UI-008 §4 M2 全量 · M3 十组件 HUD 归口包装。
 *
 * **归口纪律**（AGENTS.md「业务 UI 禁止直接散落玻璃 API」的同构推广）：
 * M3 十组件（SearchBar / TimePicker / PullToRefreshBox / InputChip / Tooltip /
 * SegmentedButton / ModalBottomSheet / ListItem / Badge / SnackbarHost）的
 * HUD 换肤一律经本文件单点，不散落到 feature。
 *
 * **旁路语义（与 [AbyssGlassBottomBar] 的 HUD 早退委托分支同构，M1 先例）**：
 *  - HUD 关闭（LocalHudTheme 为 null）→ 逐参直委托 M3 原组件，不传任何
 *    colors —— 与改造前调用**逐字节一致**（AC-1 零回归的结构性保证）；
 *  - HUD 开用 → 仅在组件自身 colors / border 参数位注入 [HudTokens] 冻结
 *    派生（不 provides 任何既有 Local，AC-10）。
 *
 * **形状纪律（§3.2 分工规则）**：切角保留给容器级卡片（状态视图 / 底栏），
 * M3 组件体系的形状**一个不改** —— ModalBottomSheet / SegmentedButton /
 * TimePicker / SearchBar / Snackbar 等保持 M3 圆角（「混用是刻意的」）；
 * ListItem 在 material3 1.5.0 经典重载无 shape 参数，容器 Surface 固定 M3
 * 形状 —— 本批换肤仅颜色层，与分工规则一致。
 *
 * **语义色保留**：调用方显式传入的颜色（如 Badge 状态色）优先于 HUD 默认
 * —— 允许 / 拒绝等语义不因换肤失效（§5 既有配置区精神）。
 */

// ── SearchBar（应用管理器唯一调用点）──────────────────────────────────

/**
 * M3 经典 SearchBar（点按原地展开）的 HUD 归口。
 *
 * 经典重载为 `@ExperimentalMaterial3Api` —— 本包装内部 `@OptIn` 消化，
 * 调用方零 opt-in 负担（与既有调用面一致）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HudSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    active: Boolean,
    onActiveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalHudTheme.current == null) {
        SearchBar(
            query = query,
            onQueryChange = onQueryChange,
            onSearch = onSearch,
            active = active,
            onActiveChange = onActiveChange,
            modifier = modifier,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            content = content,
        )
        return
    }
    SearchBar(
        query = query,
        onQueryChange = onQueryChange,
        onSearch = onSearch,
        active = active,
        onActiveChange = onActiveChange,
        modifier = modifier,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        colors = hudSearchBarColors(),
        content = content,
    )
}

/** SearchBar HUD 外观：深红卡底 + 描边色分隔（输入件保 M3 圆角）。 */
@Composable
internal fun hudSearchBarColors(): SearchBarColors =
    SearchBarDefaults.colors(
        containerColor = HudTokens.Surface,
        dividerColor = HudTokens.Stroke,
    )

// ── TimePicker（蓝图编辑器唯一调用点）────────────────────────────────

/** M3 TimePicker 的 HUD 归口（§3.2：刻盘类保留 M3 圆角，仅换色）。 */
@Composable
fun HudTimePicker(state: TimePickerState, modifier: Modifier = Modifier) {
    if (LocalHudTheme.current == null) {
        TimePicker(state = state, modifier = modifier)
        return
    }
    TimePicker(
        state = state,
        modifier = modifier,
        colors = hudTimePickerColors(),
    )
}

/** TimePicker HUD 外观：近黑刻盘 + 红选择器 + 暗红时段选中底。 */
@Composable
internal fun hudTimePickerColors(): TimePickerColors =
    TimePickerDefaults.colors(
        clockDialColor = HudTokens.Bg,
        clockDialSelectedContentColor = HudTokens.Text,
        clockDialContentColor = HudTokens.TextDim,
        selectorColor = HudTokens.Red,
        containerColor = HudTokens.Surface,
        periodSelectorBorderColor = HudTokens.Stroke,
        periodSelectorSelectedContainerColor = HudTokens.RedDim,
        periodSelectorContainerColor = HudTokens.Bg,
        periodSelectorSelectedContentColor = HudTokens.Text,
        periodSelectorContentColor = HudTokens.TextDim,
        timeSelectorSelectedContainerColor = HudTokens.RedDim,
        timeSelectorContainerColor = HudTokens.Bg,
        timeSelectorSelectedContentColor = HudTokens.Text,
        timeSelectorContentColor = HudTokens.TextDim,
    )

// ── PullToRefreshBox（插件中心唯一调用点）────────────────────────────

/**
 * M3 PullToRefreshBox 的 HUD 归口 —— HUD 态仅替换下拉指示器配色
 * （近黑指示器底盘 + 青色进度，§3.1「进度条用 hud.cyan」）。
 */
@Composable
fun HudPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (LocalHudTheme.current == null) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier,
            content = content,
        )
        return
    }
    // HUD 态自建 state 供定制指示器取用（关闭态不传 —— 与 M3 内部
    // 默认 rememberPullToRefreshState() 的取值链逐字节一致）。
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = HudTokens.Bg,
                color = HudTokens.Cyan,
            )
        },
        content = content,
    )
}

// ── InputChip（终端历史 chip 唯一调用点）─────────────────────────────

/**
 * M3 InputChip 的 HUD 归口（§3.2：输入 / 筛选件保留 M3 形状，换色 + 换描边）。
 */
@Composable
fun HudInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    if (LocalHudTheme.current == null) {
        InputChip(
            selected = selected,
            onClick = onClick,
            label = label,
            modifier = modifier,
            trailingIcon = trailingIcon,
        )
        return
    }
    InputChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        trailingIcon = trailingIcon,
        colors = hudInputChipColors(),
        border = hudInputChipBorder(selected),
    )
}

/** InputChip HUD 外观：近黑底 + 青色尾部图标 + 暗红选中底。 */
@Composable
internal fun hudInputChipColors() = InputChipDefaults.inputChipColors(
    containerColor = HudTokens.Bg,
    labelColor = HudTokens.Text,
    trailingIconColor = HudTokens.Cyan,
    selectedContainerColor = HudTokens.RedDim,
    selectedLabelColor = HudTokens.Text,
    selectedTrailingIconColor = HudTokens.Cyan,
)

/** InputChip HUD 描边：常态红描边（hud.stroke），选中态实红。 */
@Composable
internal fun hudInputChipBorder(selected: Boolean): BorderStroke? =
    InputChipDefaults.inputChipBorder(
        enabled = true,
        selected = selected,
        borderColor = HudTokens.Stroke,
        selectedBorderColor = HudTokens.Red,
    )

// ── Tooltip（终端页两处 PlainTooltip）────────────────────────────────

/**
 * M3 [PlainTooltip] 的 HUD 归口（挂 TooltipBox 的 tooltip 槽内）。
 * HUD 态换深红底 + 暖白文字；形状随 M3 默认（浮层保圆角）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TooltipScope.HudPlainTooltip(content: @Composable () -> Unit) {
    if (LocalHudTheme.current == null) {
        PlainTooltip(content = content)
        return
    }
    PlainTooltip(
        containerColor = HudTokens.Surface,
        contentColor = HudTokens.Text,
        content = content,
    )
}

// ── SegmentedButton（全仓 SingleChoice 调用面）────────────────────────

/**
 * M3 单选 SegmentedButton 的 HUD 归口（§3.2：分段控件保留 M3 形状，
 * 仅换 active / inactive 双态配色 —— 选中即暗红底，未选近黑底）。
 */
@Composable
fun SingleChoiceSegmentedButtonRowScope.HudSegmentedButton(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    label: @Composable () -> Unit,
) {
    if (LocalHudTheme.current == null) {
        SegmentedButton(
            selected = selected,
            onClick = onClick,
            shape = shape,
            label = label,
        )
        return
    }
    SegmentedButton(
        selected = selected,
        onClick = onClick,
        shape = shape,
        label = label,
        colors = hudSegmentedButtonColors(),
    )
}

/** SegmentedButton HUD 外观：暗红选中 / 近黑未选 + 红 / 描边双态边。 */
@Composable
internal fun hudSegmentedButtonColors(): SegmentedButtonColors =
    SegmentedButtonDefaults.colors(
        activeContainerColor = HudTokens.RedDim,
        activeContentColor = HudTokens.Text,
        activeBorderColor = HudTokens.Red,
        inactiveContainerColor = HudTokens.Bg,
        inactiveContentColor = HudTokens.TextDim,
        inactiveBorderColor = HudTokens.Stroke,
    )

// ── ModalBottomSheet（全仓 11 处弹层）─────────────────────────────────

/**
 * M3 ModalBottomSheet 的 HUD 归口（§3.2：弹窗保留 M3 圆角，仅换底色）。
 * `sheetState` 为空时不传 —— M3 内部默认取值链逐字节保持（关闭态零漂移）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HudModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalHudTheme.current == null) {
        if (sheetState == null) {
            ModalBottomSheet(
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                content = content,
            )
        } else {
            ModalBottomSheet(
                onDismissRequest = onDismissRequest,
                modifier = modifier,
                sheetState = sheetState,
                content = content,
            )
        }
        return
    }
    if (sheetState == null) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            containerColor = HudTokens.Bg,
            contentColor = HudTokens.Text,
            content = content,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            containerColor = HudTokens.Bg,
            contentColor = HudTokens.Text,
            content = content,
        )
    }
}

// ── ListItem（全仓 ~27 处设置 / 授权 / 隐私行）───────────────────────

/**
 * M3 ListItem 的 HUD 归口。material3 1.5.0 经典重载无 shape 参数（容器
 * 固定 M3 形状）—— 本包装仅注入颜色：深红行底 / 暖白正文 / 暗红辅助 /
 * 青色尾件（§3.1 可读性矩阵：Text 16.57:1 / TextDim 5.73:1 / Cyan 12.84:1）。
 */
@Composable
fun HudListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    if (LocalHudTheme.current == null) {
        ListItem(
            headlineContent = headlineContent,
            modifier = modifier,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
        )
        return
    }
    ListItem(
        headlineContent = headlineContent,
        modifier = modifier,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        colors = hudListItemColors(),
    )
}

/** ListItem HUD 外观：行底 Surface / 正文 Text / 辅助 TextDim / 尾件 Cyan。 */
@Composable
internal fun hudListItemColors(): ListItemColors =
    ListItemDefaults.colors(
        containerColor = HudTokens.Surface,
        contentColor = HudTokens.Text,
        leadingContentColor = HudTokens.TextDim,
        trailingContentColor = HudTokens.Cyan,
        overlineContentColor = HudTokens.Red,
        supportingContentColor = HudTokens.TextDim,
    )

// ── Badge（M3 徽标调用面）────────────────────────────────────────────

/**
 * M3 Badge 的 HUD 归口。**语义色保留**：调用方显式传入的
 * containerColor / contentColor 原样透传（允许 / 拒绝等状态色不因换肤
 * 失效）；仅在调用方依赖默认值时 HUD 取红底暖白（§3.1 图形档）。
 */
@Composable
fun HudBadge(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentColor: Color? = null,
    content: (@Composable RowScope.() -> Unit)? = null,
) {
    val hud = LocalHudTheme.current
    val resolvedContainer = when {
        containerColor != null -> containerColor
        hud != null -> HudTokens.Red
        else -> BadgeDefaults.containerColor
    }
    val resolvedContent = when {
        contentColor != null -> contentColor
        hud != null && containerColor == null -> HudTokens.Text
        else -> contentColorFor(resolvedContainer)
    }
    Badge(
        modifier = modifier,
        containerColor = resolvedContainer,
        contentColor = resolvedContent,
        content = content,
    )
}

// ── SnackbarHost（全仓 7 处瞬时确认）─────────────────────────────────

/**
 * M3 SnackbarHost 的 HUD 归口 —— HUD 态经自定义 snackbar 槽注入
 * 深红卡底 + 暖白正文 + 青色动作（§3.2：浮层保 M3 圆角）。
 */
@Composable
fun HudSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    if (LocalHudTheme.current == null) {
        SnackbarHost(hostState = hostState, modifier = modifier)
        return
    }
    SnackbarHost(
        hostState = hostState,
        modifier = modifier,
        snackbar = { data ->
            Snackbar(
                snackbarData = data,
                containerColor = HudTokens.Surface,
                contentColor = HudTokens.Text,
                actionColor = HudTokens.Cyan,
            )
        },
    )
}
