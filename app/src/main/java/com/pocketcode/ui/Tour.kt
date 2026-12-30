package com.pocketcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pocketcode.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Экранные координаты элементов, которые подсвечивает тур. */
object TourAnchors {
    val rects = androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()
}

fun Modifier.tourAnchor(key: String): Modifier =
    this.onGloballyPositioned { TourAnchors.rects[key] = it.boundsInRoot() }

private class TourStep(val anchor: String?, val title: String, val body: String)

private val TOUR = listOf(
    TourStep(null, "Добро пожаловать в PocketCode", "Кодинг-агент прямо на телефоне. За минуту покажем, где что находится. Всё можно пропустить."),
    TourStep("input", "Сюда пишешь задачу", "Опиши обычными словами, что сделать с проектом. Можно приложить картинку и отправить: агент сам читает файлы, правит их и запускает команды."),
    TourStep("quick", "Быстрые кнопки", "Остановить агента, открыть файлы или терминал, посмотреть его правки, начать новый чат. Всё под рукой над полем ввода."),
    TourStep("mode", "Режимы работы", "Чип «Обычный ▾» над полем ввода переключает режимы. Обычный — агент PocketCode по API-ключу; OpenCode — бесплатные модели; План — только план без правок; Телефон — управление экраном; Antigravity — Google Antigravity CLI в Linux."),
    TourStep("project", "Текущий проект", "Агент работает только в этой папке. Нажми на название, чтобы сменить проект или создать новый."),
    TourStep("nav_project", "Раздел «Проект»", "Файлы, поиск, терминал, git и «Правки агента»: там видно, что он изменил, и можно откатить."),
    TourStep("nav_agent", "Раздел «Агент»", "Сверху модели и ключи (без них не заработает), ниже поведение: агенты, навыки, MCP, контекст. Внизу история чатов и OpenCode."),
    TourStep("nav_more", "Раздел «Ещё»", "Настройки и тема, среда Linux, устройства и root, обновления, резервная копия, диагностика и поддержка в Telegram."),
    TourStep(null, "Умные функции", "В «Ещё → Умные функции» собраны выключатели: авто-режим с проверкой нейросетью, предохранитель, корзина, откат правок, автовыбор модели и быстрые режимы «Экономно», «Максимум», «Бесплатно»."),
    TourStep(null, "Режим под силу модели", "В «Агент → Размышления и инструменты» есть режимы: «Слабая модель» ведёт модель по шагам (план → один файл → проверка), «Большой проект» бережёт контекст. Нужный включается и сам — по выбранной модели."),
    TourStep(null, "Спроси советника", "Если включена helper-модель, агент может спросить более сильную модель на сложной развилке — сам, когда сочтёт нужным."),
    TourStep(null, "Команды мимо агента", "Напиши в чате «!ls» или «!git status» — команда выполнится сразу, без агента. Ответ виден в чате."),
    TourStep(null, "Лимиты и резервные модели", "В профиле модели можно задать лимит запросов (сколько за какое время) и цепочку резервных профилей. Если квота кончится, агент сам перейдёт на следующий профиль. Над чатом видно, сколько запросов занято."),
    TourStep(null, "Бесплатный старт", "Нет ключа? В пустом чате нажми «Начать бесплатно»: приложение само поставит мини-Linux и OpenCode с бесплатными моделями."),
    TourStep(null, "Linux для агента", "В «Ещё → Среда Linux» ставится мини-Linux (около 4 МБ): с ним агент может ставить python, git и node. Скачивание идёт в фоне, с экрана можно выйти. Если грузится долго, включи VPN."),
    TourStep(null, "Обучение с практикой", "В «Ещё → Обучение» есть уроки по главным функциям: у каждого кнопка «Показать, где это» и мини-тест. Прогресс сохраняется."),
)

