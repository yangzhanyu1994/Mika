package com.wangzan101.mika.setup

import com.wangzan101.mika.cap.phone.setup.BootRestoreHandler
import com.wangzan101.mika.task.TriggerRuntime
import android.content.Context
import android.content.Intent
import android.app.AlarmManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** 开机广播的入口:清单里登记的是这个全名;实现在手机能力里。 */
class BootRestoreReceiver : BootRestoreHandler() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_TIME_CHANGED &&
            action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                coroutineScope {
                    // Phone recovery already has its own boot budget; don't serialize alarms behind it.
                    if (action == Intent.ACTION_BOOT_COMPLETED) launch { runCatching { restorePhone(app) } }
                    runCatching {
                        if (action == Intent.ACTION_TIMEZONE_CHANGED) TriggerRuntime.syncTimeZone(app)
                        else TriggerRuntime.rearm(app)
                    }
                    runCatching { com.wangzan101.mika.calls.tasks.ScheduledDial.rearm(app) }
                    runCatching { com.wangzan101.mika.proactive.NoticeBriefRuntime.rearm(app) }
                    if (action == Intent.ACTION_BOOT_COMPLETED) restoreMonitors(app)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun restoreMonitors(context: Context) {
        runCatching { (context as com.wangzan101.mika.MikaApp).mcp.ensureRunning() }
        if (runCatching { com.wangzan101.mika.settings.FeatureFlags.get(context).quitRequested() }.getOrDefault(true)) return
        runCatching {
            val env = com.wangzan101.mika.automation.EnvironmentSceneStore.get(context)
            if (env.load() && env.rules.value.any { it.enabled } &&
                com.wangzan101.mika.automation.EnvironmentSceneMonitor.fineGranted(context) &&
                (android.os.Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                com.wangzan101.mika.automation.EnvironmentSceneMonitor.start(context)
            }
        }
        runCatching {
            val scenes = com.wangzan101.mika.automation.SceneStore.get(context)
            if (scenes.load() && scenes.rules.value.any { it.enabled } &&
                com.wangzan101.mika.automation.BluetoothSceneMonitor.permissionGranted(context)) {
                // OS may refuse background service startup; the scenes screen shows the real status.
                com.wangzan101.mika.automation.BluetoothSceneMonitor.start(context)
            }
        }
    }
}
