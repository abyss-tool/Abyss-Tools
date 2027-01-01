package com.abyss.tools.core.privilege

/**
 * 会话授权模式（ADR-020 D-4 / Q-26 双读窗口）。
 *
 * 「授权点」指谁持有特权授权动作。迁移前全生态的唯一授权点是能力提供方插件
 * 自己（`abyss-plugin-linux` 的 `shizuku.ownAuth=true`）；迁移后授权点收回宿主，
 * 插件只消费宿主经归墟签发的 grant。两种模式在双读窗口内并存：
 *
 * - [LEGACY_OWN_AUTH]：提供方仍自行持有授权（manifest `shizuku.ownAuth=true`）。
 *   宿主不前置取权，行为与迁移前一致；窗口关闭后 fail-closed 并提示升级插件。
 * - [HOST_GRANT]：提供方不再持有授权，会话签发前必须先经宿主 [PrivilegeClient]
 *   取得归墟 grant —— 授权动作只此一处（`NexusGrantIssuer`）。
 */
enum class SessionAuthMode {
    LEGACY_OWN_AUTH,
    HOST_GRANT,
    ;

    companion object {
        /**
         * 由能力提供方的 `shizuku.ownAuth` 声明推导授权模式。
         *
         * 显式声明 `ownAuth=true` 才算旧授权点；未声明或声明为 false 的提供方一律
         * 按 [HOST_GRANT] 处理（不猜、不默认放行）。索引缺失该提供方时传入 null，
         * 同样落到 [HOST_GRANT] —— 找不到授权声明就不能当作「插件自己会授权」。
         */
        fun ofProviderOwnAuth(ownAuth: Boolean?): SessionAuthMode =
            if (ownAuth == true) LEGACY_OWN_AUTH else HOST_GRANT
    }
}

/** 授权点拒绝原因（稳定枚举，错误码与人话文案见 [HostGrantDecision.Denied]）。 */
enum class HostGrantDeny {
    /** 宿主未装配归墟取权口径，无法由宿主授权。 */
    NEXUS_UNAVAILABLE,

    /** 归墟取权被拒（未就绪 / 未授权 / 能力不足 / 身份不符）。 */
    NEXUS_DENIED,

    /** 双读窗口已关闭，提供方仍是旧授权点。 */
    PLUGIN_UPGRADE_REQUIRED,
}

/** 授权点裁决结果。 */
sealed interface HostGrantDecision {
    /**
     * 放行。[nexusGrant] 在 [HOST_GRANT] 模式下非空（已取权）；[LEGACY_OWN_AUTH]
     * 模式下恒为 null（授权动作在插件自己那边，宿主不代持）。
     */
    data class Authorized(
        val mode: SessionAuthMode,
        val nexusGrant: NexusGrant?,
    ) : HostGrantDecision {
        companion object {
            /**
             * 双读窗口内的旧授权点放行凭证（无归墟 grant）。
             *
             * 只作为 [SessionGrantIssuer] 签发入参的形态默认值，供单测与尚未迁移的
             * 调用方保持原有行为；生产签发链必须传入 [HostGrantGate.authorize] 的
             * 实际裁决（静态门禁 `nexus_invariant_gate.py` I-9 守卫）。
             */
            val LEGACY: Authorized = Authorized(SessionAuthMode.LEGACY_OWN_AUTH, null)
        }
    }

    /** 拒绝：[code] 是稳定错误码（`E_` 前缀，与 Linux 插件错误约定一致），[humanReason] 可直接展示。 */
    data class Denied(
        val code: String,
        val humanReason: String,
        val reason: HostGrantDeny,
    ) : HostGrantDecision
}

/**
 * 同步取权口径（供 Binder 线程上的会话签发链使用）。
 *
 * [PrivilegeClient.request] 是挂起函数；会话签发发生在 Binder 池线程，需要同步
 * 裁决。Android 侧装配时把 `PrivilegeClient` 桥接到本接口（唯一取权入口不变，
 * 本接口只是调用形态的适配，不是第二个入口）。
 */
interface GrantAuthority {
    /** 取权：失败返回 `Result.failure` + 人话原因，绝不返回空凭证。 */
    fun authorize(caller: CallerIdentity, required: Set<NexusCapability>): Result<NexusGrant>

    /** 吊销归墟 grant（会话关闭 / 回收时联动失效；未知 grantId 由实现方据实处理）。 */
    fun revoke(grantId: String)
}

/**
 * 授权点桥（ADR-020 D-4）：会话令牌签发前的唯一裁决处。
 *
 * 裁决表（任一拒绝都不签发，绝不「先签再补」）：
 *
 * | 模式 | 条件 | 结果 |
 * |---|---|---|
 * | HOST_GRANT | 取权口径未装配 | 拒绝 `E_NEXUS_UNAVAILABLE` |
 * | HOST_GRANT | 缺少调用方身份 | 拒绝 `E_NEXUS_DENIED` |
 * | HOST_GRANT | 归墟取权失败 | 拒绝 `E_NEXUS_DENIED`（带原因） |
 * | HOST_GRANT | 归墟取权成功 | 放行 + 归墟 grant |
 * | LEGACY_OWN_AUTH | 双读窗口开启 | 放行（无归墟 grant） |
 * | LEGACY_OWN_AUTH | 双读窗口关闭 | 拒绝 `E_PLUGIN_UPGRADE_REQUIRED` |
 *
 * fail-closed 细则：窗口判定抛异常或返回 false 一律按「窗口已关闭」处理 ——
 * 判不出来就不放行旧授权点。
 */
