package com.pocketcode.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import com.pocketcode.PocketCodeApp

/**
 * Foreground-сервис: пока агент работает, Android не убивает процесс,
 * а wake lock не даёт процессору уснуть при выключенном экране.
 * Сама работа идёт в ChatController, сервис только держит приложение живым.
 */
class AgentService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private val handler = Handler(Looper.getMainLooper())
    /** Момент начала работы агента: от него считаем длительность, а не минуту текущего часа. */
    private var workStartedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Не вызываем startForeground здесь с глушением ошибки: на Android 11 это даёт
        // RemoteServiceException, если уведомление ещё не готово. Фактический вызов — в onStartCommand.
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pocketcode:agent").apply {
            setReferenceCounted(false)
            // Без таймаута: длинная генерация/ffmpeg не должна просыпаться посреди работы.
            // Освобождаем строго в onDestroy, плюс перестраховка-пинг в heartbeat.
            acquire()
        }
        // На совсем слабых прошивках PARTIAL_WAKE_LOCK не хватает: опция держит экран включённым.
        @Suppress("DEPRECATION")
        if (runCatching { com.pocketcode.SettingsStore(this).rawGet("keepScreenOn") }.getOrNull() == "1") {
            wakeLock?.release()
            wakeLock = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ON_AFTER_RELEASE, "pocketcode:screen").apply {
                setReferenceCounted(false); acquire()
            }
        }
        // Не даём Wi-Fi уснуть при выключенном экране (частая причина обрывов связи в долгих задачах)
        runCatching {
            val wm = applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "pocketcode:wifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    /** Периодически обновляем уведомление и подстраховываем wakelock:system не считает сервис «зависшим». */
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!goForegroundSafe()) return
            wakeLock?.let { if (!it.isHeld) it.acquire() }
            handler.removeCallbacks(this)
            handler.postDelayed(this, HEARTBEAT_MS)
        }
    }

    private fun goForegroundSafe(): Boolean = runCatching { goForeground() }.isSuccess

    /** Android требует вызвать startForeground после каждого startForegroundService, даже если сервис тут же остановится. */
    private fun goForeground() {
        val notification = Notifier.working(this, "Агент работает · ${elapsedText(System.currentTimeMillis())}")
        // startForeground — жёсткое требование Android 8+: если он не вызовется,
        // система убивает процесс с RemoteServiceException. Негарантированный вызов здесь недопустим.
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            @Suppress("DEPRECATION")
            startForeground(Notifier.FOREGROUND_ID, notification)
        }
    }

    /** Длительность работы: «45 с» в первую минуту, дальше «52 мин», «1 ч 5 мин». */
    internal fun elapsedText(now: Long): String {
        if (workStartedAt <= 0L) return "только что"
        val sec = ((now - workStartedAt) / 1000).coerceAtLeast(0)
        return when {
            sec < 60 -> "$sec с"
            sec < 3600 -> "${sec / 60} мин"
            else -> "${sec / 3600} ч ${(sec % 3600) / 60} мин"
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Notifier.ACTION_STOP) {
            goForeground()
            (application as PocketCodeApp).tabs.forEach { it.stop() }
            stopSelf()
            return START_NOT_STICKY
        }
        if (workStartedAt <= 0L) workStartedAt = System.currentTimeMillis()
        goForeground()
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, HEARTBEAT_MS)
        // intent == null — сервис подняла система после убийства процесса. Без этого
        // прерванный ход агента остался бы висеть до открытия приложения: подхватываем сразу.
        if (intent == null) runCatching { (application as PocketCodeApp).controller.resumeInterrupted() }
        // STICKY: система восстановит сервис, если убьёт при нехватке памяти.
        return START_STICKY
    }

    override fun onDestroy() {
        workStartedAt = 0L
        handler.removeCallbacks(heartbeat)
        wakeLock?.let { if (it.isHeld) it.release() }
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
        super.onDestroy()
    }

    private companion object {
        const val HEARTBEAT_MS = 45_000L
    }
}
