package com.abyss.tools.core.anur

import com.abyss.tools.core.anur.AnurTestPackages.AUTHOR
import com.abyss.tools.core.anur.AnurTestPackages.a
import com.abyss.tools.core.anur.AnurTestPackages.j
import com.abyss.tools.core.anur.AnurTestPackages.json
import com.abyss.tools.core.anur.AnurTestPackages.manifest
import com.abyss.tools.core.anur.AnurTestPackages.o
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** manifest.json 解析与校验：FROZEN 字段的全部词法与结构规则，加上卡片 DSL。 */
class AnurManifestTest {

    private fun parse(bytes: ByteArray): AnurManifestParseResult = AnurManifestParser.parse(bytes)

    private fun ok(bytes: ByteArray): Pair<AnurManifest, List<AnurIssue>> {
        val r = parse(bytes)
        assertTrue("应当解析成功，实际：$r", r is AnurManifestParseResult.Ok)
        return (r as AnurManifestParseResult.Ok).let { it.manifest to it.warnings }
    }

    private fun error(bytes: ByteArray, field: String, contains: String? = null): AnurIssue {
        val r = parse(bytes)
        assertTrue("应当被拒，实际：$r", r is AnurManifestParseResult.Invalid)
        val issues = (r as AnurManifestParseResult.Invalid).issues
        val hit = issues.firstOrNull { it.field == field && it.isError }
        assertNotNull("应有 $field 的错误，实际：$issues", hit)
        contains?.let { assertTrue("「${hit!!.message}」应包含「$it」", hit.message.contains(it)) }
        return hit!!
    }

    // ── 解析 ──────────────────────────────────────────────────────────────

    @Test
    fun `基础清单完整解析`() {
        val (m, warnings) = ok(manifest())
        assertTrue(warnings.isEmpty())
        assertEquals(1, m.spec)
        assertEquals("com.example.toy.demo", m.id)
        assertEquals("演示模块", m.name)
        assertEquals("1.0.0", m.version)
        assertEquals("toy", m.kind)
        assertEquals("rhino", m.runtime)
        assertEquals("main.js", m.entry)
        assertEquals(listOf("ui.toast", "ui.haptic"), m.capabilities)
        assertEquals(AUTHOR.manifestKey, m.author.key)
        assertEquals(AUTHOR.keyBase64, m.authorKeyBase64())
        assertEquals("玩具", m.kindLabel)
        assertEquals(3, m.params.size)
        assertEquals(1, m.params["speed"]!!.intMin())
        assertEquals(10, m.params["speed"]!!.intMax())
        assertEquals(1, m.params["speed"]!!.intStep())
        assertEquals("5", m.params["speed"]!!.defaultText())
        assertEquals("calm", m.params["mode"]!!.defaultText())
        assertEquals("true", m.params["enabled"]!!.defaultText())
        assertEquals("main", m.sessionFace()!!.id)
        assertEquals(listOf("quick"), m.actionFaces().map { it.id })
        assertEquals("快跑", m.actionFaces().first().label)
        assertNull(m.tileFace())
        assertEquals(0, m.ui.tier)
        assertFalse(m.isEphemeral)
    }

    @Test
    fun `没有 faces 时由 entry 推导默认 session 脸`() {
        val m = ok(manifest(drop = setOf("faces"))).first
        assertEquals("default", m.sessionFace()!!.id)
        assertEquals("main.js", m.sessionFace()!!.entry)
        assertTrue(m.actionFaces().isEmpty())
    }

    @Test
    fun `x- 前缀的扩展键被接受，其他未知键是结构错误`() {
        ok(manifest(mapOf("x-lab-note" to j("\"随便写\""), "x-num" to j("7"))))
        error(manifest(mapOf("colour" to j("\"red\""))), "manifest", "colour")
        error(manifest(mapOf("author" to j("""{"name":"a","key":"${AUTHOR.manifestKey}","nick":"b"}"""))), "author", "nick")
        error(manifest(mapOf("ui" to j("""{"panel":"webui/index.html","theme":"dark"}"""))), "ui", "theme")
        error(manifest(mapOf("ui" to j("""{"card":[],"tone":"x"}"""))), "ui", "tone")
    }

