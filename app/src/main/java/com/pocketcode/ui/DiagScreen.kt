package com.pocketcode.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.pocketcode.ui.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/** Самопроверка, отчёт об ошибках и расход токенов. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagScreen(vm: ChatController, onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var priceIn by remember { mutableStateOf(vm.settings.priceIn.takeIf { it > 0 }?.toString() ?: "") }
    var priceOut by remember { mutableStateOf(vm.settings.priceOut.takeIf { it > 0 }?.toString() ?: "") }
    var limit by remember { mutableStateOf(vm.settings.dailyTokenLimit.takeIf { it > 0 }?.toString() ?: "") }
    var copied by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val version = vm.usageVersion
    var storage by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    var storageBusy by remember { mutableStateOf(false) }
    val dScope = androidx.compose.runtime.rememberCoroutineScope()
    fun sz(b: Long) = when {
        b >= 1L shl 30 -> "%.2f ГБ".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f МБ".format(b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> "${b shr 10} КБ"
        else -> "$b Б"
    }

    fun k(n: Long) = when {
        n >= 1_000_000 -> "%.2f млн".format(n / 1_000_000.0)
        n >= 1000 -> "${n / 1000} тыс."
        else -> "$n"
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = { Text("Проверка и расход") },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { androidx.compose.material3.Icon(com.pocketcode.ui.backIcon(), contentDescription = "Назад") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Самопроверка", style = MaterialTheme.typography.titleMedium)
            Text(
                "Коротко проверяет ключ и связь с моделью, файлы, shell, Python, git, интернет, Linux и root. " +
                    "Запрос к модели тратит несколько токенов.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = { vm.runSelfCheck() }, enabled = !vm.checking) { Text(if (vm.checking) "Проверяю…" else "Запустить проверку") }
            vm.checks.forEach {
                Text((if (it.ok) "✅ " else "❌ ") + it.name + ": " + it.detail, style = MaterialTheme.typography.bodySmall)
            }

            Text("Отчёт для разработчика", style = MaterialTheme.typography.titleMedium)
            Text(
                "Версия, устройство, настройки (без ключей) и последние ошибки. Скопируй и пришли мне вместо кучи скриншотов.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(vm.buildReport())); copied = true }) { Text(if (copied) "Скопировано" else "Копировать") }
                OutlinedButton(onClick = {
                    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, vm.buildReport()) }
                    context.startActivity(Intent.createChooser(i, "Отчёт"))
                }) { Text("Поделиться") }
                TextButton(onClick = { com.pocketcode.AppLog.clear(); copied = false }) { Text("Очистить журнал") }
            }

            Text("Занимаемое место", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = { storageBusy = true; dScope.launch { storage = vm.storageUsage(); storageBusy = false } },
                enabled = !storageBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (storageBusy) "Считаю…" else "Посчитать, что сколько занимает") }
            storage?.forEach { (name, bytes) -> Text("$name: ${sz(bytes)}", style = MaterialTheme.typography.bodySmall) }
            var cleanMsg by remember { mutableStateOf<String?>(null) }
            var cleanBusy by remember { mutableStateOf(false) }
            OutlinedButton(
                onClick = { cleanBusy = true; cleanMsg = "Чищу…"; dScope.launch { cleanMsg = vm.cleanCaches(); cleanBusy = false; storage = vm.storageUsage() } },
                enabled = !cleanBusy, modifier = Modifier.fillMaxWidth(),
            )             { Text("Очистить кэш (npm, apk, временные файлы)") }
            cleanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            var buildCleanMsg by remember { mutableStateOf<String?>(null) }
            var buildCleanBusy by remember { mutableStateOf(false) }
            OutlinedButton(
                onClick = { buildCleanBusy = true; buildCleanMsg = "Чищу…"; dScope.launch { buildCleanMsg = vm.cleanBuildCaches(); buildCleanBusy = false; storage = vm.storageUsage() } },
                enabled = !buildCleanBusy, modifier = Modifier.fillMaxWidth(),
            ) { Text("Освободить место: кэш сборки, старые логи agy, /tmp") }
            buildCleanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("SDK, проекты и готовые APK (build/outputs) не удаляются. Кэш Gradle и промежуточные файлы сборки — самое тяжёлое после SDK; после чистки первая сборка идёт дольше.", style = MaterialTheme.typography.labelSmall)
            Text("Автоочистка старых чатов и снимков (закреплённые чаты не трогаются):", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                listOf(0 to "выкл", 14 to "14 дн.", 30 to "30 дн.", 60 to "60 дн.").forEach { (days, label) ->
                    androidx.compose.material3.FilterChip(selected = vm.cleanupDays == days, onClick = { vm.setCleanupDaysValue(days) }, label = { Text(label) })
                }
            }
            if (vm.cleanupDays > 0) OutlinedButton(onClick = { dScope.launch { cleanMsg = vm.cleanupOld(vm.cleanupDays); storage = vm.storageUsage() } }, modifier = Modifier.fillMaxWidth()) { Text("Очистить сейчас") }
            OutlinedButton(
                onClick = { com.pocketcode.BatteryOptimization.requestExemption(context) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Не усыплять приложение в фоне (экономия батареи)") }
            Text("Если Android «усыпляет» PocketCode при выключенном экране, задачи обрываются. Откроется системный запрос — разреши работу без ограничений («Не оптимизировать» / «Без ограничений»).", style = MaterialTheme.typography.labelSmall)
            if (storage != null) Text("Linux можно облегчить в «Терминале»: npm cache clean --force, apk cache clean. Беседы OpenCode удаляются на экране «Диалоги OpenCode».", style = MaterialTheme.typography.labelSmall)

            Text("Расход токенов", style = MaterialTheme.typography.titleMedium)
            val today = vm.usageToday()
            val total = vm.usageTotal()
            Text("Сегодня: вход ${k(today[0])}, выход ${k(today[1])}, из них из кэша ${k(today[2])}, запросов ${today[3]}" +
                if (vm.settings.priceIn > 0 || vm.settings.priceOut > 0) ", ≈ \$%.2f".format(vm.costOf(today[0], today[1])) else "",
                style = MaterialTheme.typography.bodyMedium)
            Text("Всего: вход ${k(total[0])}, выход ${k(total[1])}, запросов ${total[3]}" +
                if (vm.settings.priceIn > 0 || vm.settings.priceOut > 0) ", ≈ \$%.2f".format(vm.costOf(total[0], total[1])) else "",
                style = MaterialTheme.typography.bodyMedium)
            Text("По профилям за этот месяц", style = MaterialTheme.typography.titleSmall)
            vm.profiles.forEach { p ->
                val u = vm.usageMonth(p.id)
                Text("• ${p.label}: вход ${k(u[0])}, выход ${k(u[1])}, запросов ${u[3]}" +
                    if (vm.settings.priceIn > 0 || vm.settings.priceOut > 0) ", ≈ \$%.2f".format(vm.costOf(u[0], u[1])) else "",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text("По проектам:", style = MaterialTheme.typography.titleSmall)
            vm.usageByProject().take(6).forEach { Text("• ${it.first}: ${k(it.second)}", style = MaterialTheme.typography.bodySmall) }
            Text(
                "Почему входных токенов так много: на каждом шаге агент заново отправляет всю историю чата, а шагов в задаче десятки. " +
                    "Помогает: короткие чаты (/clear между задачами), меньший размер контекста в настройках, кэширование, подагент task для обзора кода.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(value = priceIn, onValueChange = { priceIn = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Цена входа, \$ за 1 млн токенов") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = priceOut, onValueChange = { priceOut = it.filter { c -> c.isDigit() || c == '.' } },
                label = { Text("Цена выхода, \$ за 1 млн токенов") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = limit, onValueChange = { limit = it.filter(Char::isDigit).take(10) },
                label = { Text("Суточный лимит токенов (пусто — без лимита)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.saveSettings(
                        vm.settings.copy(
                            priceIn = priceIn.toFloatOrNull() ?: 0f,
                            priceOut = priceOut.toFloatOrNull() ?: 0f,
                            dailyTokenLimit = limit.toIntOrNull() ?: 0,
                        ),
                        vm.profiles, vm.activeProfileId,
                    )
                }) { Text("Сохранить") }
                TextButton(onClick = { vm.resetUsage() }) { Text("Сбросить счётчики") }
            }

            val ctxDiag = androidx.compose.ui.platform.LocalContext.current
            val versionLabel = com.pocketcode.VersionUtil.label(com.pocketcode.BuildConfig.VERSION_NAME, com.pocketcode.BuildConfig.VERSION_CODE.toInt())
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), Arrangement.spacedBy(4.dp)) {
                    Text("Версия $versionLabel", style = MaterialTheme.typography.titleSmall)
                    val adb = com.pocketcode.phone.adb.AdbDiagnostics.report(vm.sshProfiles.isNotEmpty(), 1)
                    Text(adb.lines.first(), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Состояние подключений", style = MaterialTheme.typography.titleMedium)
            diagnosticCard("Инструменты Linux", if (vm.linuxInstalled && vm.linuxEnabled) "Включены" to true else "Выкл. — ставятся в среде Linux" to false, "Открыть настройки терминала") {}
            diagnosticCard(
                "Shizuku",
                com.pocketcode.phone.shizuku.ShizukuShell.statusLine(ctxDiag) to com.pocketcode.phone.shizuku.ShizukuShell.hasPermission(),
                "Открыть Shizuku",
            ) { com.pocketcode.phone.shizuku.ShizukuShell.openShizuku(ctxDiag) }
            diagnosticCard("Рабочие области SSH", if (vm.sshProfiles.isEmpty()) "Нет подключений" to false else "${vm.sshProfiles.size} подключений" to true, "Управление подключениями") {}
            diagnosticCard("Подключённые инструменты", if (vm.mcpServers.none { it.enabled }) "Нет включённых MCP-серверов" to false else "${vm.mcpServers.count { it.enabled }} серверов" to true, "Управление инструментами") {}
            diagnosticCard("Уведомления", "Разрешены в Android" to true, "Настройки уведомлений") {}
            diagnosticCard("Живые уведомления", "Статус агента в строке" to true, "Тактильные подсказки") {}

            val ctxSupport = androidx.compose.ui.platform.LocalContext.current
            Text("Поддержка", style = MaterialTheme.typography.titleMedium)
            Text("Что-то не работает или нужна помощь? Скопируй отчёт выше и напиши в группу.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                runCatching { ctxSupport.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/pocket_code_github")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text("Написать в поддержку (Telegram)") }
        }
    }

}

@Composable
private fun diagnosticCard(title: String, status: Pair<String, Boolean>, link: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(4.dp)) {
            Text("$title · ${if (status.second) "Готово" else "необязательно"}", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text((if (status.second) "✓ " else "○ ") + status.first, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onClick) { Text(link) }
        }
    }
}
