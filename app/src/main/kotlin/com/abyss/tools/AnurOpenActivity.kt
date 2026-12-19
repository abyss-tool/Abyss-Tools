package com.abyss.tools

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.abyss.tools.core.anur.AnurSpec
import com.abyss.tools.feature.anur.AnurInstallParse
import com.abyss.tools.feature.anur.AnurInstallRequest
import com.abyss.tools.feature.anur.AnurOpenParse
import com.abyss.tools.feature.anur.AnurOpenRequest
import com.abyss.tools.feature.anur.AnurOpenRequests
import com.abyss.tools.feature.anur.AnurOpenSource
import com.abyss.tools.feature.anur.AnurRuntimeHub
import java.io.ByteArrayOutputStream
import java.io.FileInputStream

/**
 * FEAT-048 anurjs 的外部入口：`anur://s?m=…` 分享链接、`.anurcard` 卡带文件、
 * `.anur` 模块包（intent-filter 见 Manifest，exported + BROWSABLE：任意应用都能
 * 拉起本页）。
 *
 * 本页不渲染业务界面、不执行任何模块代码，只做三件事：
 *  1. 把 intent.data 解析清楚：链接字符串 → [AnurOpenRequest]；content:// 或
 *     file:// 指向的文件先按上限截断读取（卡带 16 KiB、模块包 8 MiB），再分别
 *     解析成打开请求或安装请求；
 *  2. 用户确认后投递到 [AnurRuntimeHub]：打开请求进 `pendingOpen`，由主壳对照
 *     装机记录裁决（未安装 / 已停用 / 版本不符只提示并回到模块库）；安装请求进
 *     `pendingInstall`，由模块库页走与手动安装相同的流程（验签、自检、逐个同意）；
 *  3. 拉起主界面后立即 finish（外部入口不留在返回栈里）。
 *
 * 为什么要确认（同 RestoreAliasActivity 的 C-09 / SEC-010 闸门）：链接、卡带与安装
 * 包都是别人给的，打开会话就会执行模块入口代码 —— 任意第三方应用都能构造这样的
 * 意图，所以「开不开、装不装」必须由用户点，后台拉起只得到一个可取消的确认页。
 * 唯一的例外是模块自己发的通知：那枚一次性令牌只存在于本进程签发的点击意图里
 * （见 [AnurRuntimeHub.issueNotificationToken]），核销成功才免确认。
 */
class AnurOpenActivity : Activity() {

    /** intent 解析结果：打开一个已装模块 / 安装一个模块包 / 无法识别。 */
    private sealed interface Parsed {
        class Open(val request: AnurOpenRequest) : Parsed

        class Install(val request: AnurInstallRequest) : Parsed

        data class Bad(val reason: String) : Parsed
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent?.data
        if (intent?.action != Intent.ACTION_VIEW || uri == null) {
            finishWith("无法打开：不是 anur 链接、卡带或模块包")
            return
        }
        val token = intent.getStringExtra(AnurRuntimeHub.EXTRA_NOTIFICATION_TOKEN)
        // 普通 Activity 没有 lifecycleScope：文件最多读 8 MiB 出头，单独开一个线程读完再回主线程
        Thread {
            val parsed = runCatching { parse(uri) }
                .getOrElse { Parsed.Bad("读取失败：${it.message ?: it::class.simpleName}") }
            runOnUiThread {
                when (parsed) {
                    is Parsed.Open -> openOrConfirm(parsed.request, token)
                    is Parsed.Install -> confirmInstall(parsed.request)
                    is Parsed.Bad -> finishWith(parsed.reason)
                }
            }
        }.start()
    }

    private fun parse(uri: Uri): Parsed {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "anur") {
            return when (val parsed = AnurOpenRequests.fromLink(uri.toString())) {
                is AnurOpenParse.Ok -> Parsed.Open(parsed.request)
                is AnurOpenParse.Bad -> Parsed.Bad(parsed.reason)
            }
        }
        if (scheme != "content" && scheme != "file") return Parsed.Bad("无法打开：不认识的地址类型")
        if (isPackage(uri)) {
            val bytes = readBytes(uri, AnurSpec.MAX_PACKAGE_BYTES.toInt()) ?: return Parsed.Bad("读取模块包失败")
            return when (val parsed = AnurOpenRequests.fromPackage(bytes)) {
                is AnurInstallParse.Ok -> Parsed.Install(parsed.request)
                is AnurInstallParse.Bad -> Parsed.Bad(parsed.reason)
            }
        }
        val bytes = readBytes(uri, AnurOpenRequests.MAX_CARD_BYTES) ?: return Parsed.Bad("读取卡带文件失败")
        return when (val parsed = AnurOpenRequests.fromCard(String(bytes, Charsets.UTF_8))) {
            is AnurOpenParse.Ok -> Parsed.Open(parsed.request)
            is AnurOpenParse.Bad -> Parsed.Bad(parsed.reason)
        }
    }

    /** 认安装包的依据：模块包专用 MIME，或文件名以 .anur 结尾；卡带的专用 MIME 明确排除在外。 */
    private fun isPackage(uri: Uri): Boolean {
        val type = intent?.type?.lowercase()
        if (type == AnurSpec.MIME) return true
        if (type == AnurSpec.CARD_MIME) return false
        return uri.lastPathSegment?.lowercase()?.endsWith(".anur") == true
    }

    /** 最多读 limit 字节出头：超过上限的文件不读完（防超大文件把内存打满），由解析器按体积拒收。 */
    private fun readBytes(uri: Uri, limit: Int): ByteArray? = runCatching {
        val stream = if (uri.scheme == "file") uri.path?.let(::FileInputStream) else contentResolver.openInputStream(uri)
        stream?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (out.size() <= limit) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    /** 模块自己发的通知被点开：令牌核销成功就直接打开，否则与其他外部链接一样先确认。 */
    private fun openOrConfirm(request: AnurOpenRequest, token: String?) {
        if (AnurRuntimeHub.consumeNotificationToken(token, request.moduleId)) {
            AnurRuntimeHub.requestOpen(request)
            openMain()
            return
        }
        confirmOpen(request)
    }

    private fun confirmOpen(request: AnurOpenRequest) {
        val source = when (request.source) {
            AnurOpenSource.DEEP_LINK -> "分享链接"
            AnurOpenSource.CARD_FILE -> "卡带${request.cardName?.let { "「$it」" } ?: ""}"
        }
        val lines = buildString {
            append("来自$source\n模块：${request.moduleId}")
            request.faceId?.let { append("\n入口：$it") }
            request.versionLock?.let { append("\n版本：$it") }
            request.params.forEach { (key, value) -> append("\n$key = $value") }
        }
        AlertDialog.Builder(this)
            .setTitle("打开 anurjs 模块")
            .setMessage(lines)
            .setPositiveButton("打开") { _, _ ->
                AnurRuntimeHub.requestOpen(request)
                openMain()
            }
            .setNegativeButton("取消") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun confirmInstall(request: AnurInstallRequest) {
        val lines = buildString {
            append("模块：${request.name}（${request.moduleId}）\n版本：${request.version}\n作者：${request.author}")
            if (request.capabilities.isNotEmpty()) append("\n申请的能力：${request.capabilities.joinToString("，")}")
        }
        AlertDialog.Builder(this)
            .setTitle("安装 anurjs 模块")
            .setMessage(lines)
            .setPositiveButton("安装") { _, _ ->
                AnurRuntimeHub.requestInstall(request)
                openMain()
            }
            .setNegativeButton("取消") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun openMain() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }

    private fun finishWith(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }
}