    @Test
    fun `缺必填字段、非对象、坏 JSON、NUL、非 UTF-8 都被拒`() {
        error(manifest(drop = setOf("version")), "version", "缺少必填字段")
        error("""[]""".toByteArray(), "manifest.json", "顶层")
        error("""{"spec":1,""".toByteArray(), "manifest.json", "不是合法 JSON")
        error(manifest().toString(Charsets.UTF_8).replace("\"spec\":1", "\"spec\":1\u0000").toByteArray(), "manifest.json", "NUL")
        error(byteArrayOf('{'.toByte(), 0x80.toByte()) + manifest().copyOfRange(1, manifest().size), "manifest.json", "UTF-8")
        error(ByteArray(0), "manifest.json", "清单为空")
        error(byteArrayOf(0xC3.toByte(), 0x28), "manifest.json", "UTF-8")
    }

    @Test
    fun `字段类型不符被拒`() {
        error(manifest(mapOf("spec" to j("true"))), "manifest", "字段类型不符")
        error(manifest(mapOf("capabilities" to j("\"ui.toast\""))), "manifest", "字段类型不符")
        error(manifest(mapOf("params" to j("""{"speed":"int"}"""))), "manifest", "字段类型不符")
    }

    // ── FROZEN 字段词法 ───────────────────────────────────────────────────

    @Test
    fun `spec 只接受 1`() {
        error(manifest(mapOf("spec" to j("2"))), "spec", "只支持 spec = 1")
    }

    @Test
    fun `id 必须是反向域名式的小写标识`() {
        error(manifest(mapOf("id" to j("\"Com.Example.Toy\""))), "id", "小写")
        error(manifest(mapOf("id" to j("\".hidden\""))), "id")
        error(manifest(mapOf("id" to j("\"com..example\""))), "id")
        error(manifest(mapOf("id" to j("\"ab\""))), "id")
        ok(manifest(mapOf("id" to j("\"a.b\""))))
    }

    @Test
    fun `name version kind runtime entry 的规则`() {
        error(manifest(mapOf("name" to j("\" \""))), "name", "控制字符")
        error(manifest(mapOf("name" to j("\"${"长".repeat(41)}\""))), "name", "1~40")
        error(manifest(mapOf("version" to j("\"1.2\""))), "version", "语义化版本")
        error(manifest(mapOf("kind" to j("\"app\""))), "kind", "tool / toy / game")
        error(manifest(mapOf("runtime" to j("\"lua\""))), "runtime", "宿主不认识")
        error(manifest(mapOf("entry" to j("\"../main.js\""))), "entry", "相对路径")
        error(manifest(mapOf("entry" to j("\"/main.js\""))), "entry", "相对路径")
        error(manifest(mapOf("entry" to j("\"main.txt\""))), "entry", ".js")
        val bp = ok(manifest(mapOf("runtime" to j("\"blueprint\""), "entry" to j("\"flows/main.json\"")))).first
        assertEquals("flows/main.json", bp.entry)
        assertEquals(0, bp.ui.tier)
    }

    @Test
    fun `capabilities 是唯一权限来源`() {
        error(manifest(mapOf("capabilities" to a("*"))), "capabilities", "逃生门")
        error(manifest(mapOf("capabilities" to a("shell"))), "capabilities", "不是合法标签")
        error(manifest(mapOf("capabilities" to a("ui.*"))), "capabilities", "不是合法标签")
        error(manifest(mapOf("capabilities" to a("UI.Toast"))), "capabilities", "小写")
        error(manifest(mapOf("capabilities" to a("a." + "b".repeat(32)))), "capabilities", "32")
        error(manifest(mapOf("capabilities" to a("ui.toast", "ui.toast"))), "capabilities", "重复")
    }

