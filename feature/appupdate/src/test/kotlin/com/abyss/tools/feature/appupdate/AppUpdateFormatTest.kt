package com.abyss.tools.feature.appupdate

import com.abyss.tools.feature.appupdate.VersionVerdict.Decided
import com.abyss.tools.feature.appupdate.VersionVerdict.ManualReason
import com.abyss.tools.feature.appupdate.VersionVerdict.NeedsManualCheck
import com.abyss.tools.feature.appupdate.VersionVerdict.Relation
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdateFormatTest {

    @Test
    fun `字节按单位换算`() {
        assertEquals("0 B", AppUpdateFormat.formatBytes(0))
        assertEquals("512 B", AppUpdateFormat.formatBytes(512))
        assertEquals("1.0 KB", AppUpdateFormat.formatBytes(1024))
        assertEquals("1.5 KB", AppUpdateFormat.formatBytes(1536))
        assertEquals("10.0 MB", AppUpdateFormat.formatBytes(10L * 1024 * 1024))
        assertEquals("1.2 GB", AppUpdateFormat.formatBytes(1_288_490_188))
        // 负数不产生负的显示值
        assertEquals("0 B", AppUpdateFormat.formatBytes(-5))
    }

    @Test
    fun `版本结论映射为屏幕用语`() {
        assertEquals("未关联已装应用", AppUpdateFormat.verdictLabel(null))
        assertEquals("有新版本", AppUpdateFormat.verdictLabel(Decided(Relation.UPDATE_AVAILABLE)))
        assertEquals("已是最新", AppUpdateFormat.verdictLabel(Decided(Relation.UP_TO_DATE)))
        assertEquals("已装版本更新", AppUpdateFormat.verdictLabel(Decided(Relation.INSTALLED_NEWER)))
        assertEquals("需人工判断", AppUpdateFormat.verdictLabel(NeedsManualCheck(ManualReason.TAG_NOT_SEMVER)))
    }

    @Test
    fun `需人工判断时说明是哪一侧不是语义化版本`() {
        assertEquals("已装版本号不是语义化版本", AppUpdateFormat.manualCheckReason(NeedsManualCheck(ManualReason.INSTALLED_NOT_SEMVER)))
        assertEquals("Release 标签不是语义化版本", AppUpdateFormat.manualCheckReason(NeedsManualCheck(ManualReason.TAG_NOT_SEMVER)))
        assertEquals("两个版本号都不是语义化版本", AppUpdateFormat.manualCheckReason(NeedsManualCheck(ManualReason.BOTH_NOT_SEMVER)))
    }

    @Test
    fun `安装阶段映射为屏幕用语`() {
        assertEquals("正在下载 1.0 KB / 2.0 KB", AppUpdateFormat.stageLabel(InstallStage.Downloading(1024, 2048)))
        assertEquals("正在下载，已接收 1.0 KB", AppUpdateFormat.stageLabel(InstallStage.Downloading(1024, -1)))
        assertEquals("正在核对包名与签名证书", AppUpdateFormat.stageLabel(InstallStage.Verifying))
        assertEquals("已提交系统安装器，请在系统确认页点安装", AppUpdateFormat.stageLabel(InstallStage.Installing))
        assertEquals("安装成功", AppUpdateFormat.stageLabel(InstallStage.Done))
    }
}
