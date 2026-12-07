package com.abyss.tools.core.update

import com.abyss.tools.core.common.SemVer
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
     * @param patch           可用的增量补丁（null = 需整包下载）
     */
    data class Available(
        val manifest: VersionManifest,
        val latest: SemVer,
        val patchApplicable: Boolean,
        val patch: PatchInfo?,
    ) : UpdateCheckResult

    data class Failed(val error: Throwable) : UpdateCheckResult
}

/**
 * 更新检查器：读发布仓 version.json，与本地版本比对。
 *
 * v0.10（N-SEC-001）：支持强制 detached 签名校验，传入 [signedTransport]
 * 时走 `.minisig` 验签路径，fail-closed；否则保留旧行为（过渡期间兼容）。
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
    /** N-UPD-004：快速链开关 provider（缺省全关 = 旧链行为，FR-016）。 */
    private val fastFlags: () -> UpdateFastFlags = { UpdateFastFlags.LEGACY },
    /** N-UPD-004：清单事件出口（MANIFEST_BATCH_FETCHED 等；缺省空操作）。 */
    private val onEvent: (UpdateEvent) -> Unit = {},
) {

    /** 便捷构造：验签模式（M1 默认），传输层通过 [SignedHttpTransport] 内部 delegate 复用。 */
    constructor(
        signed: SignedHttpTransport,
        versionJsonUrl: String,
        patchesJsonUrl: String? = null,
    ) : this(
        transport = signed.delegateTransport(),
        versionJsonUrl = versionJsonUrl,
        patchesJsonUrl = patchesJsonUrl,
        signedTransport = signed,
    )

    suspend fun check(
        current: SemVer,
        currentTag: String = current.toTag(),
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            // N-UPD-004（R2）：batch 开启时 version + patches 一轮并发拉取
            // （单份内部仍「先验签原始字节再解析」；任一失败整批 fail-closed）。
            // 预拉取的 patches 清单同时供聚合直达与 BFS 复用，不再第二轮请求。
            var preloadedPatches: PatchesManifest? = null
            val raw: String = if (fastFlags().batch && signedTransport != null && patchesJsonUrl != null) {
                val started = System.currentTimeMillis()
                val batch = signedTransport.getSignedBatch(listOf(versionJsonUrl, patchesJsonUrl))
                preloadedPatches = runCatching {
                    UpdateParsers.parsePatchesManifest(batch.getValue(patchesJsonUrl))
                }.getOrNull()
                onEvent(
                    UpdateEvent(
                        phase = UpdateEvent.Phase.MANIFEST_BATCH_FETCHED,
                        latencyMs = System.currentTimeMillis() - started,
                        extra = mapOf("manifests" to "2"),
                    ),
                )
                batch.getValue(versionJsonUrl)
            } else {
                fetchManifest(versionJsonUrl)
            }
            val manifest = UpdateParsers.parseVersionManifest(raw)
            val latest = manifest.version
                ?: return@withContext UpdateCheckResult.Failed(
                    IllegalArgumentException("version.json 版本号非法：${manifest.versionName}")
                )
            if (latest <= current) {
                UpdateCheckResult.UpToDate(latest)
            } else {
                // BUG-P1（补丁更新排查报告 §五·P1-2）：跨版本链回放 ——
                // 旧实现只认 version.json.patch 且要求 fromTag == 当前 tag,
                // 跨 N 个版本的升级永远吃不到补丁。现在补上 patches.json
                // 链式解析:从当前 tag 沿 fromTag→toTag 走到 latestTag 即
                // 可用补丁（返回链的第一跳,装完下一轮检查继续吃下一跳）。
                //
                // N-UPD-004（R8，§5.8 决策优先级）：
                //   ① version.json.patch 直达（fromTag == current，旧链既有）
                //   ② aggregates[] 聚合直达（fromTag == current ∧ toTag ==
                //      latest ∧ base/target 摘要齐全 —— delta 开关门控）
                //   ③ BFS 多跳链（返回第一跳，旧链既有）
                //   ④ 其余 → 整包；跨 N 版升级不再 N 次安装（FR-012）。
                val direct = manifest.patch?.takeIf { it.fromTag == currentTag }
                // N-UPD-004（②）：聚合直达 —— delta 开启时才消费（关闭 = 旧链
                // 只认直达 + BFS，FR-016）；缺 base/target 摘要的条目跳过（§5.8）。
                val aggregate = if (fastFlags().delta) {
                    val patchesManifest = preloadedPatches ?: fetchPatches()
                    patchesManifest?.aggregates?.firstOrNull {
                        it.fromTag == currentTag &&
                            it.toTag == latest.toTag() &&
                            !it.baseSha256.isNullOrBlank() &&
                            !it.targetSha256.isNullOrBlank()
                    }
                } else {
                    null
                }
                val patch = direct ?: aggregate ?: resolvePatchChain(currentTag, latest.toTag(), preloadedPatches)
                val applicable = patch != null
                UpdateCheckResult.Available(
                    manifest = manifest,
                    latest = latest,
                    patchApplicable = applicable,
                    patch = if (applicable) patch else null,
                )
            }
        } catch (t: Throwable) {
            UpdateCheckResult.Failed(t)
        }
    }

    /** 拉取 patches.json（如有）并验签。 */
    suspend fun fetchPatches(): PatchesManifest? = withContext(Dispatchers.IO) {
        val url = patchesJsonUrl ?: return@withContext null
        runCatching {
            val raw = fetchManifest(url)
            UpdateParsers.parsePatchesManifest(raw)
        }.getOrNull()
    }

    /**
     * BUG-P1（补丁更新排查报告 §五·P1-2）：跨版本补丁链回放。
     * 从 currentTag 沿 fromTag→toTag 有向图走到 latestTag —— 存在可达链
     * 即返回**第一跳**补丁（安装成功后下一轮检查继续吃下一跳）。
     *
     * NB-35（深挖第四轮）：旧实现两处缺陷 ——
     *  1. **返回体与验路体不一致**：终点回取 `byFrom[currentTag]?.firstOrNull()`
     *     不带任何谓词 —— 验路走的是 A 补丁，返回的可能是 toTag 为 null 的
     *     B 补丁（同 fromTag 排序在前），下游合成校验必炸后回退，链路名存实亡；
     *  2. **贪心死路即弃链**：同 fromTag 多条补丁（稳定链 + 预发布岔路）时
     *     首条出边走进死胡同 → 整链判不可达，漏掉本可走的旁路。
     * 改 BFS：firstHop 随队列传播（返回体恒等于验路首跳），死路由兄弟
     * 边继续探索。防环：访问集上限 64；patches.json 缺失 / 解析失败 /
     * 链不可达 → null（诚实回退整包，绝不猜测）。toTag 空白条目跳过。
     */
    private suspend fun resolvePatchChain(
        currentTag: String,
        latestTag: String,
        preloaded: PatchesManifest? = null,
    ): PatchInfo? {
        val manifest = preloaded ?: fetchPatches() ?: return null
        if (manifest.patches.isEmpty()) return null
        if (currentTag == latestTag) return null // 调用侧已保证 latest > current，防御性兜底
        val byFrom = manifest.patches
            .filter { !it.toTag.isNullOrBlank() }
            .groupBy { it.fromTag }
        // BFS：firstHop[to] = 从 currentTag 走到 to 的链上第一跳补丁
        //（currentTag 的直接邻居记自身；更远节点继承上游的 firstHop）。
        val firstHop = mutableMapOf<String, PatchInfo>()
        val queue = ArrayDeque<String>()
        queue += currentTag
        val visited = mutableSetOf(currentTag)
        while (queue.isNotEmpty()) {
            val from = queue.removeFirst()
            for (edge in byFrom[from].orEmpty()) {
                val to = edge.toTag ?: continue
                if (to in visited) continue
                visited += to
                if (visited.size > 64) return null // 防环：图超界视为不可达
                if (to !in firstHop) firstHop[to] = firstHop[from] ?: edge
                if (to == latestTag) return firstHop.getValue(to)
                queue += to
            }
        }
        return null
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
}
