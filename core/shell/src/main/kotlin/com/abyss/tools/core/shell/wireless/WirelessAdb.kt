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
     * **连接通道真实协议（r7～r11 矩阵取证 + AOSP 钉版源码逐环，DL-029 修正）**：
     * 连 TCP 后**不是**立即 TLS——先明文交换 ADB 包：客户端发 CNXN → adbd 回 STLS
     * （`handle_new_connection`：`if (t->use_tls) send_tls_request`）→ 客户端**回发
     * A_STLS echo**（`handle_packet` case A_STLS 的 ADB_HOST 侧 `send_tls_request`）→
     * 之后才在同一连接上做 TLS 握手（客户端证书 = 配对密钥，adbd 经
     * `adbd_tls_verify_cert` 对照已配对公钥白名单）→ 握手成功后 **adbd 在 TLS 内先发
     * CNXN**（`adbd_wifi_secure_connect → send_connect`）→ 之后才是 OPEN/OKAY/WRTE
     * shell 流。两代错误形态都有矩阵实证：r8/r9「连上即 TLS」把 ClientHello 当首字节
     * 发出，被 adbd 当 ADB 包解析失败后即断（connection closed）；r11「收到 STLS 不回
     * echo」，adbd 读线程未停、把握手 ClientHello 当明文 ADB 包解析（data_length 越界）
     * 毫秒级拆连接（根因⑩，x30 logcat 全程逐行对上）。
     */
    fun shell(host: String, port: Int, command: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Outcome {
        try {
            val key = keyManager.current() // DL-029：同 pair——取钥失败人话化，不裸抛
            Socket().use { plain ->
                plain.connect(InetSocketAddress(host, port), timeoutMs.toInt())
                plain.soTimeout = timeoutMs.toInt()
                AdbConnection.stlsPrelude(plain) // 明文前奏：CNXN → 等 STLS → 回 A_STLS echo（fail-closed）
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
 * ADB 报文协议（CNXN / STLS / OPEN / OKAY / WRTE / CLSE）：连接通道的明文前奏（[stlsPrelude]）
 * 与 TLS 内会话共用同一 24 字节 amessage 帧。帧头 6 字段：command、arg0、arg1、data_length、
 * data_check、magic，其中 **magic = command ^ 0xffffffff**（adb 线格式第 6 字域）。
 * adbd 的 check_header 对 magic 校验失败只静默丢包、不断开连接（transport.cpp 读线程忽略
 * HandleRead 的返回值）——漏写该字段的直接表现是：服务端既不回 STLS 也不报错，
 * 连接一直空转到客户端超时（DL-029 r10 根因⑨，Android 11 与 mainline 逐字同款校验）。
 */
class AdbConnection private constructor(private val socket: Socket) : Closeable {

    /** 设备在 CNXN 里自报的标识串。 */
    var banner: String = ""
        private set

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = BufferedOutputStream(socket.getOutputStream())

    class ShellResult(val exitCode: Int?, val stdout: String, val stderr: String)

    private class Packet(val command: Int, val arg0: Int, val arg1: Int, val payload: ByteArray)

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

    /**
     * 用 shell v2 执行一条命令并等待结束；退出码来自协议（设备未给出时为 null）。
     *
     * **shell v2 子帧格式（r13 矩阵取证 + AOSP shell_protocol.h 定案，根因⑪）**：
     * ADB WRTE 的负载是 shell 子协议流，每帧 = `[id:1 字节][length:4 字节 LE][data:length]`
     * （kHeaderSize = 1+4；ShellProtocol::Write 先写 id 再 memcpy LE32 长度）。此前实现按
     * `[id][data]` 解析——4 字节长度域被吞进数据（r13 实测 stdout 前缀 `[0xC8,0,0,0]` =
     * id 输出的 LE32 长度），exit 帧的长度字节被当退出码（实测 exitCode=1，真码 0）。
     * 一帧 WRTE 可含多个子帧，单个子帧也可跨多帧 WRTE（ShellProtocol::Read 续段不再
     * 重发头）——用累积缓冲做增量解析。
     */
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
        var exitCode: Int? = null
        val shellStream = ByteArrayOutputStream() // shell 子协议累积缓冲（半帧跨 WRTE 重组）
        while (true) {
            val packet = readPacket()
            when (packet.command) {
                A_WRTE -> {
                    if (remoteId == -1) remoteId = packet.arg0
                    writePacket(A_OKAY, localId, packet.arg0, ByteArray(0))
                    shellStream.write(packet.payload)
                    val buffered = shellStream.toByteArray()
                    var offset = 0
                    while (buffered.size - offset >= SHELL_HEADER_LENGTH) {
                        val id = buffered[offset].toInt() and 0xff
                        val length = (buffered[offset + 1].toInt() and 0xff) or
                            ((buffered[offset + 2].toInt() and 0xff) shl 8) or
                            ((buffered[offset + 3].toInt() and 0xff) shl 16) or
                            ((buffered[offset + 4].toInt() and 0xff) shl 24)
                        if (length < 0 || length > MAX_PAYLOAD) {
                            throw IOException("shell v2 子帧长度非法：${length.toLong() and 0xffffffffL}")
                        }
                        if (buffered.size - offset - SHELL_HEADER_LENGTH < length) break // 半帧，等下一帧 WRTE
                        val data = buffered.copyOfRange(offset + SHELL_HEADER_LENGTH, offset + SHELL_HEADER_LENGTH + length)
                        when (id) {
                            SHELL_ID_STDOUT -> appendCapped(stdout, data, maxBytes)
                            SHELL_ID_STDERR -> appendCapped(stderr, data, maxBytes)
                            SHELL_ID_EXIT -> if (length > 0) exitCode = data[0].toInt() and 0xff
                            else -> Unit // stdin(0)/close_stdin(4)/window_size(5) 为客户端→设备向帧，忽略
                        }
                        offset += SHELL_HEADER_LENGTH + length
                    }
                    shellStream.reset()
                    // 无条件写回未消费字节（复审 P0：offset==0 且存在半帧时——子帧头或数据段
                    // 被 WRTE 边界劈开——守卫会丢弃待重组字节，续段将被误当新头。完全消费时
                    // 写回 0 字节为 no-op）。ShellProtocol::Read 的流位置续段语义：任何对齐皆正确。
                    shellStream.write(buffered, offset, buffered.size - offset)
                }
                A_CLSE -> return ShellResult(exitCode, stdout.toString("UTF-8"), stderr.toString("UTF-8"))
                else -> Unit
            }
        }
    }

    private fun appendCapped(target: ByteArrayOutputStream, chunk: ByteArray, maxBytes: Int) {
        val available = maxBytes - target.size()
        if (available <= 0) return
        if (chunk.size <= available) target.write(chunk) else target.write(chunk, 0, available)
    }

    private fun writePacket(command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(HEADER_LENGTH).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(checksum(payload))
        header.putInt(command.inv()) // magic = command ^ 0xffffffff：adbd 侧 check_header 必校验（见类注释）
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    private fun readPacket(): Packet {
        val header = ByteArray(HEADER_LENGTH)
        input.readFully(header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        buffer.int // data_check：对端按协议版本可能置 0（send_packet 新版本跳过校验和）——读取后丢弃
        if (buffer.int != command.inv()) {
            // 与 adbd check_header 同构：magic 必须等于 command 取反，坏帧即抛（fail-closed）。
            throw IOException("ADB 协议异常：magic 不匹配（command=0x%08x）".format(command))
        }
        if (length < 0 || length > MAX_PAYLOAD * 2) throw IOException("ADB 报文长度非法：$length")
        val payload = ByteArray(length)
        input.readFully(payload)
        return Packet(command, arg0, arg1, payload)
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

        /** 我方宣告的 A_STLS 协议版本（adb.h：A_STLS_VERSION = 0x01000000，与下限同值）。 */
        private const val STLS_VERSION: Int = 0x01000000

        private const val SHELL_ID_STDOUT: Int = 1
        private const val SHELL_ID_STDERR: Int = 2
        private const val SHELL_ID_EXIT: Int = 3

        /** shell v2 子帧头长度：1 字节 id + 4 字节 LE 长度（shell_protocol.h kHeaderSize）。 */
        private const val SHELL_HEADER_LENGTH: Int = 5

        /** adb 的 data_check 是负载字节求和。 */
        fun checksum(payload: ByteArray): Int {
            var sum = 0
            for (byte in payload) sum += byte.toInt() and 0xff
            return sum
        }

        /** 在已完成 TLS 握手的连接上建立 ADB 连接（等设备先发 CNXN）。 */
        fun open(socket: Socket): AdbConnection {
            val connection = AdbConnection(socket)
            connection.awaitDeviceBanner()
            return connection
        }

        /**
         * 连接通道明文前奏：发 CNXN → 等 STLS → 回发 A_STLS echo；调用方随后在
         * 同一 socket 上做 TLS。不持有/不关闭 socket（所有权归 TLS 层）。
         *
         * echo 是 adbd 读线程的**停止信号**：`BlockingConnectionAdapter::StartReadThread`
         * 收到 A_STLS 即退线程、`handle_packet` case A_STLS 走 `adbd_auth_tls_handshake`
         * 接管 TLS。不回 echo = adbd 读线程继续把明文 ADB 帧规则套在 TLS ClientHello
         * 上（data_length 越界）→ `FdConnection::Read` 失败 → 毫秒级拆连接
         * （r11 根因⑩；真 adb 客户端同款回发，见 adb.cpp ADB_HOST case A_STLS
         * `send_tls_request` + `adb_auth_tls_handshake`）。
         *
         * 不变量（复审 P3）：前奏读侧恰好消费 STLS 帧即止，**禁止 read ahead**——
         * adbd 发完 STLS 后没有任何后续明文（等服务端握手），这是缓冲流预读不吞
         * TLS 字节、wrap 后不丢包的前提。
         */
        fun stlsPrelude(socket: Socket) {
            val prelude = AdbConnection(socket)
            prelude.writePacket(A_CNXN, VERSION, MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray(Charsets.US_ASCII))
            val packet = prelude.readPacket()
            if (packet.command != A_STLS) {
                throw IOException("ADB 协议异常：期望 STLS（无线通道升级请求），收到 0x%08x".format(packet.command))
            }
            if (packet.arg0 < STLS_VERSION_MIN) {
                throw IOException("ADB 协议异常：STLS 版本过低 0x%08x（需 ≥ 0x%08x）".format(packet.arg0, STLS_VERSION_MIN))
            }
            // A_STLS echo：adbd 读线程见此包即停、转入 TLS 握手；echo 落盘（flush）后紧接 ClientHello
            prelude.writePacket(A_STLS, STLS_VERSION, 0, ByteArray(0))
        }
    }
}
