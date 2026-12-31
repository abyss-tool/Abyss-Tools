package com.abyss.tools.core.device.identification

import com.abyss.tools.core.device.model.PropReadings
import com.abyss.tools.core.device.parse.PropParsers

/**
 * P9 · 识别内核（N-DPR-001 0.5 FR-012～015）：原始读数 → [DeviceIdentity]，纯函数、无 I/O。
 *
 * 纪律：
 *  - 系统声明值（`Build.*` / `ro.*`）永远标 DECLARED，不因交叉一致升为实测；
 *  - 家族 / 模拟器 / Bootloader 锁定等推导一律 INFERRED 并把线索写进 evidence；
 *  - 无证据 → UNKNOWN（value null），绝不猜默认值；
 *  - 交叉核验冲突 → 降级 + 留痕，不改值（提示性，不否定）。
 */
object DeviceIdentifier {

    fun identify(r: DeviceReadings): DeviceIdentity {
        val props = PropView.of(r.getprop)
        val soc = soc(r, props)
        return DeviceIdentity(
            soc = soc,
            cpu = cpu(r),
            gpu = gpu(r),
            androidBuild = androidBuild(r, props),
            boot = boot(r, props),
            privilege = privilege(r),
            kernel = r.kernel,
            selinux = r.selinux,
            identityKey = identityKey(r, soc),
            identifiedAtEpochMs = r.clockMs,
        )
    }

    // ── getprop 视图 ────────────────────────────────────────────────────────

    private class PropView(val readings: PropReadings?, val failure: String?) {
        val available: Boolean get() = readings != null
        fun raw(key: String): String? = readings?.values?.get(key)?.trim()?.takeIf { it.isNotEmpty() }
        fun conflicting(key: String): Boolean = readings?.conflictingKeys?.contains(key) == true

        companion object {
            fun of(result: ReadResult?): PropView = when (result) {
                is ReadResult.Ok -> PropView(PropParsers.parseGetpropOutput(result.stdout), null)
                is ReadResult.Fail -> PropView(null, result.reason)
                null -> PropView(null, null)
            }
        }
    }

    private const val NEED_GRANT = "需授权后可读"

    /**
     * 特权属性读数（`ro.boot.*` 等系统声明标签）：通道不可用 / 键冲突 / 键缺失 → UNKNOWN（各带原因）。
     * 来源一律 DECLARED——它们是启动期写入的系统属性，可被属性覆盖工具改写，不是本机实测（FR-013）。
     */
    private fun propDeclared(p: PropView, key: String): FieldReading<String> = when {
        !p.available -> FieldReading.unknown(
            ReadingChannel.SHELL,
            if (p.failure != null) "通道读取失败（getprop：${p.failure}）" else NEED_GRANT,
        )
        p.conflicting(key) -> FieldReading.unknown(ReadingChannel.SHELL, "重复键值冲突：$key")
        else -> {
            val v = p.raw(key)
            if (v == null) FieldReading.unknown(ReadingChannel.SHELL, "属性缺失：$key")
            else FieldReading.declared(v, ReadingChannel.SHELL, evidence = "$key=$v")
        }
    }

    /** 布尔型系统属性（ro.debuggable 族）：系统声明，经 shell 读出。 */
    private fun propFlag(p: PropView, key: String): FieldReading<Boolean> {
        val s = propDeclared(p, key)
        val b = BootStateParser.flag01(s.value)
        return when {
            s.source == EvidenceSource.UNKNOWN -> FieldReading.unknown(ReadingChannel.SHELL, s.note)
            b == null -> FieldReading.unknown(ReadingChannel.SHELL, "取值不可识别：$key=${s.value}")
            else -> FieldReading.declared(b, ReadingChannel.SHELL, evidence = s.evidence)
        }
    }

    /** 第一个在场且无冲突的属性（按顺序）。 */
    private fun firstProp(p: PropView, vararg keys: String): Pair<String, String>? {
        for (k in keys) {
            if (p.conflicting(k)) continue
            val v = p.raw(k) ?: continue
            return k to v
        }
        return null
    }