class HostGrantGate(
    /** 归墟取权口径；null = 宿主未装配归墟（HOST_GRANT 一律拒绝）。 */
    private val authority: GrantAuthority?,
    /** 双读窗口是否开启（Q-26：一个大版本；到期自动 fail-closed）。 */
    private val dualReadWindowOpen: () -> Boolean,
    /** 裁决审计出口（每次裁决都落账，含放行）。 */
    private val audit: (HostGrantDecision, SessionAuthMode, CallerIdentity?) -> Unit = { _, _, _ -> },
) {
    fun authorize(mode: SessionAuthMode, caller: CallerIdentity?): HostGrantDecision {
        val decision = when (mode) {
            SessionAuthMode.HOST_GRANT -> authorizeByHost(caller)
            SessionAuthMode.LEGACY_OWN_AUTH -> authorizeLegacy()
        }
        runCatching { audit(decision, mode, caller) }
        return decision
    }

    /**
     * 联动吊销：会话关闭 / 回收时，把该会话依赖的归墟 grant 一并吊销
     * （N-NXS-002 FR-008：吊销即时失效，已开始的会话在下一次取权时失败）。
     * 取权口径未装配时无事可做；吊销失败只落审计，不阻断会话回收。
     */
    fun revoke(nexusGrantId: String?) {
        val id = nexusGrantId ?: return
        val gate = authority ?: return
        runCatching { gate.revoke(id) }
            .onFailure { e ->
                runCatching {
                    audit(
                        HostGrantDecision.Denied(
                            code = HostGrantDeny.NEXUS_DENIED.errorCode(),
                            humanReason = "归墟 grant 联动吊销失败：${e.message ?: e.javaClass.simpleName}",
                            reason = HostGrantDeny.NEXUS_DENIED,
                        ),
                        SessionAuthMode.HOST_GRANT,
                        null,
                    )
                }
            }
    }

    private fun authorizeByHost(caller: CallerIdentity?): HostGrantDecision {
        val gate = authority
            ?: return denied(
                HostGrantDeny.NEXUS_UNAVAILABLE,
                "宿主未装配归墟引擎，无法由宿主授权 —— 请升级宿主后再试",
            )
        if (caller == null) {
            return denied(HostGrantDeny.NEXUS_DENIED, "缺少调用方身份，已拒绝取权")
        }
        // 取权口径抛异常与返回失败同样处理：统一收敛为 Result<NexusGrant> 的失败分支
        val result: Result<NexusGrant> = try {
            gate.authorize(caller, SESSION_REQUIRED_CAPS)
        } catch (e: Exception) {
            Result.failure<NexusGrant>(e)
        }
        return result.fold(
            onSuccess = { grant -> HostGrantDecision.Authorized(SessionAuthMode.HOST_GRANT, grant) },
            onFailure = { e ->
                denied(
                    HostGrantDeny.NEXUS_DENIED,
                    "宿主取权失败：${e.message ?: e.javaClass.simpleName}",
                )
            },
        )
    }

    private fun authorizeLegacy(): HostGrantDecision {
        val open = runCatching { dualReadWindowOpen() }.getOrDefault(false)
        if (!open) {
            return denied(
                HostGrantDeny.PLUGIN_UPGRADE_REQUIRED,
                "该插件仍自行持有授权，而旧授权点已收回宿主 —— 请升级插件到由宿主授权的版本",
            )
        }
        return HostGrantDecision.Authorized.LEGACY
    }

    private fun denied(reason: HostGrantDeny, humanReason: String): HostGrantDecision.Denied =
        HostGrantDecision.Denied(code = reason.errorCode(), humanReason = humanReason, reason = reason)

    companion object {
        /** 会话授权所需的归墟能力：远端 binder 是基线能力，其余按需另立规格。 */
        val SESSION_REQUIRED_CAPS: Set<NexusCapability> = setOf(NexusCapability.REMOTE_BINDER)

        /** 未装配形态（单测与默认构造用）：无取权口径、窗口恒开。生产装配必须显式传入窗口判定。 */
        fun unassembled(): HostGrantGate = HostGrantGate(
            authority = null,
            dualReadWindowOpen = { true },
        )
    }
}

/** 拒绝原因对应的稳定错误码（只增不改；与 `LinuxErrors` 的 `E_` 约定同形）。 */
fun HostGrantDeny.errorCode(): String = when (this) {
    HostGrantDeny.NEXUS_UNAVAILABLE -> "E_NEXUS_UNAVAILABLE"
    HostGrantDeny.NEXUS_DENIED -> "E_NEXUS_DENIED"
    HostGrantDeny.PLUGIN_UPGRADE_REQUIRED -> "E_PLUGIN_UPGRADE_REQUIRED"
}

/**
 * 授权点拒绝的异常形态（同步签发链内部使用）。
 *
 * 消息固定为 `[E_XXX] 人话提示`，与 Linux 插件的错误约定同形；对外返回仍以
 * [HostGrantDecision.Denied] 的人话错误码为准，本异常只在签发链内部传递裁决。
 */
class HostGrantDeniedException(val decision: HostGrantDecision.Denied) :
    IllegalStateException("[${decision.code}] ${decision.humanReason}")
