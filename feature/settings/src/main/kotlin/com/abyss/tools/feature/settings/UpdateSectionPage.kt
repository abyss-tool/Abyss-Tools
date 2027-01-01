// 更新分区页（检查状态机 / 自更新整包流 / 更新卡 / 变更日志对话框）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.MirrorCatalog
import com.abyss.tools.core.common.UpdateMode
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import com.abyss.tools.core.designsystem.component.AbyssWavyProgress
import com.abyss.tools.core.update.DownloadSpeedMeter
import com.abyss.tools.core.update.formatMirrorSpeed
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.update.ChainVerdict
import com.abyss.tools.core.update.ChangelogManifest
import com.abyss.tools.core.update.InstallExpectation
import com.abyss.tools.core.update.InstallExpectationViolation
import com.abyss.tools.core.update.MirrorRouter
import com.abyss.tools.core.update.PatchInfo
import com.abyss.tools.core.update.PlannedUpdate
import com.abyss.tools.core.update.UpdateCheckResult
import com.abyss.tools.core.update.UpdateFailureClassifier
import com.abyss.tools.core.update.UpdateManager
import com.abyss.tools.core.update.UpdateModeResolver
import com.abyss.tools.core.update.UpdatePlan
import com.abyss.tools.core.update.UpdateTracer
import com.abyss.tools.core.update.VersionManifest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.HudSnackbarHost
import java.io.File
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private sealed interface CheckUi {
    data object Idle : CheckUi
    data object Checking : CheckUi
    data object UpToDate : CheckUi
    data class Available(
        val manifest: VersionManifest,
        val patchApplicable: Boolean,
        /** BUG-P1（补丁更新排查报告 §三）：可用补丁不再在映射时丢弃。 */
        val patch: PatchInfo? = null,
        /** P0 硬卡死修复（N-UPD-004 0.4）：补丁链全路径 —— 调用方沿链一次
         * 合成到终态后安装（首跳中间产物会被期望门禁拒且旧链无回退）。 */
        val patchChain: List<PatchInfo> = emptyList(),
        /**
         * N-UPD-005：模式裁决后的执行计划（文案 / 按钮形态 / 下载分支的
         * 单一事实源）；null = 尚未裁决（防御性兜底，展示按 AUTO 口径）。
         */
        val plan: UpdatePlan? = null,
    ) : CheckUi
    data class Failed(val message: String) : CheckUi
}

/** 自更新整包下载安装阶段。 */
private enum class SelfUpdatePhase { IDLE, DOWNLOADING, INSTALLING, DONE, FAILED }

