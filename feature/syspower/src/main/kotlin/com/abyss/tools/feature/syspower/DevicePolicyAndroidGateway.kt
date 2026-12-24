package com.abyss.tools.feature.syspower

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * [DevicePolicyGateway] 的 Android 实现（FR-001：只调官方
 * DevicePolicyManager 公开 API；无隐藏 API、无反射）。
 *
 * 构造注入 receiver ComponentName —— app 壳用
 * `ComponentName(context, AbyssDeviceAdminReceiver::class.java)` 装配，
 * feature 模块不反向依赖 :app（手动 DI 同构 ShellGateway）。
 *
 * 诚实纪律：任何 SecurityException / 系统拒绝都转成人话 [PolicyOutcome]，
 * 绝不吞错成「成功」；未激活时动作一律先拒绝（FR-003 不假装生效）。
 */
class AndroidDevicePolicyGateway(
    context: Context,
    private val adminComponent: ComponentName,
    private val activateExplanation: String = DeviceAdminCatalog.ACTIVATION_IMPACT,
) : DevicePolicyGateway {

    private val appContext: Context = context.applicationContext

    private val dpm: DevicePolicyManager?
        get() = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    override fun identity(): DeviceAdminIdentity {
        val manager = dpm ?: return DeviceAdminIdentity.UNKNOWN
        val active = runCatching { manager.isAdminActive(adminComponent) }.getOrDefault(false)
        val owner = runCatching { manager.isDeviceOwnerApp(appContext.packageName) }.getOrDefault(false)
        return DeviceAdminIdentity(adminActive = active, deviceOwner = owner)
    }

    override fun requestActivation(): Boolean = runCatching {
        appContext.startActivity(
            Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, activateExplanation)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        true
    }.getOrDefault(false)

    /**
     * N-DO-002（issue #301）：系统「设备管理员」列表页直达 —— 应用内停用
     * 不生效（所有者被 DPMS 静默忽略 / 广播回执未落 / OEM 差异）时的手动
     * 兜底。直达组件（AOSP Settings 的 DeviceAdminSettings activity-alias，
     * exported=true）在，无定名 action —— 直跳失败退「安全」设置页（设备
     * 管理员入口所在父页），两者皆失败才报「不可达」。
     */
    override fun openSystemAdminSettings(): Boolean {
        val explicit = Intent()
            .setComponent(
                ComponentName("com.android.settings", "com.android.settings.DeviceAdminSettings"),
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { appContext.startActivity(explicit); true }.getOrDefault(false)) {
            return true
        }
        return runCatching {
            appContext.startActivity(
                Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }

    // @Suppress：clearDeviceOwnerApp 官方 @Deprecated（N-DO-002 §7 已如实
    // 披露 best-effort 语义），但对设备所有者自清是唯一程序化通道。
    @Suppress("DEPRECATION")
    override fun apply(op: DevicePolicyOp): PolicyOutcome {
        val manager = dpm ?: return PolicyOutcome.fail("设备策略服务不可用")
        // FR-003：未激活时所有动作就地拒绝（含 DO 系——DO 必然首先是活跃管理员）。
        if (!runCatching { manager.isAdminActive(adminComponent) }.getOrDefault(false)) {
            return PolicyOutcome.fail("设备管理员未激活")
        }
        return runCatching {
            when (op) {
                DevicePolicyOp.LockNow -> manager.lockNow()

                is DevicePolicyOp.SetCameraDisabled ->
                    manager.setCameraDisabled(adminComponent, op.disabled)

                is DevicePolicyOp.SetScreenCaptureDisabled ->
                    manager.setScreenCaptureDisabled(adminComponent, op.disabled)

                is DevicePolicyOp.SetKeyguardSecureCamera ->
                    manager.setKeyguardDisabledFeatures(
                        adminComponent,
                        if (op.disabled) DevicePolicyManager.KEYGUARD_DISABLE_SECURE_CAMERA else DevicePolicyManager.KEYGUARD_DISABLE_FEATURES_NONE,
                    )

                is DevicePolicyOp.SetMaximumTimeToLock -> {
                    require(op.seconds >= 0) { "时限须非负：${op.seconds}" }
                    manager.setMaximumTimeToLock(adminComponent, op.seconds * 1000L)
                }

                is DevicePolicyOp.SetPasswordMinimumLength -> {
                    require(op.length in 0..16) { "密码长度须在 0..16：${op.length}" }
                    manager.setPasswordMinimumLength(adminComponent, op.length)
                }

                // N-DO-002（issue #301）：停用根因三层治理（读回断言纪律）：
                //  1) 档案所有者（工作资料）：DPMS 对 removeActiveAdmin 静默
                //     no-op，应用内无合法退出（移除工作资料归系统设置）→ 如实拒绝；
                //  2) 设备所有者：同静默 no-op → 先走 clearDeviceOwnerApp（官方
                //     自清通道，best-effort 清策略）再常规停用；
                //  3) 普通管理员：removeActiveAdmin 异步（onDisabled 广播回执
                //     后才落盘）→ 有界读回重验，绝不把「已提交」当「已生效」。
                DevicePolicyOp.RemoveActiveAdmin -> {
                    if (runCatching { manager.isProfileOwnerApp(appContext.packageName) }
                        .getOrDefault(false)
                    ) {
                        // keep-text: 错误：档案所有者系统级禁停的如实拒绝与人话指路（fail-closed）
                        return PolicyOutcome.fail(
                            "本应用是工作资料所有者（Profile Owner），系统禁止应用内停用；请到系统设置移除对应工作资料",
                        )
                    }
                    if (runCatching { manager.isDeviceOwnerApp(appContext.packageName) }
                        .getOrDefault(false)
                    ) {
                        // 官方唯一程序化自清通道（clearDeviceOwnerApp）；调用后
                        // DO 槽位释放，常规停用随即合法生效。
                        manager.clearDeviceOwnerApp(appContext.packageName)
                    }
                    manager.removeActiveAdmin(adminComponent)
                    // 有界读回：等待广播回执落盘（ms 级）；期间 Thread.sleep
                    // 只在本分支 —— apply 由 Screen 侧 Dispatchers.Default 调度。
                    var stillActive = true
                    for (i in 1..DeviceAdminCatalog.REMOVE_READ_BACK_ATTEMPTS) {
                        if (!runCatching { manager.isAdminActive(adminComponent) }
                            .getOrDefault(true)
                        ) {
                            stillActive = false
                            break
                        }
                        if (i != DeviceAdminCatalog.REMOVE_READ_BACK_ATTEMPTS) {
                            Thread.sleep(DeviceAdminCatalog.REMOVE_READ_BACK_INTERVAL_MS)
                        }
                    }
                    return DeviceAdminCatalog.resolveRemoveOutcome(stillActive)
                }

                is DevicePolicyOp.SetStatusBarDisabled -> {
                    if (Build.VERSION.SDK_INT < 34) {
                        return PolicyOutcome.fail("需 Android 14 以上（当前 API ${Build.VERSION.SDK_INT}）")
                    }
                    manager.setStatusBarDisabled(adminComponent, op.disabled)
                }

                DevicePolicyOp.WipeData -> manager.wipeData(0)
            }
            PolicyOutcome.ok(DeviceAdminCatalog.describe(op).title + " 已生效")
        }.getOrElse { e ->
            PolicyOutcome.fail(humanize(e))
        }
    }

    /** 异常 → 人话（SecurityException 常见 = 门槛不足或系统策略拒绝）。 */
    private fun humanize(e: Throwable): String = when (e) {
        is SecurityException -> "系统拒绝：${e.message ?: "权限不足"}"
        is IllegalArgumentException -> e.message ?: "参数非法"
        else -> "${e.javaClass.simpleName}：${e.message ?: "未知错误"}"
    }
}
