package com.abyss.tools.feature.downloader

import android.content.Context
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.update.ApkInstallGateway
import com.abyss.tools.feature.downloader.engine.ApkInstallPolicy
import com.abyss.tools.feature.downloader.engine.DownloaderEngine
import com.abyss.tools.feature.downloader.engine.TaskSnapshot
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

/**
 * N-DL-001 —— 下载器仓储（进程级单例，`ARC-003` 手动 DI 形态：feature
 * 模块不反向依赖 :app，宿主与前台服务经 [get] 取同一实例）。
 *
 * 存储边界（FR-016）：`getExternalFilesDir(null)/downloads/`（外部不可用
 * 回退 `filesDir/downloads/`）—— 零新权限；完成后经 FileProvider 分享 /
 * 打开（`file_paths.xml` 已登记 downloads/ 映射）。
 */
class DownloaderRepository private constructor(context: Context) {

    val dataDir: File = context.getExternalFilesDir(null)
        ?.let { File(it, DIR_NAME) }
        ?: File(context.filesDir, DIR_NAME)

    val engine: DownloaderEngine = DownloaderEngine(
        // N-DL-002 U11：默认切换到 OkHttp 传输（连接池 / HTTP2 / 手动重定向）。
        // AndroidRangeTransport 保留为 HttpURLConnection 回退基线，需要时
        // 仅改这一行即可回退，引擎与 UI 零改动（HttpRangeTransport 接口不变）。
        transport = OkHttpRangeTransport("Abyss-Tools/${AppInfo.VERSION_NAME}"),
        dataDir = dataDir,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    init {
        // 冷启重建任务清单（FR-001：控制文件是真值，PAUSED 起步不自动续跑）
        engine.restoreFromDisk()
    }

    /** 任务快照流（§5 契约：UI 唯一消费面）。 */
    val snapshots: StateFlow<List<TaskSnapshot>>
        get() = engine.snapshots

    /**
     * 提交任务。新增参数均带默认值 —— 现有「任意直链」页面调用点零改动；
     * 开源下载中心传入签名索引的 [sha256]、[priorBps] 与 [hostGuard] 即启用
     * 强校验 + 冷启动择优 + 严格通道白名单（N-DL-002 U5/U6/U12）。
     */
    fun submit(
        url: String,
        mirrors: List<String>,
        fileNameOverride: String?,
        sha256: String? = null,
        priorBps: Map<String, Long> = emptyMap(),
        hostGuard: ((String) -> Unit)? = null,
    ): TaskSnapshot = engine.submit(
        DownloaderEngine.TaskSpec(
            url = url,
            mirrors = mirrors,
            fileNameOverride = fileNameOverride?.takeIf { it.isNotBlank() },
            sha256 = sha256,
            priorBps = priorBps,
            hostGuard = hostGuard,
        ),
    )

    /** 冷启恢复 / 续传任务重新注入索引期望值（U5）。 */
    fun setExpectedSha(taskId: String, sha256: String?): Boolean =
        engine.setExpectedSha(taskId, sha256)

    /**
     * N-DL-005：套用设备场景限速（字节/秒；0 = 不限）。与 [DownloaderEngine.EngineConfig.perTaskBps]
     * 取更严者，对在跑任务就地生效（不打断连接）。由 [DownloadSceneMonitor] 在网络 / 省电切换时调用。
     */
    fun applySceneRate(bytesPerSecond: Long) = engine.setSceneRateLimit(bytesPerSecond)

    /** N-DL-007：下载目录容量配额（字节；0 = 不限）。只改阈值，需要立刻收敛再调 [enforceQuota]。 */
    fun setStorageQuota(bytes: Long) = engine.setStorageQuota(bytes)

    /** N-DL-007：立即按 LRU 清理已完成产物回到配额内（阻塞 IO，切出主线程调用；返回清理条数）。 */
    fun enforceQuota(): Int = engine.enforceQuotaNow()

    fun pause(taskId: String): Boolean = engine.pause(taskId)

    fun resume(taskId: String): Boolean = engine.resume(taskId)

    fun cancel(taskId: String): Boolean = engine.cancel(taskId)

    fun delete(taskId: String): Boolean = engine.delete(taskId)

    fun completedFile(taskId: String): File? = engine.completedFile(taskId)

    // ── N-DL-006：完成产物「安装」衔接 ────────────────────────────────

    /** N-DL-006：APK 安装网关（宿主 AbyssApplication 启动时注入 PackageInstallerApkGateway）。 */
    @Volatile
    private var apkInstaller: ApkInstallGateway? = null

    /** N-DL-006：注入安装网关（宿主装配；重复注入以最后一次为准）。 */
    fun setApkInstaller(gateway: ApkInstallGateway) {
        apkInstaller = gateway
    }

    /**
     * N-DL-006：把已完成的 APK 产物交给系统安装通道（同签名门禁 / 用户确认转发 /
     * 结果等待全在网关上）。
     *
     * **阻塞调用**（网关上可等 120s），调用方必须切出主线程。
     * 判据统一走 [ApkInstallPolicy]；拒绝原因以人话 `IllegalStateException` 返回。
     */
    fun installApk(taskId: String): Result<Unit> {
        val snapshot = snapshots.value.firstOrNull { it.taskId == taskId }
            ?: return Result.failure(IllegalStateException("任务不存在"))
        val file = completedFile(taskId)?.takeIf { it.isFile }
        val gateway = apkInstaller
        ApkInstallPolicy.refusal(
            snapshot,
            fileExists = file != null,
            installerReady = gateway != null,
        )?.let { return Result.failure(IllegalStateException(it)) }
        return gateway!!.install(file!!)
    }

    companion object {
        private const val DIR_NAME = "downloads"

        @Volatile
        private var instance: DownloaderRepository? = null

        fun get(context: Context): DownloaderRepository =
            instance ?: synchronized(this) {
                instance ?: DownloaderRepository(context.applicationContext).also { instance = it }
            }
    }
}
