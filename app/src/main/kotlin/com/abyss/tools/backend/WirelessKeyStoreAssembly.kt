package com.abyss.tools.backend

import android.content.Context
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.shell.wireless.AdbKeyStore
import com.abyss.tools.core.shell.wireless.FileAdbKeyStore
import com.abyss.tools.core.shell.wireless.MigratingAdbKeyStore
import java.io.File

/**
 * 无线配对密钥存储装配（DL-029 工作包 A）：全 App 单一密钥事实源。
 *
 * 收口前：[MultiBackendAssembly] 与 `AbyssApplication` 各自构造
 * `FileAdbKeyStore(filesDir/wireless-adb)`——靠「同一文件」保持一致（隐性双实例）。
 * 收口后：统一走本装配的 [MigratingAdbKeyStore]（legacy = 旧文件形态、secure =
 * [SecureAdbKeyStore]），迁移事件与「须重新配对」提示单流单源。
 *
 * 迁移事件持久化：`LegacyWiped` → 「重新配对」人话提示写入 SharedPreferences
 * （跨进程存活），在**首次配对成功**时清除——避免用户重启后丢失「为什么变成未配对」的解释。
 */
object WirelessKeyStoreAssembly {

    private const val PREFS_NAME: String = "wireless_keystore_migration"
    private const val KEY_RE_PAIR_NOTE: String = "re_pair_note"

    @Volatile
    private var store: MigratingAdbKeyStore? = null

    /** 全 App 共享的无线密钥存储（首次调用装配，之后复用同一实例）。 */
    fun store(context: Context): MigratingAdbKeyStore {
        store?.let { return it }
        synchronized(this) {
            store?.let { return it }
            val applicationContext = context.applicationContext
            val created = MigratingAdbKeyStore(
                legacy = legacyFileStore(applicationContext),
                secure = SecureAdbKeyStore(),
                onEvent = { event -> onMigrationEvent(applicationContext, event) },
            )
            store = created
            return created
        }
    }

    /** 旧文件形态存储（迁移读取源；生产路径不再用它落新钥）。 */
    fun legacyFileStore(context: Context): AdbKeyStore =
        FileAdbKeyStore(File(context.filesDir, "wireless-adb"))

    /** 迁移产生的「须重新配对」提示（null = 无迁移提示）。 */
    fun rePairNote(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_RE_PAIR_NOTE, null)

    /** 配对成功后清除迁移提示（重新配对完成即恢复正常文案）。 */
    fun clearRePairNote(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_RE_PAIR_NOTE).apply() // 同上：异步落盘足够（UI 提示语义，审计另有 DiagnosticsLog）
    }

    private fun onMigrationEvent(context: Context, event: MigratingAdbKeyStore.MigrationEvent) {
        when (event) {
            is MigratingAdbKeyStore.MigrationEvent.LegacyWiped -> {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_RE_PAIR_NOTE, RE_PAIR_NOTE_TEXT).apply() // 复审 F-L：调用线程可能是主线程（snapshot 触达）——异步落盘，防 StrictMode/ANR
                log(context, "配对密钥已升级为系统安全密钥库（AndroidKeyStore）；旧文件密钥已安全擦除，需要重新配对一次")
            }
            is MigratingAdbKeyStore.MigrationEvent.LegacyWipeFailed -> {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_RE_PAIR_NOTE, WIPE_FAILED_NOTE_TEXT).apply()
                log(context, "旧配对密钥文件擦除失败（${event.cause.message ?: event.cause.javaClass.simpleName}）——保持未配对态并重试，不回退旧钥")
            }
        }
    }

    private fun log(context: Context, message: String) {
        val kind = DiagnosticsLog.Kind.NEXUS
        val subject = "wireless-channel"
        if (message.contains("失败")) {
            DiagnosticsLog.warn(kind, subject, message)
        } else {
            DiagnosticsLog.info(kind, subject, message)
        }
    }

    private const val RE_PAIR_NOTE_TEXT: String =
        "密钥存储已升级为系统安全密钥库（AndroidKeyStore），原配对凭据已安全擦除——需要重新配对一次"
    private const val WIPE_FAILED_NOTE_TEXT: String =
        "旧配对密钥文件清除失败：配对暂不可用，将在下次触达时重试（不会回退使用旧密钥）"
}
