package com.wangzan101.mika.cap.phone.setup

import android.content.BroadcastReceiver
import android.content.Context
import com.wangzan101.mika.cap.phone.PhoneServices

/**
 * 开机广播。只有用户打开了「重启后自动恢复」、并且 Mika 还拿着修改系统设置的授权时才动手,
 * 其余情况什么都不做(判断在 [BuiltinShellRecovery.restoreAfterBoot])。
 */
abstract class BootRestoreHandler : BroadcastReceiver() {
    protected suspend fun restorePhone(context: Context) {
        PhoneServices.of(context).recovery.restoreAfterBoot()
    }
}
