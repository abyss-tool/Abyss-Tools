package com.abyss.tools.feature.downloader.engine

/**
 * N-DL-001 FR-005 —— 块表（排序不相交区间集合，上游 FR-DL-02 同构）。
 *
 * 取代单一 pos 游标：每块自带 state / pos，恢复时只重取 `pending|inflight`
 * 区间；done 在完成断言前不得标 verified。全部操作 @Synchronized ——
 * 多 worker 并发领块 / 回写（抢占式发号的共享状态面）。
 *
 * N-DL-004 存储模型：**槽位表**（`ArrayList<ChunkSpan?>`，null = 空槽）。
 * worker 持有的是 [claim] 返回的**槽索引**，一旦 INFLIGHT 该索引指向的块永不搬家：
 *  - 窃取切尾 / 自适应重切只新增槽位或改写 PENDING 槽位，**从不做中间插入或删除**
 *    （旧实现 `spans.add(best + 1, stolen)` 会把所有更高索引整体右移 —— 其它
 *    worker 手里的索引会错位到她人的块上）；
 *  - 槽位只增不减，空槽由下一次 [allocSlot] 优先复用；
 *  - 对外视图（[toSpans] / [coverageOk] / [claim]）一律按 start 升序。
 */
class ChunkTable private constructor(
    private val slots: ArrayList<ChunkSpan?>,
    private val totalBytes: Long,
) {

    companion object {
        /** 从持久化块表重建（校验覆盖合法性，坏输入 fail-closed 拒绝）。 */
        fun fromPersisted(spans: List<ChunkSpan>, totalBytes: Long): ChunkTable {
            require(totalBytes > 0) { "totalBytes 必须 > 0" }
            require(spans.isNotEmpty()) { "块表不能为空" }
            spans.forEach { require(it.isValid()) { "非法块区间 $it" } }
            // 必须严格排序、不相交、且首块从 0 起（覆盖断言在 verify 时收口，
            // 但重建时先做结构校验：排序 + 不相交，防持久层被篡改后越写越坏）。
            for (i in spans.indices) {
                val cur = spans[i]
                if (cur.endInclusive >= totalBytes) {
                    throw IllegalArgumentException("块越界 $cur / total=$totalBytes")
                }
                if (i > 0) {
                    val prev = spans[i - 1]
                    require(prev.endInclusive < cur.start) { "块重叠 / 乱序 $prev vs $cur" }
                }
            }
            return ChunkTable(ArrayList(spans), totalBytes)
        }
    }

    /** 非空槽，按 start 升序（存储顺序 ≠ 区间顺序，窃取 / 重切会乱序占用槽位）。 */
    private fun liveSorted(): List<ChunkSpan> = slots.filterNotNull().sortedBy { it.start }

    private fun slotSpan(index: Int): ChunkSpan = slots.getOrNull(index) ?: error("空槽或越界索引：$index")

    /** 分配槽位：优先复用空槽，否则追加到尾部（既有槽索引永不移动）。 */
    private fun allocSlot(span: ChunkSpan): Int {
        val free = slots.indexOfFirst { it == null }
        if (free >= 0) {
            slots[free] = span
            return free
        }
        slots.add(span)
        return slots.size - 1
    }

    /** 抢占式领块：**start 最小**的 PENDING → INFLIGHT（谁处理谁领，不用固定分段）。 */
    @Synchronized
    fun claim(): Int? {
        var best = -1
        var bestStart = Long.MAX_VALUE
        for (i in slots.indices) {
            val s = slots[i] ?: continue
            if (s.state == ChunkState.PENDING && s.start < bestStart) {
                best = i
                bestStart = s.start
            }
        }
        if (best < 0) return null
        slots[best] = slots[best]!!.copy(state = ChunkState.INFLIGHT)
        return best
    }

    /** 块内推进（pos 单调前进；INFLIGHT 态限定）。 */
    @Synchronized
    fun advance(index: Int, bytes: Long) {
        when (tryAdvance(index, bytes)) {
            AdvanceResult.ADVANCED -> Unit
            // 旧语义：越界即 ISE（N-DL-003 起由 tryAdvance 区分「被切尾」）
            AdvanceResult.TRUNCATED -> throw IllegalStateException("块内写越界")
            AdvanceResult.REJECTED -> throw IllegalStateException("advance 只作用于 INFLIGHT 块")
        }
    }

    /** N-DL-003：推进结果三态 —— 正常 / 被切尾（尾段已让给窃取者）/ 块已非 INFLIGHT。 */
    enum class AdvanceResult { ADVANCED, TRUNCATED, REJECTED }

    /**
     * N-DL-003：带三态返回的推进。空闲 worker 从本块尾段切走一半后，
     * 原 worker 的写前缀会越过新边界 —— 这里返回 [AdvanceResult.TRUNCATED]
     * 并**不**改 pos（由 [markShortenedDone] 钳位收口），绝不抛异常打断下载。
     */
    @Synchronized
    fun tryAdvance(index: Int, bytes: Long): AdvanceResult {
        val cur = slots.getOrNull(index) ?: return AdvanceResult.REJECTED
        if (cur.state != ChunkState.INFLIGHT) return AdvanceResult.REJECTED
        val next = cur.pos + bytes
        if (next > cur.endInclusive + 1) return AdvanceResult.TRUNCATED
        slots[index] = cur.copy(pos = next)
        return AdvanceResult.ADVANCED
    }

    /**
     * N-DL-003：被切尾的块收口。调用方声明「已连续写到的位置 coveredThrough」
     * 覆盖了新边界（endInclusive + 1）才允许置 DONE；否则返回 false 交给上层
     * 走重试（连接提前中断）。
     */
    @Synchronized
    fun markShortenedDone(index: Int, coveredThrough: Long): Boolean {
        val cur = slots.getOrNull(index) ?: return false
        if (cur.state != ChunkState.INFLIGHT) return false
        if (coveredThrough < cur.endInclusive + 1) return false
        slots[index] = cur.copy(pos = cur.endInclusive + 1, state = ChunkState.DONE)
        return true
    }

    /**
     * N-DL-003 工作窃取：把**剩余最多的 INFLIGHT 块**的尾段对半切出，作为
     * 新的 PENDING 块（块表整体仍是有序、不相交、全覆盖的区间集合）。
     *
     *  - 尾段 `remaining / 2` 不足 [minTailBytes] 时拒绝（防碎片化）；
     *  - 只切 INFLIGHT（PENDING 本就可领，DONE 已完成）；
     *  - 被切块 endInclusive 收窄到 cut-1，其 worker 的越界写由
     *    [tryAdvance] 的 TRUNCATED 分支收口，不打断在途连接；
     *  - 新块落在**新槽位**（空槽复用或追加），既有槽索引不变（N-DL-004 缺陷修）。
     * @return 新切出的块；无合格受害者返回 null。
     */
    @Synchronized
    fun stealTail(minTailBytes: Long): ChunkSpan? {
        if (minTailBytes <= 0L) return null
        var best = -1
        var bestRemain = 0L
        for (i in slots.indices) {
            val s = slots[i] ?: continue
            if (s.state != ChunkState.INFLIGHT) continue
            val remain = s.endInclusive + 1 - s.pos
            if (remain > bestRemain) {
                bestRemain = remain
                best = i
            }
        }
        if (best < 0) return null
        val tail = bestRemain / 2
        if (tail < minTailBytes) return null
        val victim = slots[best]!!
        val cut = victim.endInclusive + 1 - tail
        if (cut <= victim.pos || cut > victim.endInclusive) return null
        slots[best] = victim.copy(endInclusive = cut - 1)
        val stolen = ChunkSpan(cut, victim.endInclusive, ChunkState.PENDING, cut)
        allocSlot(stolen)
        return stolen
    }

    /**
     * N-DL-004 自适应块大小：把**文件尾部尚未被任何 worker 领走**的连续 PENDING
     * 段，按 [targetSize] 重新切分（合并偏小的待领块 / 拆开偏大的待领块）。
     *
     * 不变式：
     *  - 只动 PENDING（无人持有）：任何 INFLIGHT / DONE / VERIFIED 块的槽索引与内容不变；
     *  - 释放旧槽（置 null）后由 [allocSlot] 复用，槽位永不中间插入 / 删除；
     *  - 新切分与旧切分完全一致时返回 false（幂等，避免无意义事件）；
     *  - 区间保持 [0, total) 全量覆盖、不相交。
     * @return 是否真的发生了重切。
     */
    @Synchronized
    fun resliceTail(targetSize: Long): Boolean {
        if (targetSize <= 0L) return false
        val live = liveSorted()
        if (live.isEmpty()) return false
        // 尾部连续 PENDING 后缀（从 start 最大者往前数）
        var from = live.size
        while (from > 0 && live[from - 1].state == ChunkState.PENDING) from -= 1
        if (from == live.size) return false
        val tailStart = live[from].start
        val existing = live.subList(from, live.size)
        val wanted = ArrayList<ChunkSpan>()
        var cur = tailStart
        while (cur < totalBytes) {
            val end = minOf(cur + targetSize - 1, totalBytes - 1)
            wanted.add(ChunkSpan(cur, end, ChunkState.PENDING, cur))
            cur = end + 1
        }
        if (existing == wanted) return false
        val staleStarts = existing.map { it.start }.toSet()
        for (i in slots.indices) {
            val s = slots[i] ?: continue
            if (s.state == ChunkState.PENDING && s.start in staleStarts) slots[i] = null
        }
        wanted.forEach { allocSlot(it) }
        return true
    }

    /** 是否还有 INFLIGHT 块（空闲 worker 据此决定「等窃取机会」还是退出）。 */
    @Synchronized
    fun hasInflight(): Boolean = slots.any { it?.state == ChunkState.INFLIGHT }

    /** 当前块视图（worker 每轮重读 pos —— 块内续传起点）。 */
    @Synchronized
    fun spanAt(index: Int): ChunkSpan = slotSpan(index)

    /** 块内 pos 归零（非 Range 单连接模式：服务端只从头给，续传位不可信）。 */
    @Synchronized
    fun resetPos(index: Int) {
        val cur = slotSpan(index)
        slots[index] = cur.copy(pos = cur.start)
    }

    /** 块完成（pos 必须已到 end+1，FR-010 断言的前置）。 */
    @Synchronized
    fun markDone(index: Int) {
        val cur = slotSpan(index)
        check(cur.state == ChunkState.INFLIGHT) { "markDone 只作用于 INFLIGHT 块" }
        check(cur.pos == cur.endInclusive + 1) { "块未写满不得标 done" }
        slots[index] = cur.copy(state = ChunkState.DONE)
    }

    /** INFLIGHT → PENDING（pos 保留 = 块内续传起点，FR-008）。 */
    @Synchronized
    fun releaseInflight(index: Int) {
        val cur = slots.getOrNull(index) ?: return
        if (cur.state == ChunkState.INFLIGHT) {
            slots[index] = cur.copy(state = ChunkState.PENDING)
        }
    }

    /** 任务级收口：暂停 / 取消 / worker 退出时，把全部 INFLIGHT 归还 PENDING。 */
    @Synchronized
    fun releaseAllInflight() {
        for (i in slots.indices) {
            val cur = slots[i] ?: continue
            if (cur.state == ChunkState.INFLIGHT) {
                slots[i] = cur.copy(state = ChunkState.PENDING)
            }
        }
    }

    /** 完成断言通过后：DONE → VERIFIED（单向，FR-005）。 */
    @Synchronized
    fun markAllVerified() {
        for (i in slots.indices) {
            val cur = slots[i] ?: continue
            if (cur.state == ChunkState.DONE) {
                slots[i] = cur.copy(state = ChunkState.VERIFIED)
            }
        }
    }

    /** 全量重下（FR-006：200 / 总长不一致 → 块表清零，绝不拼接新旧字节）。 */
    @Synchronized
    fun resetAll() {
        for (i in slots.indices) {
            val cur = slots[i] ?: continue
            slots[i] = cur.copy(state = ChunkState.PENDING, pos = cur.start)
        }
    }

    /** 是否还有可领块（PENDING 存在）。 */
    @Synchronized
    fun hasPending(): Boolean = slots.any { it?.state == ChunkState.PENDING }

    @Synchronized
    fun doneCount(): Int = slots.count { it?.state == ChunkState.DONE || it?.state == ChunkState.VERIFIED }

    @Synchronized
    fun totalCount(): Int = slots.count { it != null }

    /**
     * 已接收字节（单调不回退口径，§5 契约）：
     * DONE/VERIFIED 记整块；INFLIGHT/PENDING 记已写前缀（pos - start）。
     */
    @Synchronized
    fun receivedBytes(): Long =
        slots.sumOf { span ->
            if (span == null) {
                0L
            } else {
                when (span.state) {
                    ChunkState.DONE, ChunkState.VERIFIED -> span.length
                    ChunkState.INFLIGHT, ChunkState.PENDING -> span.pos - span.start
                }
            }
        }

    /** 持久化视图（深拷贝 + 按 start 升序，写控制文件用）。 */
    @Synchronized
    fun toSpans(): List<ChunkSpan> = liveSorted()

    /**
     * 覆盖断言（FR-010 ①）：块表必须恰好覆盖 [0, total) —— 无洞、无叠、
     * 无越界，且所有块 DONE/VERIFIED。
     */
    @Synchronized
    fun coverageOk(): Boolean {
        var cursor = 0L
        for (span in liveSorted()) {
            if (span.state != ChunkState.DONE && span.state != ChunkState.VERIFIED) return false
            if (span.start != cursor) return false
            cursor = span.endInclusive + 1
        }
        return cursor == totalBytes
    }
}