    /**
     * 通道一声明值 × 通道二同源属性交叉：一致 → 保持；冲突 → 降级 + 留痕；通道一缺失而属性在场 → 用属性。
     * [missingNote] 在两侧都缺失时作为 UNKNOWN 的原因。
     */
    private fun declaredCross(
        buildValue: String?,
        p: PropView,
        buildLabel: String,
        propKey: String,
        missingNote: String,
    ): FieldReading<String> {
        val a = buildValue?.trim()?.takeIf { it.isNotEmpty() }
        val b = p.raw(propKey)
        return when {
            a != null && b != null && a != b ->
                FieldReading.declared(a, ReadingChannel.BUILD_API, evidence = "$buildLabel=$a")
                    .degraded("与系统属性读数不一致（$propKey），以本地值为准")
            a != null -> FieldReading.declared(a, ReadingChannel.BUILD_API, evidence = "$buildLabel=$a")
            b != null -> FieldReading.declared(b, ReadingChannel.SHELL, evidence = "$propKey=$b")
            p.conflicting(propKey) -> FieldReading.unknown(ReadingChannel.BUILD_API, "重复键值冲突：$propKey")
            else -> FieldReading.unknown(ReadingChannel.BUILD_API, missingNote)
        }
    }

    // ── SoC ─────────────────────────────────────────────────────────────────

    private fun soc(r: DeviceReadings, p: PropView): SocIdentity {
        val b = r.build
        val manufacturer = declaredCross(b.socManufacturer, p, "SOC_MANUFACTURER", "ro.soc.manufacturer", "Build.SOC_MANUFACTURER 缺失（API < 31 或厂商未设置）")
        val model = declaredCross(b.socModel, p, "SOC_MODEL", "ro.soc.model", "Build.SOC_MODEL 缺失（API < 31 或厂商未设置）")
        val hardware = declaredCross(b.hardware, p, "HARDWARE", "ro.hardware", "Build.HARDWARE 缺失")
        val board = declaredCross(b.board, p, "BOARD", "ro.product.board", "Build.BOARD 缺失")
        val platformHit = firstProp(p, "ro.board.platform", "ro.chipname")
        val platform = when {
            platformHit != null -> FieldReading.declared(platformHit.second, ReadingChannel.SHELL, evidence = "${platformHit.first}=${platformHit.second}")
            p.available -> FieldReading.unknown(ReadingChannel.SHELL, "属性缺失：ro.board.platform / ro.chipname")
            else -> FieldReading.unknown(ReadingChannel.SHELL, NEED_GRANT)
        }
        val result = SocFamilyRecognizer.recognize(
            SocFamilyRecognizer.Hints(
                socManufacturer = manufacturer.value ?: p.raw("ro.soc.manufacturer"),
                socModel = model.value ?: p.raw("ro.soc.model"),
                hardware = hardware.value ?: p.raw("ro.hardware"),
                board = board.value ?: p.raw("ro.product.board"),
                platform = platformHit?.second,
            ),
        )
        val family = if (result.family == null) {
            FieldReading.unknown(note = "无可用线索（socModel / socManufacturer / hardware / board / platform 均未命中）")
        } else {
            val conflictNote = result.conflicts.takeIf { it.isNotEmpty() }
                ?.let { "线索不一致（${it.joinToString("；")}），以首见线索为准" }
            FieldReading.inferred(
                result.family,
                if (conflictNote != null) Confidence.LOW else ConfidenceRules.of(EvidenceSource.INFERRED, clues = result.distinctClues),
                evidence = result.clues.joinToString("；"),
                note = conflictNote,
            )
        }
        return SocIdentity(manufacturer, model, hardware, board, platform, family)
    }

    // ── CPU ─────────────────────────────────────────────────────────────────