/** Интерактивные подсказки первого запуска: затемнение с подсветкой нужного места. Пропуск только с подтверждением. */
@Composable
fun TourOverlay(onDone: () -> Unit, onOpenLearn: () -> Unit = {}) {
    var step by remember { mutableIntStateOf(0) }
    var confirmSkip by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var area by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val st = TOUR[step]
    val raw = st.anchor?.let { TourAnchors.rects[it] }
    val target = raw?.translate(-origin.x, -origin.y)
    androidx.activity.compose.BackHandler { confirmSkip = true }
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "tour").animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1300)),
        label = "pulse",
    )
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize()
            .androidx_root { origin = it.first; area = it.second }
            .androidx_swallowTouches(),
    ) {
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxSize().graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen),
        ) {
            drawRect(Color.Black.copy(alpha = 0.78f))
            if (target != null) {
                val pad = 10.dp.toPx()
                val tl = androidx.compose.ui.geometry.Offset(target.left - pad, target.top - pad)
                val sz = androidx.compose.ui.geometry.Size(target.width + 2 * pad, target.height + 2 * pad)
                val r = androidx.compose.ui.geometry.CornerRadius(minOf(sz.width, sz.height) / 2f)
                drawRoundRect(Color.Transparent, tl, sz, r, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                val grow = 14.dp.toPx() * pulse
                drawRoundRect(
                    ring.copy(alpha = 1f - pulse),
                    androidx.compose.ui.geometry.Offset(tl.x - grow, tl.y - grow),
                    androidx.compose.ui.geometry.Size(sz.width + 2 * grow, sz.height + 2 * grow),
                    androidx.compose.ui.geometry.CornerRadius(minOf(sz.width, sz.height) / 2f + grow),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()),
                )
            }
        }
        val low = target != null && target.center.y > area.height / 2f
        val boxAlign = when {
            target == null -> Alignment.Center
            low -> Alignment.TopCenter
            else -> Alignment.BottomCenter
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.align(boxAlign).fillMaxWidth().padding(horizontal = 20.dp, vertical = if (target == null) 0.dp else 64.dp),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${step + 1} из ${TOUR.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmSkip = true }) { Text("Пропустить") }
                }
                Text(st.title, style = MaterialTheme.typography.titleLarge)
                Text(st.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step > 0) androidx.compose.material3.OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f)) { Text("Назад") }
                    Button(onClick = { if (step == TOUR.lastIndex) onDone() else step++ }, modifier = Modifier.weight(1f)) {
                        Text(if (step == TOUR.lastIndex) "Готово" else "Далее")
                    }
                }
                if (step == TOUR.lastIndex) TextButton(onClick = onOpenLearn, modifier = Modifier.fillMaxWidth()) { Text("Открыть обучение") }
            }
        }
    }
    if (confirmSkip) {
        AlertDialog(
            onDismissRequest = { confirmSkip = false },
            title = { Text("Пропустить подсказки?") },
            text = { Text("Их можно открыть снова: Ещё → Подсказки первого запуска.") },
            confirmButton = { TextButton(onClick = { confirmSkip = false; onDone() }) { Text("Да, пропустить") } },
            dismissButton = { TextButton(onClick = { confirmSkip = false }) { Text("Продолжить") } },
        )
    }
}

private fun Modifier.androidx_root(f: (Pair<androidx.compose.ui.geometry.Offset, androidx.compose.ui.unit.IntSize>) -> Unit): Modifier =
    this.onGloballyPositioned { f(it.positionInRoot() to it.size) }

private fun Modifier.androidx_swallowTouches(): Modifier =
    this.pointerInput(Unit) { detectTapGestures { } }

/** Полоса сверху на любом экране: идёт установка Linux или скачивание обновления, либо есть итог. */
@Composable
fun BackgroundBanner(vm: ChatController) {
    val busy = vm.linuxBusy || vm.updateBusy
    val text: String? = when {
        // В полосе — только первая строка статуса: подробности и так видны на экране «Среда Linux».
        vm.linuxBusy -> "Linux: " + (vm.linuxStatus?.lineSequence()?.firstOrNull() ?: "устанавливаю…")
        vm.updateBusy -> "Обновление: " + (vm.updateStatus ?: "работаю…")
        vm.updateReady != null -> "Обновление скачано"
        vm.doneNote != null -> vm.doneNote
        else -> null
    }
    val ocBanner = vm.ocUpdateBanner
    if (text == null && ocBanner == null) return
    Column {
        if (text != null) Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 2)
                    if (!busy && vm.updateReady != null) TextButton(onClick = { vm.applyUpdate() }) { Text("Установить") }
                    else if (!busy && vm.doneNote != null) TextButton(onClick = { vm.clearDoneNote() }) { Text("Ок") }
                }
                if (busy) {
                    val lp = if (vm.linuxBusy) vm.linuxProgress else null
                    if (lp != null) {
                        LinearProgressIndicator(progress = { lp.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(2.dp)))
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(2.dp)))
                    }
                    Text("Можно пользоваться приложением. С VPN обычно быстрее.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (ocBanner != null) Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ocBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.updateOcFromBanner() }, enabled = !busy) { Text("Обновить") }
                TextButton(onClick = { vm.dismissOcUpdateBanner() }) { Text("Позже") }
            }
        }
    }
}