    @Test
    fun `triggers 必须含 manual`() {
        error(manifest(mapOf("triggers" to a("interval:30m"))), "triggers", "manual")
        error(manifest(mapOf("triggers" to a("manual", "every:5m"))), "triggers", "无法识别")
        error(manifest(mapOf("triggers" to a("manual", "interval:30s"))), "triggers", "无法识别")
        ok(manifest(mapOf("triggers" to a("manual", "interval:15m", "boot"))))
        ok(
            manifest(
                mapOf("triggers" to a("manual", "broadcast:android.intent.action.BOOT_COMPLETED", "broadcast:a.b.c:HomeCategory")),
            ),
        )
    }

    @Test
    fun `作者身份是 ed25519 公钥`() {
        error(manifest(mapOf("author" to j("""{"name":"a","key":"ssh-rsa AAA"}"""))), "author.key", "ed25519:")
        error(manifest(mapOf("author" to j("""{"name":"a","key":"ed25519:tooshort"}"""))), "author.key")
        error(manifest(mapOf("author" to j("""{"name":" ","key":"${AUTHOR.manifestKey}"}"""))), "author.name", "长度")
    }

    @Test
    fun `params 规则`() {
        fun params(text: String) = manifest(mapOf("params" to j(text)))
        error(params("""{"Speed":{"type":"int"}}"""), "params.Speed", "参数名")
        error(params("""{"self":{"type":"int"}}"""), "params.self", "保留字")
        error(params("""{"speed":{"type":"float"}}"""), "params.speed.type", "int / enum / bool")
        error(params("""{"speed":{"type":"int","default":50,"min":1,"max":10}}"""), "params.speed.default", "默认值")
        error(params("""{"speed":{"type":"int","min":10,"max":1}}"""), "params.speed", "min 必须小于 max")
        error(params("""{"speed":{"type":"int","step":0}}"""), "params.speed.step", "正整数")
        error(params("""{"mode":{"type":"enum"}}"""), "params.mode.values", "enum 需要")
        error(params("""{"mode":{"type":"enum","values":["a","a"]}}"""), "params.mode.values", "重复")
        error(params("""{"mode":{"type":"enum","values":["a","${"x".repeat(41)}"]}}"""), "params.mode.values", "1~40")
        error(params("""{"speed":{"type":"int","label":"${"长".repeat(25)}"}}"""), "params.speed.label", "24")
        val m = ok(params("""{"speed":{"type":"int","min":1,"max":10,"step":2},"flag":{"type":"bool"}}""")).first
        assertEquals("4", m.params["speed"]!!.coerce(j("4")))
        assertNull(m.params["speed"]!!.coerce(j("11")))
        assertNull(m.params["speed"]!!.coerce(j("2.5")))
        assertNull(m.params["speed"]!!.coerce(j("true")))
        assertNull(m.params["speed"]!!.coerce(null))
        assertEquals("true", m.params["flag"]!!.coerce(j("true")))
        // JSON 字符串形态的 true/false 也认：深链与卡片参数本来就是文本
        assertEquals("true", m.params["flag"]!!.coerce(j("\"true\"")))
        assertNull(m.params["flag"]!!.coerce(j("\"yes\"")))
        assertEquals(j("7"), m.params["speed"]!!.toElement("7"))
        assertNull(m.params["speed"]!!.toElement("99"))
    }

    @Test
    fun `autoRevert 与 instances`() {
        error(manifest(mapOf("autoRevert" to j("0"))), "autoRevert", "取值")
        error(manifest(mapOf("autoRevert" to j("3601"))), "autoRevert", "取值")
        fun instances(text: String) = manifest(mapOf("instances" to j(text)))
        error(instances("[" + (1..9).joinToString(",") { """{"id":"i$it","name":"n"}""" } + "]"), "instances", "最多 8 个")
        error(instances("""[{"id":"a","name":"n"},{"id":"a","name":"m"}]"""), "instances", "重复")
        error(instances("""[{"id":"a","name":"n","params":{"nope":1}}]"""), "instances.a.params", "没有在 params 里声明")
        error(instances("""[{"id":"a","name":"n","params":{"speed":99}}]"""), "instances.a.params", "范围")
        error(instances("""[{"id":"a","name":"n","autoRevert":0}]"""), "instances.a.autoRevert", "取值")
        ok(instances("""[{"id":"a","name":"n","autoRevert":10}]"""))
        val m = ok(instances("""[{"id":"work","name":"工作","params":{"speed":2},"autoRevert":60},{"id":"play","name":"玩","params":{"speed":10}}]""")).first
        assertEquals(60, m.autoRevertSecondsFor(m.instances!![0]))
        assertNull(m.autoRevertSecondsFor(m.instances[1]))
    }

