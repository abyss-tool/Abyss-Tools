package de.robv.android.xposed

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * N-SBX-001（B1）· Xposed API 源码桩的二进制形态钉死。
 *
 * 桩不进 APK，运行时换成 LSPatch / LSPosed 提供的真实类 —— 所以本测试不验证
 * 行为，只验证「链接形态」：模块代码编译出来的字段访问 / 静态调用，必须能
 * 在真实类上按同样的名称 + 描述符解析成功，否则目标进程内会抛
 * NoSuchFieldError / NoSuchMethodError。任何让桩偏离真实 API 的改动都会在此红灯。
 */
class XposedApiStubTest {

    @Test
    fun `load package 回调继承 IXposedMod 且方法为 void`() {
        assertTrue(IXposedMod::class.java.isAssignableFrom(IXposedHookLoadPackage::class.java))
        val method = IXposedHookLoadPackage::class.java.getDeclaredMethod(
            "handleLoadPackage",
            XC_LoadPackage.LoadPackageParam::class.java,
        )
        assertEquals(Void.TYPE, method.returnType)
    }

    @Test
    fun `LoadPackageParam 三个字段是 public 实例字段`() {
        val clazz = XC_LoadPackage.LoadPackageParam::class.java
        val packageName = clazz.getField("packageName")
        assertEquals(String::class.java, packageName.type)
        assertFalse((packageName.modifiers and Modifier.STATIC) != 0)
        assertEquals(String::class.java, clazz.getField("processName").type)
        assertEquals(ClassLoader::class.java, clazz.getField("classLoader").type)
    }

    @Test
    fun `MethodHookParam 的 thisObject 与 args 是 public 实例字段`() {
        val clazz = XC_MethodHook.MethodHookParam::class.java
        assertEquals(Any::class.java, clazz.getField("thisObject").type)
        assertEquals(Array<Any?>::class.java, clazz.getField("args").type)
    }

    @Test
    fun `XposedBridge 两个方法为 public static 且描述符与真实 API 一致`() {
        val hookAll = XposedBridge::class.java.getDeclaredMethod(
            "hookAllMethods",
            Class::class.java,
            String::class.java,
            XC_MethodHook::class.java,
        )
        assertTrue(Modifier.isStatic(hookAll.modifiers))
        assertTrue(Modifier.isPublic(hookAll.modifiers))
        assertEquals(java.util.Set::class.java, hookAll.returnType)

        val log = XposedBridge::class.java.getDeclaredMethod("log", String::class.java)
        assertTrue(Modifier.isStatic(log.modifiers))
        assertEquals(Void.TYPE, log.returnType)
    }

    @Test
    fun `桩方法一旦被调用立即抛异常（本 APK 进程绝不持有真实 Xposed 类）`() {
        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: XC_MethodHook.MethodHookParam) = Unit
        }
        try {
            XposedBridge.hookAllMethods(Any::class.java, "toString", hook)
            fail("桩 hookAllMethods 必须抛异常")
        } catch (expected: RuntimeException) {
            assertEquals("Xposed API stub", expected.message)
        }
        try {
            XposedBridge.log("probe")
            fail("桩 log 必须抛异常")
        } catch (expected: RuntimeException) {
            assertEquals("Xposed API stub", expected.message)
        }
    }
}
