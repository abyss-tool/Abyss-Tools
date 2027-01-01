package com.abyss.tools.core.anur

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.JavaScriptException
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined

/**
 * 宿主给脚本运行时的后端。核心层只定义接口；Android 层实现它：cap 走能力网关、
 * store 落 `AnurKvView`、emit/subscribe 走 `AnurBus`，JVM 单测用假实现。
 */
interface AnurScriptHost {
    val moduleId: String
    val moduleVersion: String
    val faceId: String?
    val params: Map<String, String>

    /**
     * 降级运行的信息（核心能力在当前设备不可用，[AnurFallbackPlanner] 定了降级 / 换入口）。
     * 正常运行为 null；脚本经 `anur.self.degraded` / `anur.self.missing` 读到。
     */
    val degrade: AnurDegradeInfo? get() = null

    /** 一次能力调用。被网关拒绝时抛 [AnurHostException]，脚本可以在 JS 里 catch 到消息。 */
    fun cap(tag: String, args: Map<String, Any?>): Any?

    fun log(text: String)

    /** 往总线发事件：payload 是归一后的值（Map / List / String / Double / Boolean），宿主负责编码成 JSON。 */
    fun emit(event: String, payload: Any?)

    /** 订阅总线事件；返回带命名空间的全名，拒绝时返回 null（事件名不合法 / 订阅数已满）。 */
    fun subscribe(event: String): String?

    fun storeGet(key: String): String?

    /** 设置（value 为 null 即删除）。返回人话错误原因，成功返回 null。 */
    fun storeSet(key: String, value: String?): String?

    /** 同步 HTTP。返回响应体，失败抛 [AnurHostException]。 */
    fun httpFetch(method: String, url: String, headers: Map<String, String>, body: String?): String?

    fun toast(text: String)

    /** 卡片 DSL（JS 对象 → JSON 文本）交给宿主渲染。 */
    fun render(cardJson: String)

    fun uiState(patchJson: String)

    fun notify(title: String, text: String)
}

/** 脚本可以 catch 的宿主拒绝（能力被拒 / 参数不合法等），JS 侧拿到 message 字符串。 */
class AnurHostException(message: String) : RuntimeException(message)

/**
 * 运行时终止：指令预算耗尽 / 超过截止时间 / 没有护栏却在跑。
 * 必须是 [Error] 而不是 Exception —— Rhino 的 JS catch / finally 拦不住 Error，
 * 这是官方文档给的「脚本永远拿不回控制权」的保证。
 */
class AnurScriptAbort(val reason: Reason, message: String) : Error(message) {
    enum class Reason { BUDGET, DEADLINE, UNGUARDED }
}

/** 一次脚本执行的结果：value 是 JS 值归一后的形态（Map / List / String / Double / Boolean / null）。 */
class AnurScriptResult(val value: Any?, val error: String?, val elapsedMs: Long, val abortReason: AnurScriptAbort.Reason? = null) {
    val ok: Boolean get() = error == null
}

/**
 * Rhino 运行时：模块代码唯一的执行环境。
 *
 * 沙箱四件套：`initSafeStandardObjects`（没有 LiveConnect）、ClassShutter 全拒（碰 Java 类就翻脸）、
 * 解释模式（优化级别 -1，指令观察才生效）、`observeInstructionCount` 抛 Error（预算 + 截止时间，
 * JS 拦不住）。ES6 子集（let / const / 箭头函数 / 模板串）够用，class / async 不做。
 *
 * 生命周期：[load] 同步执行入口（main.js）注册动作与订阅；之后宿主按需 [runAction] / [dispatchEvent]，
 * 每次调用各自有预算与截止时间；[runSelftest] 用独立作用域跑自检脚本。
 */
