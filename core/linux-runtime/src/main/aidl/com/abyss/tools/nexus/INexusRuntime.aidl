// INexusRuntime —— 归墟常驻特权服务的 AIDL 入口（N-NXS-003 §6 / ADR-020 D-6）。
//
// 纪律：
//  - 契约只保留一份定义（nexus_aidl_gate.py 守卫），禁止第二副本；
//  - issueGrant 以 Binder.getCallingUid() 校验调用方 uid，包名/证书由宿主侧
//    NexusCallerResolver 反查后传入，服务端不信任客户端自报的身份；
//  - 新增方法保持 v1 兼容；删除/改语义必须新开 v2 契约。
package com.abyss.tools.nexus;

import com.abyss.tools.nexus.CallerIdentityData;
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
}