    // ── faces / ui ───────────────────────────────────────────────────────

    @Test
    fun `必须且只能有一个 session 入口`() {
        fun faces(text: String) = manifest(mapOf("faces" to j(text)))
        error(faces("""[{"id":"a","mode":"action","label":"x"}]"""), "faces", "session")
        error(faces("""[{"id":"a","mode":"session"},{"id":"b","mode":"session"}]"""), "faces", "只能有一个")
        error(faces("""[{"id":"a","mode":"session"},{"id":"a","mode":"action","label":"x"}]"""), "faces", "id「a」重复")
        error(faces("""[{"id":"a","mode":"session"},{"id":"b","mode":"action"}]"""), "faces.b.label", "label")
        error(faces("[" + (1..5).joinToString(",") { """{"id":"a$it","mode":"action","label":"x"}""" } + """,{"id":"s","mode":"session"}]"""), "faces", "action 入口最多 4 个")
        error(faces("""[{"id":"a","mode":"widget"}]"""), "faces", "session")
        error(faces("""[{"id":"A","mode":"session"}]"""), "faces.A.id", "入口 id")
        error(faces("""[{"id":"a","mode":"session","entry":"../x.js"}]"""), "faces.a.entry", "相对路径")
        error(faces("""[{"id":"a","mode":"session","params":{"nope":1}}]"""), "faces.a.params", "没有在 params 里声明")
        error(faces("""[{"id":"a","mode":"session","ui":{"panel":"../nope.html"}}]"""), "faces.a.ui.panel", "相对路径")
        val m = ok(faces("""[{"id":"a","mode":"session","ui":{"card":[{"type":"status","bind":"{s}"}]}},{"id":"b","mode":"action","label":"走"},{"id":"t","mode":"tile","label":"磁贴","icon":"tile.png"}]""")).first
        assertEquals("t", m.tileFace()!!.id)
        assertEquals(1, m.uiFor(m.sessionFace()).tier)
        assertEquals(0, m.uiFor(m.actionFaces().first()).tier)
    }

    @Test
    fun `fullscreen 只属于游戏`() {
        error(manifest(mapOf("ui" to j("""{"fullscreen":true}"""))), "ui.fullscreen", "只有 kind: game")
        ok(manifest(mapOf("ui" to j("""{"fullscreen":true}"""), "kind" to j("\"game\""))))
        error(
            manifest(mapOf("faces" to j("""[{"id":"a","mode":"session","ui":{"fullscreen":true}}]"""))),
            "faces.a.ui.fullscreen",
            "只有 kind: game",
        )
    }

    @Test
    fun `瞬态模块的限制`() {
        val caps = mapOf(
            "ephemeral" to j("true"),
            "capabilities" to a("settings.global.write"),
            "triggers" to a("manual", "interval:30m"),
            "faces" to j("""[{"id":"a","mode":"session"},{"id":"w","mode":"widget"}]"""),
            "autoRevert" to j("60"),
        )
        val issues = parse(manifest(caps))
        assertTrue(issues is AnurManifestParseResult.Invalid)
        val all = (issues as AnurManifestParseResult.Invalid).issues.map { it.field }.toSet()
        assertTrue(all.containsAll(setOf("triggers", "faces")))
        ok(manifest(mapOf("ephemeral" to j("true"))))
        val m = ok(manifest(mapOf("ephemeral" to j("true")))).first
        assertTrue(m.isEphemeral)
        // 瞬态 + 写状态能力：结构上过了，由 references 拒
        val writer = ok(manifest(mapOf("ephemeral" to j("true"), "capabilities" to a("settings.global.write"), "autoRevert" to j("60")))).first
        val ref = AnurManifestValidator.references(writer, { false }, AnurCapabilities)
        assertTrue(ref.any { it.field == "capabilities" && it.message.contains("瞬态模块不允许「settings.global.write」") })
    }

