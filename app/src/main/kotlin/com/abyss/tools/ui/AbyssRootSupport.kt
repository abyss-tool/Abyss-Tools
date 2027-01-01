package com.abyss.tools.ui

/**
 * P8-A · AbyssRoot.kt 拆分产物（N-ENG-012 台账销记批）。
 * 提取式迁移：代码逐字保留，行为零变化；可见性仅按跨文件引用最小放宽。
 */
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.shell.ChannelProvider
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.feature.dashboard.ShizukuUi

/** core:shell 状态 → 仪表盘徽章语义。 */
internal fun ShizukuStatus.toShizukuUi(): ShizukuUi = when (val s = this) {
    ShizukuStatus.NotRunning -> ShizukuUi.NotRunning
    is ShizukuStatus.Running -> when {
        // ADR-025：归墟在提供通道时不说「Shizuku 已授权」，按实际通道说话
        s.provider == ChannelProvider.NEXUS -> ShizukuUi.BuiltinReady
        s.authorized -> ShizukuUi.Authorized
        else -> ShizukuUi.RunningUnauthorized
    }
}

/**
 * N-WP-008 补丁三轮 · 透传态窗口残影清屏（T0 专用，见根 Box 接线处注释）。
 *
 * 首笔把修饰符所在绘制区整体清成 alpha=0（BlendMode.Clear 写零四通道），
 * 之后再由本帧内容在其上重画 —— 无论渲染器以何种语义管理窗口缓冲区
 * （保留 / 丢弃、脏区 / 全量），被清屏覆盖的区域不可能残留上一帧像素。
 * 清屏必须直写窗口缓冲区：本修饰符不包 graphicsLayer（离层会让 Clear
 * 只清层内容而非窗口像素），且作为 drawBehind 首笔先于任何内容绘制。
 * 颜色参数与 Clear 语义无关（四通道一律写零），填 Black 仅为可读性。
 */
internal fun Modifier.clearWindowStalePixels(): Modifier = drawBehind {
    drawRect(color = Color.Black, blendMode = BlendMode.Clear)
}

/**
 * 一次性移交槽（consume-once）：文件管理器浏览面的 .db / .so 文件点击 →
 * 结构化查看器（SQLite 查看器 / ELF 检查器）。消费方接线时读走并清空；
 * 不持有会话，页面重建零泄漏（N-SQLV-001 / N-ELF-001 FR：二级路由表）。
 */
object StructuredFileHandoff {
    var sqlite: Pair<android.net.Uri, String>? = null
    var elf: Pair<android.net.Uri, String>? = null
}
