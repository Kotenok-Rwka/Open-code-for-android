package com.pocketcode

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Периодическая отправка снимка истории+файлов на ПК. */
class PcSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val cfg = runCatching { Json.decodeFromString<SyncConfig>(SettingsStore(applicationContext).rawGet("syncConfig") ?: "{}") }
            .getOrDefault(SyncConfig())
        if (!SyncEngine.shouldRunPeriodic(cfg) || cfg.serverUrl.isBlank()) return@withContext Result.success()
        val store = SettingsStore(applicationContext)
        if (cfg.wifiOnly && !SyncEngine.isWifiConnected(applicationContext)) {
            store.rawPut("syncStatus", "Ожидание Wi-Fi")
            return@withContext Result.success()
        }
        val seq = SyncEngine.nextSeq(store)
        val controller = (applicationContext as PocketCodeApp).controller
        val project = store.loadProject()
        val root = controller.projectFolder(project)
        val msgs = if (cfg.onlyFiles) kotlinx.serialization.json.JsonArray(emptyList()) else controller.syncMessages()
        val body = SyncEngine.fullPacket(seq, android.os.Build.MODEL, project, msgs, root, cfg.includeFiles && !cfg.onlyChats)
        val ok = SyncEngine.send(SyncEngine.endpoint(cfg), body, cfg.token, cfg.password).isSuccess
        store.rawPut("syncLast", System.currentTimeMillis().toString())
        store.rawPut("syncStatus", if (ok) "OK" else "Нет связи с ПК")
        if (ok) Result.success() else Result.retry()
    }

    companion object {
        fun schedule(ctx: Context, cfg: SyncConfig) {
            val wm = WorkManager.getInstance(ctx)
            if (!SyncEngine.shouldRunPeriodic(cfg)) { wm.cancelUniqueWork("pocketcode-sync"); return }
            val req = PeriodicWorkRequestBuilder<PcSyncWorker>(cfg.intervalMin.coerceIn(15, 720).toLong(), TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork("pocketcode-sync", ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