    // ── selftest / fallback ──────────────────────────────────────────────

    @Test
    fun `selftest 与 fallback 的规则`() {
        error(manifest(mapOf("selftest" to j("\"selftest.txt\""))), "selftest", ".js")
        error(manifest(mapOf("fallback" to j("""{"on":"bogus","do":"degrade"}"""))), "fallback.on", "能力标签")
        error(manifest(mapOf("fallback" to j("""{"on":"settings.global.write","do":"degrade"}"""))), "fallback.on", "没有在 capabilities 里声明")
        error(manifest(mapOf("fallback" to j("""{"on":"ui.toast","do":"explode"}"""))), "fallback.do", "degrade / switch / abort")
        error(manifest(mapOf("fallback" to j("""{"on":"ui.toast","do":"degrade","params":{"nope":1}}"""))), "fallback.params", "没有在 params 里声明")
        val m = ok(manifest(mapOf("selftest" to j("\"selftest.js\""), "fallback" to j("""{"on":"ui.toast","do":"degrade","params":{"speed":2}}""")))).first
        assertEquals("degrade", m.fallback!!.action)
    }

    // ── references：包内文件与能力注册表 ───────────────────────────────────

    @Test
    fun `引用不存在的文件被拒`() {
        val m = ok(manifest(mapOf("selftest" to j("\"selftest.js\""), "ui" to j("""{"panel":"webui/index.html","icon":"icon.png"}""")))).first
        val has = setOf("main.js", "actions/quick.js", "webui/index.html", "icon.png", "selftest.js")
        assertTrue(AnurManifestValidator.references(m, has::contains, AnurCapabilities).isEmpty())
        val issues = AnurManifestValidator.references(m, { false }, AnurCapabilities)
        assertEquals(listOf("entry", "selftest", "ui.panel", "ui.icon", "faces.main.entry", "faces.quick.entry"), issues.map { it.field })
    }

    @Test
    fun `宿主不认识的能力标签被拒`() {
        val m = ok(manifest(mapOf("capabilities" to a("ui.toast", "fs.read.app")))).first
        val issues = AnurManifestValidator.references(m, { true }, AnurCapabilities)
        assertEquals(1, issues.size)
        assertTrue(issues[0].message.contains("fs.read.app"))
    }

    @Test
    fun `写系统状态必须给出 autoRevert`() {
        val m = ok(manifest(mapOf("capabilities" to a("settings.global.write")))).first
        val issues = AnurManifestValidator.references(m, { true }, AnurCapabilities)
        assertEquals("autoRevert", issues[0].field)
        val withRevert = ok(manifest(mapOf("capabilities" to a("settings.global.write"), "autoRevert" to j("120")))).first
        assertTrue(AnurManifestValidator.references(withRevert, { true }, AnurCapabilities).isEmpty())
    }

    @Test
    fun `提示类问题只警告不拒装`() {
        // L0 能力不会触发降级链
        val l0 = ok(manifest(mapOf("fallback" to j("""{"on":"ui.haptic","do":"degrade"}""")))).first
        val warn = AnurManifestValidator.references(l0, { true }, AnurCapabilities)
        assertEquals(AnurSeverity.WARNING, warn[0].severity)
        // 定时触发 + 写状态：后台只放行 L0
        val daemon = ok(
            manifest(
                mapOf(
                    "capabilities" to a("settings.global.write"),
                    "triggers" to a("manual", "interval:30m"),
                    "autoRevert" to j("120"),
                ),
            ),
        ).first
        val daemonWarn = AnurManifestValidator.references(daemon, { true }, AnurCapabilities)
        assertEquals(AnurSeverity.WARNING, daemonWarn[0].severity)
        assertTrue(daemonWarn[0].message.contains("后台运行只放行 L0"))
    }