@Composable
internal fun UpdateSectionPage(
    settings: SettingsRepository,
    updateManager: UpdateManager,
    versionName: String,
    onClearPluginCache: () -> Unit,
    // N-UPD-005（FR-006）：镜像可选进更新分区 —— 宿主注入共享路由器
    // （probeCache 互通）；缺省 null 时镜像卡不渲染（旧调用零破坏）。
    mirrorRouter: MirrorRouter? = null,
    // 作者公告 / 本次更新内容（更新后首启序列的复看入口；null = 未接线不渲染）。
    announcements: com.abyss.tools.core.update.AnnouncementRepository? = null,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var checkUi by remember { mutableStateOf<CheckUi>(CheckUi.Idle) }

    // N-UPD-005：最近一次 Available 结果（模式切换时就地重裁决，零网络重查）。
    var lastAvailable by remember { mutableStateOf<UpdateCheckResult.Available?>(null) }

    // ── 更新日志查看 ─────────────────────────────────────────────────
    var showChangelog by remember { mutableStateOf(false) }
    var changelogState by remember { mutableStateOf<UiState<ChangelogManifest>>(UiState.Loading) }
    val openChangelog: () -> Unit = {
        showChangelog = true
        scope.launch {
            changelogState = updateManager.fetchChangelog().toUiState()
        }
    }

    // ── 自更新整包流水线 ─────────────────────────────────────────────
    var selfPhase by remember { mutableStateOf(SelfUpdatePhase.IDLE) }
    var selfProgress by remember { mutableFloatStateOf(-1f) }
    var selfSpeedBps by remember { mutableLongStateOf(-1L) }
    var selfFailure by remember { mutableStateOf<String?>(null) }
    // N-UPD-004（P4）：分阶段进度文本（清单 → 下载 → 校验 → 增量合成 → 安装）
    var selfStage by remember { mutableStateOf<String?>(null) }
    // 实时下载吞吐（补丁 / 整包共用一个计量器，换跳自动重基准）
    val speedMeter = remember { DownloadSpeedMeter() }
    val context = LocalContext.current

    // ── N-UPD-005（§5.8 可观测）：更新会话 tracer（诊断中心 UPDATE_CHECK
    //    时间线可查 updateMode / updatePlan / deliveryPatch / mirrorId /
    //    fallbackReason ——「说好的补丁究竟走了哪条路」就地可证）。
    val tracer = remember { UpdateTracer(source = "self-update") }
    // N-UPD-006（Phase 0 基线采集）：核心层整包校验 / 补丁合成耗时事件汇入本会话
    // tracer —— verify_ms 与合成耗时是「差分是否比整包更快」的决策口径。
    DisposableEffect(updateManager) {
        updateManager.eventListener = tracer::emit
        onDispose { updateManager.eventListener = null }
    }

    /** 本机安装包基线可得（ARC-008：Android 依赖隔离在调用点，core 纯 JVM）。 */
    fun baseApkAvailable(): Boolean = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
            .applicationInfo?.sourceDir?.let(::File)?.isFile == true
    }.getOrDefault(false)

    /** 当前镜像偏好 id（诊断 extra 用；auto 或锁定镜像 id）。 */
    fun currentMirrorId(): String {
        val pref = settings.downloadMirror
        return if (pref == MIRROR_AUTO) MIRROR_AUTO else MirrorCatalog.byId(pref)?.id ?: MIRROR_AUTO
    }

    val downloadAndInstall: () -> Unit = {
        val state = checkUi as? CheckUi.Available
        val download = state?.manifest?.download
        // N-UPD-005：plan 即执行计划（chainUsable 判据已上移 UpdateModeResolver，
        // UI 不再内联三条件 —— 杜绝 UI 与 core 两处漂移）。
        val plan = state?.plan
        val busy = selfPhase == SelfUpdatePhase.DOWNLOADING ||
            selfPhase == SelfUpdatePhase.INSTALLING
        if (state != null && plan != null && !busy && !plan.isUnavailable) {
            selfPhase = SelfUpdatePhase.DOWNLOADING
            selfFailure = null
            selfSpeedBps = -1L
            speedMeter.reset()
            selfStage = "清单已验签，准备下载" // keep-text: N-UPD-004 阶段进度（清单阶段）
            scope.launch {
                // v0.7.8 管线：下载（.part 断点续传 + 原子落盘）→ SHA-256
                // 内聚校验（失败即弃缓存，不留 30 MB 坏文件占坑）→ 缓存命中
                // 秒回（安装失败重试不重付流量）；期望门禁在网关侧 ——
                // APK versionCode 必须与通道清单一致 + 拒绝降级包。
                val expectation = InstallExpectation(
                    expectedVersionCode = state.manifest.versionCode.toLong(),
                )
                // P0 硬卡死修复（N-UPD-004 0.4）：期望违约回退闩 —— 只允许
                // 自动改走整包一次；若整包也违约（通道级资产错位），如实
                // 失败展示，绝不无限「回退→安装→回退」循环。
                // Kotlin 局部函数不允许前向引用：installVerified 回退调用
                // 后声明的 downloadWholePackage 经由此变量间接分发。
                var expectationFallbackUsed = false
                var fallbackToWholePackage: suspend () -> Unit = {}
                suspend fun installVerified(file: File) {
                    selfPhase = SelfUpdatePhase.INSTALLING
                    val installStartedAt = System.currentTimeMillis()
                    tracer.installStarted()
                    val result = withContext(Dispatchers.IO) {
                        updateManager.installApk(file, expectation)
                    }
                    result
                        .onSuccess {
                            tracer.installCompleted(System.currentTimeMillis() - installStartedAt)
                            selfPhase = SelfUpdatePhase.DONE
                        }
                        .onFailure {
                            // P0 硬卡死修复（N-UPD-004 0.4）：装前期望违约（清单
                            // 声明与 APK 版本不一致）不再死胡同 —— 同一清单的
                            // 整包资产与声明恒一致，自动回退整包下载即自救
                            //（v0.11.89 → v0.11.91 跨版本链首跳被拒且无回退
                            // 的事故复盘；其余安装失败仍如实展示人话原因）。
                            // N-UPD-005：期望违约自动回退整包只属 AUTO（plan.
                            // allowSilentFallback）—— PATCH 模式同归 FAILED +
                            // 显式「改用完整包」，杜绝「用户选补丁被静默改整包」
                            // （R7）。
                            if (it is InstallExpectationViolation && !expectationFallbackUsed &&
                                plan.allowSilentFallback
                            ) {
                                expectationFallbackUsed = true
                                tracer.planFallback("装前期望违约", plan.mode.storageKey)
                                selfPhase = SelfUpdatePhase.DOWNLOADING
                                selfStage = "版本校验未过，改走整包下载" // keep-text: N-UPD-004 阶段进度（期望违约回退）
                                fallbackToWholePackage()
                            } else {
                                tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                                selfPhase = SelfUpdatePhase.FAILED
                                // BUG-P0(补丁更新排查报告 §三):原始 message(含
                                // status=-2147483648 之类)直出 —— 改经分类器映射
                                // 为人话 + 可行动提示(UpdateFailureClassifier 的
                                // INSTALL_* 映射此前全仓无调用点)
                                selfFailure = UpdateFailureClassifier
                                    .classify(it).formatUserMessage()
                            }
                        }
                }
                suspend fun downloadWholePackage() {
                    val dl = download ?: run {
                        // 通道只有补丁资产而无整包时的诚实兜底文案
                        tracer.failed(
                            UpdateFailureClassifier.classify(
                                IllegalStateException("通道未发布整包资产，且增量合成不可用"),
                            ),
                            currentMirrorId(),
                        )
                        selfPhase = SelfUpdatePhase.FAILED
                        selfFailure = "通道未发布整包资产，且增量合成不可用 —— 请稍后重试" // keep-text: 错误：fail-closed 兼底反馈（无整包资产时的人话提示）
                        return
                    }
                    val stageBase = "下载整包（镜像择优 / 断点续传）" // keep-text: N-UPD-004 阶段进度（下载）
                    selfStage = stageBase
                    speedMeter.reset()
                    val dlStartedAt = System.currentTimeMillis()
                    tracer.downloadStarted(currentMirrorId(), dl.sizeBytes)
                    updateManager.downloadVerifiedApk(dl) { read, total ->
                        selfProgress = if (total > 0) read.toFloat() / total else -1f
                        speedMeter.onProgress(read)?.let { selfSpeedBps = it }
                    }.onSuccess { file ->
                        tracer.downloadCompleted(
                            currentMirrorId(), file.length(),
                            System.currentTimeMillis() - dlStartedAt, 0,
                        )
                        selfStage = "校验完成，提交安装" // keep-text: N-UPD-004 阶段进度（校验→安装）
                        installVerified(file)
                    }
                        .onFailure {
                            tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                            selfPhase = SelfUpdatePhase.FAILED
                            selfFailure = UpdateFailureClassifier
                                .classify(it).formatUserMessage()
                        }
                }
                // 间接分发接线（installVerified → downloadWholePackage 的后向
                // 引用经 fallbackToWholePackage 变量；赋值先于任何调用发生）。
                fallbackToWholePackage = { downloadWholePackage() }
                // N-UPD-005（§4.2 矩阵）：分支单一事实源 = UpdatePlan ——
                // AUTO 保持既有自动回退语义（allowSilentFallback=true）；
                // PATCH 失败不静默改走整包（R7「可选」语义），人话原因 +
                // FAILED 分支显式「改用完整包」动作；FULL 不碰补丁资产。
                when {
                    plan.isPatchChain -> {
                        val baseApk = context.packageManager
                            .getPackageInfo(context.packageName, 0)
                            .applicationInfo?.sourceDir?.let(::File)
                        if (baseApk == null) {
                            if (plan.allowSilentFallback) {
                                tracer.planFallback("无法定位本机安装包基线", plan.mode.storageKey)
                                downloadWholePackage()
                            } else {
                                tracer.failed(
                                    UpdateFailureClassifier.classify(
                                        IllegalStateException("无法定位本机安装包基线"),
                                    ),
                                    currentMirrorId(),
                                )
                                selfPhase = SelfUpdatePhase.FAILED
                                selfFailure = "无法定位本机安装包基线，无法合成增量补丁" // keep-text: 错误：PATCH 模式无基线时的人话提示
                            }
                        } else {
                            val stageBase = if (plan.chain.size > 1) {
                                "下载增量补丁链并逐跳合成（${plan.chain.size} 跳）" // keep-text: N-UPD-004 阶段进度（多跳链合成）
                            } else {
                                "下载增量补丁并合成（vcdiff）" // keep-text: N-UPD-004 阶段进度（增量合成）
                            }
                            selfStage = stageBase
                            speedMeter.reset()
                            val chainStartedAt = System.currentTimeMillis()
                            tracer.downloadStarted(currentMirrorId(), plan.sizeBytes)
                            updateManager.downloadAndSynthesizeChain(
                                chain = plan.chain,
                                // 终态双重锚点：通道整包摘要（version.json.download
                                // .sha256）；链尾 targetSha256 已在跳内校验，此处再对齐
                                // 整包声明，防清单漂移（都缺时链内已拒绝合成）。
                                finalSha256 = download?.sha256 ?: plan.chain.last().targetSha256 ?: "",
                                finalSizeBytes = download?.sizeBytes ?: 0L,
                                baseApk = baseApk,
                            ) { read, total ->
                                selfProgress = if (total > 0) read.toFloat() / total else -1f
                                speedMeter.onProgress(read)?.let { selfSpeedBps = it }
                            }.onSuccess { synthesized ->
                                tracer.downloadCompleted(
                                    currentMirrorId(), synthesized.length(),
                                    System.currentTimeMillis() - chainStartedAt, 0,
                                )
                                selfFailure = null
                                selfStage = "合成完成，提交安装" // keep-text: N-UPD-004 阶段进度（合成→安装）
                                installVerified(synthesized)
                            }.onFailure {
                                if (plan.allowSilentFallback) {
                                    tracer.planFallback("增量合成失败", plan.mode.storageKey)
                                    selfPhase = SelfUpdatePhase.DOWNLOADING
                                    selfStage = "合成失败，回退整包下载" // keep-text: N-UPD-004 阶段进度（回退）
                                    downloadWholePackage()
                                } else {
                                    // PATCH：不静默改走整包（用户知情后自行切换）。
                                    tracer.failed(UpdateFailureClassifier.classify(it), currentMirrorId())
                                    selfPhase = SelfUpdatePhase.FAILED
                                    selfFailure = UpdateFailureClassifier
                                        .classify(it).formatUserMessage()
                                }
                            }
                        }
                    }

                    plan.isFullApk -> downloadWholePackage()
                    // UNAVAILABLE：主按钮已禁用（防御性不触发任何下载）。
                    else -> Unit
                }
            }
        }
    }

    // N-UPD-005（FR-001/002）：模式切换就地重裁决 —— UpdateModeResolver 是
    // 纯函数，直接用最近一次 Available 结果重算 plan，零网络重查、零重启。
    val onModeChange: (UpdateMode) -> Unit = { mode ->
        settings.updateMode = mode
        val available = lastAvailable
        val state = checkUi as? CheckUi.Available
        if (available != null && state != null) {
            val newPlan = UpdateModeResolver.resolve(
                mode = mode,
                result = available,
                delivery = available.manifest.delivery,
                baseApkAvailable = baseApkAvailable(),
            )
            checkUi = state.copy(plan = newPlan)
            // 模式变了，失败态清零（新计划可能重新可用，例：PATCH 失败 → 切 FULL）。
            if (selfPhase == SelfUpdatePhase.FAILED) {
                selfPhase = SelfUpdatePhase.IDLE
                selfFailure = null
            }
            tracer.modeResolved(
                mode = mode.storageKey,
                plan = newPlan.kind.name,
                deliveryPatch = available.manifest.delivery?.patch,
                mirrorId = currentMirrorId(),
                planReason = newPlan.reason,
                chainUsable = newPlan.chainVerdict == ChainVerdict.USABLE,
                chainReject = newPlan.chainVerdict
                    .takeIf { it != ChainVerdict.USABLE }?.storageKey,
                chainHops = newPlan.chainHops,
            )
        }
    }

    val checkUpdate: () -> Unit = {
        if (checkUi !is CheckUi.Checking) {
            checkUi = CheckUi.Checking
            selfPhase = SelfUpdatePhase.IDLE
            selfFailure = null
            selfStage = "拉取并验签通道清单" // keep-text: N-UPD-004 阶段进度（清单）
            scope.launch {
                tracer.start()
                val checkStartedAt = System.currentTimeMillis()
                // N-UPD-005：检查 + 模式裁决一步到位（core 层单点裁决，
                // UI 不再内联 chainUsable 三判据）。
                val planned: PlannedUpdate = updateManager.plan(
                    AppInfo.version,
                    settings.updateMode,
                    baseApkAvailable = baseApkAvailable(),
                )
                val checkLatencyMs = System.currentTimeMillis() - checkStartedAt
                val mirrorId = currentMirrorId()
                lastAvailable = planned.check as? UpdateCheckResult.Available
                checkUi = when (val r = planned.check) {
                    is UpdateCheckResult.UpToDate -> {
                        tracer.indexFetched(mirrorId, checkLatencyMs)
                        tracer.signatureVerified(mirrorId)
                        CheckUi.UpToDate
                    }
                    is UpdateCheckResult.Available -> {
                        val plan = planned.plan ?: UpdateModeResolver.resolve(
                            settings.updateMode, r, baseApkAvailable = baseApkAvailable(),
                        )
                        // 检查链埋点收口：清单/裁决与验签事件落齐，日志不再
                        // 停在 CHECK_STARTED（无法区分用户没点下载与链路
                        // 静默挂了）。先 INDEX_FETCHED（含裁决）后验签。
                        tracer.modeResolved(
                            mode = settings.updateMode.storageKey,
                            plan = plan.kind.name,
                            deliveryPatch = r.manifest.delivery?.patch,
                            mirrorId = mirrorId,
                            planReason = plan.reason,
                            chainUsable = plan.chainVerdict == ChainVerdict.USABLE,
                            chainReject = plan.chainVerdict
                                .takeIf { it != ChainVerdict.USABLE }?.storageKey,
                            chainHops = plan.chainHops,
                            latencyMs = checkLatencyMs,
                        )
                        tracer.signatureVerified(mirrorId)
                        CheckUi.Available(
                            manifest = r.manifest,
                            patchApplicable = r.patchApplicable,
                            patch = r.patch,
                            patchChain = r.patchChain,
                            plan = plan,
                        )
                    }

                    is UpdateCheckResult.Failed -> {
                        tracer.failed(UpdateFailureClassifier.classify(r.error), mirrorId)
                        CheckUi.Failed(
                            r.error.message ?: r.error.javaClass.simpleName
                        )
                    }
                }
                settings.lastCheckAt = System.currentTimeMillis()
                settings.lastCheckSummary = when (val state = checkUi) {
                    CheckUi.UpToDate -> "已是最新（v${AppInfo.VERSION_NAME}）"
                    is CheckUi.Available -> "发现 v${state.manifest.versionName}"
                    is CheckUi.Failed -> "检查失败：${state.message}"
                    else -> "—"
                }
                selfStage = null
                // N-UPD-004 v3（v0.12.20）· 实验下线裁决：检查到新版本后的
                // WiFi 闲时预热（prefetchBest）随实验链移除 —— 回退 v0.11.49
                // 基线行为（用户点击「下载并安装」才发生下载，零后台流量）。
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 作者公告 / 本次更新内容 / 清除已读（更新后首启序列的复看入口）
            announcements?.let { WhatsNewSettingsCard(settings = settings, announcements = it, updateManager = updateManager) }
            SectionHeader(title = "补丁更新")
            Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                UpdateSectionCard(
                    checkUi = checkUi,
                    settings = settings,
                    selfPhase = selfPhase,
                    selfProgress = selfProgress,
                    selfSpeedBps = selfSpeedBps,
                    selfFailure = selfFailure,
                    selfStage = selfStage,
                    onCheck = checkUpdate,
                    onDownloadAndInstall = downloadAndInstall,
                    onOpenChangelog = openChangelog,
                    // N-UPD-005：模式三档 + plan 驱动文案 / 按钮 / 失败分支。
                    onModeChange = onModeChange,
                    onSwitchToFull = {
                        // PATCH 失败后的显式自救动作：切 FULL 并立即重新触发
                        //（用户知情，非静默改道 —— R7 语义收口）。
                        onModeChange(UpdateMode.FULL)
                        downloadAndInstall()
                    },
                )
            }

            // N-UPD-005（FR-006）：更新分区的镜像可选 —— 与插件中心共用同一
            // 偏好（settings.downloadMirror）与同一路由器（probeCache 互通），
            // 选择即刻生效（MirrorRouter 经 provider 闭包实时读取）。
            if (mirrorRouter != null) {
                SectionHeader(title = "下载通道")
                Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                    MirrorPickerCard(
                        mirrorRouter = mirrorRouter,
                        preference = settings.downloadMirror,
                        onPreference = { settings.downloadMirror = it },
                    )
                }
            }

            SectionHeader(title = "插件")
            Box(Modifier.fillMaxWidth().entranceStagger(2)) {
                PluginSectionCard(
                    onClearPluginCache = {
                        onClearPluginCache()
                        // 清的是磁盘目录，界面上零可见变化 —— 不补一句确认，
                        // 用户无法判断动作是否生效。
                        scope.launch { snackbarHostState.showSnackbar("插件缓存已清除") }
                    },
                )
            }
        }

        HudSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (showChangelog) {
        ChangelogDialog(
            state = changelogState,
            onDismiss = { showChangelog = false },
            onRetry = {
                scope.launch {
                    changelogState = UiState.Loading
                    changelogState = updateManager.fetchChangelog().toUiState()
                }
            },
        )
    }
}

