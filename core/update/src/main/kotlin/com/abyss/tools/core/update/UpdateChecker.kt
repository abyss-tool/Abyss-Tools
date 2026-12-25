package com.abyss.tools.core.update

import com.abyss.tools.core.common.SemVer
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 检查更新结果（密封：UI 直接 when 消费，不出现魔法字符串）。
 */
sealed interface UpdateCheckResult {

    /** 当前已是通道最新。 */
    data class UpToDate(val latest: SemVer) : UpdateCheckResult

    /**
     * 有新版本。
     * @param patchApplicable 当前版本恰为补丁 fromTag → 可走增量
     * @param patch           可用的增量补丁（null = 需整包下载；多跳链时 = 首跳）
     * @param patchChain      补丁链全路径（P0 硬卡死修复，N-UPD-004 0.4）：单跳时 =
     *                        [patch]；多跳时首元素 = [patch]、尾元素 toTag 恒为
     *                        latestTag。旧链「只装首跳、下轮再吃下一跳」与装前
     *                        期望门禁（期望 versionCode 钉最新版）结构性冲突 ——
     *                        首跳中间产物必被拒且无整包回退，跨版本用户硬卡死。
     *                        调用方必须沿本链**一次合成到终态**后安装
     *                        （FR-012 单次安装语义）。
     */
    data class Available(
        val manifest: VersionManifest,
        val latest: SemVer,
        val patchApplicable: Boolean,
        val patch: PatchInfo?,
        val patchChain: List<PatchInfo> = emptyList(),
        /**
         * N-UPD-006：补丁链为空时的归因人话（null = 无索引或无需说明）。
         * 热索引滚动窗口（最近 8 个目标版本）之外的基座在索引里没有任何出边
         * —— 与「通道本版无补丁」是两回事，UI 据此给出「版本跨度过大，
         * 建议整包」的诚实提示，绝不猜链。
         */
        val chainNote: String? = null,
    ) : UpdateCheckResult

    data class Failed(val error: Throwable) : UpdateCheckResult
}

/**
 * 更新检查器：读发布仓 version.json，与本地版本比对。
 *
 * v0.10（N-SEC-001）：支持强制 detached 签名校验，传入 [signedTransport]
 * 时走 `.minisig` 验签路径，fail-closed；否则保留旧行为（过渡期间兼容）。
 *
 * N-UPD-004 v3（v0.12.20）· 实验全量下线裁决（用户指令：「下载速度还没
 * 之前快，恢复之前的下载方式，实验性内容直接不要了」）：清单批量并发
 * 验签（batch）与聚合直达增量（delta）两实验链全量移除 —— 检查链恢复
 * v0.11.49 基线行为（逐份验签拉取 + 直达补丁 / BFS 全链回放），仅保留
 * 与速度实验无关的 **0.4 P0 硬卡死根治**（全链一次合成语义）。
 *
 * 决策表：
 *  - latest <= current            → UpToDate
 *  - latest > current 且 patch 命中 → Available(增量)
 *  - latest > current 其余情形     → Available(整包 / 通道未发布资产)
 *  - 网络 / JSON / 版本号非法      → Failed（fail-closed，绝不猜测）
 */
