// 设置外壳：入口列表页 + 分区路由 + 公共页头。N-ENG-012 拆分批瘦身（分区实现见各 *SectionPage / 卡片文件）。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.WorkbenchState
import com.abyss.tools.core.common.LauncherIconGateway
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.ListRowCard
import com.abyss.tools.core.github.GitHubAuthManager
import com.abyss.tools.core.github.GitHubAuthState
import kotlinx.coroutines.flow.MutableStateFlow
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.update.MirrorRouter
import com.abyss.tools.core.update.UpdateManager
import com.abyss.tools.core.shell.SessionLog
import com.abyss.tools.core.designsystem.theme.hud.HudSnackbarHost
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored

@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    onOpenSection: (String) -> Unit,
    launcherIcons: LauncherIconGateway,
    bottomClearance: Dp,
    /** GitHub 账号管理器：设置首页顶部「账号卡片」的头像 / 登录态来源；null = 占位未接线。 */
    githubAuth: GitHubAuthManager? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp)) {
                Spacer(Modifier.size(12.dp))
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(2.dp))
                Text(
                    text = "账号 · 外观 · 权限 · 更新",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = bottomClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 顶部账号卡片：头像 + 登录态 + 入口（未绑定给引导，已绑定显示昵称）
                item(key = "settings-account-card") {
                    Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                        SettingsAccountCard(
                            githubAuth = githubAuth,
                            onOpenAccount = { onOpenSection(SettingsSections.ACCOUNT) },
                        )
                    }
                }
                // 分组入口卡：常用 / 支持 / 关于（账号由顶部卡片承接，不重复列出）
                SETTINGS_GROUPS.forEachIndexed { groupIndex, (groupTitle, ids) ->
                    item(key = "settings-group-$groupTitle") {
                        Text(
                            text = groupTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(
                        count = ids.size,
                        key = { i -> "section-${ids[i]}" },
                    ) { i ->
                        val entry = SettingsSections.byId(ids[i]) ?: return@items
                        Box(Modifier.fillMaxWidth().entranceStagger(groupIndex + 1 + i)) {
                            ListRowCard(
                                icon = AbyssIcons.icon(entry.iconKey),
                                title = entry.title,
                                badge = { SettingRowBadge(entry.id, githubAuth) },
                                onClick = { onOpenSection(entry.id) },
                            )
                        }
                    }
                }
            }
        }

        // 沉在悬浮玻璃底栏上方（bottomClearance 与列表底部预留同一基准），
        // 瞬时确认不遮挡列表关键内容。
        HudSnackbarHost(
            hostState = remember { SnackbarHostState() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = bottomClearance),
        )
    }
}

/** 设置首页分组：账号由顶部卡片承接，其余入口按用途三段式呈现。 */
private val SETTINGS_GROUPS: List<Pair<String, List<String>>> = listOf(
    "常用" to listOf(
        SettingsSections.PERMISSION,
        SettingsSections.APPEARANCE,
        SettingsSections.UPDATE,
    ),
    "支持" to listOf(
        SettingsSections.FEEDBACK,
        SettingsSections.SESSION,
        SettingsSections.DIAGNOSTICS,
    ),
    "关于" to listOf(SettingsSections.ABOUT),
)

