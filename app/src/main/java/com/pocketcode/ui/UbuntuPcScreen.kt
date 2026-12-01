package com.pocketcode.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «Ubuntu как компьютер»: Ubuntu на телефоне с каталогом программ, которые ставятся одной кнопкой (apt),
 * готовыми командами и выходом в терминал. Показывает вывод установки прямо здесь.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UbuntuPcScreen(vm: ChatController, onBack: () -> Unit, onOpenLinux: () -> Unit, onOpenTerminal: () -> Unit) {
    val ready = UbuntuApps.ready(vm.linuxInstalled, vm.installedRootFs)
    Scaffold(topBar = {
        AppTopBar(
            title = { Text("Ubuntu как компьютер", maxLines = 1) },
            navigationIcon = { IconButton(onClick = onBack) { androidx.compose.material3.Icon(backIcon(), contentDescription = "Назад") } },
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!ready) {
                Text("Здесь Ubuntu работает почти как на компьютере: ставишь программы командой apt, запускаешь их в терминале, работаешь с файлами проекта.", style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (vm.linuxInstalled) "Сейчас на телефоне установлен не Ubuntu, а другой Linux. Выбери Ubuntu и переустанови в разделе «Среда Linux»."
                    else "Сначала нужно установить Linux: в разделе «Среда Linux» выбери Ubuntu и нажми «Установить Linux». Образ скачивается один раз (понадобится интернет и место на телефоне).",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Ubuntu тяжелее встроенного Alpine: занимает больше места и работает медленнее на слабых телефонах.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                Button(onClick = onOpenLinux, modifier = Modifier.fillMaxWidth()) { Text("Открыть «Среда Linux»") }
                return@Column
            }
            Text("Ubuntu 22.04 установлена. Ставь нужные программы кнопкой, всё остальное делай в терминале как на компьютере.", style = MaterialTheme.typography.bodyMedium)
            if (!vm.linuxEnabled) {
                Text("Сейчас команды идут не в Linux, а в простую оболочку Android. Включи Linux, иначе установка пойдёт не туда.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { vm.chooseLinuxShell(true) }, modifier = Modifier.fillMaxWidth()) { Text("Включить bash в Linux") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenTerminal) { Text("Открыть терминал") }
                OutlinedButton(onClick = { vm.termRun("lsb_release -a 2>/dev/null; uname -m; df -h /root | tail -n 1; free -m | head -n 2", 60) }, enabled = !vm.termBusy) { Text("О системе") }
            }

            val last = vm.term.lastOrNull()
            if (last != null) {
                Text("$ ${last.cmd.take(80)}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        if (last.out.isEmpty()) (if (last.done) "(нет вывода)" else "выполняется…") else last.out.takeLast(3000) + (if (last.done) "" else "\n▍"),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp, softWrap = false,
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    )
                }
                if (vm.termBusy) TextButton(onClick = { vm.termStop() }) { Text("Остановить") }
            }

            for (cat in UbuntuApps.CATEGORIES) {
                Text(cat, style = MaterialTheme.typography.titleSmall)
                for (app in UbuntuApps.byCategory(cat)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(app.title, style = MaterialTheme.typography.bodyLarge)
                                Text(app.about, style = MaterialTheme.typography.bodySmall)
                                Text("Загрузка: ${app.size.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                            OutlinedButton(onClick = { vm.termRun(UbuntuApps.installCommand(app), 1800) }, enabled = !vm.termBusy && vm.linuxEnabled) { Text("Поставить") }
                        }
                    }
                }
            }

            Text("Команды как на компьютере", style = MaterialTheme.typography.titleSmall)
            for ((c, what) in UbuntuApps.CHEATS) {
                Column {
                    Text(c, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Text(what, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("Окон и значков, как на рабочем столе, здесь нет: это терминальный Ubuntu. Программы с окнами (браузер, редакторы с интерфейсом) потребуют виртуальный экран и VNC-клиент, это тяжело для телефона и пока не поддерживается.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