    // ── 卡片 DSL ─────────────────────────────────────────────────────────

    private val card = """
        [
          {"type":"status","bind":"{status}"},
          {"type":"slider","param":"speed"},
          {"type":"switch","param":"enabled"},
          {"type":"select","param":"mode","label":"模式"},
          {"type":"row","items":[
            {"type":"button","label":"立即冻结","action":"freeze"},
            {"type":"button","label":"全部解冻","action":"thaw","tone":"secondary"}
          ]},
          {"type":"divider"},
          {"type":"note","text":"120 秒后自动恢复"},
          {"type":"progress","bind":"{done} / {total}","label":"进度"},
          {"type":"text","bind":"{log}"}
        ]
    """.trimIndent()

    @Test
    fun `十种控件都能解析`() {
        val element = j(card)
        assertTrue(AnurCard.validate(element, "ui.card").isEmpty())
        val (m, _) = ok(manifest(mapOf("ui" to j("""{"card":$card}"""))))
        assertTrue(AnurCard.paramIssues(element, m, "ui.card").isEmpty())
        assertEquals(listOf("speed", "enabled", "mode"), AnurCard.paramRefs(element))
        val items = AnurCard.parse(element)
        assertEquals(9, items.size)
        assertTrue(items[0] is AnurCardItem.Status)
        assertTrue(items[4] is AnurCardItem.Row)
        assertEquals(2, (items[4] as AnurCardItem.Row).items.size)
        assertEquals(AnurCardItem.Divider, items[5])
        assertTrue(items[6] is AnurCardItem.Note)
        assertTrue(items[7] is AnurCardItem.Progress)
        assertTrue(items[8] is AnurCardItem.Text)
        assertEquals("secondary", (items[4] as AnurCardItem.Row).items[1].let { (it as AnurCardItem.Button).tone })
    }

