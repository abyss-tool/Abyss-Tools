package com.abyss.tools.core.privilege.backend

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * U9 · 权限后端注册表（N-RTB-001 FR-003，P2-B 批次）。
 *
 * 注册 / 注销 / 按轨道枚举 / 按 id 查询；并发安全（注册表结构）。
 *
 * fail-closed 语义：
 *  - **空注册表 ≠ 全部允许**——未注册的后端不能被假定为可用（`isRegistered`
 *    恒 false）；消费方（组合层路径② / 前置段资格门）据此如实产出
 *    UNTESTED / UNKNOWN_DEVICE；
 *  - 不做「默认选择」——任何消费方不得从注册表直接取「活跃后端」执行，
 *    授权流唯一经 `PrivilegeClient`（归墟 I-9 不变式，本注册表零放行面）；
 *  - 防重复注册（同 id 二次注册拒绝）与注销后查询如实 miss；
 *  - **防状态污染**：注册表只持有后端引用不做状态缓存——`status()` 一律
 *    转发后端实查，注册表层面不镜像 / 不推断后端状态。
 *
 * 与 `:core:device` 组合层的桥接：`AdapterRegistryQuery`（N-DCP-001 0.4）由
 * `:app` 装配桥接到本注册表的 `isRegistered`——Track B 占位注册（元数据登记）
 * 计入「已注册」；可用性（status）不参与该查询（组合层只关心注册事实）。
 */
class BackendRegistry {

    private val byId = ConcurrentHashMap<String, PrivilegeBackend>()
    private val order = CopyOnWriteArrayList<PrivilegeBackend>()

    /**
     * 登记后端（元数据在 [PrivilegeBackend.metadata] 惰性读取——注册期做一次
     * 全字段校验快照防漂移：坏元数据进不来，注册后元数据引用恒指向校验过的那份）。
     *
     * @return false = id 冲突拒绝（已注册的后端不被覆盖——防重复注册）。
     */
    fun register(backend: PrivilegeBackend): Boolean {
        val meta = backend.metadata() // 构造期校验（BackendMetadata.init require）
        return byId.putIfAbsent(meta.id, backend) == null && order.addIfAbsent(backend)
    }

    /** 注销（幂等：未注册返回 false；注销后查询如实 miss）。 */
    fun unregister(id: String): Boolean {
        val removed = byId.remove(id) ?: return false
        order.remove(removed)
        return true
    }

    /** 按 id 查询（未注册返回 null——不猜测、不默认可用）。 */
    fun find(id: String): PrivilegeBackend? = byId[id]

    /** 注册事实查询（组合层桥接消费面；未注册恒 false）。 */
    fun isRegistered(id: String): Boolean = byId.containsKey(id)

    /** 全量快照（呈现序 = 注册序；不缓存状态）。 */
    fun all(): List<PrivilegeBackend> = order.toList()

    /** 按轨道枚举（双轨分离，ADR-023 D-1）。 */
    fun byTrack(track: BackendTrack): List<PrivilegeBackend> =
        order.filter { it.metadata().track == track }

    /** 当前注册总数（空表 fail-closed 的观察面）。 */
    val size: Int get() = byId.size
}