class AnurScriptRuntime(
    private val host: AnurScriptHost,
    private val clock: () -> Long = System::currentTimeMillis,
    private val instructionBudget: Long = AnurSpec.INSTRUCTION_BUDGET,
    private val actionTimeoutMs: Long = AnurSpec.ACTION_TIMEOUT_MS,
    private val selftestTimeoutMs: Long = AnurSpec.SELFTEST_TIMEOUT_MS,
) : AutoCloseable {

    private val factory = object : ContextFactory() {
        override fun makeContext(): Context = super.makeContext().apply {
            optimizationLevel = -1
            languageVersion = Context.VERSION_ES6
            setClassShutter(ClassShutter { false })
            setInstructionObserverThreshold(4_096)
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) = checkGuard(instructionCount)
    }

    private class Guard(val budget: Long, val deadlineNanos: Long, val deadlineText: String) {
        /** Rhino 每次回调只报「自上次以来的条数」，自己累加。 */
        var executed: Long = 0
    }

    private var guard: Guard? = null
    private var moduleScope: Scriptable? = null
    private val actionHandlers = LinkedHashMap<String, Function>()
    private val busHandlers = LinkedHashMap<String, Function>()

    val loaded: Boolean get() = moduleScope != null

    /** 模块注册的动作名（宿主据此决定按钮）。 */
    val actions: Set<String> get() = actionHandlers.keys.toSet()

    /** 模块订阅的事件全名（宿主据此接总线）。 */
    val subscriptions: Set<String> get() = busHandlers.keys.toSet()

    private fun checkGuard(instructionCount: Int) {
        val g = guard ?: throw AnurScriptAbort(AnurScriptAbort.Reason.UNGUARDED, "脚本在没有预算护栏的上下文里执行（宿主程序错误）")
        g.executed += instructionCount
        if (System.nanoTime() > g.deadlineNanos) throw AnurScriptAbort(AnurScriptAbort.Reason.DEADLINE, g.deadlineText)
        if (g.executed > g.budget) throw AnurScriptAbort(AnurScriptAbort.Reason.BUDGET, "指令预算耗尽（上限 ${g.budget} 条）")
    }

    /** 载入并同步执行入口脚本；之后 [runAction] / [dispatchEvent] 才可用。 */
    fun load(source: String, sourceName: String): AnurScriptResult {
        if (moduleScope != null) return AnurScriptResult(null, "模块已经载入过", 0)
        return runGuarded(actionTimeoutMs) { cx ->
            val scope = cx.initSafeStandardObjects()
            installAnur(cx, scope)
            cx.evaluateString(scope, source, sourceName, 1, null)
            moduleScope = scope
            Undefined.instance
        }
    }

    fun runAction(name: String, args: Map<String, String> = emptyMap()): AnurScriptResult {
        val scope = moduleScope ?: return AnurScriptResult(null, "模块尚未载入", 0)
        val fn = actionHandlers[name] ?: return AnurScriptResult(null, "模块没有注册动作「$name」", 0)
        return runGuarded(actionTimeoutMs) { cx -> fn.call(cx, scope, scope, arrayOf(toJs(cx, scope, args))) }
    }

    /** 总线消息到达：在模块作用域里调它注册的处理函数。 */
    fun dispatchEvent(event: String, payload: Any?): AnurScriptResult {
        val scope = moduleScope ?: return AnurScriptResult(null, "模块尚未载入", 0)
        val fn = busHandlers[event] ?: return AnurScriptResult(null, "模块没有订阅「$event」", 0)
        return runGuarded(actionTimeoutMs) { cx -> fn.call(cx, scope, scope, arrayOf(toJs(cx, scope, payload))) }
    }

    /** 独立作用域跑自检脚本，取最后一个表达式的值当报告（`({ ok, checks })` 或 IIFE）。 */
    fun runSelftest(source: String, sourceName: String): AnurSelftestReport {
        val atMs = clock()
        val result = runGuarded(selftestTimeoutMs) { cx ->
            val scope = cx.initSafeStandardObjects()
            installAnur(cx, scope)
            cx.evaluateString(scope, source, sourceName, 1, null)
        }
        return when (result.abortReason) {
            AnurScriptAbort.Reason.DEADLINE -> AnurSelftestReportParser.parse(null, atMs, timedOut = true)
            null -> AnurSelftestReportParser.parse(result.value, atMs, error = result.error)
            else -> AnurSelftestReportParser.parse(null, atMs, error = result.error)
        }
    }

    override fun close() {
        actionHandlers.clear()
        busHandlers.clear()
        moduleScope = null
        guard = null
    }

    // ── 执行护栏 ───────────────────────────────────────────────────────────

    private fun runGuarded(timeoutMs: Long, block: (Context) -> Any?): AnurScriptResult {
        val start = clock()
        guard = Guard(instructionBudget, System.nanoTime() + timeoutMs * 1_000_000, "超过 ${timeoutMs / 1000.0} 秒截止时间")
        return try {
            // 归一必须在 Context 里做：NativeObject 取属性也要关联当前线程的 Context
            val value = factory.call { cx -> toKotlin(block(cx)) }
            AnurScriptResult(value, null, clock() - start)
        } catch (abort: AnurScriptAbort) {
            AnurScriptResult(null, abort.message, clock() - start, abort.reason)
        } catch (e: RhinoException) {
            AnurScriptResult(null, e.message ?: e.toString(), clock() - start)
        } catch (e: RuntimeException) {
            AnurScriptResult(null, e.message ?: e.toString(), clock() - start)
        } finally {
            guard = null
        }
    }

    // ── 宿主 API 装配 ───────────────────────────────────────────────────────

    private fun installAnur(cx: Context, scope: Scriptable) {
        val anur = cx.newObject(scope)
        fun define(target: Scriptable, name: String, value: Any?) {
            ScriptableObject.defineProperty(target, name, value, ScriptableObject.DONTENUM or ScriptableObject.PERMANENT)
        }
        fun fn(body: (Array<out Any?>) -> Any?): BaseFunction = object : BaseFunction() {
            override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>?): Any? =
                body(args ?: emptyArray())
        }
        fun fail(message: String): JavaScriptException = JavaScriptException(message, "anur", 0)
        fun string(args: Array<out Any?>, i: Int, usage: String): String =
            stringArg(args, i) ?: throw fail(usage)

        define(anur, "cap", fn { args ->
            val tag = string(args, 0, "anur.cap(tag, args)：tag 必须是字符串")
            val value = try {
                host.cap(tag, argMap(args, 1))
            } catch (e: AnurHostException) {
                throw fail(e.message ?: "能力调用被拒绝")
            }
            toJs(cx, scope, value)
        })

        define(anur, "log", fn { args ->
            host.log(args.filter { it != null && it !== Undefined.instance }.joinToString(" ") { Context.toString(it) })
            Undefined.instance
        })

        define(anur, "action", fn { args ->
            val name = string(args, 0, "anur.action(name, fn)：name 必须是字符串")
            if (!AnurSpec.FACE_ID_PATTERN.matches(name)) {
                throw fail("动作名「$name」不合法（小写字母 / 数字 / _ -，不超过 32 字符）")
            }
            val fn = args.getOrNull(1) as? Function ?: throw fail("anur.action 的第二个参数必须是函数")
            actionHandlers[name] = fn
            Undefined.instance
        })

        define(anur, "on", fn { args ->
            val event = string(args, 0, "anur.on(event, fn)：event 必须是字符串")
            val fn = args.getOrNull(1) as? Function ?: throw fail("anur.on 的第二个参数必须是函数")
            val full = host.subscribe(event) ?: throw fail("「$event」不是合法的事件名，或订阅数已满")
            busHandlers[full] = fn
            Undefined.instance
        })

        define(anur, "emit", fn { args ->
            val event = string(args, 0, "anur.emit(event, payload)：event 必须是字符串")
            host.emit(event, toKotlin(args.getOrNull(1)))
            Undefined.instance
        })

        define(anur, "notify", fn { args ->
            host.notify(string(args, 0, "anur.notify(title, text)：title 必须是字符串"), stringArg(args, 1) ?: "")
            Undefined.instance
        })

        val self = cx.newObject(scope)
        define(self, "id", host.moduleId)
        define(self, "version", host.moduleVersion)
        define(self, "face", host.faceId)
        val params = cx.newObject(scope)
        host.params.forEach { (k, v) -> ScriptableObject.putProperty(params, k, v) }
        define(self, "params", params)
        // 降级链：核心能力在这台设备上不可用时，宿主带着降级标记启动，模块自己收起做不到的部分
        val degrade = host.degrade
        define(self, "degraded", degrade != null)
        define(self, "missing", degrade?.missingTag)
        define(self, "degradeReason", degrade?.reason)
        define(anur, "self", self)

        val store = cx.newObject(scope)
        define(store, "get", fn { args ->
            host.storeGet(string(args, 0, "anur.store.get(key)：key 必须是字符串")) ?: Undefined.instance
        })
        define(store, "set", fn { args ->
            val error = host.storeSet(string(args, 0, "anur.store.set(key, value)：key 必须是字符串"), stringifyArg(args.getOrNull(1)))
            if (error != null) throw fail(error)
            Undefined.instance
        })
        define(store, "del", fn { args ->
            host.storeSet(string(args, 0, "anur.store.del(key)：key 必须是字符串"), null)?.let { throw fail(it) }
            Undefined.instance
        })
        define(anur, "store", store)

        val http = cx.newObject(scope)
        define(http, "get", fn { args ->
            host.httpFetch("GET", string(args, 0, "anur.http.get(url)：url 必须是字符串"), emptyMap(), null) ?: Undefined.instance
        })
        define(http, "post", fn { args ->
            val headers = LinkedHashMap<String, String>()
            argMap(args, 2).forEach { (k, v) -> headers[k] = v?.toString() ?: "" }
            host.httpFetch(
                "POST",
                string(args, 0, "anur.http.post(url, body[, headers])：url 必须是字符串"),
                headers,
                stringifyArg(args.getOrNull(1)) ?: "{}",
            ) ?: Undefined.instance
        })
        define(anur, "http", http)

        val ui = cx.newObject(scope)
        define(ui, "toast", fn { args ->
            host.toast(string(args, 0, "anur.ui.toast(text)：text 必须是字符串"))
            Undefined.instance
        })
        define(ui, "render", fn { args ->
            val card = toKotlin(args.getOrNull(0)) ?: throw fail("anur.ui.render(card)：需要一个卡片对象")
            host.render(toJsonText(card))
            Undefined.instance
        })
        define(ui, "state", fn { args ->
            val patch = toKotlin(args.getOrNull(0)) ?: throw fail("anur.ui.state(patch)：需要一个补丁对象")
            host.uiState(toJsonText(patch))
            Undefined.instance
        })
        define(anur, "ui", ui)

        ScriptableObject.defineProperty(
            scope, "anur", anur,
            ScriptableObject.DONTENUM or ScriptableObject.READONLY or ScriptableObject.PERMANENT,
        )
    }

    // ── 值转换（JS ↔ Kotlin ↔ JSON 文本） ─────────────────────────────────

    private fun stringArg(args: Array<out Any?>, i: Int): String? {
        val v = args.getOrNull(i) ?: return null
        return when (v) {
            is String -> v
            // Rhino 的字符串拼接产物是 ConsString（CharSequence 懒拼接），
            // 不是 java.lang.String —— JS 里拼出来的字符串全走这条
            is CharSequence -> v.toString()
            is Number, is Boolean -> Context.toString(v)
            else -> null
        }
    }

    private fun argMap(args: Array<out Any?>, i: Int): Map<String, Any?> {
        val v = args.getOrNull(i) ?: return emptyMap()
        if (v === Undefined.instance || v !is Scriptable) return emptyMap()
        val out = LinkedHashMap<String, Any?>()
        for (id in ScriptableObject.getPropertyIds(v)) {
            if (id is String) out[id] = toKotlin(ScriptableObject.getProperty(v, id))
        }
        return out
    }

    private fun toKotlin(v: Any?): Any? = when {
        v == null || v === Undefined.instance || v === Scriptable.NOT_FOUND -> null
        v is String -> v
        v is Boolean -> v
        v is Number -> v.toDouble()
        v is NativeArray -> {
            val n = (ScriptableObject.getProperty(v, "length") as Number).toInt()
            (0 until n).map { toKotlin(v.get(it, v)) }
        }
        v is org.mozilla.javascript.Function -> "<function>"
        v is Scriptable -> {
            val out = LinkedHashMap<String, Any?>()
            for (id in ScriptableObject.getPropertyIds(v)) {
                if (id is String) out[id] = toKotlin(ScriptableObject.getProperty(v, id))
            }
            out
        }
        else -> Context.toString(v)
    }

    private fun toJs(cx: Context, scope: Scriptable, v: Any?): Any? = when (v) {
        null -> Undefined.instance
        is String -> v
        is Boolean -> v
        is Double -> v
        is Int, is Long -> (v as Number).toDouble()
        is Map<*, *> -> cx.newObject(scope).also { o ->
            v.forEach { (k, x) -> ScriptableObject.putProperty(o, k.toString(), toJs(cx, scope, x)) }
        }
        is List<*> -> cx.newArray(scope, v.map { toJs(cx, scope, it) }.toTypedArray())
        else -> Context.toString(v)
    }

    /** JS 值 → JSON 文本（卡片 / 消息体 / 补丁用）。整数形态的 Double 保住整数样子。 */
    private fun toJsonText(v: Any?): String = jsonEl(v).toString()

    private fun jsonEl(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Int, is Long -> JsonPrimitive(v as Number)
        is Double -> if (v.isFinite() && v == kotlin.math.floor(v) && kotlin.math.abs(v) < 9.0e15) {
            JsonPrimitive(v.toLong())
        } else {
            JsonPrimitive(v)
        }
        is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to jsonEl(it.value) })
        is List<*> -> JsonArray(v.map { jsonEl(it) })
        else -> JsonPrimitive(v.toString())
    }

    /** 存储值：字符串原样，其余 JSON 编码；null / undefined 表示删除。 */
    private fun stringifyArg(v: Any?): String? = when {
        v == null || v === Undefined.instance -> null
        v is String -> v
        else -> toJsonText(toKotlin(v))
    }
}