    private fun cpu(r: DeviceReadings): CpuIdentity {
        val local = (r.cpuinfoLocal as? ReadResult.Ok)?.let { CpuinfoParser.parse(it.stdout) }
        val localFail = (r.cpuinfoLocal as? ReadResult.Fail)?.reason
        val shell = (r.cpuinfoShell as? ReadResult.Ok)?.let { CpuinfoParser.parse(it.stdout) }
        val shellFail = (r.cpuinfoShell as? ReadResult.Fail)?.reason
        val parsed: CpuinfoResult? = local ?: shell
        val channel = when {
            local != null -> ReadingChannel.LOCAL_FILE
            shell != null -> ReadingChannel.SHELL
            else -> ReadingChannel.NONE
        }
        val cpuinfoFailure = listOfNotNull(
            localFail?.let { "/proc/cpuinfo 本地读取失败：$it" },
            shellFail?.let { "/proc/cpuinfo shell 读取失败：$it" },
        ).joinToString("；").ifEmpty { "/proc/cpuinfo 不可读" }

        val coreCount: FieldReading<Int> = when {
            parsed != null -> {
                val rt = r.local.availableProcessors
                FieldReading.measured(
                    parsed.coreCount, channel, evidence = "processor 行数=${parsed.coreCount}",
                    note = if (rt != null && rt != parsed.coreCount) "可用处理器数=$rt（可能受系统调度限制，低于 processor 行数）" else null,
                )
            }
            else -> {
                val rt = r.local.availableProcessors
                if (rt != null) {
                    FieldReading.measured(
                        rt, ReadingChannel.RUNTIME,
                        evidence = "Runtime.availableProcessors",
                        note = "cpuinfo 不可读（$cpuinfoFailure），取可用处理器数（可能低于物理核心数）",
                    )
                } else {
                    FieldReading.unknown(ReadingChannel.NONE, cpuinfoFailure)
                }
            }
        }

        val abi = r.build.abis.firstOrNull()?.takeIf { it.isNotBlank() }
        val architecture = if (abi == null) {
            FieldReading.unknown(ReadingChannel.BUILD_API, "Build.SUPPORTED_ABIS 为空")
        } else {
            val base = FieldReading.declared(abi, ReadingChannel.BUILD_API, evidence = "SUPPORTED_ABIS[0]=$abi")
            val propList = (r.getprop as? ReadResult.Ok)
                ?.let { PropParsers.parseGetpropOutput(it.stdout).values["ro.product.cpu.abilist"]?.trim() }
            val propFirst = propList?.split(',')?.firstOrNull()?.trim()
            if (propFirst != null && propFirst != abi) {
                base.degraded("与 ro.product.cpu.abilist 首项不一致，以本地值为准")
            } else {
                base
            }
        }
        val noCpuinfo = if (parsed != null) null else cpuinfoFailure
        val implementer = parsed?.implementer?.let { impl ->
            val name = CpuCoreNames.implementerName(impl)
            FieldReading.measured(impl, channel, evidence = "CPU implementer=$impl" + (name?.let { "（$it）" } ?: ""))
        } ?: FieldReading.unknown(channel, noCpuinfo ?: "cpuinfo 无 CPU implementer 行（x86 布局或厂商省略）")
        val vendorId = parsed?.vendorId?.let { FieldReading.measured(it, channel, evidence = "vendor_id=$it") }
            ?: FieldReading.unknown(channel, noCpuinfo ?: "cpuinfo 无 vendor_id 行（ARM 布局）")
        val armParts = parsed?.parts?.filter { it.partCode != null }.orEmpty()
        val clusterSummary = if (armParts.isNotEmpty()) {
            FieldReading.measured(CpuCoreNames.describe(armParts), channel, evidence = "CPU part 分簇计数")
        } else {
            FieldReading.unknown(channel, noCpuinfo ?: "cpuinfo 无 CPU part 行（x86 布局）")
        }
        val names = armParts.mapNotNull { part -> CpuCoreNames.name(part.implementer, part.partCode)?.let { "${part.count}× $it" } }
        val coreNames = if (names.isNotEmpty()) {
            FieldReading.inferred(
                names, Confidence.LOW,
                evidence = armParts.joinToString("；") { "${it.implementer ?: "?"}/${it.partCode}" },
                note = "按公开架构部件号映射",
            )
        } else {
            FieldReading.unknown(note = if (armParts.isEmpty()) "无 CPU part 读数" else "部件号未收录")
        }
        val description = parsed?.description?.let { FieldReading.measured(it, channel, evidence = "cpuinfo 描述行") }
            ?: FieldReading.unknown(channel, noCpuinfo ?: "cpuinfo 无 Hardware / model name 行")
        return CpuIdentity(coreCount, architecture, implementer, vendorId, clusterSummary, coreNames, description)
    }

    // ── GPU ─────────────────────────────────────────────────────────────────

    private fun gpu(r: DeviceReadings): GpuIdentity {
        val l = r.local
        val renderer = l.glRenderer?.trim()?.takeIf { it.isNotEmpty() }
        val vendor = l.glVendor?.trim()?.takeIf { it.isNotEmpty() }
        val version = l.glVersion?.trim()?.takeIf { it.isNotEmpty() }
        val failure = l.glFailure ?: if (renderer == null && vendor == null) "未采集 GL 字符串" else null
        val vendorReading = FieldReading.measuredOrUnknown(vendor, ReadingChannel.GL_DRIVER, failure, evidence = vendor?.let { "GL_VENDOR" })
        val rendererReading = FieldReading.measuredOrUnknown(renderer, ReadingChannel.GL_DRIVER, failure, evidence = renderer?.let { "GL_RENDERER" })
        val versionReading = FieldReading.measuredOrUnknown(version, ReadingChannel.GL_DRIVER, failure, evidence = version?.let { "GL_VERSION" })
        val family = GpuInfoParser.family(renderer, vendor)?.let {
            FieldReading.inferred(it, Confidence.LOW, evidence = GpuInfoParser.evidence(renderer, vendor))
        } ?: FieldReading.unknown(note = failure ?: "GL 字符串不可识别")
        return GpuIdentity(vendorReading, rendererReading, versionReading, family)
    }