class UpdateChecker(
    private val transport: HttpTransport,
    private val versionJsonUrl: String,
    private val patchesJsonUrl: String? = null,
    private val signedTransport: SignedHttpTransport? = null,
    /** N-UPD-006：提速开关实时读取口（缺省恒关 == 基线行为）。 */
    private val fastFlags: () -> UpdateFastFlags = { UpdateFastFlags.OFF },
) {

    /** 便捷构造：验签模式（M1 默认），传输层通过 [SignedHttpTransport] 内部 delegate 复用。 */
    constructor(
        signed: SignedHttpTransport,
        versionJsonUrl: String,
        patchesJsonUrl: String? = null,
        fastFlags: () -> UpdateFastFlags = { UpdateFastFlags.OFF },
    ) : this(
        transport = signed.delegateTransport(),
        versionJsonUrl = versionJsonUrl,
        patchesJsonUrl = patchesJsonUrl,
        signedTransport = signed,
        fastFlags = fastFlags,
    )

    suspend fun check(
        current: SemVer,
        currentTag: String = current.toTag(),
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            // N-UPD-006 `update.fast.batch`（默认关）：version.json 与 patches.json
            // 并发拉取并各自同源成对验签 —— 检查链由「逐份串行两轮」收敛为
            // 一轮往返；patches 原文随请求结果带回，链解析不再发起第二次请求。
            // 任一份失败整批 fail-closed；UpToDate 分支多拉一份索引是已知代价
            // （协商缓存开启后为 304 级往返）。
            val batched = signedTransport != null && patchesJsonUrl != null && fastFlags().batch
            val patchesRaw: String?
            val raw: String
            if (batched) {
                val fetched = signedTransport.getSignedBatch(listOf(versionJsonUrl, patchesJsonUrl))
                raw = fetched[versionJsonUrl] ?: throw IOException("批量验签未返回 version.json")
                patchesRaw = fetched[patchesJsonUrl]
            } else {
                raw = fetchManifest(versionJsonUrl)
                patchesRaw = null
            }
            val manifest = UpdateParsers.parseVersionManifest(raw)
            val latest = manifest.version
                ?: return@withContext UpdateCheckResult.Failed(
                    IllegalArgumentException("version.json 版本号非法：${manifest.versionName}")
                )
            if (latest <= current) {
                UpdateCheckResult.UpToDate(latest)
            } else {
                // BUG-P1（补丁更新排查报告 §五·P1-2）：跨版本链解析 ——
                // 旧实现只认 version.json.patch 且要求 fromTag == 当前 tag,
                // 跨 N 个版本的升级永远吃不到补丁。现在补上 patches.json
                // 链式解析:从当前 tag 沿 fromTag→toTag 走到 latestTag 即
                // 可用补丁。
                //
                // P0 硬卡死修复（N-UPD-004 0.4）：链不再只取首跳 —— 「装完首跳
                // 下一轮再吃下一跳」与装前期望门禁（InstallExpectation 钉
                // 最新版 versionCode）结构性冲突：首跳中间产物（N-1 版）
                // 在网关侧必被 fail-closed 拒绝，且该失败无整包回退 →
                // 跨版本用户永久卡死在旧版（v0.11.89 → v0.11.91 实证：
                // 合成 164 / 期望 165 拒装）。改为返回**全链**，调用方一次
                // 合成到终态后安装，单次下载 + 单次安装（FR-012 语义）。
                //
                // N-UPD-004 v3（实验下线后）：① version.json.patch 直达
                // （fromTag == current，既有）→ ② BFS 多跳链（返回全链路径，
                // 一次合成到终态）→ ③ 其余 → 整包；跨 N 版升级不再 N 次
                // 安装（FR-012）。发布侧写入 patches[] 的聚合腿与普通腿
                // 同构 —— BFS 天然按最短路消费（多基座聚合腿在图内单跳
                // 直达即最短路径），客户端无需专用 aggregates 消费逻辑。
                val direct = manifest.patch?.takeIf { it.fromTag == currentTag }
                // 索引原文：批量模式取同批结果；顺序模式仅在「确有新版本且无直达腿」
                // 时才取（与基线请求面一致），取一次同时供链解析与归因使用。
                val indexRaw = if (direct != null) patchesRaw.takeIf { batched } else patchesRaw ?: fetchPatchesRaw()
                val chain = if (direct != null) listOf(direct) else resolvePatchChain(currentTag, latest.toTag(), indexRaw)
                val patch = chain.firstOrNull()
                val applicable = patch != null
                UpdateCheckResult.Available(
                    manifest = manifest,
                    latest = latest,
                    patchApplicable = applicable,
                    patch = if (applicable) patch else null,
                    patchChain = chain,
                    chainNote = if (applicable) null else outOfWindowNote(currentTag, indexRaw),
                )
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Failed(t)
        }
    }

    /** 拉取 patches.json（如有）并验签。 */
    suspend fun fetchPatches(): PatchesManifest? = withContext(Dispatchers.IO) {
        val raw = fetchPatchesRaw() ?: return@withContext null
        runCatching { UpdateParsers.parsePatchesManifest(raw) }.getOrNull()
    }

    /** 拉取 patches.json 原文（已验签）；未配置 / 拉取失败 → null（诚实回退整包）。 */
    private suspend fun fetchPatchesRaw(): String? = withContext(Dispatchers.IO) {
        val url = patchesJsonUrl ?: return@withContext null
        runCatching { fetchManifest(url) }.getOrNull()
    }

    /**
     * BUG-P1（补丁更新排查报告 §五·P1-2）：跨版本补丁链 BFS 解析。
     * 从 currentTag 沿 fromTag→toTag 有向图走到 latestTag —— 存在可达链
     * 即返回**全链路径**（首元素 = 首跳，尾元素 toTag == latestTag）。
     *
     * NB-35（深挖第四轮）：旧实现两处缺陷 ——
     *  1. **返回体与验路体不一致**：终点回取 `byFrom[currentTag]?.firstOrNull()`
     *     不带任何谓词 —— 验路走的是 A 补丁，返回的可能是 toTag 为 null 的
     *     B 补丁（同 fromTag 排序在前），下游合成校验必炸后回退，链路名存实亡；
     *  2. **贪心死路即弃链**：同 fromTag 多条补丁（稳定链 + 预发布岔路）时
     *     首条出边走进死胡同 → 整链判不可达，漏掉本可走的旁路。
     * 改 BFS：路径随队列传播（返回体恒等于验路路径），死路由兄弟
     * 边继续探索。防环：访问集上限 64；patches.json 缺失 / 解析失败 /
     * 链不可达 → 空表（诚实回退整包，绝不猜测）。toTag 空白条目跳过。
     */
    private suspend fun resolvePatchChain(
        currentTag: String,
        latestTag: String,
        patchesRaw: String? = null,
    ): List<PatchInfo> {
        // 批量模式直接消费同批取回的原文（同源成对验签已在 getSignedBatch 内完成）
        val manifest = (if (patchesRaw != null) {
            runCatching { UpdateParsers.parsePatchesManifest(patchesRaw) }.getOrNull()
        } else {
            fetchPatches()
        }) ?: return emptyList()
        if (manifest.patches.isEmpty()) return emptyList()
        if (currentTag == latestTag) return emptyList() // 调用侧已保证 latest > current，防御性兜底
        val byFrom = manifest.patches
            .filter { !it.toTag.isNullOrBlank() }
            .groupBy { it.fromTag }
        // BFS：path[to] = currentTag → to 的完整跳列表（currentTag 的直接
        // 邻居记单跳自身；更远节点继承上游路径 + 自身边）。BFS 层序保证
        // 首次抵达即最短路径，且路径列表一经登记不再改写（无共享可变态）。
        val path = mutableMapOf<String, List<PatchInfo>>()
        val queue = ArrayDeque<String>()
        queue += currentTag
        val visited = mutableSetOf(currentTag)
        while (queue.isNotEmpty()) {
            val from = queue.removeFirst()
            for (edge in byFrom[from].orEmpty()) {
                val to = edge.toTag ?: continue
                if (to in visited) continue
                visited += to
                if (visited.size > MAX_CHAIN_NODES) return emptyList() // 防环：图超界视为不可达
                val hopPath = path[from].orEmpty() + edge
                if (to !in path) path[to] = hopPath
                if (to == latestTag) return hopPath
                queue += to
            }
        }
        return emptyList()
    }

    /**
     * N-UPD-006：链为空时的归因 —— 索引已取到且当前版本在索引里没有任何出边
     * = 当前版本已在热索引滚动窗口之外（发布侧只保留最近 8 个目标版本的腿）。
     * 有索引但当前版本有出边却仍到不了 latest（通道断链）→ 同样诚实回退整包，
     * 文案不冒称「窗口外」。
     */
    private fun outOfWindowNote(currentTag: String, patchesRaw: String?): String? {
        if (patchesRaw == null) return null
        val patches = runCatching { UpdateParsers.parsePatchesManifest(patchesRaw).patches }.getOrNull()
            ?: return null
        return if (patches.none { it.fromTag == currentTag }) CHAIN_NOTE_OUT_OF_WINDOW else CHAIN_NOTE_UNREACHABLE
    }

    private fun fetchManifest(url: String): String {
        // 验签路径优先；未配置 signedTransport 则走旧路径（过渡兼容期，
        // M1 发版后删除 fallback，强制验签）。
        return if (signedTransport != null) {
            signedTransport.getSigned(url)
        } else {
            transport.get(url)
        }
    }

    companion object {
        /**
         * BFS 访问集上限（防环）：与发布侧热索引滚动窗口对齐（N-UPD-006）。
         * 窗口 = 最近 8 个目标版本 × 每版 ≤ 8 条腿，可达节点数远小于本上限；
         * 超界一律视为不可达（诚实回退整包）。tools/validate_patch_channel.py
         * 的 MAX_CHAIN_NODES 镜像此值。
         */
        const val MAX_CHAIN_NODES = 32

        /** 当前版本不在补丁窗口内（版本跨度过大）。 */
        const val CHAIN_NOTE_OUT_OF_WINDOW = "当前版本不在增量补丁窗口内（版本跨度过大），请使用整包更新"

        /** 索引里当前版本有出边但到不了最新版（通道断链）。 */
        const val CHAIN_NOTE_UNREACHABLE = "当前版本到最新版本的补丁链不可达，请使用整包更新"
    }
}
