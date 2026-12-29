package com.pocketcode.video.toon

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pocketcode.ui.AppTopBar
import com.pocketcode.ui.Text
import com.pocketcode.ui.backIcon
import com.pocketcode.video.SoftCard
import com.pocketcode.video.VideoGenerator
import kotlinx.coroutines.launch

/** Режим «Мультики»: пишете сценарий, приложение рисует героев, озвучивает и собирает вертикальный ролик. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToonScreen(
    v: ToonMaker,
    share: suspend (String) -> Uri,
    toGallery: suspend (String) -> String,
    onBack: () -> Unit,
    gen: VideoGenerator? = null,
    embedded: Boolean = false,
    onOpenGen: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { v.saveSettings() } }

    Scaffold(topBar = {
        if (!embedded) AppTopBar(
            title = { Text("Мультик", maxLines = 1) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(backIcon(), contentDescription = "Назад") } },
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val res = v.resultRel
            if (res != null && v.stage == ToonStage.DONE) {
                SoftCard {
                    Text("Ролик готов", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                runCatching {
                                    val uri = share(res)
                                    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    ctx.startActivity(Intent.createChooser(view, "Открыть в…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { note = "Не удалось открыть: ${it.message}" }
                            }
                        }) { Text("Смотреть") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                runCatching { toGallery(res) }
                                    .onSuccess { note = "Сохранено в галерею: $it" }
                                    .onFailure { note = "Не удалось сохранить: ${it.message}" }
                            }
                        }) { Text("В галерею") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                runCatching {
                                    val uri = share(res)
                                    val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    ctx.startActivity(Intent.createChooser(send, "Отправить видео").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { note = "Не удалось отправить: ${it.message}" }
                            }
                        }) { Text("Поделиться") }
                    }
                    Text("Файл лежит в проекте: $res", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

            if (v.stage == ToonStage.ERROR) {
                SoftCard(error = true) {
                    Text("Не получилось", style = MaterialTheme.typography.titleMedium)
                    Text(v.error.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { v.dismiss() }) { Text("Понятно") }
                }
            }

            if (v.busy) {
                SoftCard {
                    Text(v.message, style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { v.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { v.cancel() }) { Text("Отменить") }
                }
            }

            SoftCard {
                Text("Кто рисует и анимирует", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = v.aiDraw, enabled = !v.busy, onClick = { v.aiDraw = true }, label = { Text("Нейросеть по API") })
                    FilterChip(selected = !v.aiDraw, enabled = !v.busy, onClick = { v.aiDraw = false }, label = { Text("Приложение (без ключа)") })
                }
                if (v.aiDraw) {
                    Text(
                        "Нейросеть сама нарисует и анимирует каждую сцену по сценарию, а голос (движок озвучки ниже) отдельно озвучит героев. Одна сцена — один платный запрос к сервису.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val g = gen
                    if (g == null || g.key.isBlank()) {
                        Text(
                            "Ключ сервиса не задан. Откройте вкладку «ИИ-видео» и вставьте ключ в блок «Сервис и ключ».",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        )
                        if (onOpenGen != null) OutlinedButton(enabled = !v.busy, onClick = onOpenGen) { Text("Открыть «ИИ-видео»") }
                    } else {
                        Text("Рисует: ${g.preset.label} (${g.settings.provider.label})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedTextField(
                        value = v.aiStyle, onValueChange = { v.aiStyle = it }, enabled = !v.busy,
                        label = { Text("Стиль рисунка") }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3,
                    )
                } else {
                    Text(
                        "Герои и фон рисуются кодом на телефоне: быстро и бесплатно, без ключа и интернета.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SoftCard {
                Text("Придумать историю", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Нейросеть из активного профиля напишет сценарий сама. Можно указать тему или оставить пустым, тогда придумает любую.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = v.topic, onValueChange = { v.topic = it }, enabled = !v.busy,
                    label = { Text("Тема (необязательно)") }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3,
                )
                Text("Формат", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in ToonFormat.values()) {
                        FilterChip(selected = v.format == f, onClick = { v.format = f }, enabled = !v.busy, label = { Text(f.label) })
                    }
                }
                Text("Длина серии не меньше", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in ToonPrompt.MIN_OPTIONS) {
                        FilterChip(selected = v.minSeconds == m, onClick = { v.minSeconds = m }, enabled = !v.busy, label = { Text("$m с") })
                    }
                }
                Text("Вариантов в конце", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in listOf(0, 2, 3, 4, 5)) {
                        FilterChip(selected = v.choiceCount == n, onClick = { v.choiceCount = n }, enabled = !v.busy, label = { Text(if (n == 0) "как модель" else "$n") })
                    }
                }
                Text("Дополнительные требования к сценарию", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = v.extraParams,
                    onValueChange = { v.extraParams = it },
                    label = { Text("name=value, по строке на правило") },
                    placeholder = { Text("тон=жёсткий юмор\nгероев=3\nзапрет=матом") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    enabled = !v.busy,
                )
                Text("Серий за один раз", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in listOf(1, 2, 3, 5)) {
                        FilterChip(selected = v.episodes == n, onClick = { v.episodes = n }, enabled = !v.busy, label = { Text("$n") })
                    }
                }
                if (v.episodes > 1) {
                    Text(
                        "Каждая серия продолжает предыдущую. Выбор зрителей будет только в последней, если выбран формат с выбором.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val cont = v.continueFrom
                if (cont != null) {
                    Text("Продолжение истории: ${cont.title}, серия ${cont.episode + 1}", style = MaterialTheme.typography.bodyMedium)
                    val opts = runCatching { ToonScript.parse(cont.script).choice?.options }.getOrNull().orEmpty()
                    if (opts.isNotEmpty()) {
                        Text("Что выбрали зрители?", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (o in opts) FilterChip(selected = v.viewerChoice == o, onClick = { v.viewerChoice = if (v.viewerChoice == o) "" else o }, enabled = !v.busy, label = { Text(o) })
                        }
                    }
                    OutlinedButton(enabled = !v.busy, onClick = { v.continueEntry(null) }) { Text("Начать новую историю") }
                }
                Button(enabled = !v.busy, onClick = { note = null; v.write() }, modifier = Modifier.fillMaxWidth()) { Text("Придумать сценарий") }
            }

            SoftCard {
                Text("Сценарий", style = MaterialTheme.typography.titleMedium)
                Text(
                    "По строке на реплику: «Имя: текст». Строки без имени читает рассказчик. После «||» можно записать, как слово должно звучать (ударение ставится плюсом перед гласной: з+амок). " +
                        "«Сцена:» ночь, море, комната, город, заправка или лагерь, её можно менять по ходу. «Выбор: вопрос | вариант | вариант» добавит голосование для зрителей в конце, без него будет просто серия.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = v.script, onValueChange = { v.script = it }, enabled = !v.busy,
                    modifier = Modifier.fillMaxWidth(), minLines = 8, maxLines = 24,
                )
                v.estimate()?.let { Text("Длина ролика: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                OutlinedButton(enabled = !v.busy, onClick = { v.script = TOON_SAMPLE }) { Text("Вставить пример") }
            }

            SoftCard {
                Text("Произношение", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Числа, время и сокращения прописью", Modifier.weight(1f))
                    Switch(checked = v.autoSpeech, onCheckedChange = { v.autoSpeech = it }, enabled = !v.busy)
                }
                Text(
                    "Выключите, если пишете текст для озвучки сами «как слышится». Субтитры при этом остаются обычными.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!v.aiDraw) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Детализированный фон: обои, шторы, тени, свет", Modifier.weight(1f))
                        Switch(checked = v.detailRender, onCheckedChange = { v.detailRender = it }, enabled = !v.busy)
                    }
                    Text(
                        "Красивый кодовый рендер без внешних картинок. Ниже можно настроить цвета сцен (по строке: СЦЕНА|цвета, как в экспорте).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = v.backdrops, onValueChange = { v.backdrops = it }, enabled = !v.busy,
                        label = { Text("Свои палитры фонов (пусто — базовые)") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 6,
                    )
                }
                OutlinedTextField(
                    value = v.dict, onValueChange = { v.dict = it }, enabled = !v.busy,
                    label = { Text("Словарь: слово=как говорить (по строке)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 8,
                )
            }

            SoftCard {
                Text("Голос", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in ToonVoiceMode.values()) {
                        FilterChip(selected = v.mode == m, onClick = { v.mode = m }, enabled = !v.busy, label = { Text(m.label) })
                    }
                }
                if (v.mode == ToonVoiceMode.SYSTEM) {
                    Text(
                        "Используется движок синтеза речи из настроек ассистента. У каждого героя своя высота голоса.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (v.mode == ToonVoiceMode.CLOUD) {
                    OutlinedTextField(value = v.url, onValueChange = { v.url = it }, label = { Text("Адрес (OpenAI-совместимый)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                    OutlinedTextField(value = v.model, onValueChange = { v.model = it }, label = { Text("Модель озвучки") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                    OutlinedTextField(value = v.voices, onValueChange = { v.voices = it }, label = { Text("Голоса героев через запятую") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                    OutlinedTextField(
                        value = v.key, onValueChange = { v.key = it }, label = { Text("Ключ") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), enabled = !v.busy,
                    )
                    if (v.keySource.isNotEmpty()) {
                        Text("Свой ключ не задан: будет взят из профиля «${v.keySource}».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (v.mode == ToonVoiceMode.SYSTEM_MULTI) {
                    Text(
                        "Несколько русских TTS-движков могут работать вместе: каждый номер героя получает свой движок. " +
                            "Впиши имена через | (например: com.google.android.tts|ru.yandex.speechka|com.samsung.tts). " +
                            "Пустое значение — системный по умолчанию. Высоту и скорость можно задать списками через запятую — по числу на героя.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(value = v.multiEngines, onValueChange = { v.multiEngines = it }, label = { Text("Движки через |") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                    OutlinedTextField(value = v.multiPitches, onValueChange = { v.multiPitches = it }, label = { Text("Высота через запятую (1.0 = норма)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                    OutlinedTextField(value = v.multiRates, onValueChange = { v.multiRates = it }, label = { Text("Скорость через запятую (1.0 = норма)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !v.busy)
                }
                if (v.mode == ToonVoiceMode.SILENT) {
                    Text("Ролик получится без звука, рот героев двигается по ритму. Удобно, чтобы быстро проверить картинку и субтитры.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Button(enabled = !v.busy, onClick = { note = null; v.start() }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (v.episodes > 1) "Придумать и снять серии: ${v.episodes}"
                    else if (v.aiDraw) "Сделать мультик: ИИ рисует и озвучивает"
                    else "Сделать мультик"
                )
            }
            if (v.history.isNotEmpty()) {
                SoftCard {
                    Text("Мои мультики", style = MaterialTheme.typography.titleMedium)
                    for (e in v.history) {
                        Text("${e.title} · серия ${e.episode}", style = MaterialTheme.typography.bodyLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        val uri = share(e.rel)
                                        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        ctx.startActivity(Intent.createChooser(view, "Открыть в…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }.onFailure { note = "Не удалось открыть: ${it.message}" }
                                }
                            }) { Text("Смотреть") }
                            OutlinedButton(enabled = !v.busy, onClick = { v.useEntry(e) }) { Text("Сценарий в редактор") }
                            OutlinedButton(enabled = !v.busy, onClick = { v.continueEntry(e) }) { Text("Продолжить историю") }
                            OutlinedButton(enabled = !v.busy, onClick = { v.deleteEntry(e) }) { Text("Удалить из списка") }
                        }
                    }
                }
            }
            Text(
                if (v.aiDraw) "Сцены рисует и анимирует нейросеть по ключу, голос озвучивает выбранный движок, субтитры сохраняются рядом файлом .srt. Сборка идёт на телефоне, среда Linux не нужна."
                else "Герои, фон и субтитры рисуются кодом прямо на телефоне, запись идёт встроенным кодеком, среда Linux не нужна. Ролик вертикальный 720×1280, 30 кадров в секунду.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}
