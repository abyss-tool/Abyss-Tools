package com.abyss.tools.core.designsystem.component

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.designsystem.component.icons.AbyssIconArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 深渊图标集守护（纯 JVM，零 Android 依赖）：
 *  1. 工具目录每个 iconKey 都有专属画稿（不走回退）且 50 个工具互不重复——
 *     回归点：v0.12 之前 `lan` ×4 / `security` ×3 / `tune` ×2 等泛用图标共用；
 *  2. 每枚登记画稿都能解析：24 视口、24dp、至少一条路径且路径数据非空；
 *  3. 同键取用恒为同一实例（lazy 缓存，列表滚动不重复解析）；
 *  4. 未知键回退到插件图腾，绝不炸 UI。
 */
class AbyssIconsTest {

    @Test
    fun 工具目录图标键全部有专属画稿且互不重复() {
        val keys = ToolCatalog.tools.map { it.iconKey }
        val unregistered = keys.filterNot { AbyssIcons.isRegistered(it) }
        assertTrue("目录键缺专属画稿：$unregistered", unregistered.isEmpty())
        assertEquals("50 个工具应各有一枚图标", keys.size, keys.toSet().size)
        assertEquals(50, keys.size)
    }

    @Test
    fun 登记画稿全部可解析且视口为24() {
        val icons = AbyssIconArt.icons
        assertTrue("图标集应 ≥ 111 枚，实际 ${icons.size}", icons.size >= 111)
        icons.forEach { (key, lazyVector) ->
            val vector: ImageVector = lazyVector.value
            assertEquals("$key 视口宽", 24f, vector.viewportWidth, 0f)
            assertEquals("$key 视口高", 24f, vector.viewportHeight, 0f)
            assertEquals("$key 固有宽", 24.dp, vector.defaultWidth)
            assertTrue("$key 至少一条路径", vector.root.size > 0)
            vector.root.filterIsInstance<VectorPath>().forEach { path ->
                assertTrue("$key 路径数据非空", path.pathData.isNotEmpty())
            }
        }
    }

    @Test
    fun 底栏四键在册() {
        listOf("dashboard", "explore", "extension", "settings").forEach { key ->
            assertTrue("$key 应在册", AbyssIcons.isRegistered(key))
        }
    }

    @Test
    fun 同键取用恒为同一实例() {
        assertSame(AbyssIcons.icon("folder"), AbyssIcons.icon("folder"))
    }

    @Test
    fun 未知键回退到插件图腾() {
        assertSame(AbyssIcons.icon("extension"), AbyssIcons.icon("__missing__"))
    }
}
