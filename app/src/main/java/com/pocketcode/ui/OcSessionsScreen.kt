package com.pocketcode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import com.pocketcode.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Беседы, которые ведёт OpenCode внутри Linux: выбрать, продолжить, удалить. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OcSessionsScreen(vm: ChatController, onBack: () -> Unit, onOpened: () -> Unit, settings: Boolean = false) {
    var confirmDelete by remember { mutableStateOf<ChatController.OcSession?>(null) }
    var provider by remember { mutableStateOf("opencode") }
    var key by remember { mutableStateOf("") }
    var keyMsg by remember { mutableStateOf<String?>(null) }
    var accName by remember { mutableStateOf("") }
    var cId by remember { mutableStateOf("custom") }
    var cUrl by remember { mutableStateOf("") }
    var cModel by remember { mutableStateOf("") }
    var cKey by remember { mutableStateOf("") }
    var cMsg by remember { mutableStateOf<String?>(null) }
    var cBusy by remember { mutableStateOf(false) }
    var fb by remember { mutableStateOf(vm.ocFallbackModel) }
    var query by remember { mutableStateOf("") }
    var renameFor by remember { mutableStateOf<ChatController.OcSession?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }
    var ag by remember { mutableStateOf(vm.ocAgent) }
    var variant by remember { mutableStateOf(vm.ocVariant) }
    var mcpName by remember { mutableStateOf("") }
    var mcpKind by remember { mutableStateOf("local") }
    var mcpTarget by remember { mutableStateOf("") }
    var mcpMsg by remember { mutableStateOf<String?>(null) }
    var pluginIn by remember { mutableStateOf("") }
    var pluginMsg by remember { mutableStateOf<String?>(null) }
    var cmdName by remember { mutableStateOf("") }
    var cmdDesc by remember { mutableStateOf("") }
    var cmdTmpl by remember { mutableStateOf("") }
    var cmdMsg by remember { mutableStateOf<String?>(null) }
    var extraText by remember { mutableStateOf(vm.ocExtraJson) }
    var extraMsg by remember { mutableStateOf<String?>(null) }
    val uiScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) { if (!settings) vm.refreshOcSessions(); vm.refreshOcAccounts(); vm.refreshOcCustom(); vm.refreshOc2Version(); vm.refreshOcV2Providers() }
    var exportFor by remember { mutableStateOf<ChatController.OcSession?>(null) }
    val mdLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri -> val s = exportFor; if (uri != null && s != null) vm.exportOcSessionTo(s, uri) }
    Scaffold(topBar = {
        AppTopBar(
            title = { Text(if (settings) "Настройки OpenCode" else "Диалоги OpenCode") },
            navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { androidx.compose.material3.Icon(com.pocketcode.ui.backIcon(), contentDescription = "Назад") } },
            actions = { if (!settings) TextButton(onClick = { vm.refreshOcSessions() }, enabled = !vm.ocSessionsBusy) { Text("Обновить") } },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (settings) {
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("OpenCode 2 (основная версия)", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        AppSwitch(checked = vm.oc2, onCheckedChange = { vm.setOc2Value(it) })
                    }
                    Text(
                        "Если ещё не установлен, нажми «Установить OpenCode 2», ход виден в Терминале. Выключи переключатель, чтобы вернуться на старую версию 1.x: беседы у версий свои.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (vm.oc2Version.isNotBlank()) {
                        Text(
                            "Установлена версия ${vm.oc2Version}" + if (vm.oc2Outdated) ", доступна ${vm.oc2Latest} — нажми «Обновить OpenCode 2»." else " (последняя).",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedButton(onClick = { vm.installOc2() }, enabled = !vm.termBusy) {
                        Text(if (vm.oc2Version.isNotBlank()) "Обновить OpenCode 2" else "Установить OpenCode 2")
                    }
                }
            }
            }
            if (!settings) {
            Text(
                "Это беседы самого OpenCode (хранятся внутри Linux). Выбери беседу, и новые сообщения в режиме OpenCode продолжат её, а переписка покажется в чате.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (vm.ocSessionId != null) Text("Сейчас выбрана: ${vm.ocSessionTitle}", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { vm.newOcSession(); onOpened() }, modifier = Modifier.fillMaxWidth()) { Text("Начать новую беседу") }
            OutlinedButton(onClick = { vm.resetSessionAndChat(true); onOpened() }, enabled = !vm.running, modifier = Modifier.fillMaxWidth()) { Text("Сбросить сессию, оставив последнее сообщение") }
            OutlinedButton(onClick = { vm.resetSessionAndChat(false); onOpened() }, enabled = !vm.running, modifier = Modifier.fillMaxWidth()) { Text("Сбросить сессию и чат полностью (анонимно)") }
            }
            if (settings) {
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Аккаунты OpenCode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Беседы хранятся отдельно от входа, поэтому при смене или выходе из аккаунта они остаются. Чтобы добавить второй аккаунт: выйди, войди другим (поле ключа ниже или ☰ → Терминал → «Войти»), затем сохрани его здесь под именем. В OpenCode 2 вход хранится в его базе, и «Сохранить текущий вход» сам сохраняет его через экспорт.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    val logins = (vm.ocProviders + vm.ocV2Logins).distinct()
                    Text(if (logins.isNotEmpty()) "Вход в OpenCode: ${logins.joinToString()}" else "Вход в OpenCode сейчас не выполнен", style = MaterialTheme.typography.labelMedium)
                    Text(if (vm.ocActiveAccount.isNotEmpty()) "Сохранённый аккаунт: ${vm.ocActiveAccount}" else "Сохранённый аккаунт не выбран", style = MaterialTheme.typography.labelSmall)
                    Text("Бесплатный лимит OpenCode вход не сбрасывает: сервис считает его по аккаунту и сети (IP). Если лимит кончился, помогает смена сети или VPN, другой аккаунт, тариф Go/Zen или ключ другого провайдера.", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("При лимите сам переключиться на другой аккаунт и повторить", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        AppSwitch(checked = vm.ocAutoSwitch, onCheckedChange = { vm.setOcAutoSwitchValue(it) })
                    }
                    vm.ocAccounts.forEach { a ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text((if (a == vm.ocActiveAccount) "● " else "○ ") + a)
                                Text(vm.accStatsText(a), style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { vm.ocAccountSwitch(a) }, enabled = a != vm.ocActiveAccount) { Text("Выбрать") }
                            TextButton(onClick = { vm.ocAccountDelete(a) }) { Text("✕") }
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = accName, onValueChange = { accName = it }, singleLine = true,
                        label = { Text("Название (например, «Основной»)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.ocAccountSave(accName); accName = "" }, enabled = accName.isNotBlank()) { Text("Сохранить текущий вход") }
                        OutlinedButton(onClick = { vm.ocLogout() }) { Text("Выйти") }
                    }
                    vm.ocAccMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Свой провайдер для OpenCode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Как добавить стороннего провайдера (по шагам):\n" +
                            "1. В кабинете сервиса возьми три вещи: адрес API (Base URL, обычно оканчивается на /v1), ключ (API key) и точное имя модели.\n" +
                            "2. Сервис должен быть «OpenAI-совместимым» — так обычно написано в его инструкции. Если есть готовая кнопка ниже — нажми её, адрес подставится сам.\n" +
                            "3. Впиши название (любое, латиницей), адрес, модель и ключ и нажми «Сохранить провайдер».\n" +
                            "4. Нажми «Проверить провайдера» — если пришёл ответ, всё работает. Потом включи режим OpenCode в чате.\n" +
                            "Если у сервиса лимит запросов (например, 1 в минуту) — выбери частоту в Модели → «Частота запросов», она применится ко всем провайдерам сама.\n" +
                            "Осторожно: весь код и ключ уходят этому сервису. Бесплатные и малоизвестные прокси могут читать и хранить твои данные — не отправляй им секреты и закрытые проекты.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Любой OpenAI-совместимый сервис (адрес вида https://хост/v1). Настройка записывается в конфиг OpenCode, и его можно использовать в режиме OpenCode. Запросы и код идут через этот сервис, подключай только тем, кому доверяешь.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    vm.ocCustomProviders.forEach { p ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("✓ $p", Modifier.weight(1f))
                            TextButton(onClick = { vm.ocCustomRemove(p) }) { Text("Убрать") }
                        }
                    }
                    Text("Быстро заполнить:", style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.pocketcode.PROVIDER_TEMPLATES.filter { it.provider == com.pocketcode.Provider.OPENAI }.forEach { t ->
                            androidx.compose.material3.AssistChip(onClick = {
                                cId = t.name.lowercase().replace(Regex("[^a-z0-9]+"), "").ifEmpty { "custom" }; cUrl = t.baseUrl; cModel = t.model
                            }, label = { Text(t.name) })
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(value = cId, onValueChange = { cId = it }, singleLine = true, label = { Text("Название (латиницей)") }, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = cUrl, onValueChange = { cUrl = it }, singleLine = true, label = { Text("Адрес API (Base URL)") }, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = cModel, onValueChange = { cModel = it }, singleLine = true, label = { Text("Модель (как в кабинете сервиса)") }, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(
                        value = cKey, onValueChange = { cKey = it }, singleLine = true, label = { Text("Ключ") }, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                    Text(
                        if (vm.rpmLimit > 0) "Лимит запросов: ${vm.rateText()} — применяется к этому провайдеру автоматически. Менять: Модели → «Частота запросов»." else "Лимит запросов выключен. Если у сервиса есть ограничение (например, 1 запрос в минуту), включи его в Модели → «Частота запросов» — он подхватится сам.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { cMsg = vm.ocCustomSet(cId, cUrl, cModel, cKey); cKey = "" }, enabled = cUrl.isNotBlank() && cModel.isNotBlank()) { Text("Сохранить провайдер") }
                    if (vm.ocCustomProviders.isNotEmpty()) OutlinedButton(
                        onClick = { cBusy = true; cMsg = "Проверяю…"; uiScope.launch { cMsg = vm.ocCustomTest(vm.ocCustomProviders.first()); cBusy = false } },
                        enabled = !cBusy,
                    ) { Text("Проверить провайдера «${vm.ocCustomProviders.first()}»") }
                    cMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    androidx.compose.material3.OutlinedTextField(
                        value = fb, onValueChange = { fb = it; vm.setOcFallbackValue(it) }, singleLine = true,
                        label = { Text("Запасная модель при лимите (провайдер/модель)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    var px by remember { mutableStateOf(vm.netProxy) }
                    androidx.compose.material3.OutlinedTextField(
                        value = px, onValueChange = { px = it; vm.setNetProxyValue(it) }, singleLine = true,
                        label = { Text("HTTP-прокси для OpenCode и терминала (http://хост:порт)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Загрузка бесед. Если список или беседа открываются слишком долго, выбери значение поменьше:", style = MaterialTheme.typography.bodySmall)
                    Text("Сколько бесед в списке:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(20, 50, 100, 200).forEach { v ->
                            androidx.compose.material3.FilterChip(selected = vm.ocListLimit == v, onClick = { vm.setOcListLimitValue(v); vm.refreshOcSessions() }, label = { Text("$v") })
                        }
                    }
                    Text("Сколько последних сообщений показывать при открытии беседы:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 20, 60, 150).forEach { v ->
                            androidx.compose.material3.FilterChip(selected = vm.ocShowLimit == v, onClick = { vm.setOcShowLimitValue(v) }, label = { Text("$v") })
                        }
                    }
                    Text(
                        "Беседы OpenCode бывают огромными, и телефону приходится вытаскивать и разбирать всю беседу целиком. Чем меньше число, тем меньше текста он разбирает и показывает, поэтому открывается быстрее. Сам OpenCode помнит всю беседу независимо от этого числа: лимит влияет только на то, что видно в чате.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text("Повтор после 429 (слишком частые запросы) через:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 5, 15, 30).forEach { m ->
                            androidx.compose.material3.FilterChip(selected = vm.ocRateRetryMin == m, onClick = { vm.setOcRateRetryValue(m) }, label = { Text("$m мин") })
                        }
                    }
                    Text("Бюджет запросов OpenCode в день (приложение остановит и предупредит заранее):", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "выкл", 20 to "20", 50 to "50", 100 to "100").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocDailyBudget == v, onClick = { vm.setOcDailyBudgetValue(v) }, label = { Text(l) })
                        }
                    }
                    Text("Доступ OpenCode вне папки проекта (/proc, /etc и т.п.):", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("deny" to "Запретить", "ask" to "Спрашивать", "allow" to "Разрешить всё").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocExtMode == v, onClick = { vm.setOcExtModeValue(v) }, label = { Text(l) })
                        }
                    }
                    Text(
                        when (vm.ocExtMode) {
                            "ask" -> "OpenCode не может сам спросить в этом режиме, поэтому приложение покажет окно: что именно он хотел, с кнопкой «скопировать», чтобы ты мог спросить у нейросети. Времени на ответ сколько угодно."
                            "allow" -> "Любые обращения вне проекта разрешены без вопросов. Linux в приложении изолирован: Android и чужие приложения ему не видны."
                            else -> "Всё вне папки проекта отклоняется (кроме /tmp)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Каждый новый запрос начинает новую беседу (без длинной истории, меньше риск лимитов)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        AppSwitch(checked = vm.ocFreshEach, onCheckedChange = { vm.setOcFreshEachValue(it) })
                    }
                    Text("Автосжатие беседы при контексте больше:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "выкл", 80_000 to "80к", 120_000 to "120к", 200_000 to "200к").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocAutoCompact == v, onClick = { vm.setOcAutoCompactValue(v) }, label = { Text(l) })
                        }
                    }
                    Text(
                        "Это сжатие силами PocketCode: оно просит у модели сводку и начинает новую сессию. А ниже — встроенное сжатие самого OpenCode 2, оно работает отдельно.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Встроенное автосжатие OpenCode 2 (compaction.auto)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        AppSwitch(checked = vm.ocCompactAuto, onCheckedChange = { vm.setOcCompactAutoValue(it) })
                    }
                    Text(
                        "Включено — OpenCode сам заменяет старую часть беседы сводкой у предела окна модели. Выключено — compaction.auto=false: сам он беседу не сжимает, но «/compact» и кнопка «Сжать беседу» работают. Если поле buffer ниже пустое, auto и buffer из доп. JSON сохраняются; выключенный переключатель всё равно пишет auto=false.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    if (vm.ocCompactAuto) {
                        androidx.compose.material3.OutlinedTextField(
                            value = vm.ocCompactBuffer,
                            onValueChange = { vm.setOcCompactBufferValue(it) },
                            singleLine = true,
                            label = { Text("Запас места (buffer), % окна модели") },
                            placeholder = { Text("пусто — из JSON или по умолчанию (15%)") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Тут наоборот по сравнению с Antigravity: это не точка сжатия, а свободное место в конце окна. Например, 20 — оставить 20% свободными, и OpenCode начнёт сжатие при заполнении на 80%. Пусто — auto и buffer из «Доп. настройки OpenCode (JSON)» сохраняются; если их там нет — запас OpenCode по умолчанию: 15%, но не меньше 16 тыс. токенов. Проценты работают в OpenCode 2.2.5 и новее.",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Работать до конца (перебор моделей)", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        AppSwitch(checked = vm.ocTryAll, onCheckedChange = { vm.setOcTryAllValue(it) })
                    }
                    Text(
                        "Включено: дал задачу — приложение работает, пока не нажмёшь «Стоп». Если модель ответила ошибкой (лимит, 429, вход, сеть), оно само переключается на следующую модель и повторяет задачу. Если модель написала «готово», оно всё равно продолжает: просит проверить и доделать. Остановится, когда ошибка будет у всех моделей, когда модель задаст вопрос карточкой, когда начнёт повторять один и тот же ответ (см. ниже) или когда сработает страховка от бесконечного цикла.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Страховка от бесконечного цикла: остановиться и спросить тебя, если столько автопродолжений подряд прошло без изменений в файлах:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2 to "2", 3 to "3", 5 to "5", 0 to "выкл").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocTryMaxIdle == v, onClick = { vm.setOcTryMaxIdleValue(v) }, label = { Text(l) })
                        }
                    }
                    Text("Максимум автопродолжений подряд за одну задачу:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10 to "10", 20 to "20", 50 to "50", 0 to "выкл").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocTryMaxTotal == v, onClick = { vm.setOcTryMaxTotalValue(v) }, label = { Text(l) })
                        }
                    }
                    Text(
                        "Приложение сравнивает файлы проекта до и после каждого автопродолжения. Если модель несколько раз подряд отвечает «готово», а файлы не меняются, оно остановится и спросит, продолжать ли: так оно не зациклится и не потратит лимит впустую. Если файлы меняются, работа идёт дальше. Значение «выкл» отключает соответственную проверку.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text("Остановиться, если модель повторила один и тот же ответ подряд (без разметки, регистра и пробелов):", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2 to "2", 3 to "3", 4 to "4", 5 to "5", 0 to "выкл").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocRepeatStop == v, onClick = { vm.setOcRepeatStopValue(v) }, label = { Text(l) })
                        }
                    }
                    Text(
                        "Если модель несколько раз подряд пишет одно и то же (например, «задача завершена»), режим «До конца» остановится и не будет слать продолжения впустую. «выкл» отключает эту проверку.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = vm.ocKeepPrompt, onValueChange = { vm.setOcKeepPromptValue(it) }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                        label = { Text("Текст продолжения в режиме «До конца»") },
                        placeholder = { Text(OpenCode2.KEEP_GOING_DEFAULT, style = MaterialTheme.typography.labelSmall) },
                    )
                    Text(
                        "Этот текст PocketCode отправляет модели, когда она закончила ответ, а режим «До конца» включён. Пусто — стандартный текст про проверку и доделку.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = vm.ocLoopStopText, onValueChange = { vm.setOcLoopStopTextValue(it) }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                        label = { Text("Текст при остановке из-за повторов") },
                        placeholder = { Text("🛑 Режим «До конца» остановлен: модель повторила один и тот же ответ {n} раз(а) подряд — похоже на зацикливание. Напиши, что делать дальше…", style = MaterialTheme.typography.labelSmall) },
                    )
                    Text(
                        "Это сообщение появится в чате, когда сработает любая страховка от зацикливания. {n} заменяется на число повторов или продолжений. Пусто — стандартный текст. Менять эти поля лучше при выключенном агенте.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Оркестратор (OpenCode 2)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Дорогая модель строит план, дешёвая выполняет. Эти модели записываются в opencode.json как агенты planner и executor: planner только читает и планирует, executor меняет файлы. Чтобы запрос шёл через них, выбери агента planner или executor (ниже или в поле «Свой агент»): тогда модель берётся из этих полей, а не из основной модели чата. Формат: провайдер/модель (например, opencode/nemotron-3.5-lightning-free). Пустое поле — агент не добавляется. Свои агенты с теми же именами в «Доп. настройки JSON» заменяются.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Сейчас выбрано: планировщик — ${vm.ocOrchPlanner.ifBlank { "не выбран" }}, исполнитель — ${vm.ocOrchExecutor.ifBlank { "не выбран" }}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = vm.ocOrchPlanner, onValueChange = { vm.setOcOrchPlannerValue(it) }, singleLine = true,
                        label = { Text("Планировщик (агент planner)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = vm.ocOrchExecutor, onValueChange = { vm.setOcOrchExecutorValue(it) }, singleLine = true,
                        label = { Text("Исполнитель (агент executor)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Модели попадут в конфиг OpenCode при следующем запросе.", style = MaterialTheme.typography.labelSmall)
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Агент и вариант модели (OpenCode 2)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Агент решает, что модели можно делать: build правит код и запускает команды, plan только читает и планирует, planner и executor берут модель из оркестратора выше. Свой агент добавь в «Доп. настройки JSON» (agents) и впиши его имя сюда. Вариант модели добавляется к ней как провайдер/модель#вариант (например, deep) и не действует для агентов planner и executor. OpenCode 2 принимает только варианты из каталога модели; если вариант неизвестен, он вернёт ошибку «Variant unavailable». Свои варианты задаются в «Доп. настройки JSON» в variants у модели. Выбор действует на следующие запросы в чате.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Агент:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("" to "По умолчанию", "build" to "build", "plan" to "plan", "planner" to "planner", "executor" to "executor").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = vm.ocAgent == v, onClick = { vm.setOcAgentValue(v); ag = v }, label = { Text(l) })
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = ag, onValueChange = { ag = it; vm.setOcAgentValue(it) }, singleLine = true,
                        label = { Text("Свой агент (имя из настроек, необязательно)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = variant, onValueChange = { variant = it; vm.setOcVariantValue(it) }, singleLine = true,
                        label = { Text("Вариант модели (например, high; пусто — без варианта)") }, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MCP-серверы (OpenCode 2)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "MCP-сервер даёт OpenCode новые инструменты. Локальный запускается командой (например, npx -y пакет), удалённый работает по адресу https://… . Команда пишется как в терминале, кавычки сохраняют пробелы. Сервер подключается при следующем запросе; если команда падает, инструменты сервера не появятся — проверь команду в Терминале.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    vm.ocMcpList.forEach { m ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("✓ ${m.name} — " + (if (m.kind == "remote") "удалённый, " else "локальный, ") + m.target, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            TextButton(onClick = { vm.ocMcpRemove(m.name) }) { Text("Убрать") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("local" to "Локальный (команда)", "remote" to "Удалённый (адрес)").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = mcpKind == v, onClick = { mcpKind = v }, label = { Text(l) })
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = mcpName, onValueChange = { mcpName = it }, singleLine = true,
                        label = { Text("Имя сервера (латиницей, например context7)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = mcpTarget, onValueChange = { mcpTarget = it }, singleLine = true,
                        label = { Text(if (mcpKind == "remote") "Адрес сервера (https://…)" else "Команда запуска (например, npx -y пакет)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = {
                        val r = vm.ocMcpAdd(mcpName, mcpKind, mcpTarget)
                        mcpMsg = r
                        if (r.startsWith("MCP-сервер")) { mcpName = ""; mcpTarget = "" }
                    }, enabled = mcpName.isNotBlank() && mcpTarget.isNotBlank()) { Text("Сохранить MCP-сервер") }
                    mcpMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Плагины (OpenCode 2)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Плагин — пакет npm или путь к папке плагина, который OpenCode подключает при запуске (plugins в конфиге). Файл вместо папки OpenCode пропускает. Не подключай незнакомые плагины: они видят код и ключи проекта.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    vm.ocPlugins.forEach { p ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("✓ $p", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { vm.ocPluginRemove(p) }) { Text("Убрать") }
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = pluginIn, onValueChange = { pluginIn = it }, singleLine = true,
                        label = { Text("Имя плагина или путь к папке (например, opencode-acme-plugin)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = { pluginMsg = vm.ocPluginAdd(pluginIn); if (pluginMsg?.startsWith("Плагин") == true) pluginIn = "" }, enabled = pluginIn.isNotBlank()) { Text("Добавить плагин") }
                    pluginMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Свои команды (OpenCode 2)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Своя слэш-команда OpenCode: имя (латиницей), короткое описание и текст, который получит модель. Например, имя review и текст «Проверь изменения в проекте и найди ошибки». Вызов из чата: /review и через пробел аргументы. В шаблоне работают \$ARGUMENTS (все аргументы) и \$1, \$2… (по словам); если их нет, аргументы добавятся в конец. Сам opencode run команды не разворачивает, поэтому PocketCode подставляет шаблон сам.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    vm.ocCommands.forEach { c ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("✓ /${c.name}" + (if (c.description.isNotBlank()) " — ${c.description}" else ""), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            TextButton(onClick = { vm.ocCommandRemove(c.name) }) { Text("Убрать") }
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(value = cmdName, onValueChange = { cmdName = it }, singleLine = true, label = { Text("Имя команды (например, review)") }, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = cmdDesc, onValueChange = { cmdDesc = it }, singleLine = true, label = { Text("Описание (необязательно)") }, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(value = cmdTmpl, onValueChange = { cmdTmpl = it }, label = { Text("Текст команды для модели") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        val r = vm.ocCommandAdd(cmdName, cmdDesc, cmdTmpl)
                        cmdMsg = r
                        if (r.startsWith("Команда")) { cmdName = ""; cmdDesc = ""; cmdTmpl = "" }
                    }, enabled = cmdName.isNotBlank() && cmdTmpl.isNotBlank()) { Text("Сохранить команду") }
                    cmdMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Доп. настройки OpenCode (JSON)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Любые другие настройки OpenCode 2 из его документации: agents, skills, attachments, watcher, shell и так далее. В compaction тут можно задать keep, background, а также auto и buffer — они сохраняются, пока поле buffer выше пустое; заполненное поле buffer и выключенный переключатель важнее JSON. Это объект JSON, например {\"skills\":[\"./team-skills\"]}. Права, поиск и правила PocketCode остаются за приложением: их эти настройки не меняют.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = extraText, onValueChange = { extraText = it }, label = { Text("Настройки в виде { … }") },
                        modifier = Modifier.fillMaxWidth(), minLines = 3,
                    )
                    Button(onClick = { extraMsg = vm.ocExtraSave(extraText) }) { Text("Сохранить настройки") }
                    extraMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Статистика OpenCode", style = MaterialTheme.typography.titleSmall)
                    Text("Расход токенов и стоимость по моделям внутри OpenCode (команда opencode stats).", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { vm.loadOcStats() }, enabled = !vm.ocOpenCodeStatsBusy) { Text(if (vm.ocOpenCodeStatsBusy) "Считаю…" else "Показать статистику OpenCode") }
                    if (vm.ocOpenCodeStats.isNotBlank()) Text(vm.ocOpenCodeStats, style = MaterialTheme.typography.labelSmall)
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ключ OpenCode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Ключ с opencode.ai (Zen или Go) или любого провайдера записывается в настройки PocketCode. В OpenCode 2 он сразу добавляется в его вход (базу), поэтому работает, даже если там уже есть другой вход. После этого модели этого провайдера работают в режиме OpenCode. Ключи не показываются.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    val allProviders = (vm.ocProviders + vm.ocV2Providers).distinct()
                    if (allProviders.isNotEmpty()) {
                        allProviders.forEach { p ->
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("✓ $p", Modifier.weight(1f))
                                TextButton(onClick = { vm.ocAuthRemove(p) }) { Text("Убрать") }
                            }
                        }
                    } else Text("Подключённых ключей нет.", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("opencode" to "Zen", "opencode-go" to "Go (подписка)").forEach { (v, l) ->
                            androidx.compose.material3.FilterChip(selected = provider == v, onClick = { provider = v }, label = { Text(l) })
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = provider, onValueChange = { provider = it }, singleLine = true,
                        label = { Text("Провайдер (opencode, deepseek, openai…)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = key, onValueChange = { key = it }, singleLine = true,
                        label = { Text("Ключ") }, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                    Button(onClick = { keyMsg = null; vm.ocAuthSet(provider, key); key = "" }, enabled = key.isNotBlank()) { Text("Сохранить ключ") }
                    (keyMsg ?: vm.ocAuthMsg)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Поиск в интернете (websearch)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Встроенный поиск OpenCode платный (0,01 \$ за запрос) и при нулевом балансе отвечает ошибкой 402. PocketCode переключает поиск на выбранного провайдера: TinyFish и Exa работают без ключа. По умолчанию выбран TinyFish: бесплатный Exa на мобильной сети, IPv6 и через прокси отвечает HTTP 403. Ключ провайдера (tinyfish, exa, tavily, parallel, firecrawl) можно сохранить в «Ключ OpenCode» выше.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OpenCode2.SEARCH_PROVIDERS.forEach { id ->
                            androidx.compose.material3.FilterChip(selected = vm.ocSearch == id, onClick = { vm.setOcSearchValue(id) }, label = { Text(id) })
                        }
                    }
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Карточки действий (экспериментально)", style = MaterialTheme.typography.titleSmall)
                            Text("Правки и команды OpenCode показываются карточками, как у обычного агента. Формат его вывода в документации не описан, если что-то выглядит странно, выключи.", style = MaterialTheme.typography.bodySmall)
                        }
                        AppSwitch(checked = vm.ocCards, onCheckedChange = { vm.setOcCardsValue(it) })
                    }
                    Text("Статистика запросов", style = MaterialTheme.typography.titleSmall)
                    Text(vm.ocStatsText(), style = MaterialTheme.typography.bodySmall)
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Когда лучше работать", style = MaterialTheme.typography.titleSmall)
                    Text(vm.ocBestHoursText(), style = MaterialTheme.typography.bodySmall)
                    Text("Считается по твоим запросам к OpenCode: какая доля прошла без лимита и ошибок сервера в разное время суток. Сетевые сбои не учитываются. Чем больше запросов, тем точнее.", style = MaterialTheme.typography.labelSmall)
                }
            }
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Журнал запросов", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Скрыть" else "Показать") }
                        if (showLog) TextButton(onClick = { vm.ocLogClear() }) { Text("Очистить") }
                    }
                    if (showLog) {
                        val lines = vm.ocLogLines().take(40)
                        if (lines.isEmpty()) Text("Пока пусто.", style = MaterialTheme.typography.bodySmall)
                        lines.forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
            }
            if (!settings) {
            androidx.compose.material3.OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Поиск по беседам (название и последнее сообщение)") }, modifier = Modifier.fillMaxWidth(),
            )
            vm.ocSessionsMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
          } }
          if (!settings) run {
                val q = query.trim()
                val shown = vm.ocSessions
                    .filter { q.isEmpty() || vm.ocTitleOf(it).contains(q, true) || (vm.ocPreviews[it.id] ?: "").contains(q, true) }
                    .sortedByDescending { it.id in vm.ocPins }
                items(shown) { s ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text((if (s.id in vm.ocPins) "📌 " else "") + vm.ocTitleOf(s), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            Text(s.updated.ifEmpty { s.id }, style = MaterialTheme.typography.labelSmall)
                            val preview = vm.ocPreviews[s.id]
                            if (preview != null) {
                                Text("…$preview", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            } else {
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text("Последнее сообщение не загружено", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { vm.loadOcPreview(s.id) }) { Text("Показать") }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { vm.useOcSession(s); onOpened() }, enabled = !vm.running && !vm.ocSessionsBusy) {
                                    Text(if (vm.ocSessionId == s.id) "Выбрана" else "Открыть")
                                }
                                TextButton(onClick = { vm.toggleOcPin(s.id) }) { Text(if (s.id in vm.ocPins) "Открепить" else "📌") }
                                TextButton(onClick = { renameFor = s; renameText = vm.ocTitleOf(s) }) { Text("✎") }
                                TextButton(onClick = { exportFor = s; mdLauncher.launch("opencode-" + s.id.takeLast(8) + ".md") }, enabled = !vm.ocSessionsBusy) { Text("В Markdown") }
                                TextButton(onClick = { confirmDelete = s }, enabled = !vm.ocSessionsBusy) { Text("Удалить") }
                            }
                        }
                    }
                }
            }
        }
    }
    renameFor?.let { s ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("Название беседы") },
            text = { androidx.compose.material3.OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, label = { Text("Пусто — вернуть исходное") }) },
            confirmButton = { TextButton(onClick = { vm.renameOc(s.id, renameText); renameFor = null }) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text("Отмена") } },
        )
    }
    confirmDelete?.let { s ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Удалить беседу?") },
            text = { Text("«${s.title}» будет удалена из OpenCode без возможности восстановления.") },
            confirmButton = { TextButton(onClick = { vm.deleteOcSession(s.id); confirmDelete = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Отмена") } },
        )
    }
}
