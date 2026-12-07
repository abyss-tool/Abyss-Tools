package com.abyss.tools.core.common.background

/**
 * N-BG-008 §5.1 / D-1 · 统一识别层（纯 JVM，零 Android 依赖）。
 *
 * **并列新增，不改 [BackgroundFileSignature] 决策表**（FR-008）：
 * 扫描、预览、导入、外部打开四条路径共用本识别器，禁止第二套判定
 * （FR-010）。判定顺序（数值即规格，fail-closed）：
 *
 *  1. `head` 为空 → `REJECTED("认不出这个文件")`；
 *  2. [MpkgSignature.isPkgmHead] 命中 → **`PKGM`**（魔数唯一权威；
 *     声明 MIME 仅记录不参与放行，R-03/R-06 一次收敛）；
 *  3. 否则委托 [BackgroundFileSignature.sniff]：
 *     `MEDIA` → `MEDIA`；`MPKG` → `ZIP_SCENE`；`REJECTED` → 人话透传；
 *  4. PKGM 命中但探读窗口覆盖不了 entryCount 域 → `needsFullDecode =
 *     true`（扫描列表标「待校验」，预览由 [PkgmContract.decode] 定夺）。
 *
 * 分类成功 ≠ 契约通过：预览/浏览阶段仍走全维度 fail-closed 解码
 * （纵深防御，§5.1 末段）。
 */
enum class MpkgKind { PKGM, ZIP_SCENE, MEDIA, REJECTED }

/** 识别结果：`containerLabel` 为 UI 徽标；`mime` 为媒体归一值。 */
data class MpkgRecognition(
    val kind: MpkgKind,
    val containerLabel: String? = null,
    val mime: String? = null,
    /** REJECTED 人话分类（≤18 字，UI 直出）。 */
    val reason: String? = null,
    /** 头部探读不足 → 预览阶段走 2MiB 全量 decode，不猜格式。 */
    val needsFullDecode: Boolean = false,
)

object MpkgRecognizer {

    /** ZIP 场景包徽标（N-BG-005 受理形态）。 */
    const val LABEL_ZIP_SCENE = "ZIP 场景包"

    /**
     * FR-009：PKGM 走导入链的人话引导 —— 不再回执「认不出这个文件」，
     * 明确指向扫描页浏览（AC-004）。
     */
    const val REASON_REAL_CONTAINER = "这是真实容器包，请到扫描页浏览"

    /**
     * 统一判定入口（纯函数；`zipHasScene` 由 Android 侧只枚举条目名得出）。
     * 扩展名与声明 MIME 仅展示线索，魔数唯一权威（FR-007）。
     */
    fun recognize(
        head: ByteArray,
        displayName: String?,
        declaredMime: String?,
        zipHasScene: Boolean,
    ): MpkgRecognition {
        // ① 空文件：fail-closed（决策表无空行）。
        if (head.isEmpty()) {
            return MpkgRecognition(
                kind = MpkgKind.REJECTED,
                reason = BackgroundFileSignature.REASON_UNKNOWN,
            )
        }
        // ② PKGM 真容器头（魔数唯一权威；声明 MIME 仅记录不参与放行）。
        if (MpkgSignature.isPkgmHead(head)) {
            val version = MpkgSignature.pkgmVersion(head)
            return MpkgRecognition(
                kind = MpkgKind.PKGM,
                containerLabel = PkgmContract.MAGIC + (version ?: ""),
                needsFullDecode = MpkgSignature.needsFullDecode(head),
            )
        }
        // ③ 委托既有魔数决策表（零改动，FR-008）。
        val signature = BackgroundFileSignature.sniff(
            head = head,
            displayName = displayName,
            declaredMime = declaredMime,
            zipHasScene = zipHasScene,
        )
        return when (signature.kind) {
            BackgroundFileSignature.SourceKind.MEDIA -> MpkgRecognition(
                kind = MpkgKind.MEDIA,
                mime = signature.mime,
            )
            BackgroundFileSignature.SourceKind.MPKG -> MpkgRecognition(
                kind = MpkgKind.ZIP_SCENE,
                containerLabel = LABEL_ZIP_SCENE,
            )
            BackgroundFileSignature.SourceKind.REJECTED -> MpkgRecognition(
                kind = MpkgKind.REJECTED,
                reason = signature.reason,
            )
        }
    }
}
