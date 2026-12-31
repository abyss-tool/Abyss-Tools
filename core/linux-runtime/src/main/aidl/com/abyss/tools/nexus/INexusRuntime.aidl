// INexusRuntime —— 归墟常驻特权服务的 AIDL 入口（N-NXS-003 §6 / ADR-020 D-6）。
//
// 纪律：
//  - 契约只保留一份定义（nexus_aidl_gate.py 守卫），禁止第二副本；
//  - issueGrant / exec / shutdown 以 Binder.getCallingUid() 为准，包名/证书由 daemon 经
//    系统 PackageManager 反查（NexusServiceManager.resolveCaller），客户端自报的身份必须
//    与反查结果一致，服务端不信任自报值；
//  - 新增方法保持 v1 兼容；删除/改语义必须新开 v2 契约。
package com.abyss.tools.nexus;

import com.abyss.tools.nexus.CallerIdentityData;
import com.abyss.tools.nexus.NexusExecResultData;
import com.abyss.tools.nexus.NexusCapabilityData;
import com.abyss.tools.nexus.NexusRuntimeInfoData;
import com.abyss.tools.nexus.NexusSessionGrantData;

interface INexusRuntime {
    /** 运行时第一帧快照（不签发凭证、不启动会话）。 */
    NexusRuntimeInfoData getRuntimeInfo();

    /** 签发 grant：调用方 uid 必须等于 Binder.getCallingUid()。 */
    NexusSessionGrantData issueGrant(in CallerIdentityData caller, in NexusCapabilityData required);

    /** 吊销 grant（即时失效）。 */
    void revokeGrant(String grantId);

    /** 进程与 binder 存活探针（客户端 death recipient 之外的轻量兜底）。 */
    boolean isAlive();

    /**
     * 以常驻服务身份执行单条命令（sh -c）。
     * 放行条件（全部命中才执行，fail-closed）：grant 由本服务签发、未吊销、未过期、
     * 含 NEW_PROCESS 能力，且 Binder.getCallingUid() 等于 grant.uid。
     * 命令在送达前被拒绝抛 SecurityException / IllegalArgumentException；
     * 超时即强杀进程树并如实标注 timedOut；输出按 maxStreamBytes 截断并标注 truncated。
     */
    NexusExecResultData exec(in NexusSessionGrantData grant, String command, long timeoutMs, int maxStreamBytes);

    /**
     * 分片读取一次执行的输出（Binder 单次事务有上限，exec 只带回开头一段）。
     * 执行记录只对签发它的调用方 uid 开放；记录不存在或已过期返回 null。
     *
     * @param stream 1 = stdout，2 = stderr
     * @param offset 起始字符位置（0 起）
     * @return 从 offset 起最多一段文本
     */
    String readExecOutput(String execId, int stream, int offset);

    /**
     * 停用内置特权（ADR-025 撤销闭环）：吊销全部 grant、摘除 abyss_nexus 服务并退出常驻进程。
     * 调用方须为归墟宿主（鉴权同 issueGrant：Binder 调用方 uid 经系统反查为宿主包持有者）。
     */
    void shutdown();
}
