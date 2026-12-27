package com.abyss.tools.core.shell.wireless

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Curve25519 上的两种点运算，纯 JVM（BigInteger 实现，不做常数时间）：
 *  - [X25519]：Montgomery 阶梯（RFC 7748），用于 TLS 1.3 的 key_share；
 *  - [Ed25519]：扭曲 Edwards 仿射坐标，用于 BoringSSL 变体的 SPAKE2。
 *
 * 为什么不用常数时间：配对与握手里的随机数不涉及长期秘密的侧信道防护场景
 * （本实现跑在应用进程内，与系统 TLS 栈不在同一威胁模型），可读性优先。
 */
object X25519 {

    private val TWO: BigInteger = BigInteger.valueOf(2)

    private val P: BigInteger = TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val A24: BigInteger = BigInteger.valueOf(121665)

    /** 按 RFC 7748 §5 夹取标量：清低 3 位、清最高位、置第 254 位。 */
    fun clamp(scalar: ByteArray): ByteArray {
        require(scalar.size == 32) { "标量必须是 32 字节" }
        val out = scalar.copyOf()
        out[0] = (out[0].toInt() and 248).toByte()
        out[31] = (out[31].toInt() and 127).toByte()
        out[31] = (out[31].toInt() or 64).toByte()
        return out
    }

    fun generatePrivate(random: SecureRandom): ByteArray {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return clamp(bytes)
    }

    /** 基点 u = 9。 */
    fun basePoint(): ByteArray = ByteArray(32).also { it[0] = 9 }

    /** 标量乘：[scalar] 与 [u] 都是 32 字节小端，结果 32 字节小端。 */
    fun scalarMult(scalar: ByteArray, u: ByteArray): ByteArray {
        require(scalar.size == 32 && u.size == 32) { "输入必须是 32 字节" }
        val x1 = decodeLittle(u)
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = false
        val k = decodeLittle(scalar)
        for (t in 254 downTo 0) {
            val bit = k.testBit(t)
            if (swap != bit) {
                var tmp = x2; x2 = x3; x3 = tmp
                tmp = z2; z2 = z3; z3 = tmp
            }
            swap = bit
            val a = (x2 + z2).mod(P)
            val aa = a.multiply(a).mod(P)
            val b = (x2 - z2).mod(P)
            val bb = b.multiply(b).mod(P)
            val e = (aa - bb).mod(P)
            val c = (x3 + z3).mod(P)
            val d = (x3 - z3).mod(P)
            val da = d.multiply(a).mod(P)
            val cb = c.multiply(b).mod(P)
            x3 = da.add(cb).mod(P).pow(2).mod(P)
            z3 = x1.multiply(da.subtract(cb).mod(P).pow(2).mod(P)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e).mod(P)).mod(P)).mod(P)
        }
        if (swap) {
            var tmp = x2; x2 = x3; x3 = tmp
            tmp = z2; z2 = z3; z3 = tmp
        }
        val inverse = z2.modPow(P.subtract(TWO), P)
        return encodeLittle(x2.multiply(inverse).mod(P))
    }

    /** 小端整数（最高位不参与运算，RFC 7748 §5：u 取低 255 位）。 */
    private fun decodeLittle(bytes: ByteArray): BigInteger {
        val masked = bytes.copyOf()
        masked[masked.size - 1] = (masked[masked.size - 1].toInt() and 0x7f).toByte()
        return BigInteger(1, masked.reversedArray())
    }

    private fun encodeLittle(value: BigInteger): ByteArray {
        val out = ByteArray(32)
        val raw = value.toByteArray() // 大端、可能带前导零
        var index = raw.size - 1
        var position = 0
        while (index >= 0 && position < 32) {
            out[position] = raw[index]
            index--
            position++
        }
        return out
    }
}

/** 扭曲 Edwards 曲线 −x² + y² = 1 + d·x²·y²（Ed25519 的曲线），仿射坐标。 */
object Ed25519 {

    private val TWO: BigInteger = BigInteger.valueOf(2)