    // ── Android 构建 ────────────────────────────────────────────────────────

    private fun androidBuild(r: DeviceReadings, p: PropView): AndroidBuildIdentity {
        val b = r.build
        val apiLevel = b.apiLevel?.takeIf { it > 0 }?.let {
            FieldReading.declared(it, ReadingChannel.BUILD_API, evidence = "SDK_INT=$it")
        } ?: FieldReading.unknown(ReadingChannel.BUILD_API, "SDK_INT 不可读")
        val release = FieldReading.declaredOrUnknown(b.release, note = "VERSION.RELEASE 缺失")
        val codename = declaredCross(b.codename, p, "CODENAME", "ro.build.version.codename", "VERSION.CODENAME 缺失").let {
            if (it.isKnown && it.value == "REL") it.copy(note = "REL = 正式发布版") else it
        }
        val buildId = FieldReading.declaredOrUnknown(b.buildId, note = "Build.ID 缺失")
        val display = declaredCross(b.display, p, "DISPLAY", "ro.build.display.id", "Build.DISPLAY 缺失")
        val incremental = declaredCross(b.incremental, p, "INCREMENTAL", "ro.build.version.incremental", "VERSION.INCREMENTAL 缺失")
        val baseOs = declaredCross(b.baseOs, p, "BASE_OS", "ro.build.version.base_os", "VERSION.BASE_OS 缺失")
        val type = enumCross(b.type, "ro.build.type", BootStateParser::buildType, "Build.TYPE 缺失", p) { it.displayName }
        val tags = enumCross(b.tags, "ro.build.tags", BootStateParser::buildTags, "Build.TAGS 缺失", p) { it.displayName }
        return AndroidBuildIdentity(
            apiLevel, release, codename, buildId, display, incremental, baseOs, type, tags, r.securityPatch,
            propFlag(p, "ro.treble.enabled"),
        )
    }

    /** 枚举型构建属性：通道一 × 通道二交叉（语义同 [declaredCross]）。 */
    private fun <E : Enum<E>> enumCross(
        buildValue: String?,
        propKey: String,
        parse: (String?) -> E?,
        missingNote: String,
        p: PropView,
        display: (E) -> String,
    ): FieldReading<E> {
        val raw = buildValue?.trim()?.takeIf { it.isNotEmpty() }
        val a = raw?.let(parse)
        val propRaw = p.raw(propKey)
        val b = propRaw?.let(parse)
        return when {
            a != null && b != null && a != b ->
                FieldReading.declared(a, ReadingChannel.BUILD_API, evidence = "${display(a)}（$propKey=${propRaw}）")
                    .degraded("与系统属性读数不一致（$propKey），以本地值为准")
            a != null -> FieldReading.declared(a, ReadingChannel.BUILD_API, evidence = "${display(a)}")
            b != null -> FieldReading.declared(b, ReadingChannel.SHELL, evidence = "$propKey=${propRaw}")
            p.conflicting(propKey) -> FieldReading.unknown(ReadingChannel.BUILD_API, "重复键值冲突：$propKey")
            raw != null -> FieldReading.unknown(ReadingChannel.BUILD_API, "取值不可识别：$raw")
            p.available && propRaw != null -> FieldReading.unknown(ReadingChannel.BUILD_API, "取值不可识别：$propRaw")
            else -> FieldReading.unknown(ReadingChannel.BUILD_API, missingNote)
        }
    }

    // ── 启动环境 ────────────────────────────────────────────────────────────

    private fun boot(r: DeviceReadings, p: PropView): BootEnvironment {
        val vbsRaw = propDeclared(p, "ro.boot.verifiedbootstate")
        val verifiedBootState: FieldReading<VerifiedBootState> = if (vbsRaw.source == EvidenceSource.UNKNOWN) {
            FieldReading.unknown(ReadingChannel.SHELL, vbsRaw.note)
        } else {
            val st = BootStateParser.verifiedBootState(vbsRaw.value)
            if (st == VerifiedBootState.UNKNOWN) {
                FieldReading.unknown(ReadingChannel.SHELL, "取值不可识别：${vbsRaw.value}")
            } else {
                FieldReading.declared(st, ReadingChannel.SHELL, evidence = vbsRaw.evidence)
            }
        }
        val vbmeta = propDeclared(p, "ro.boot.vbmeta.device_state")
        val verity = propDeclared(p, "ro.boot.veritymode")
        val bootloaderLocked = if (r.bootloaderLocked == true) {
            FieldReading.inferred(
                true, Confidence.LOW,
                evidence = "ro.boot.verifiedbootstate=green × ro.boot.flash.locked",
                note = "系统属性读数推断（线索），非硬件证明",
            )
        } else {
            FieldReading.unknown(note = r.bootloaderNote ?: "不可判（非 green / 属性缺失 / 矛盾组合）")
        }
        val clues = EmulatorHeuristic.clues(r.build, p.raw("ro.kernel.qemu"))
        val emulator = if (clues.isEmpty()) {
            FieldReading.unknown(note = "未发现模拟器线索（不代表一定不是）")
        } else {
            FieldReading.inferred(
                true, ConfidenceRules.of(EvidenceSource.INFERRED, clues = clues.size),
                evidence = clues.joinToString("；"),
            )
        }
        return BootEnvironment(
            verifiedBootState, vbmeta, verity, bootloaderLocked,
            propFlag(p, "ro.debuggable"), propFlag(p, "ro.secure"), propFlag(p, "ro.adb.secure"),
            emulator,
        )
    }

