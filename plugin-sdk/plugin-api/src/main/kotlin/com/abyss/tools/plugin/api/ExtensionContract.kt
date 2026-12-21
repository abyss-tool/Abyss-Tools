package com.abyss.tools.plugin.api

import kotlinx.serialization.Serializable

/**
 * 扩展点类型（`abyss-extension-v1` · Abyss Substratum M0 / N-SUB-001 FR-002）。
 *
 * 宿主只认「槽」不认插件：终端 / 文件 / 包管理 / 图形桥接 / 主题等能力都以扩展点接入，
 * 新增扩展点时宿主 APK 二进制不变。类型白名单**封顶 10 种**，新增类型须走 ADR 评审。
 *
 * 与底座 `abyss-plugin-linux` 的 `runtime-api/.../ExtensionContract.kt` 逐项镜像
 *（夹具 `core/plugin/src/test/resources/abyss-extension-v1.json` 两侧逐字节一致）。
 */
@Serializable
enum class ExtensionPointType {
    NAV_ENTRY,
    WORKSPACE_PANEL,
    TERMINAL_BACKEND,
    FILE_SYSTEM,
    DISPLAY_BRIDGE,
    PORT_FORWARDER,
    SNAPSHOT_STORE,
    TASK_STEP,
    SETTINGS_SECTION,
    THEME_CONTRIB,
    ;

    companion object {
        fun fromId(raw: String): ExtensionPointType? = entries.firstOrNull { it.name == raw }
    }
}

/**
 * 扩展声明（`plugin.json.extensions[]`）—— 纯数据载体，构造期不做形态校验：
 * 索引里的一条坏声明只应让**该条**被注册表拒绝并给出原因（`X_EXT_*`），
 * 而不是让整页插件中心解析失败。校验与槽位仲裁见 `core:plugin` 的 `ExtensionRegistry`。
 *
 * 纪律：签名摘要由宿主在发现时填充，**不采信插件自报**，故本结构不含签名字段。
 */
@Serializable
data class ExtensionDeclaration(
    /** 全局唯一 id（推荐以插件 id 为前缀：`abyss-plugin-linux.terminal`）。 */
    val id: String,
    val type: String = "",
    /** 能力或实现标识（如 `pty`、`apk`、`vnc://127.0.0.1:5900`）。 */
    val provides: String = "",
    /** 目标槽位 id（nav / workspace / panel / terminal / settings / service）。 */
    val slot: String = "",
    /** 扩展点独立版本（热更新粒度）。 */
    val version: String = "",
    /** 所需特性（超集判定；不满足时显示但标不可用并给出原因）。 */
    val requiresFeatures: List<String> = emptyList(),
    /** 所依赖的能力 id（如 `linux-runtime-v1`）。 */
    val requiresCapabilities: List<String> = emptyList(),
    /** 该扩展点要求的最低宿主 API（缺省 3；旧宿主忽略声明，不报错）。 */
    val minHostApi: Int = 3,
    /** 排序权重：数值越小越靠前；同槽位超限时按 rank 截断（防刷屏）。 */
    val rank: Int = 0,
    /** 人话标题（宿主直出；空 = 取 provides）。 */
    val title: String = "",
    /** 图标键（宿主图标表内的键名，禁止携带任意资源引用）。 */
    val iconKey: String = "",
    /** 承载该扩展点界面的 Activity 类名（可空：宿主按动作串解析）。 */
    val activity: String = "",
) {
    /** 已登记类型（未登记类型由注册表以 `X_EXT_TYPE_UNKNOWN` 拒绝，不在这里抛）。 */
    val resolvedType: ExtensionPointType? get() = ExtensionPointType.fromId(type)
}