    @Test
    fun `卡片结构错误被拒`() {
        fun bad(text: String, contains: String) {
            val issues = AnurCard.validate(j(text), "ui.card")
            assertTrue("应报「$contains」，实际：$issues", issues.any { it.message.contains(contains) })
        }
        bad(""""not an array"""", "数组")
        bad("[]", "至少")
        bad("[" + (1..25).joinToString(",") { """{"type":"divider"}""" } + "]", "最多 24")
        bad("""[{"type":"video"}]""", "type 必须是")
        bad("""[{"type":"status"}]""", "缺少必填的 bind")
        bad("""[{"type":"slider"}]""", "缺少必填的 param")
        bad("""[{"type":"switch","param":"Speed"}]""", "param")
        bad("""[{"type":"button","label":"x"}]""", "缺少必填的 action")
        bad("""[{"type":"button","label":"","action":"go"}]""", "1~16")
        bad("""[{"type":"button","label":"x","action":"go","tone":"huge"}]""", "tone")
        bad("""[{"type":"button","label":"x","action":"go"},{"type":"button","label":"y","action":"go"}]""", "重复")
        bad("""[{"type":"row"}]""", "items 数组")
        bad("""[{"type":"row","items":[{"type":"divider"}]}]""", "2~4")
        bad("""[{"type":"row","items":[{"type":"row","items":[{"type":"divider"},{"type":"divider"}]},{"type":"divider"}]}]""", "不能再嵌套 row")
        bad("""[{"type":"row","items":[{"type":"divider"},{"type":"divider"}]}]""", "分隔线")
        bad("""[{"type":"note"}]""", "text")
        bad("""[{"type":"note","text":"a","bind":"{x}"}]""", "text（静态文字）或 bind")
        bad("""[{"type":"note","text":"a","tone":"danger"}]""", "info / warn")
        bad("""[{"type":"status","bind":"没有变量"}]""", "至少要有一个")
        bad("""[{"type":"status","bind":"{Bad}"}]""", "花括号")
        bad("""[{"type":"status","bind":"{a}{b"}]""", "花括号")
        bad("""[{"type":"status","bind":"{status}","colour":"red"}]""", "未知键")
        bad("""[{"type":"status","bind":"{status}","label":"${"长".repeat(25)}"}]""", "不超过 24")
    }

    @Test
    fun `卡片参数必须已声明且类型对得上`() {
        val (m, _) = ok(manifest())
        fun issues(text: String) = AnurCard.paramIssues(j(text), m, "ui.card")
        assertTrue(issues("""[{"type":"slider","param":"speed"},{"type":"switch","param":"enabled"},{"type":"select","param":"mode"}]""").isEmpty())
        assertEquals("ui.card[0].param", issues("""[{"type":"slider","param":"nope"}]""")[0].field)
        assertTrue(issues("""[{"type":"slider","param":"enabled"}]""")[0].message.contains("需要 int"))
        assertTrue(issues("""[{"type":"switch","param":"speed"}]""")[0].message.contains("需要 bool"))
        assertTrue(issues("""[{"type":"select","param":"speed"}]""")[0].message.contains("需要 enum"))
        assertTrue(issues("""[{"type":"row","items":[{"type":"slider","param":"nope"},{"type":"divider"}]}]""")[0].field.contains("items[0]"))
        // 进了清单校验：同样的问题会拒装
        error(manifest(mapOf("ui" to j("""{"card":[{"type":"slider","param":"nope"}]}"""))), "ui.card[0].param", "没有在 params 里声明")
    }

    @Test
    fun `绑定模板渲染`() {
        assertEquals(listOf("left", "total"), AnurCard.bindingNames("剩余 {left} / {total} 秒"))
        assertEquals("剩余 12 / 30 秒", AnurCard.render("剩余 {left} / {total} 秒", mapOf("left" to 12, "total" to 30.0)))
        assertEquals("进度 —", AnurCard.render("进度 {done}", emptyMap()))
        assertEquals("3.5", AnurCard.render("{v}", mapOf("v" to 3.5)))
        assertEquals("开", AnurCard.format(true))
        // 清单里的卡片可以带 x- 扩展键
        assertTrue(AnurCard.validate(j("""[{"type":"divider","x-lab-metrics":"click"}]"""), "ui.card").isEmpty())
    }

    @Test
    fun `绑定占位符正则两端花括号都转义（Android ICU 兼容）`() {
        // 回归 v0.12.98 启动闪退：BIND 曾写成 Regex("\\{([a-z][A-Za-z0-9_]{0,31})}")，
        // 闭合 `}` 未转义 —— JVM 的 Pattern 宽容当字面量，Android 的 ICU 正则直接抛
        // PatternSyntaxException，导致 AnurCard.<clinit> 失败、每次启动必崩。
        assertEquals("""\{([a-z][A-Za-z0-9_]{0,31})\}""", AnurCard.BIND.pattern)
    }

    // ── 参数取值归一化 ────────────────────────────────────────────────────

    @Test
    fun `参数按覆盖层归一化，非法值当作没给`() {
        val (m, _) = ok(manifest())
        assertEquals(mapOf("speed" to "5", "mode" to "calm", "enabled" to "true"), AnurParamValues.resolve(m))
        assertEquals(
            mapOf("speed" to "9", "mode" to "chaos", "enabled" to "true"),
            AnurParamValues.resolve(m, base = mapOf("speed" to "3"), o("""{"speed":9,"mode":"chaos"}""")),
        )
        assertEquals(
            mapOf("speed" to "3", "mode" to "calm", "enabled" to "true"),
            AnurParamValues.resolve(m, base = mapOf("speed" to "3"), o("""{"speed":99}""")),
        )
        assertEquals(
            mapOf("speed" to "7", "mode" to "calm", "enabled" to "true"),
            AnurParamValues.resolve(m, base = emptyMap(), o("""{"speed":5}"""), o("""{"speed":7}""")),
        )
        assertEquals("9", AnurParamValues.normalize(m, o("""{"speed":9}"""))["speed"])
        assertNull(AnurParamValues.normalize(m, o("""{"speed":99}"""))["speed"])
        assertNull(AnurParamValues.normalize(m, o("""{"nope":1}"""))["nope"])
    }
}