    // ── 权限环境 ────────────────────────────────────────────────────────────

    private fun privilege(r: DeviceReadings): PrivilegeEnvironment {
        val l = r.local
        val adb = FieldReading.measuredOrUnknown(
            l.adbEnabled, ReadingChannel.SETTINGS, l.adbEnabledFailure ?: "未采集",
            evidence = "Settings.Global.ADB_ENABLED",
        )
        val dev = FieldReading.measuredOrUnknown(
            l.developerSettingsEnabled, ReadingChannel.SETTINGS, l.developerSettingsFailure ?: "未采集",
            evidence = "Settings.Global.DEVELOPMENT_SETTINGS_ENABLED",
        )
        val localSu = l.suPath?.trim()?.takeIf { it.isNotEmpty() }
        val shellSu = (r.whichSu as? ReadResult.Ok)?.stdout?.trim()?.takeIf { it.isNotEmpty() }
        val suPath: FieldReading<String> = when {
            localSu != null -> FieldReading.measured(localSu, ReadingChannel.RUNTIME, evidence = "PATH 枚举命中")
            shellSu != null -> FieldReading.measured(shellSu, ReadingChannel.SHELL, evidence = "which su")
            else -> {
                val why = listOfNotNull(
                    l.suPathFailure?.let { "PATH 枚举异常：$it" },
                    (r.whichSu as? ReadResult.Fail)?.reason?.let { "which su：$it" },
                ).joinToString("；")
                FieldReading.unknown(
                    ReadingChannel.RUNTIME,
                    (if (why.isEmpty()) "未发现 su" else why) + "（不代表无 root；存在性 ≠ 可调用 ≠ 已授权）",
                )
            }
        }
        val managers = l.rootManagers
        val families = if (managers != null) {
            FieldReading.measured(
                managers.sorted(), ReadingChannel.PACKAGE_VISIBILITY,
                evidence = if (managers.isEmpty()) "root 管理器包均不可见" else "可见：${managers.sorted().joinToString("、")}",
                note = if (managers.isEmpty()) "未发现 root 管理器（隐藏 / 改包名时不可见）" else null,
            )
        } else {
            FieldReading.unknown(ReadingChannel.PACKAGE_VISIBILITY, "包可见性查询失败")
        }
        val shellIdentity: FieldReading<ShellIdentity> = when (val id = r.shellId) {
            null -> FieldReading.unknown(ReadingChannel.SHELL, NEED_GRANT)
            is ReadResult.Fail -> FieldReading.unknown(ReadingChannel.SHELL, "通道读取失败（id：${id.reason}）")
            is ReadResult.Ok -> ShellIdParser.parse(id.stdout)?.let {
                FieldReading.measured(it, ReadingChannel.SHELL, evidence = it.summary)
            } ?: FieldReading.unknown(ReadingChannel.SHELL, "id 输出不可解析")
        }
        return PrivilegeEnvironment(adb, dev, suPath, families, shellIdentity)
    }

    private fun identityKey(r: DeviceReadings, soc: SocIdentity): FieldReading<String> {
        val key = IdentityKey.of(r.build.manufacturer, r.build.model, r.build.device, soc.family.value)
        return if (key == null) {
            FieldReading.unknown(note = "manufacturer / model / device 或 SoC 家族未知，不生成识别键")
        } else {
            FieldReading(
                key, EvidenceSource.INFERRED, ReadingChannel.NONE,
                if (soc.family.confidence == Confidence.MEDIUM) Confidence.MEDIUM else Confidence.LOW,
                evidence = "sha256(manufacturer|model|device|socFamily) 前 16 位",
            )
        }
    }
}
