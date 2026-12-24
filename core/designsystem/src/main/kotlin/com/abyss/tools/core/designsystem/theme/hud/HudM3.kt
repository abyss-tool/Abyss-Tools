package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgeDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp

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
 * **形状纪律（§3.2 分工规则 → §15 修订 → §28 切角阶梯）**：HUD 作用域 M3
 * 形状阶梯已由 wrapper 整档替换为 HudNoRoundShapes（§28 起切角阶梯）——
 * 卡面 / 弹层 / 输入件等阶梯驱动件自动切角化；CornerFull 硬编码家族（SearchBar 胶囊 /
 * SegmentedButton 端帽 / 弹层拖拽条）无法经阶梯覆盖，在归口件内显式
 * 传直角 shape 收口；TimePicker 刻盘等控件本体几何（圆）为几何原语，
 * 不在「圆角」裁决射程内（§15.2 台账）。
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
        // §15 赛博直角：SearchBar 默认胶囊为 CornerFull 硬编码（material3 1.5.0
        // 旁路主题阶梯），归口件内显式传 shape 收口 —— §28 升级为面板切角。
        shape = HudShapes.panelShape(HudShapes.CutMedium),
        colors = hudSearchBarColors(),
        content = content,
    )
}

/** SearchBar HUD 外观：近黑卡底（§20 无边框批次：描边色分隔改透明 ——
 * HUD 作用域零边框，几何/布局零变动；§30 起 Surface 中性冷黑）。 */
@Composable
internal fun hudSearchBarColors(): SearchBarColors =
    SearchBarDefaults.colors(
        containerColor = HudTokens.Surface,
        dividerColor = Color.Transparent,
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

/**
 * TimePicker HUD 外观：近黑刻盘 + 线族选择器 + 冻结对选中态（§15：
 * selector = primary 随强调色换装；选中容器/内容 = secondaryContainer /
 * onSecondaryContainer 冻结对 —— 白 on 青容器 10.80:1（义眼红档，
 * §30 口径），白字退役）。
 */
@Composable
internal fun hudTimePickerColors(): TimePickerColors =
    TimePickerDefaults.colors(
        clockDialColor = HudTokens.Bg,
        clockDialSelectedContentColor = MaterialTheme.colorScheme.secondary,
        clockDialContentColor = HudTokens.TextDim,
        selectorColor = MaterialTheme.colorScheme.primary,
        containerColor = HudTokens.Surface,
        // §20 无边框批次：时段选择器描边改透明（布局零变动）。
        periodSelectorBorderColor = Color.Transparent,
        periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        periodSelectorContainerColor = HudTokens.Bg,
        periodSelectorSelectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        periodSelectorContentColor = HudTokens.TextDim,
        timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        timeSelectorContainerColor = HudTokens.Bg,
        timeSelectorSelectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
                color = MaterialTheme.colorScheme.secondary,
            )
        },
        content = content,
    )
}

// ── InputChip（终端历史 chip 唯一调用点）─────────────────────────────

/**
 * M3 InputChip 的 HUD 归口（§3.2：输入 / 筛选件保留 M3 形状，换色；
 * §20 无边框批次：描边透明化 —— 几何与内距零变动）。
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

/**
 * InputChip HUD 外观（§15：label = onSurface 随机字色；选中 / 尾标 =
 * secondary 冻结对 —— 线族随强调色换装，白字退役）。
 */
@Composable
internal fun hudInputChipColors() = InputChipDefaults.inputChipColors(
    containerColor = HudTokens.Bg,
    labelColor = MaterialTheme.colorScheme.onSurface,
    trailingIconColor = MaterialTheme.colorScheme.secondary,
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
)

/** 芯片 / 分段件线族描边 alpha（未选态；§28 面板锁定框恢复同批）。 */
internal const val HUD_CONTROL_BORDER_ALPHA = 0.70f

/** InputChip HUD 描边（§28 视频贴近重构）：常态 = 线族 70% 细线，选中 =
 *  线族实线（几何与内距零变动，选中态仍由 selectedContainerColor 冻结对
 *  承载）。§20 无边框批次的透明描边随用户「让其更加贴近这段视频」指令退役。 */
@Composable
internal fun hudInputChipBorder(selected: Boolean): BorderStroke? =
    InputChipDefaults.inputChipBorder(
        enabled = true,
        selected = selected,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = HUD_CONTROL_BORDER_ALPHA),
        selectedBorderColor = MaterialTheme.colorScheme.primary,
    )

// ── Tooltip（终端页两处 PlainTooltip）────────────────────────────────