/** Предложение обновиться при запуске. */
@Composable
fun UpdatePromptDialog(vm: ChatController) {
    val info = vm.updateInfo ?: return
    AlertDialog(
        onDismissRequest = { vm.dismissUpdatePrompt() },
        title = { Text("Доступно обновление") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Новая версия ${info.label}" + (if (info.size > 0) " (${info.size / 1048576} МБ)" else "") + ". У тебя ${vm.currentVersion}.")
                if (info.notes.isNotBlank()) Text(info.notes.take(4000), style = MaterialTheme.typography.bodySmall)
                Text("Скачивание пойдёт в фоне, можно пользоваться приложением. С включённым VPN обычно быстрее. Установишь, когда скачается.", style = MaterialTheme.typography.bodySmall)
                Text("Заходи в нашу группу в Telegram и пиши пожелания: что добавить и что доработать.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                val ctxG = androidx.compose.ui.platform.LocalContext.current
                TextButton(onClick = { runCatching { ctxG.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/pocket_code_github")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text("Открыть группу") }
            }
        },
        confirmButton = { TextButton(onClick = { vm.dismissUpdatePrompt(); vm.installUpdate() }) { Text("Скачать") } },
        dismissButton = { TextButton(onClick = { vm.dismissUpdatePrompt() }) { Text("Позже") } },
    )
}

/** Что умеет приложение: короткие пункты для карточки приветствия (нажатие раскрывает описание). */
private val WELCOME_FEATURES: List<Pair<String, String>> = listOf(
    "🤖 Агент для кода" to "Напиши задачу обычными словами: агент читает файлы, правит их и запускает команды в папке проекта.",
    "🐧 Linux на телефоне" to "Мини-Linux с python, git и node без root. Ставится в «Проекты → Установить Linux».",
    "⌨️ Терминал с подсказками" to "Объясняет команды, замечает опечатки и разбирает ошибки простыми словами. Проект → Терминал и запуск.",
    "📦 Сборка приложений" to "Агент может собирать Android-приложения: кнопка «Установить Android SDK» в терминале.",
    "📱 Управление телефоном" to "Агент смотрит на экран и нажимает за тебя. Ещё → Управление телефоном.",
    "🎬 Видео и мультики" to "Вырезать паузы, субтитры и переходы без компьютера. Видео и мультики → Монтаж.",
    "🔁 Два телефона" to "Задачу можно поставить с одного телефона, а выполнит другой. Ещё → Синхронизация устройств.",
    "🎛 Режимы работы" to "Чип над полем ввода: Обычный — агент PocketCode по ключу, OpenCode — бесплатные модели, План — только план, Телефон — управление экраном, Antigravity — Google Antigravity CLI в Linux.",
)

/** Карточка приветствия: живой чек-лист первых шагов и список возможностей. Показывается, пока пользователь её не скрыл. */
@Composable
fun WelcomeCard(vm: ChatController, onOpenLearn: () -> Unit = {}, onOpenSettings: () -> Unit = {}, onOpenGroup: () -> Unit) {
    var features by remember { mutableStateOf(false) }
    var openFeature by remember { mutableStateOf<String?>(null) }
    val hasModel = vm.settings.apiKey.isNotBlank() || vm.profiles.any { it.apiKey.isNotBlank() } || vm.openCodeMode
    val lessons = ALL_LESSONS
    val learned = lessons.count { it.id in vm.learnDone }
    val onText = MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(
            androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceContainer),
            ),
        ).padding(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Добро пожаловать в PocketCode", style = MaterialTheme.typography.titleLarge, color = onText)
            Text(
                "ИИ-агент для программирования, который работает прямо на телефоне. Вот четыре шага, чтобы начать:",
                style = MaterialTheme.typography.bodyMedium, color = onText.copy(alpha = 0.85f),
            )
            AnimatedWelcomeStep(hasModel, 0, "1. Подключи модель", if (hasModel) "Готово: модель подключена." else "Нужен ключ провайдера или бесплатный старт (кнопка выше).", "Открыть", onOpenSettings)
            AnimatedWelcomeStep(vm.linuxInstalled, 1, "2. Включи Linux", if (vm.linuxInstalled) "Готово: Linux установлен." else "Проекты → Установить Linux. Нужен для python, git, node и OpenCode.", null) {}
            AnimatedWelcomeStep(learned > 0, 2, "3. Пройди обучение", "Пройдено $learned из ${lessons.size}. Там есть ответы почти на все вопросы.", "Открыть", onOpenLearn)
            AnimatedWelcomeStep(vm.tourDone, 3, "4. Посмотри подсказки на экране", if (vm.tourDone) "Уже смотрел. Можно повторить." else "Короткий тур по кнопкам.", "Показать") { vm.restartTour() }
            TextButton(onClick = { features = !features }) { Text(if (features) "Скрыть возможности" else "Что умеет PocketCode") }
            if (features) WELCOME_FEATURES.forEach { (title, text) ->
                Column(Modifier.fillMaxWidth().clickable { openFeature = if (openFeature == title) null else title }) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = onText)
                    if (openFeature == title) Text(text, style = MaterialTheme.typography.bodySmall, color = onText.copy(alpha = 0.85f))
                }
            }
            Text(
                "Вопросы и идеи: группа в Telegram. Пиши, что добавить и что доработать.",
                style = MaterialTheme.typography.bodySmall, color = onText.copy(alpha = 0.85f),
            )
            val ctxChannel = androidx.compose.ui.platform.LocalContext.current
            Text(
                "Другие проекты автора выходят в его канале в Telegram. Подписывайся, если интересно.",
                style = MaterialTheme.typography.bodySmall, color = onText.copy(alpha = 0.85f),
            )
            androidx.compose.material3.OutlinedButton(
                onClick = { runCatching { ctxChannel.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/Rwka_dev")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            ) { Text("Канал автора") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenGroup) { Text("Открыть группу") }
                TextButton(onClick = { vm.hideWelcome() }) { Text("Скрыть") }
            }
        }
    }
}

