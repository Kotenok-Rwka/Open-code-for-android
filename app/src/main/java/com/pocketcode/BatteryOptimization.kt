package com.pocketcode

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Экономия батареи сильнее foreground-службы: в Doze Android режет сеть и процессор
 * даже с wakelock, и долгая задача обрывается. Один раз спрашиваем и сразу открываем
 * нужный системный экран для PocketCode.
 */
object BatteryOptimization {
    /** true — система вправе «усыплять» приложение (исключения из оптимизации нет). */
    fun isRestricted(ctx: Context): Boolean = runCatching {
        val pm = ctx.getSystemService(PowerManager::class.java) ?: return@runCatching false
        !pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)

    /**
     * Системный запрос «разрешить работу в фоне» сразу для PocketCode.
     * Если прошивка такого диалога не знает — открываем список приложений,
     * где PocketCode выбирается вручную.
     */
    fun requestExemption(ctx: Context) {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + ctx.packageName),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(direct) }.isFailure) {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
