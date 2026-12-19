package com.abyss.tools.core.anur

/**
 * ANUR-1 规格常量（DC-022 · FEAT-048）。
 *
 * 这些数字就是规范正文里的数字，改一个等于改规范：
 *  - 包是纯 ZIP：`manifest.json` 必须是首个条目且 STORED；末尾注释固定为
 *    [ZIP_COMMENT]（嗅探标记，不是魔数 —— 模块必须能被 unzip 直接打开看源码）；
 *  - 签名对原始字节做（`manifest_bytes + 0x00 + hashes_bytes`），不做 JSON
 *    规范化 —— 规范化是实现分歧最多的地方，这里不留分歧的可能；
 *  - 体积上限是为了让「一个恶意包撑爆内存」在解析阶段就不可能发生。
 */
object AnurSpec {
    /** 规范版本（`spec` 字段）。宿主只接受 `spec <= SPEC`。 */
    const val SPEC: Int = 1

    const val FORMAT_NAME = "ANUR-1"
    const val EXTENSION = "anur"
    const val MIME = "application/vnd.anur.module+zip"
    const val SCHEME = "anur"

    /** 分享卡带（模块 + 参数快照）。 */
    const val CARD_EXTENSION = "anurcard"
    const val CARD_MIME = "application/vnd.anur.card+json"

    /** ZIP 末尾注释：包的嗅探标记。 */
    const val ZIP_COMMENT = "ANUR/1"

    const val MANIFEST_ENTRY = "manifest.json"
    const val META_DIR = "META-INF/"
    const val SIG_ENTRY = "META-INF/sig.ed25519"
    const val HASHES_ENTRY = "META-INF/hashes.sha256"
    const val ICON_ENTRY = "icon.png"

    // ── 体积与条目上限（防解压炸弹 / 防内存放大） ──────────────────────────
    const val MAX_PACKAGE_BYTES: Long = 8L * 1024 * 1024
    const val MAX_ENTRIES: Int = 48
    const val MAX_ENTRY_BYTES: Long = 1024L * 1024
    const val MAX_TOTAL_BYTES: Long = 12L * 1024 * 1024
    const val MAX_MANIFEST_BYTES: Int = 64 * 1024
    const val MAX_ICON_BYTES: Int = 256 * 1024
    const val MAX_HASH_LIST_BYTES: Int = 16 * 1024

    /** 压缩比上限（解压后 / 压缩后）。文本正常在 10 以内，超过即视为可疑。 */
    const val MAX_COMPRESS_RATIO: Long = 200
    const val MAX_PATH_LENGTH: Int = 128

    // ── 执行约束 ───────────────────────────────────────────────────────────
    /** action：一次动作的最长执行时间。 */
    const val ACTION_TIMEOUT_MS: Long = 3_000
    /** session：退到后台多久后自动暂停并释放资源。 */
    const val SESSION_BACKGROUND_PAUSE_MS: Long = 5 * 60_000
    /** ephemeral：瞬态运行最长存活时间，超时自毁。 */
    const val EPHEMERAL_MAX_MS: Long = 10 * 60_000
    /** selftest：自检最长执行时间。 */
    const val SELFTEST_TIMEOUT_MS: Long = 5_000
    /** 单次宿主能力调用（含 shell 往返）的硬上限。 */
    const val CAPABILITY_TIMEOUT_MS: Long = 8_000
    /** 每次运行的指令预算（防死循环）。 */
    const val INSTRUCTION_BUDGET: Long = 10_000_000
    /** 崩溃隔离：10 分钟内 3 次崩溃 → 自动停用。 */
    const val CRASH_WINDOW_MS: Long = 10 * 60_000
    const val CRASH_LIMIT: Int = 3
    /** 审计环形缓冲容量（内存内，落盘由 Android 层决定）。 */
    const val AUDIT_CAPACITY: Int = 500

    // ── 总线 ───────────────────────────────────────────────────────────────
    const val BUS_MAX_PAYLOAD_BYTES: Int = 4 * 1024
    const val BUS_RATE_WINDOW_MS: Long = 10_000
    const val BUS_RATE_LIMIT: Int = 30
    const val BUS_MAX_SUBSCRIPTIONS: Int = 16

    // ── 持久化 ──────────────────────────────────────────────────────────────
    const val STORE_MAX_KEY_LENGTH: Int = 64
    const val STORE_MAX_VALUE_BYTES: Int = 4096
    const val STORE_MAX_KEYS: Int = 64

    // ── 词法 ────────────────────────────────────────────────────────────────
    val KINDS: Set<String> = setOf("tool", "toy", "game")
    val RUNTIMES: Set<String> = setOf("rhino", "blueprint")
    val FACE_MODES: Set<String> = setOf("session", "action", "tile", "share", "widget")
    val FALLBACK_ACTIONS: Set<String> = setOf("degrade", "switch", "abort")
    val PARAM_TYPES: Set<String> = setOf("int", "enum", "bool")

    const val AUTHOR_KEY_PREFIX = "ed25519:"
    val AUTHOR_KEY_PATTERN = Regex("^ed25519:[A-Za-z0-9+/]{43}=$")
    val ID_PATTERN = Regex("^[a-z0-9_.]{3,255}$")
    /** 能力标签：点分小写、2–4 段（`<domain>[.<sub>.]<verb>`，如 `settings.global.read`），总长另限 32。 */
    val TAG_PATTERN = Regex("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*){1,3}$")
    val PARAM_NAME_PATTERN = Regex("^[a-z][a-z0-9_]{0,31}$")
    val FACE_ID_PATTERN = Regex("^[a-z0-9][a-z0-9_-]{0,31}$")

    /** 包根目录允许出现的文件（其余 .js 入口按扩展名白名单放行）。 */
    val ALLOWED_ROOT_FILES: Set<String> = setOf(MANIFEST_ENTRY, ICON_ENTRY)
    val ALLOWED_ROOT_DIRS: Set<String> = setOf("libs", "actions", "webui", "META-INF")
    val ALLOWED_EXTENSIONS: Set<String> = setOf(
        ".js", ".json", ".html", ".css", ".png", ".jpg", ".jpeg", ".webp", ".svg",
        ".gif", ".ico", ".txt", ".md", ".woff", ".woff2", ".ttf",
    )

    /** 顶层必填 / 可选键；其余顶层键必须以 `x-` 开头（OPEN 扩展位）。 */
    val MANIFEST_KEYS: Set<String> = setOf(
        "spec", "id", "name", "version", "kind", "runtime", "entry", "capabilities",
        "triggers", "author", "params", "autoRevert", "faces", "instances", "ephemeral",
        "selftest", "fallback", "ui",
    )
}