@Composable
private fun UpdateSectionCard(
    checkUi: CheckUi,
    settings: SettingsRepository,
    selfPhase: SelfUpdatePhase,
    selfProgress: Float,
    selfSpeedBps: Long = -1L,
    selfFailure: String?,
    selfStage: String? = null,
    onCheck: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onOpenChangelog: () -> Unit,
    // N-UPD-005（FR-001/003）：模式三档就地切换（下一次检查 / 当前计划即时生效）。
    onModeChange: (UpdateMode) -> Unit,
    // N-UPD-005（FR-003）：PATCH 失败后的显式「改用完整包」动作。
    onSwitchToFull: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "更新渠道",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            when (checkUi) {
                CheckUi.Checking -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                CheckUi.UpToDate -> LabeledStatusChip("已是最新", ChipTone.OK)
                is CheckUi.Available -> LabeledStatusChip("有新版本", ChipTone.WARN)
                is CheckUi.Failed -> LabeledStatusChip("失败", ChipTone.ERROR)
                CheckUi.Idle -> LabeledStatusChip("待检查", ChipTone.NEUTRAL)
            }
        }
        Spacer(Modifier.size(8.dp))
        InfoRow(label = "发布仓", value = AbyssChannels.RELEASE_REPO)
        InfoRow(label = "清单", value = "version.json / patches.json / changelog.json")
        val mirrorLabel = when (settings.downloadMirror) {
            MIRROR_AUTO -> "自动（吞吐择优）"
            MirrorCatalog.DIRECT.id -> "${MirrorCatalog.DIRECT.label}（国外）"
            else -> MirrorCatalog.byId(settings.downloadMirror)?.let {
                "${it.label}（${it.regionLabel}）"
            } ?: "自动（吞吐择优）"
        }
        InfoRow(label = "下载通道", value = mirrorLabel)
        // N-UPD-004 v3（v0.12.20）· 实验下线裁决：「下载方案：自动检测」
        // 信息行随加速实验移除 —— 下载方式回退 v0.11.49 基线（单连接
        // 断点续传 + 整包缓存命中秒回 + 跨版本补丁链一次合成）。
        InfoRow(label = "当前版本", value = "v${AppInfo.VERSION_NAME}（${AppInfo.VERSION_CODE}）")

        // ── N-UPD-005：更新方式三档（自动 / 优先补丁 / 完整包）────────
        //   选择即刻持久化 + 当前已检出的 Available 就地重裁决（零网络）。
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "更新方式",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            LabeledStatusChip(
                text = when (settings.updateMode) {
                    UpdateMode.AUTO -> "自动"
                    UpdateMode.PATCH -> "优先补丁"
                    UpdateMode.FULL -> "完整包"
                },
                tone = ChipTone.INFO,
            )
        }
        Spacer(Modifier.size(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            UpdateMode.entries.forEachIndexed { index, mode ->
                HudSegmentedButton(
                    selected = settings.updateMode == mode,
                    onClick = { onModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, UpdateMode.entries.size),
                    label = {
                        Text(
                            when (mode) {
                                UpdateMode.AUTO -> "自动"
                                UpdateMode.PATCH -> "优先补丁"
                                UpdateMode.FULL -> "完整包"
                            },
                        )
                    },
                )
            }
        }

        // 通道交付声明（发布侧 delivery 元数据；旧清单无此字段则不展示）。
        (checkUi as? CheckUi.Available)?.manifest?.delivery?.let { delivery ->
            InfoRow(
                label = "通道交付",
                value = if (delivery.patch) {
                    if (delivery.patchFromTag != null) "补丁 + 整包（自 ${delivery.patchFromTag}）"
                    else "补丁 + 整包"
                } else {
                    "整包"
                },
            )
        }
        val time = settings.lastCheckAt
        InfoRow(
            label = "上次检查",
            value = if (time > 0) {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
            } else {
                "尚未检查"
            } + " · ${settings.lastCheckSummary}",
        )

        val available = checkUi as? CheckUi.Available
        // N-UPD-005（FR-009）：详情文案与实际执行策略一致 —— plan 驱动；
        // 旧「vcdiff 尚未接入」口径已删除（合成引擎 v0.12 起已接入）。
        val detail = when {
            selfPhase != SelfUpdatePhase.IDLE && selfPhase != SelfUpdatePhase.FAILED -> null
            checkUi is CheckUi.Checking -> "正在读取发布仓 version.json…"
            checkUi is CheckUi.UpToDate -> "当前已是通道最新版本。"
            available != null -> buildString {
                append("发现 v")
                append(available.manifest.versionName)
                append("：")
                append(available.manifest.notes ?: "（未附说明）")
                append(" · ")
                val plan = available.plan
                append(
                    when {
                        plan == null -> if (available.patchApplicable) {
                            "含增量补丁资产，将优先合成后安装"
                        } else {
                            "本次为整包更新（通道暂无增量补丁资产）"
                        }
                        plan.isUnavailable -> plan.reason ?: "通道暂无可用更新资产"
                        plan.isPatchChain -> "增量补丁可用（${plan.chain.size} 跳合成后安装）"
                        else -> "本次为整包覆盖更新"
                    }
                )
            }

            checkUi is CheckUi.Failed ->
                "检查失败：${(checkUi as CheckUi.Failed).message}"

            else -> null
        }
        if (detail != null) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // N-UPD-004（P4）：分阶段进度文本（与 SelfUpdateUi 的阶段条互补）
        if (selfStage != null) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = selfStage,
                style = MaterialTheme.typography.labelMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurfaceVariant）
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ── 自更新整包流水线（下载 → 校验 → PackageInstaller 安装）────
        if (available != null) {
            Spacer(Modifier.size(10.dp))
            SelfUpdateUi(
                phase = selfPhase,
                progress = selfProgress,
                speedBps = selfSpeedBps,
                failure = selfFailure,
                plan = available.plan,
                downloadUrl = available.manifest.download?.url,
                sizeBytes = available.manifest.download?.sizeBytes ?: 0L,
                onInstall = onDownloadAndInstall,
                onSwitchToFull = onSwitchToFull,
            )
        }

        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
            Button(onClick = onCheck, enabled = checkUi !is CheckUi.Checking) {
                Text("检查更新")
            }
            Spacer(Modifier.size(10.dp))
            OutlinedButton(onClick = onOpenChangelog) { Text("更新日志") }
        }
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "启动时自动检查",
                style = MaterialTheme.typography.bodySmall,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.checkOnLaunch,
                onCheckedChange = { settings.checkOnLaunch = it },
            )
        }
    }
}

