package com.abyss.tools.core.shell.wireless

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * 应用内无线调试：配对（自实现 TLS 1.3 以拿到导出材料）与连接执行（系统 SSLSocket）。
 *
 * 两条通道都以同一把 RSA 密钥的证书作为 TLS 客户端证书：
 *  - 配对成功后设备把 [AdbKey.publicKeyString] 写进授权列表；
 *  - 之后连接时设备只认这把公钥（TLS 层比对），不依赖 Shizuku、电脑或 root。
 *
 * 服务端证书不做证书链校验（与 adb 客户端一致）：配对的安全性来自配对码的 PAKE，
 * 连接的安全性来自「只有已授权的公钥才能通过设备侧校验」。
 */
class WirelessAdb(
    private val keyManager: AdbKeyManager,
    private val random: SecureRandom = SecureRandom(),
) {

    sealed class Outcome {
        /** 配对成功；[deviceGuidHex] 是设备的配对标识（服务端未给出时为 null）。 */
        data class Paired(val deviceGuidHex: String?) : Outcome()

        /** 在设备上执行了一条命令。 */
        data class Shell(val exitCode: Int?, val stdout: String, val stderr: String) : Outcome()

        /** 失败的人话原因（通道、协议、超时都归到这里）。 */
        data class Failed(val reason: String) : Outcome()
    }

    fun pair(host: String, port: Int, code: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Outcome {
        try {
            val key = keyManager.current() // DL-029：取钥入 try——密钥存储层故障（如安全密钥库不可用）同样人话化为失败，不裸抛
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs.toInt())
                socket.soTimeout = timeoutMs.toInt()
                val tls = Tls13Client(
                    input = BufferedInputStream(socket.getInputStream()),
                    output = BufferedOutputStream(socket.getOutputStream()),
                    clientCertificateDer = key.certificateDer,
                    clientPrivateKey = key.privateKey,
                    random = random,
                )
                tls.handshake()
                val result = AdbPairing.pair(tls, code, key, random)
                return Outcome.Paired(result.deviceGuid?.let { hex(it) })
            }
        } catch (e: Exception) {
            return Outcome.Failed(describe(e))
        }
    }

    /**
     * 连接无线调试的连接端口并执行一条命令（shell v2：stdout / stderr / 退出码分开返回）。
     *
     * **连接通道真实协议（r7～r9 矩阵取证 + AOSP 钉版源码逐环，DL-029 修正）**：
     * 连 TCP 后**不是**立即 TLS——先明文交换 ADB 包：客户端发 CNXN → adbd 回 STLS
     * （`handle_new_connection`：`if (t->use_tls) send_tls_request`）→ 之后才在同一
     * 连接上做 TLS 握手（客户端证书 = 配对密钥，adbd 经 `adbd_tls_verify_cert` 对照
     * 已配对公钥白名单）→ 握手成功后 **adbd 在 TLS 内先发 CNXN**
     * （`adbd_wifi_secure_connect → send_connect`）→ 之后才是 OPEN/OKAY/WRTE shell 流。
     * 此前实现的「连上即 TLS」把 ClientHello 当首字节发出，被 adbd 当 ADB 包解析失败
     * 后静默断开（六腿 connection closed 的根因）。
     */
    fun shell(host: String, port: Int, command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Outcome {
        try {
            val key = keyManager.current() // DL-029：同 pair——取钥失败人话化，不裸抛
            Socket().use { plain ->
                plain.connect(InetSocketAddress(host, port), timeoutMs.toInt())
                plain.soTimeout = timeoutMs.toInt()
                AdbConnection.stlsPrelude(plain) // 明文前奏：CNXN → 期待 STLS（fail-closed）
                val tls = sslContext(key).socketFactory
                    .createSocket(plain, host, port, /* autoClose = */ true) as SSLSocket
                tls.use {
                    it.startHandshake()
                    val result = AdbConnection.open(it).shell(command)
                    return Outcome.Shell(result.exitCode, result.stdout, result.stderr)
                }
            }
        } catch (e: Exception) {
            return Outcome.Failed(describe(e))
        }
    }

    private fun describe(error: Exception): String = when (error) {
        is SocketTimeoutException -> "连接超时：请确认无线调试已开启、地址与端口正确"
        is java.security.KeyStoreException,
        is java.security.NoSuchAlgorithmException,
        is java.security.ProviderException,
        -> "设备安全密钥库不可用，无法生成或读取配对密钥（${error.message ?: error.javaClass.simpleName}）"
        is IOException -> error.message ?: "无线调试通道出错"
        else -> error.message ?: error.javaClass.simpleName
    }

    /**
     * 带客户端证书的 TLS 上下文（服务端证书不校验，见类说明）。
     *
     * DL-029 工作包 A：改用 [SingleKeyX509KeyManager] 直接交出私钥句柄与证书链——
     * AndroidKeyStore 密钥不可导出，无法再装进内存 PKCS12；签名由 TLS 栈委托密钥后端。
     */
    private fun sslContext(key: AdbKey): SSLContext {
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(key.certificateDer)) as X509Certificate
        val keyManagers = arrayOf(SingleKeyX509KeyManager("adb", key.privateKey, arrayOf(certificate)))
        val context = SSLContext.getInstance("TLS")
        context.init(keyManagers, arrayOf<TrustManager>(AcceptAnyServerCertificate), null)
        return context
    }

    private object AcceptAnyServerCertificate : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 20_000L

        fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}