/**
 * M3 [PlainTooltip] 的 HUD 归口（挂 TooltipBox 的 tooltip 槽内）。
 * HUD 态换近黑底 + 白色正文（§26 三色制：onSurface = 白色过渡；
 * §30 起 Surface 中性冷黑）；浮层容器形状随阶梯切角化。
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
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

// ── SegmentedButton（全仓 SingleChoice 调用面）────────────────────────

/**
 * M3 单选 SegmentedButton 的 HUD 归口（§15 修订：分段控件端帽在 HUD 态
 * 直角化 —— CornerFull 硬编码无法经阶梯覆盖；双态配色 —— 选中即暗红底，
 * 未选近黑底）。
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
        // §15 赛博直角：分段按钮端帽为 CornerFull 硬编码（itemShape
        // 派生自 CornerFull，1.5.0 旁路主题阶梯）—— HUD 态改传切角
        // shape（§28 面板切角），关闭态调用方 itemShape 逐字透传（上方早退分支）。
        shape = HudShapes.bracketShape(),
        label = label,
        colors = hudSegmentedButtonColors(),
    )
}

/**
 * SegmentedButton HUD 外观（§15：选中 = secondary 冻结对；未选近黑；
 * §28：双态描边恢复线族细线 —— 选中实线 / 未选 70%，选中/未选仍由容器
 * 色对承载，布局零变动）。
 */
@Composable
internal fun hudSegmentedButtonColors(): SegmentedButtonColors =
    SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        activeBorderColor = MaterialTheme.colorScheme.primary,
        inactiveContainerColor = HudTokens.Bg,
        inactiveContentColor = HudTokens.TextDim,
        inactiveBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = HUD_CONTROL_BORDER_ALPHA),
    )

// ── ModalBottomSheet（全仓 11 处弹层）─────────────────────────────────

/**
 * M3 ModalBottomSheet 的 HUD 归口（§15 修订：弹层容器随零阶梯直角化，
 * 拖拽条胶囊改直角，底色口径不变）。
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
            contentColor = MaterialTheme.colorScheme.onSurface,
            dragHandle = { HudSquareDragHandle() },
            content = content,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            containerColor = HudTokens.Bg,
            contentColor = MaterialTheme.colorScheme.onSurface,
            dragHandle = { HudSquareDragHandle() },
            content = content,
        )
    }
}

/**
 * §15 赛博直角：弹层拖拽条 —— M3 默认拖拽条为胶囊（CornerFull 硬编码，
 * 1.5.0 无法经主题阶梯直角化），HUD 态改传直角拖拽条（同尺寸 32×4dp，
 * 底色 TextDim @40% 与 M3 默认拖拽条同透明度口径）。
 */
@Composable
private fun HudSquareDragHandle() {
    Box(
        modifier = Modifier
            .size(width = 32.dp, height = 4.dp)
            .background(HudTokens.TextDim.copy(alpha = 0.4f)),
    )
}

// ── ListItem（全仓 ~27 处设置 / 授权 / 隐私行）───────────────────────

/**
 * M3 ListItem 的 HUD 归口。material3 1.5.0 经典重载无 shape 参数（容器
 * 固定 M3 形状）—— 本包装仅注入颜色：近黑行底 / 白色正文 / 冷中性辅助 /
 * 青色尾件（§30 可读性矩阵 on Surface：White 19.87:1 / TextDim 9.44:1 /
 * Cyan 12.92:1 / Red 5.07:1）。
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

/**
 * ListItem HUD 外观（§26 三色制：正文 = onSurface 白色过渡；§30 起
 * Surface 中性冷黑；辅助 TextDim / 尾件 Cyan / 红序行口径不变）。
 */
@Composable
internal fun hudListItemColors(): ListItemColors =
    ListItemDefaults.colors(
        containerColor = HudTokens.Surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        leadingContentColor = HudTokens.TextDim,
        trailingContentColor = HudTokens.Cyan,
        overlineContentColor = HudTokens.Red,
        supportingContentColor = HudTokens.TextDim,
    )

// ── Badge（M3 徽标调用面）────────────────────────────────────────────

/**
 * M3 Badge 的 HUD 归口。**语义色保留**：调用方显式传入的
 * containerColor / contentColor 原样透传（允许 / 拒绝等状态色不因换肤
 * 失效）；仅在调用方依赖默认值时 HUD 取线族底 + 近黑字（§15 去白：
 * 原红底暖白退役，onPrimary 近黑 on 线族 ≥5:1）。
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
        hud != null -> MaterialTheme.colorScheme.primary
        else -> BadgeDefaults.containerColor
    }
    val resolvedContent = when {
        contentColor != null -> contentColor
        hud != null && containerColor == null -> MaterialTheme.colorScheme.onPrimary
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
 * 深红卡底 + 随机字色正文 + 线族状态色动作（§15：白字退役；浮层
 * 容器随零阶梯直角化）。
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
                contentColor = MaterialTheme.colorScheme.onSurface,
                actionColor = MaterialTheme.colorScheme.secondary,
            )
        },
    )
}