@Composable
private fun SelfUpdateUi(
    phase: SelfUpdatePhase,
    progress: Float,
    speedBps: Long = -1L,
    failure: String?,
    // N-UPD-005：执行计划 —— 按钮 / 阶段文案 / 失败分支的单一事实源。
    plan: UpdatePlan?,
    downloadUrl: String?,
    sizeBytes: Long,
    onInstall: () -> Unit,
    // N-UPD-005（FR-003）：PATCH 失败后的显式「改用完整包」动作。
    onSwitchToFull: () -> Unit,
) {
    Column {
        when (phase) {
            SelfUpdatePhase.IDLE -> {
                when {
                    // PATCH 档链不可用：不渲染整包按钮（防误触发整包下载），
                    // 人话原因 + 显式切模式入口。
                    plan?.isUnavailable == true -> Column {
                        Text(
                            text = plan.reason ?: "通道暂无可用更新资产",
                            style = MaterialTheme.typography.bodySmall,
                            // N-UI-002 FR-003：行主文本显式取色（onSurfaceVariant）
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(modifier = Modifier.hudRightHand(), onClick = onSwitchToFull) { Text("改用完整包更新") }
                    }

                    plan?.isPatchChain == true -> Button(
                        modifier = Modifier.hudRightHand(), // §25 深度自检：右舷（同卡「改用完整包更新」键）
                        onClick = onInstall,
                    ) {
                        Text(
                            if (plan.sizeBytes > 0) {
                                "下载并安装补丁（${humanizeBytes(plan.sizeBytes)}）"
                            } else {
                                "下载并安装补丁"
                            }
                        )
                    }

                    else -> if (downloadUrl != null) {
                        Button(
                            modifier = Modifier.hudRightHand(), // §25 深度自检：右舷（补丁链 / 整包两支同口径）
                            onClick = onInstall,
                        ) {
                            Text(
                                if (sizeBytes > 0) {
                                    "下载并安装整包（${humanizeBytes(sizeBytes)}）"
                                } else {
                                    "下载并安装整包"
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "通道尚未发布 APK 资产（download 为空）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SelfUpdatePhase.DOWNLOADING -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        // N-UPD-005（FR-009）：阶段文案与实际管线一致 —— 补丁链
                        // 下载不再谎称「下载整包」。
                        if (plan?.isPatchChain == true) {
                            if (plan.chain.size > 1) {
                                "下载增量补丁…（${plan.chain.size} 跳一次合成）"
                            } else {
                                "下载增量补丁…（合成后安装）"
                            }
                        } else {
                            "下载整包…（中断自动续传）"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        // N-UI-002 FR-003：进度叙述显式取色（onSurfaceVariant）
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (speedBps >= 0) {
                        Spacer(Modifier.size(8.dp))
                        LabeledStatusChip(formatMirrorSpeed(speedBps), ChipTone.INFO)
                    }
                }
                if (progress >= 0f) {
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // U2（M3E 改版 §5）：整包下载长任务 → 波浪进度
                    AbyssWavyProgress(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    Spacer(Modifier.size(6.dp))
                    AbyssWavyProgress(modifier = Modifier.fillMaxWidth())
                }
            }

            SelfUpdatePhase.INSTALLING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "校验通过 · 提交系统安装器（确认页如弹出请允许）…",
                    style = MaterialTheme.typography.bodySmall,
                    // N-UI-002 FR-003：进度叙述显式取色（onSurfaceVariant）
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SelfUpdatePhase.DONE -> Text(
                "安装完成，重启后生效",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )

            SelfUpdatePhase.FAILED -> Column {
                Text(
                    text = failure ?: "安装失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hudRightHanded()) { Spacer(Modifier.weight(1f)) } // §22 按键右手位（HUD 开启态推至行尾右舷）
                    if (downloadUrl != null) {
                        Button(onClick = onInstall) { Text("重试下载并安装") }
                    }
                    // N-UPD-005：PATCH 模式失败不静默回退 —— 用户知情后自行
                    // 切整包（R7 语义收口；FULL/AUTO 模式下不渲染）。
                    if (plan != null && plan.mode == UpdateMode.PATCH && downloadUrl != null) {
                        OutlinedButton(onClick = onSwitchToFull) { Text("改用完整包") }
                    }
                }
            }
        }
    }
}

/** 更新日志弹层：latest + history 全量条目（标题 / 日期 / 要点）。 */
@Composable
private fun ChangelogDialog(
    state: UiState<ChangelogManifest>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("更新日志") },
        text = {
            when (state) {
                is UiState.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                    LoadingState("正在读取发布仓 changelog.json…")
                }

                is UiState.Error -> Column {
                    Text(
                        text = "更新日志拉取失败：${state.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    TextButton(modifier = Modifier.hudRightHand(), onClick = onRetry) { Text("重试") }
                }

                is UiState.Data -> Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (state.value.entries.isEmpty()) {
                        Text(
                            "通道暂无更新日志条目。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.value.entries.forEachIndexed { index, entry ->
                        if (index > 0) {
                            Spacer(Modifier.size(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.size(10.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "v${entry.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            entry.date?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        entry.title?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        entry.notes.forEach { note ->
                            Text(
                                text = "· $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