/**
 * ADB 报文协议（CNXN / OPEN / OKAY / WRTE / CLSE / STLS）：TLS 内的报文交换与连接通道的
 * 明文前奏（[stlsPrelude]）共用同一套入站帧校验（`readPacket`）。
 */
class AdbConnection private constructor(private val socket: Socket, stream: java.io.InputStream) : Closeable {

    /** 设备在 CNXN 里自报的标识串。 */
    var banner: String = ""
        private set

    private val input = DataInputStream(stream)
    private val output = BufferedOutputStream(socket.getOutputStream())

    class ShellResult(val exitCode: Int?, val stdout: String, val stderr: String)

    private class Packet(val command: Int, val arg0: Int, val arg1: Int, val dataCheck: Int, val payload: ByteArray)

    /**
     * 在已建立 TLS 的连接上等待设备自报 CNXN（连接通道协议：握手后 adbd 先说话，
     * `adbd_wifi_secure_connect → send_connect`）。客户端的 CNXN 已在明文前奏发过。
     */
    fun awaitDeviceBanner() {
        val packet = readPacket()
        if (packet.command != A_CNXN) {
            throw IOException("ADB 协议异常：TLS 内期望设备 CNXN，收到 0x%08x".format(packet.command))
        }
        banner = packet.payload.toString(Charsets.UTF_8)
    }

