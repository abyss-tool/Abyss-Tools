package com.abyss.tools.device

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.provider.Settings
import com.abyss.tools.backend.RootBackendAssembly
import com.abyss.tools.core.device.identification.ReadResult
import java.io.File

/**
 * P9 · 本地通道读取缝（N-DPR-001 0.5 技术方案 §4.1）。
 *
 * 为什么是接口：`AndroidDeviceProbe` 的合成逻辑要保持 JVM 可测——本地文件 / GL / 设置 /
 * 包可见性这些 Android 触点全部收敛到一个可替换的接口后面；生产实现 [AndroidLocalReaders]
 * 是唯一 Android 触点，JVM 测试用假实现。全部方法只读、不抛异常（失败以人话原因返回）。
 */
interface LocalReaders {
    /** `Runtime.availableProcessors()`；null = 不可用。 */
    fun availableProcessors(): Int?

    /** `System.getProperty("os.version")`（内核 release 的零权限来源）。 */
    fun osVersion(): ReadResult

    /** 本地读取 `/proc/cpuinfo`。 */
    fun cpuinfo(): ReadResult

    /** 本地读取 `/proc/version`。 */
    fun procVersion(): ReadResult

    /** GL 字符串（专用线程 EGL 上下文）；失败带原因。 */
    fun glStrings(): GlRead

    /** `Settings.Global.ADB_ENABLED`。 */
    fun adbEnabled(): SettingRead

    /** `Settings.Global.DEVELOPMENT_SETTINGS_ENABLED`。 */
    fun developerSettingsEnabled(): SettingRead

    /** 本地 PATH 枚举 su（复用 P4 既有 `RootBackendAssembly.locateSuPath`）。 */
    fun suPath(): SuRead

    /**
     * 包可见性查询到的 root 管理器家族显示名（复用 P4 既有 `RootAvailabilityProbe`）；
     * null = 查询失败。
     */
    fun rootManagers(): Set<String>?
}

/** GL 字符串读数；[failure] 非空表示上下文创建 / 读取失败。 */
data class GlRead(
    val vendor: String? = null,
    val renderer: String? = null,
    val version: String? = null,
    val failure: String? = null,
)

/** 布尔设置读数；[failure] 非空表示读取异常。 */
data class SettingRead(val value: Boolean? = null, val failure: String? = null)

/** su 枚举读数；[failure] 非空表示枚举过程异常。 */
data class SuRead(val path: String? = null, val failure: String? = null)

/**
 * [LocalReaders] 的 Android 实现（唯一 Android 触点）。
 *
 * 安全边界：只读；不新增权限；GL 上下文只取字符串后立即释放，在专用线程执行，
 * 不触碰 UI 线程的 EGL 状态；不调用 `eglTerminate`（默认显示被进程内其他 EGL 使用者共享）。
 */
class AndroidLocalReaders(private val context: Context) : LocalReaders {

    private val appContext: Context = context.applicationContext

    override fun availableProcessors(): Int? = Runtime.getRuntime().availableProcessors()

    override fun osVersion(): ReadResult {
        val v = System.getProperty("os.version")
        return if (v.isNullOrBlank()) ReadResult.Fail("os.version 为空") else ReadResult.Ok(v)
    }

    override fun cpuinfo(): ReadResult = readProcFile("/proc/cpuinfo")

    override fun procVersion(): ReadResult = readProcFile("/proc/version")

    override fun glStrings(): GlRead = when (val outcome = GpuInfoReader.read()) {
        is GpuInfoReader.Outcome.Strings -> GlRead(outcome.vendor, outcome.renderer, outcome.version)
        GpuInfoReader.Outcome.TIMEOUT -> GlRead(failure = "GL 读取超时（驱动无响应）")
        GpuInfoReader.Outcome.BUSY -> GlRead(failure = "上一次 GL 读取仍在进行")
        GpuInfoReader.Outcome.FAILED -> GlRead(failure = GpuInfoReader.lastFailure())
    }

    override fun adbEnabled(): SettingRead = readGlobalSetting(Settings.Global.ADB_ENABLED, "ADB_ENABLED")

    override fun developerSettingsEnabled(): SettingRead =
        readGlobalSetting(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, "DEVELOPMENT_SETTINGS_ENABLED")

    override fun suPath(): SuRead = SuRead(path = RootBackendAssembly.locateSuPath())

    override fun rootManagers(): Set<String>? {
        // 只把 NameNotFoundException 当作「不可见」；其他异常（如 PackageManager 不可用）返回 null → UNKNOWN。
        // 包名表与家族换算复用 P4 的 RootAvailabilityProbe，不新建第二套事实源。
        val families = com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe.RootManagerFamily.entries
        val visible = mutableListOf<String>()
        for (family in families) {
            // F-6（P11-C）：模块形态家族（packageName=null，如 Sui）不可经
            // PackageManager 探测（无管理器 App）——跳过，不算「不可见」
            val pkg = family.packageName ?: continue
            try {
                appContext.packageManager.getPackageInfo(pkg, 0)
                visible += pkg
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                // 不可见 = 未安装或被隐藏（正常态，继续查下一个）
            } catch (e: Exception) {
                // 理由：查询本身失败时按「未知」而非「未发现」上报（证据缺失不等于不存在）
                return null
            }
        }
        return com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe
            .evaluate(com.abyss.tools.core.privilege.backend.rootsu.RootAvailabilityProbe.RootProbeInputs(suPath = "", installedPackages = visible.toSet()))
            .detectedFamilies.map { it.displayName }.toSet()
    }