    private val P: BigInteger = TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P))
        .mod(P)

    /** 素数阶子群的阶 L。 */
    val L: BigInteger = TWO.pow(252)
        .add(BigInteger("27742317777372353535851937790883648493"))

    /** 基点。 */
    val BASE: Point = point(
        BigInteger("15112221349535400772501151409588531511454012693041857206046113283949847762202"),
        BigInteger("46316835694926478169428394003475163141307993866256225615783033603165251855960"),
    )

    /** SPAKE2 的两个固定点 M / N（与 BoringSSL spake25519.cc 的注释同值）。 */
    val M: Point = point(
        BigInteger("31406539342727633121250288103050113562375374900226415211311216773867585644232"),
        BigInteger("21177308356423958466833845032658859666296341766942662650232962324899758529114"),
    )

    val N: Point = point(
        BigInteger("49918732221787544735331783592030787422991506689877079631459872391322455579424"),
        BigInteger("54629554431565467720832445949441049581317094546788069926228343916274969994000"),
    )

    class Point(val x: BigInteger, val y: BigInteger) {
        /** Ed25519 编码：y 小端 32 字节，x 为奇数时最高位置 1。 */
        fun encode(): ByteArray {
            val out = littleEndian(y, 32)
            if (x.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
            return out
        }
    }

    private fun point(x: BigInteger, y: BigInteger) = Point(x.mod(P), y.mod(P))

    /** 编码点的对象级入口（等价于 [Point.encode]）。 */
    fun encode(point: Point): ByteArray = point.encode()

    /** 解码 32 字节；不在曲线上返回 null。 */
    fun decode(bytes: ByteArray): Point? {
        if (bytes.size != 32) return null
        val copy = bytes.copyOf()
        val sign = (copy[31].toInt() and 0x80) != 0
        copy[31] = (copy[31].toInt() and 0x7f).toByte()
        val y = BigInteger(1, copy.reversedArray())
        if (y.compareTo(P) >= 0) return null
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        val v3 = v.multiply(v).multiply(v).mod(P)
        val v7 = v3.multiply(v3).multiply(v).mod(P)
        var x = u.multiply(v3).multiply(u.multiply(v7).modPow(P.subtract(BigInteger.valueOf(5)).shiftRight(3), P)).mod(P)
        val vx2 = v.multiply(x).multiply(x).mod(P)
        if (vx2 != u.mod(P)) {
            x = x.multiply(TWO.modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)).mod(P)
            if (v.multiply(x).multiply(x).mod(P) != u.mod(P)) return null
        }
        if (x.signum() == 0 && sign) return null
        if (x.testBit(0) != sign) x = P.subtract(x)
        return Point(x, y)
    }

    fun negate(point: Point): Point = Point(P.subtract(point.x).mod(P), point.y)

    /** 加法（a = −1 的完整公式，倍加同样适用）。 */
    fun add(a: Point, b: Point): Point {
        val x1x2 = a.x.multiply(b.x).mod(P)
        val y1y2 = a.y.multiply(b.y).mod(P)
        val dxxyy = D.multiply(x1x2).multiply(y1y2).mod(P)
        val denominatorX = BigInteger.ONE.add(dxxyy).mod(P)
        val denominatorY = BigInteger.ONE.subtract(dxxyy).mod(P)
        val numeratorX = a.x.multiply(b.y).add(a.y.multiply(b.x)).mod(P)
        val numeratorY = y1y2.add(x1x2).mod(P)
        return Point(
            numeratorX.multiply(denominatorX.modInverse(P)).mod(P),
            numeratorY.multiply(denominatorY.modInverse(P)).mod(P),
        )
    }

    /** 标量乘（从高位起的倍加）。 */
    fun multiply(k: BigInteger, point: Point): Point {
        if (k.signum() < 0) throw IllegalArgumentException("标量不能为负")
        var result: Point? = null
        var added = point
        var remaining = k
        while (remaining.signum() > 0) {
            if (remaining.testBit(0)) {
                result = if (result == null) added else add(result, added)
            }
            added = add(added, added)
            remaining = remaining.shiftRight(1)
        }
        return result ?: neutral()
    }

    /** 单位元 (0, 1)。 */
    fun neutral(): Point = Point(BigInteger.ZERO, BigInteger.ONE)

    /** Ed25519 私钥派生：SHA-512(种子) 前 32 字节夹取后作为标量（RFC 8032 §5.1.5）。 */
    fun scalarFromSeed(seed: ByteArray): BigInteger {
        val digest = MessageDigest.getInstance("SHA-512").digest(seed)
        digest[0] = (digest[0].toInt() and 248).toByte()
        digest[31] = (digest[31].toInt() and 127).toByte()
        digest[31] = (digest[31].toInt() or 64).toByte()
        return BigInteger(1, digest.sliceArray(0 until 32).reversedArray())
    }

    /** 小端编码 [value] 到 [length] 字节。 */
    fun littleEndian(value: BigInteger, length: Int): ByteArray {
        val out = ByteArray(length)
        var remaining = value
        var position = 0
        while (remaining.signum() > 0 && position < length) {
            out[position] = (remaining.and(BigInteger.valueOf(0xff))).toInt().toByte()
            remaining = remaining.shiftRight(8)
            position++
        }
        return out
    }

    /** 读取小端无符号整数。 */
    fun fromLittleEndian(bytes: ByteArray): BigInteger = BigInteger(1, bytes.reversedArray())
}