/** 入口行尾徽标：版本 / 登录态提示 + 右向箭头（给行卡明确的「可进入」暗示）。 */
@Composable
private fun SettingRowBadge(sectionId: String, githubAuth: GitHubAuthManager?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (sectionId) {
            SettingsSections.UPDATE -> LabeledStatusChip(
                text = "v${com.abyss.tools.core.common.AppInfo.VERSION_NAME}",
                tone = ChipTone.NEUTRAL,
            )
            SettingsSections.FEEDBACK -> {
                val fallback = remember { MutableStateFlow(GitHubAuthState(token = null, user = null)) }
                val state by (githubAuth?.state ?: fallback).collectAsState()
                LabeledStatusChip(
                    text = if (state.isLoggedIn) "已登录" else "需登录",
                    tone = if (state.isLoggedIn) ChipTone.OK else ChipTone.WARN,
                )
            }
            else -> Unit
        }
        Spacer(Modifier.size(6.dp))
        Icon(
            imageVector = AbyssIcons.icon("arrow_forward"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 设置首页顶部账号卡片：圆形头像（已登录带描边光环）+ 昵称 / 状态 + 入口。
 * 未绑定时右侧给「去绑定」胶囊提示动作；整卡可点，进入「账号」分区。
 */
@Composable
private fun SettingsAccountCard(
    githubAuth: GitHubAuthManager?,
    onOpenAccount: () -> Unit,
) {
    val fallbackState = remember { MutableStateFlow(GitHubAuthState(token = null, user = null)) }
    val state by (githubAuth?.state ?: fallbackState).collectAsState()
    val user = state.user
    val loggedIn = state.isLoggedIn
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpenAccount),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = if (loggedIn) {
                    Modifier
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
                        .padding(2.dp)
                } else {
                    Modifier
                },
            ) {
                GitHubAvatar(
                    avatarUrl = if (loggedIn) user?.avatarUrl else null,
                    fallbackText = if (loggedIn) user?.login.orEmpty() else "",
                    size = 52.dp,
                    githubAuth = githubAuth,
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (loggedIn) {
                        user?.name?.takeIf { it.isNotBlank() } ?: user?.login.orEmpty()
                    } else {
                        "未绑定 GitHub"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(2.dp))
                Text(
                    text = when {
                        loggedIn -> "@${user?.login.orEmpty()}"
                        githubAuth == null -> "账号服务未接线"
                        !githubAuth.isConfigured -> "未配置 GITHUB_OAUTH_CLIENT_ID"
                        else -> "登录后可将反馈以你的账号提交，不影响其它功能"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(8.dp))
            if (loggedIn) {
                LabeledStatusChip(text = "已绑定", tone = ChipTone.OK)
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = "去绑定",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
            Icon(
                imageVector = AbyssIcons.icon("arrow_forward"),
                contentDescription = "打开账号",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 设置分区子页公共页头（与 NavHub DetailHeader 同构；settings 模块独立持有）。 */
@Composable
internal fun SettingsDetailHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(AbyssIcons.icon("arrow_back"), contentDescription = "返回")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(AbyssIcons.icon("arrow_forward"), contentDescription = "返回")
            }
        }
    }
}

/**
 * 设置分区子页（FEAT-035 FR-003）：能力零删减重组 —— 全部既有设置项
 * 语义与行为逐字不变（FR-005 零回归底线）；未知 sectionId 诚实报错
 * （fail-closed，不猜）。
 */
@Composable
fun SettingsSectionScreen(
    sectionId: String,
    settings: SettingsRepository,
    updateManager: UpdateManager,
    versionName: String,
    launcherIcons: LauncherIconGateway,
    onClearPluginCache: () -> Unit,
    /**
     * N-UPD-005（FR-006）：共享镜像路由器（宿主 ServiceRegistry 单例注入）——
     * 更新分区镜像可选卡与插件中心共用 probeCache；null = 不渲染镜像卡
     * （缺省零破坏，双壳调用方均已接线）。
     */
    mirrorRouter: MirrorRouter? = null,
    onRestartOnboarding: (() -> Unit)?,
    /** N-EXP-002：统一会话日志（撤销中心数据源，app 壳注入全局单例）。 */
    sessionLog: SessionLog? = null,
    /** N-EXP-002：撤销回调（app 壳接 UndoCenter，返回人话结果）。 */
    onUndoEvent: (suspend (String) -> String)? = null,
    onBack: () -> Unit,
    // N-BG-001 §3.2：动态背景仓储注入（系统壁纸桥一键启动的源联动；
    // N-WP-009 v2 后壁纸与背景页/壁纸源总控卡下线，仅桥卡消费）。
    backgroundRepository: BackgroundRepository? = null,
    // N-UI-006：自定义壁纸状态注入（应用内壁纸控制器；app 壳单点接线）。
    wallpaper: InAppWallpaperController? = null,
    /** N-UI-008：深渊 HUD 独立主题控制器（独立 pref，不读写既有外观键；null = 不渲染该卡） */
    hudTheme: HudThemeController? = null,
    /** N-UI-005：外观三级详情页入口（app 壳 push Screen.AppearanceDetail）。 */
    onOpenAppearanceDetail: ((String) -> Unit)? = null,
    // 主题中心入口（设置 → 界面 → 主题汇聚页）。
    onOpenThemeHub: (() -> Unit)? = null,
    // GitHub 登录编排（设置 → 账号 / 反馈；null = 未接线诚实提示）。
    githubAuth: com.abyss.tools.core.github.GitHubAuthManager? = null,
    // 反馈分区未登录时「去绑定」直达账号分区（app 壳 push 同级设置子页）。
    onOpenAccountSection: (() -> Unit)? = null,
    // 作者公告内容仓（更新页「作者公告 / 本次更新内容」入口；null = 未接线不渲染）。
    announcements: com.abyss.tools.core.update.AnnouncementRepository? = null,
    /** N-NXS-001：归墟引擎摘要（null = 权限分区不渲染归墟卡）。 */
    nexusSummary: NexusPermissionSummary? = null,
    /** N-NXS-001：前往归墟控制台（app 壳 push 独立路由 Screen.Nexus，M4 起）。 */
    onOpenNexus: (() -> Unit)? = null,
    /** N-PRW-001：提权工作台派生态（null = 权限分区不渲染工作台卡）。 */
    workbench: WorkbenchState? = null,
    /** N-PRW-001：工作台行渲染所需的权限快照（与 workbench 同源同刻，app 壳注入）。 */
    workbenchSnapshot: PrivilegeSnapshot? = null,
    /** N-PRW-001：工作台「去授权」统一落点（app 壳 CapabilityGuideIntents 单点派发）。 */
    onOpenWorkbenchCapability: ((Capability) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        SettingsDetailHeader(
            title = SettingsSections.byId(sectionId)?.title ?: "设置",
            onBack = onBack,
        )
        when (sectionId) {
            SettingsSections.PERMISSION -> PermissionSectionPage(
                settings = settings,
                onRestartOnboarding = onRestartOnboarding,
                nexus = nexusSummary,
                onOpenNexus = onOpenNexus,
                workbench = workbench,
                workbenchSnapshot = workbenchSnapshot,
                onOpenWorkbenchCapability = onOpenWorkbenchCapability,
            )
            SettingsSections.APPEARANCE -> AppearanceSectionPage(
                settings = settings,
                launcherIcons = launcherIcons,
                onOpenAppearanceDetail = onOpenAppearanceDetail,
                backgroundRepository = backgroundRepository,
                wallpaper = wallpaper,
                hudTheme = hudTheme,
                onOpenThemeHub = onOpenThemeHub,
            )
            SettingsSections.ACCOUNT -> AccountSectionPage(githubAuth = githubAuth)
            SettingsSections.FEEDBACK -> FeedbackSectionPage(
                settings = settings,
                githubAuth = githubAuth,
                onOpenAccount = onOpenAccountSection,
            )
            SettingsSections.UPDATE -> UpdateSectionPage(
                settings = settings,
                updateManager = updateManager,
                versionName = versionName,
                onClearPluginCache = onClearPluginCache,
                mirrorRouter = mirrorRouter,
                announcements = announcements,
            )
            SettingsSections.ABOUT -> AboutSectionPage(
                versionName = versionName,
            )
            SettingsSections.SESSION -> if (sessionLog != null && onUndoEvent != null) {
                SessionSectionPage(
                    sessionLog = sessionLog,
                    onUndoEvent = onUndoEvent,
                )
            } else {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        text = "会话日志未初始化",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            // U3 收口（M3E 改版 §5 诊断中心行）：诊断时间线（ListItem 三行 +
            // 级别徽章 + 筛选 + FloatingToolbar 导出）
            SettingsSections.DIAGNOSTICS -> DiagnosticsSectionPage()
            else -> Column(Modifier.padding(20.dp)) {
                Text(
                    text = "未知设置分区：$sectionId",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * 归墟引擎设置区摘要（N-NXS-001 §2.1：归墟挂在设置 → 权限下）。
 *
 * 只携带相位 / Binder / uid 三个事实；控制台详情在 feature:shizukukit 二级页。
 */
data class NexusPermissionSummary(
    val phase: String,
    val binderAlive: Boolean,
    val uid: Int?,
)
