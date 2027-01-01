package com.abyss.tools.appearance

import android.content.Context
import android.net.Uri
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceParseResult
import com.abyss.tools.core.common.appearance.AppearanceRevisionHub
import com.abyss.tools.core.common.appearance.AppearanceSnapshot
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * N-APR-001 / ADR-022 D-1 · 外观快照发布器（宿主侧唯一发布点）。
 *
 * 职责：把工厂解析出的快照**先验签后发布**（parseAndValidate 全量自检，
 * fail-closed —— 校验不过绝不进 Hub / Provider，宁可让插件落 BASE），
 * revision 变化才 notifyChange（ContentObserver 实时刷新的触发源）。
 *
 * 线程模型：refresh 可能来自主线程组合（AppearancePublishObserver 的
 * SideEffect）或 Binder 线程（Provider.query 的兜底刷新）—— 全程
 * synchronized 串行化，读面（revision / payload）走 Volatile 快照。
 */
class AppearancePublisher(
    private val context: Context,
    private val snapshotProvider: () -> AppearanceSnapshot,
) {

    private val lock = Any()

    private var publishedRevision: String = ""
    private var publishedPayload: String = ""
    private var publishedSnapshot: AppearanceSnapshot? = null

    /** 最近一次成功发布的 revision（拉起提示经 AppearanceRevisionHub 广播）。 */
    val revision: String
        get() = synchronized(lock) { publishedRevision }

    /** 最近一次成功发布的完整载荷（Provider 兜底读取面；空串 = 尚未发布）。 */
    val payload: String
        get() = synchronized(lock) { publishedPayload }

    /**
     * 重建并发布快照；revision 未变化时不触发 notifyChange（幂等，
     * 避免观察者风暴）。发布失败（工厂异常 / 自检不过）→ 保留上一份
     * 已验证载荷并落诊断日志（fail-closed：旧好于坏，绝不带病下发）。
     */
    fun refresh() {
        val snapshot = try {
            snapshotProvider()
        } catch (t: Throwable) {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.GENERAL,
                subject = "appearance-publisher",
                message = "快照构建失败，保留上一份已验证载荷：${t.message ?: t.javaClass.simpleName}",
            )
            return
        }
        val payload = AppearanceContract.encodeWithRevision(snapshot)
        when (val check = AppearanceContract.parseAndValidate(payload, snapshot.issuedAtEpochMs, 0)) {
            is AppearanceParseResult.Ok -> Unit
            is AppearanceParseResult.Err -> {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "appearance-publisher",
                    message = "快照自检失败（${check.code.wire}），拒绝发布：${check.message}",
                )
                return
            }
        }
        val changed: Boolean
        synchronized(lock) {
            changed = payload != publishedPayload
            if (changed) {
                publishedPayload = payload
                publishedRevision = snapshot.revision
                publishedSnapshot = snapshot
            }
        }
        if (changed) {
            AppearanceRevisionHub.revision = snapshot.revision
            AppearanceRevisionHub.payloadJson = payload
            context.contentResolver.notifyChange(Uri.parse(AppearanceContract.URI), null)
        }
    }

    /**
     * H13 / FR-002 · 四装配点自检锚的比对目标：把当前 MaterialTheme 色板
     * 与「按同一设置重算的快照」比对，漂移落 DiagnosticsLog（不抛、不改
     * 导航 —— N-UI-009 状态上提纪律不动）。420ms HUD 换装过渡期的中间值
     * 可能产生瞬时漂移 —— 以「漂移状态翻转」为限流（每次换装至多两条）。
     */
    fun selfCheck(current: ColorScheme) {
        val snapshot = try {
            snapshotProvider()
        } catch (t: Throwable) {
            // 理由注释（sensitive_api）：自检锚绝不能成为崩溃源 —— 构建失败
            // 即放弃本轮比对（发布器 refresh 路径会另行记录根因）。
            return
        }
        val reference = snapshot.colors
        val drifted = listOf("primary", "background", "surface", "onSurface", "error").any { role ->
            val expected = reference[role]?.toLongOrNull(16)?.let { Color(it.toInt()) }
            // 理由注释（sensitive_api）：参考值缺失（坏快照）不构成「漂移」
            // 结论 —— 跳过比对，交由发布路径记录。
            expected != null && expected.toArgb() != colorRole(current, role).toArgb()
        }
        if (drifted != lastDriftLogged) {
            lastDriftLogged = drifted
            if (drifted) {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "appearance-selfcheck",
                    message = "装配点色板与快照工厂解析结果漂移" +
                        "（primary=${current.primary.hexOf()} / themeId=${snapshot.themeId}）",
                )
            }
        }
    }

    private var lastDriftLogged: Boolean = false

    private fun colorRole(scheme: ColorScheme, role: String): Color = when (role) {
        "primary" -> scheme.primary
        "background" -> scheme.background
        "surface" -> scheme.surface
        "onSurface" -> scheme.onSurface
        "error" -> scheme.error
        // 理由注释（sensitive_api）：角色名来自本文件常量清单，兜底分支
        // 不可达；诚实回 transparent 让比对判定为漂移并留痕。
        else -> Color.Transparent
    }

    private fun Color.hexOf(): String = "%08X".format(toArgb())
}