    private fun readGlobalSetting(key: String, label: String): SettingRead = try {
        SettingRead(value = Settings.Global.getInt(appContext.contentResolver, key) == 1)
    } catch (e: Exception) {
        // 理由：设置项不可读（厂商裁剪 / 权限策略）按 UNKNOWN 处理，带原因，不猜默认值
        SettingRead(failure = "$label 读取失败：${e.message ?: e.javaClass.simpleName}")
    }

    private fun readProcFile(path: String): ReadResult = try {
        val file = File(path)
        if (!file.isFile) {
            ReadResult.Fail("$path 不存在")
        } else {
            // 限长 256 KiB：/proc/cpuinfo 在众核设备上也就几 KiB，超限即视为异常输入
            //（不用 InputStream.readNBytes：minSdk 26 无此 API）
            val bytes = readBounded(file, MAX_PROC_BYTES + 1)
            if (bytes.size > MAX_PROC_BYTES) {
                ReadResult.Fail("$path 超过 ${MAX_PROC_BYTES} 字节上限")
            } else {
                ReadResult.Ok(bytes.toString(Charsets.UTF_8))
            }
        }
    } catch (e: Exception) {
        // 理由：/proc 节点受 SELinux 策略限制时读取失败是预期态——如实带原因返回，由 shell 通道兜底
        ReadResult.Fail("$path 读取失败：${e.message ?: e.javaClass.simpleName}")
    }

    private fun readBounded(file: File, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (out.size() < limit) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, minOf(n, limit - out.size()))
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val MAX_PROC_BYTES = 256 * 1024
    }
}

/** GL 字符串。 */
data class GlStrings(val vendor: String?, val renderer: String?, val version: String?)

/**
 * GL 字符串读取（Adreno / Mali / PowerVR 等渲染器名的零权限来源）。
 *
 * 为什么需要 EGL 上下文：`glGetString` 只在当前线程有已 current 的上下文时有效。这里在**专用线程**
 * 上建一个 1×1 pbuffer 的 ES 2.0 上下文，取 `GL_VENDOR / GL_RENDERER / GL_VERSION` 后立即释放；
 * 任一步失败返回 null（GPU 字段按 UNKNOWN 处理，不影响其他识别字段）。
 */
object GpuInfoReader {

    private const val JOIN_TIMEOUT_MS = 3_000L

    /** 读取结果：字符串 / 超时（驱动无响应）/ 上一次读取仍在进行 / 失败（原因见 [lastFailure]）。 */
    sealed interface Outcome {
        data class Strings(val vendor: String?, val renderer: String?, val version: String?) : Outcome
        data object TIMEOUT : Outcome
        data object BUSY : Outcome
        data object FAILED : Outcome
    }

    private val inFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    private var lastFailure: String = "EGL 上下文不可用或 GL 字符串为空"

    fun lastFailure(): String = lastFailure

    /**
     * 在专用线程读取；同一时刻只允许一次在途读取（驱动卡住时不叠加新线程）。
     * 超时后工作线程可能仍存活并持有 EGL 资源直至驱动返回——inFlight 标志保证这种有界泄漏
     * 不会随刷新次数增长；期间再次读取返回 BUSY。
     */
    fun read(): Outcome {
        if (!inFlight.compareAndSet(false, true)) return Outcome.BUSY
        val holder = java.util.concurrent.atomic.AtomicReference<Outcome?>()
        val worker = Thread({
            try {
                var failure: String? = null
                val gl = runCatching { readOnCurrentThread() }.getOrElse { e ->
                    // 理由：GL 驱动差异导致的任何异常都收敛为「GPU 不可读」（可选能力探测失败）
                    failure = "GL 读取失败：${e.message ?: e.javaClass.simpleName}"
                    null
                }
                holder.set(
                    if (gl != null) Outcome.Strings(gl.vendor, gl.renderer, gl.version)
                    else {
                        lastFailure = failure ?: "EGL 上下文不可用或 GL 字符串为空"
                        Outcome.FAILED
                    },
                )
            } finally {
                inFlight.set(false)
            }
        }, "abyss-gpu-info")
        worker.isDaemon = true
        worker.start()
        worker.join(JOIN_TIMEOUT_MS)
        return holder.get() ?: Outcome.TIMEOUT
    }

    private fun readOnCurrentThread(): GlStrings? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) return null
        val config = configs[0] ?: return null
        val surface = EGL14.eglCreatePbufferSurface(
            display, config,
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        if (surface == null || surface == EGL14.EGL_NO_SURFACE) return null
        val context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        if (context == null || context == EGL14.EGL_NO_CONTEXT) {
            EGL14.eglDestroySurface(display, surface)
            return null
        }
        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR)
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER)
            val versionString = GLES20.glGetString(GLES20.GL_VERSION)
            if (vendor == null && renderer == null) return null
            return GlStrings(vendor, renderer, versionString)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglReleaseThread()
        }
    }
}