    /** 用 shell v2 执行一条命令并等待结束；退出码来自协议（设备未给出时为 null）。 */
    fun shell(command: String, maxBytes: Int = MAX_PAYLOAD): ShellResult {
        val localId = 1
        writePacket(A_OPEN, localId, 0, "shell,v2,raw:$command".toByteArray(Charsets.UTF_8))
        var remoteId = -1
        val first = readPacket()
        when (first.command) {
            A_OKAY -> remoteId = first.arg0
            A_CLSE -> throw IOException("设备拒绝了 shell 请求")
            else -> throw IOException("ADB 协议异常：期望 OKAY，收到 0x%08x".format(first.command))
        }
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        // 跨 ADB 包的半包：一条 shell 协议包可能被拆在相邻的两个 WRTE 里
        val pending = ByteArrayOutputStream()
        var exitCode: Int? = null
        while (true) {
            val packet = readPacket()
            when (packet.command) {
                A_WRTE -> {
                    if (remoteId == -1) remoteId = packet.arg0
                    writePacket(A_OKAY, localId, packet.arg0, ByteArray(0))
                    if (packet.payload.isEmpty()) continue
                    pending.write(packet.payload)
                    val buffer = pending.toByteArray()
                    // shell v2 协议包：id(1 字节) + 长度(4 字节小端) + 数据；一个 ADB 包可含多条
                    // （AOSP shell_protocol.h / ReportError 的写法）。此前漏读长度字段，
                    // 输出前面多出 4 个字节、退出码取到的是长度而不是值。
                    var offset = 0
                    while (offset + SHELL_HEADER_LENGTH <= buffer.size) {
                        val id = buffer[offset].toInt() and 0xff
                        val length = ByteBuffer.wrap(buffer, offset + 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
                        val dataStart = offset + SHELL_HEADER_LENGTH
                        if (length < 0 || length > buffer.size - dataStart) break // 半包，等下一个 ADB 包
                        when (id) {
                            SHELL_ID_STDOUT -> appendCapped(stdout, buffer, dataStart, length, maxBytes)
                            SHELL_ID_STDERR -> appendCapped(stderr, buffer, dataStart, length, maxBytes)
                            SHELL_ID_EXIT -> exitCode = if (length > 0) buffer[dataStart].toInt() and 0xff else 0
                            else -> Unit
                        }
                        offset = dataStart + length
                    }
                    pending.reset()
                    if (offset < buffer.size) pending.write(buffer, offset, buffer.size - offset)
                }
                A_CLSE -> return ShellResult(exitCode, stdout.toString("UTF-8"), stderr.toString("UTF-8"))
                else -> Unit
            }
        }
    }

    private fun appendCapped(target: ByteArrayOutputStream, payload: ByteArray, start: Int, length: Int, maxBytes: Int) {
        val available = maxBytes - target.size()
        if (available <= 0) return
        val count = minOf(length, available)
        if (count > 0) target.write(payload, start, count)
    }

    private fun writePacket(command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(HEADER_LENGTH).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(checksum(payload))
        // amessage.magic 必须等于 command ^ 0xffffffff（transport.cpp `check_header`）。
        // 此前这里恒为 0：adbd 把每一个包都判成坏包静默丢弃（`HandleRead` 的返回值
        // 无人消费），前奏的 CNXN 得不到 STLS 回应，双方互等到超时 —— 模拟器矩阵
        // 六个版本在同一处失败的根因。配对走的是配对协议而非 ADB 包，所以没有暴露。
        header.putInt(command.inv())
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    /**
     * 读一个 ADB 报文（`amessage` 24 字节帧头 + 负载），对入站帧做与 adbd 同等级别的校验，非法即拒。
     *
     * 对照 AOSP（Android 11 `system/core/adb/transport.cpp` 与 mainline
     * `packages/modules/adb/transport.cpp`，两版逐字同构）：
     *  - `FdConnection::Read`：先读满 `sizeof(amessage)`，读不满即拒；
     *  - `check_header`：`magic` 必须等于 `command ^ 0xffffffff`，`data_length` 不得超过
     *    `MAX_PAYLOAD`（adb.h：1 MiB）；
     *  - `FdConnection::Read` 在 `payload.resize` **之前**拦截 `data_length > MAX_PAYLOAD`——
     *    长度边界必须先于负载分配，攻击者不能用非法长度触发大内存分配。
     *
     * `data_check`：AOSP 的入站路径**不校验**该字段（两版都没有 `check_data`；发出侧
     * `send_packet` 在协议版本 ≥ `A_VERSION_SKIP_CHECKSUM` 时恒写 0）。这里同样只读不校验，
     * 不擅自增加与协议不兼容的硬校验；它只在 [stlsPrelude] 里按「空负载帧恒为 0」的
     * 发出侧不变量核对。
     *
     * 失败一律抛 [IOException]（fail-closed）：帧头不完整 / magic 不符 / 长度非法 / 负载不完整
     * 各有明确文案，绝不返回看似有效的空包。
     */
    private fun readPacket(): Packet {
        val header = ByteArray(HEADER_LENGTH)
        readExactly(header, "ADB 帧头不完整：连接在 24 字节帧头读满前中断")
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        val dataCheck = buffer.int
        val magic = buffer.int
        // amessage.magic 必须等于 command ^ 0xffffffff（types.h `amessage` 注释；adbd `check_header` 同判据）。
        // 此前这里没有读 magic：坏帧被当合法包继续处理。
        if (magic != command.inv()) {
            throw IOException("ADB 帧头非法：magic 与 command 不匹配（command=0x%08x magic=0x%08x）".format(command, magic))
        }
        // 上限 = adb.h MAX_PAYLOAD（与 adbd `FdConnection::Read` 的 read overflow 拦截同值）；
        // 线上出现 ≥ 2^31 的值在 Int 里是负数，同样拒绝。长度检查必须在分配负载之前。
        if (length < 0 || length > MAX_PAYLOAD) {
            throw IOException("ADB 报文长度非法：%s（允许 0..%d）".format(java.lang.Integer.toUnsignedString(length), MAX_PAYLOAD))
        }
        val payload = ByteArray(length)
        if (length > 0) readExactly(payload, "ADB 负载不完整：帧头声明 $length 字节，连接在负载读满前中断")
        return Packet(command, arg0, arg1, dataCheck, payload)
    }

    /** 读满 [target]；对端提前关闭时抛带明确文案的 IOException（不吞异常、不返回空包）。 */
    private fun readExactly(target: ByteArray, message: String) {
        try {
            input.readFully(target)
        } catch (e: java.io.EOFException) {
            throw IOException(message, e)
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        const val MAX_PAYLOAD: Int = 1024 * 1024
        const val VERSION: Int = 0x01000001

        private const val HEADER_LENGTH: Int = 24
        private const val A_CNXN: Int = 0x4e584e43
        private const val A_OPEN: Int = 0x4e45504f
        private const val A_OKAY: Int = 0x59414b4f
        private const val A_CLSE: Int = 0x45534c43
        private const val A_WRTE: Int = 0x45545257
        private const val A_AUTH: Int = 0x48545541
        private const val A_STLS: Int = 0x534c5453

        /** A_STLS 协议版本下限（adb.h：A_STLS_VERSION_MIN）。 */
        private const val STLS_VERSION_MIN: Int = 0x01000000

        /** 客户端回给设备的 STLS 版本（adb.h：A_STLS_VERSION）。 */
        private const val STLS_VERSION: Int = 0x01000000

        private const val SHELL_ID_STDOUT: Int = 1
        private const val SHELL_ID_STDERR: Int = 2
        private const val SHELL_ID_EXIT: Int = 3

        /** shell v2 协议包头：id 1 字节 + 长度 4 字节。 */
        private const val SHELL_HEADER_LENGTH: Int = 5

        /** adb 的 data_check 是负载字节求和。 */
        fun checksum(payload: ByteArray): Int {
            var sum = 0
            for (byte in payload) sum += byte.toInt() and 0xff
            return sum
        }

        /** 在已完成 TLS 握手的连接上建立 ADB 连接（等设备先发 CNXN）。 */
        fun open(socket: Socket): AdbConnection {
            val connection = AdbConnection(socket, BufferedInputStream(socket.getInputStream()))
            connection.awaitDeviceBanner()
            return connection
        }

        /**
         * 连接通道明文前奏：发 CNXN，等 STLS（AOSP `handle_new_connection`：
         * adbd 收到 CNXN 且 `use_tls` 时回 `send_tls_request`）。
         * 调用方随后在同一 socket 上做 TLS。不持有/不关闭 socket（所有权归 TLS 层）。
         *
         * 服务端 STLS 的全部字段按 AOSP `send_tls_request` 逐项核对：`command = A_STLS`、
         * `arg0` 不低于 `A_STLS_VERSION_MIN`（这是本客户端自己的 fail-closed 策略，**比 AOSP 接收侧更严**：
         * AOSP host 收到 STLS 时不判定 arg0，CNXN 的版本协商也只做 `min(对端版本, A_VERSION)` 钳制、
         * 不因低于下限而拒绝；AOSP 发出的 STLS arg0 恒为 `A_STLS_VERSION`，故该判据不会误拒任何
         * AOSP 设备，回送恒为 `A_STLS_VERSION`）、
         * `arg1 = 0`、`data_length = 0`；`data_check` 对空负载帧恒为 0（`send_packet`：协议版本 ≥
         * `A_VERSION_SKIP_CHECKSUM` 时写 0，否则写校验和——空负载的校验和也是 0）；magic 由
         * [readPacket] 校验。任一字段不符即在回送客户端 STLS 之前拒绝——不会带着可疑的升级请求进入 TLS。
         */
        fun stlsPrelude(socket: Socket) {
            // 前奏阶段不带缓冲读（AOSP `DispatchRead` 精确读 24 字节）：缓冲流可能把
            // 紧随其后的字节预读进自己的缓冲区，TLS 层随后从原始 socket 读就再也读不到。
            val prelude = AdbConnection(socket, socket.getInputStream())
            prelude.writePacket(A_CNXN, VERSION, MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray(Charsets.US_ASCII))
            val packet = prelude.readPacket()
            if (packet.command != A_STLS) {
                throw IOException("ADB 协议异常：期望 STLS（无线通道升级请求），收到 0x%08x".format(packet.command))
            }
            if (packet.arg0 < STLS_VERSION_MIN) {
                throw IOException("ADB 协议异常：STLS 版本不支持 arg0=0x%08x（下限 0x%08x）".format(packet.arg0, STLS_VERSION_MIN))
            }
            if (packet.arg1 != 0) {
                throw IOException("ADB 协议异常：STLS arg1 应为 0，收到 0x%08x".format(packet.arg1))
            }
            if (packet.payload.isNotEmpty()) {
                throw IOException("ADB 协议异常：STLS 应为空负载，收到 ${packet.payload.size} 字节")
            }
            if (packet.dataCheck != 0) {
                throw IOException("ADB 协议异常：STLS data_check 应为 0（AOSP 空负载帧语义），收到 0x%08x".format(packet.dataCheck))
            }
            // 官方客户端收到设备的 STLS 后会回一个 STLS（adb.cpp 的 A_STLS 分支先
            // `send_tls_request` 再握手）；adbd 收到它才开始 TLS 握手（`adbd_auth_tls_handshake`）。
            // 少了这一步，adbd 一直在明文层等下一个 ADB 包，客户端的 ClientHello 被
            // `check_header` 判成坏包静默丢弃（`HandleRead` 的返回值无人消费），
            // 表现就是双方互等到超时 —— 模拟器矩阵六个版本同点同因。
            // 回送字段与 AOSP `send_tls_request` 一致：A_STLS / arg0 = A_STLS_VERSION / arg1 = 0 /
            // 空负载（data_check = 0，magic 由 writePacket 写）。
            prelude.writePacket(A_STLS, STLS_VERSION, 0, ByteArray(0))
        }
    }
}
