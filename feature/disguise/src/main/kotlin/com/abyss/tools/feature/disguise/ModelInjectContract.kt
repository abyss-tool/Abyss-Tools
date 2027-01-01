package com.abyss.tools.feature.disguise

import android.net.Uri

/**
 * 注入链路的跨进程契约常量（N-SBX-001）：宿主侧 Provider（ModelSpoofProfileProvider）
 * 与目标进程内的模块入口（ModelSpoofModule）共用同一份 authority / 列名 / 方法名 /
 * extras 键，杜绝两侧各写一串字面量而漂移。
 *
 * 本文件会被加载进目标 App 进程：只引用 android.net.Uri，不引用 Compose / AndroidX。
 */
object ModelInjectContract {

    /** Provider authority（与 feature/disguise AndroidManifest 的声明一致）。 */
    const val AUTHORITY = "com.abyss.tools.modelspoof"

    /** 当前注入档案的查询路径。 */
    const val PATH_ACTIVE = "active"

    /** query 返回的唯一列：一行一列，值为注入契约 JSON（schema abyss-model-inject-v1）。 */
    const val COLUMN_PROFILE_JSON = "profile_json"

    /** call 方法名：目标进程注入完成后回报心跳。 */
    const val METHOD_HEARTBEAT = "heartbeat"

    /** 心跳 extras：写入成功的字段数。 */
    const val EXTRA_APPLIED = "applied"

    /** 心跳 extras：写入失败（含被拒绝）的字段数。 */
    const val EXTRA_FAILED = "failed"

    /** 心跳 extras：目标进程内读回与期望一致的字段数。 */
    const val EXTRA_VERIFIED = "verified"

    /** 心跳 extras：回报时刻（epoch ms，目标进程时钟）。 */
    const val EXTRA_AT = "at"

    /** 心跳应答键。 */
    const val EXTRA_OK = "ok"

    /** 当前注入档案 URI。 */
    val ACTIVE_URI: Uri = Uri.parse("content://$AUTHORITY/$PATH_ACTIVE")
}
