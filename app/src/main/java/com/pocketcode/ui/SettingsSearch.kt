package com.pocketcode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.pocketcode.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp

/** Пункт поиска: куда вести (screen, focus — раздел, к которому прокрутить) и по каким словам находить. */
class SettingEntry(val title: String, val where: String, val words: String, val screen: String, val focus: String? = null)

val SETTING_INDEX = listOf(
    SettingEntry("Ключи API и профили", "Агент → Модель и ключи", "ключ api провайдер профиль добавить openai deepseek openrouter anthropic токен", "MODELS", "keys"),
    SettingEntry("Выбор модели и адрес API", "Агент → Модель и ключи", "модель base url адрес сервер имя модели провайдер", "MODELS", "model"),
    SettingEntry("Частота запросов (сколько за какое время)", "Агент → Модель и ключи", "частота запросов лимит в минуту rpm 429 бесплатные модели ограничение claude code клауд код opencode прокси", "MODELS", "rate"),
    SettingEntry("Как добавить стороннего провайдера в OpenCode", "Агент → Настройки OpenCode", "свой провайдер сторонний openai совместимый base url адрес api ключ модель добавить инструкция", "OCSETTINGS"),
    SettingEntry("Ассистент вместо Google, показ ответа и прогресса", "Ещё → Ассистент", "ассистент вместо гугл google помощник голосовой поиск долгое нажатие home всплывающее окно прогресс подробно на весь экран микрофон", "ASSISTANT"),
    SettingEntry("Эко-режим", "Агент → Модель и ключи", "эко экономия токенов дешевле контекст", "MODELS", "eco"),
    SettingEntry("Размер контекста, кэш, резервный профиль", "Агент → Модель и ключи", "контекст память кэширование сводка резервный профиль хуки автопроверки максимум шагов", "MODELS", "ctx"),
    SettingEntry("Размер шрифта и компактный вид", "Ещё → Настройки", "шрифт размер текста компактный вид мельче крупнее", "SETTINGS", "view"),
    SettingEntry("Git: автор коммитов и токен GitHub", "Ещё → Настройки", "git гитхаб github токен автор коммитов имя email почта", "SETTINGS", "git"),
    SettingEntry("Безопасность: подтверждение команд", "Ещё → Настройки", "безопасность подтверждение без подтверждения безопасные команды разрешённые команды правила запрет", "SETTINGS", "safe"),
    SettingEntry("Стиль интерфейса: Material 3, iOS или Aurora", "Ещё → Настройки", "стиль интерфейса дизайн оформление внешний вид md3 material материал ios айфон iphone apple aurora аврора новый современный", "SETTINGS", "uistyle"),
    SettingEntry("Уменьшить анимации", "Ещё → Настройки", "анимации анимация движение переходы уменьшить отключить reduce motion", "SETTINGS", "motion"),
    SettingEntry("Тема: тёмная, светлая, AMOLED", "Ещё → Оформление и темы", "тема тёмная светлая темная amoled амолед чёрный фон", "APPEARANCE", "theme"),
    SettingEntry("Цвет акцента и палитры", "Ещё → Оформление и темы", "цвет акцент палитра обои", "APPEARANCE", "accent"),
    SettingEntry("Защита приложения", "Ещё → Настройки", "защита приложения pin пароль отпечаток блокировка", "SETTINGS", "accent"),
    SettingEntry("Диалоги OpenCode", "Агент → Диалоги OpenCode", "opencode беседа сессия диалоги список открыть удалить переименовать", "OCSESSIONS"),
    SettingEntry("Аккаунты и ключ OpenCode", "Агент → Настройки OpenCode", "opencode аккаунт ключ вход провайдер статистика", "OCSETTINGS"),
    SettingEntry("Лимит загрузки бесед OpenCode", "Агент → Настройки OpenCode", "лимит загрузка долго грузится беседы список сообщений показывать быстрее", "OCSETTINGS"),
    SettingEntry("Прокси и VPN для OpenCode", "Агент → Настройки OpenCode", "прокси proxy vpn сеть соединение econnreset таймаут", "OCSETTINGS"),
    SettingEntry("Лимиты и бюджет запросов OpenCode", "Агент → Настройки OpenCode", "429 лимит бюджет запросов в день повтор запасная модель", "OCSETTINGS"),
    SettingEntry("Доступ OpenCode вне проекта / root", "Агент → Настройки OpenCode", "доступ вне папки проекта root рут proc разрешить запретить спрашивать external directory", "OCSETTINGS"),
    SettingEntry("Автосжатие беседы OpenCode", "Агент → Настройки OpenCode", "сжатие compact автосжатие контекст беседа", "OCSETTINGS"),
    SettingEntry("Встроенное автосжатие OpenCode 2 и buffer", "Агент → Настройки OpenCode", "встроенное автосжатие compaction auto buffer буфер запас свободное место процент окно модели контекст сводка", "OCSETTINGS"),
    SettingEntry("Тексты «До конца» и повторы ответов", "Агент → Настройки OpenCode", "до конца повтор цикл зацикливание текст продолжения остановка страховка", "OCSETTINGS"),
    SettingEntry("Режим фокуса («Только вывод»)", "Чат → ⋮ → Только вывод (фокус)", "фокус только вывод экран бегущая строка", "CHAT"),
    SettingEntry("Среда Linux", "Ещё → Среда Linux", "linux линукс alpine proot установить bash python git node apk", "LINUX"),
    SettingEntry("Root и доступ агента к Android", "Ещё → Root и Android", "root рут pcroot агент android выйти система dumpsys magisk su мост диагностика звук уведомления команда", "ROOT"),
    SettingEntry("Устройства, ADB и root", "Ещё → Устройства и ADB", "adb root рут устройство подключить usb беспроводная отладка", "DEVICES"),
    SettingEntry("Синхронизация устройств", "Ещё → Синхронизация устройств", "синхронизация пульт удалённо другой телефон файлы", "REMOTE"),
    SettingEntry("Обновления", "Ещё → Обновления", "обновление версия сборка проверить обновить автопроверка", "UPDATE"),
    SettingEntry("Резервная копия", "Ещё → Резервная копия", "резервная копия бэкап backup восстановить перенос пароль шифрование", "BACKUP"),
    SettingEntry("Проверка и расход", "Ещё → Проверка и расход", "диагностика самопроверка отчёт ошибка расход токенов цена лимит очистка кэш место батарея фон", "DIAG"),
    SettingEntry("Навыки, команды, MCP", "Агент → Навыки", "навыки skills команды mcp плагины инструкции", "PLUGINS"),
    SettingEntry("Что в контексте", "Агент → Контекст", "контекст память токены сколько весит", "CONTEXT"),
    SettingEntry("Сравнить модели", "Агент → Сравнить модели", "сравнить модели несколько", "COMPARE"),
    SettingEntry("История чатов", "Агент → История", "история чаты прошлые беседы", "SESSIONS"),
    SettingEntry("Проекты", "Проект → Проекты", "проект создать клонировать github папка снимок откат zip", "PROJECTS"),
    SettingEntry("Файлы", "Проект → Файлы", "файлы редактор просмотр", "FILES"),
    SettingEntry("Поиск по проекту", "Проект → Поиск", "поиск найти todo текст", "SEARCH"),
    SettingEntry("Правки агента", "Проект → Правки", "правки diff откат изменения", "DIFF"),
    SettingEntry("Терминал и запуск", "Проект → Терминал", "терминал команды запуск консоль сессия sh живая сессия", "TERMINAL"),
    SettingEntry("Файлы: открыть в другом приложении", "Проект → Файлы → ⋮", "открыть в сторонний файловый менеджер поделиться экспортом другое приложение не открывается fallback", "FILES"),
    SettingEntry("Git и GitHub", "Проект → Git", "git коммит ветка pr сборка actions", "GIT"),
    SettingEntry("Хостинг проектов", "Проект → Хостинг", "хостинг бот сервер запуск фоном расписание телеграм python node", "HOST"),
    SettingEntry("Видео и мультики: монтаж и субтитры", "Видео и мультики → Монтаж", "видео монтаж субтитры нарезка склейка музыка переходы ffmpeg ролик", "VIDEO"),
    SettingEntry("Мультик с озвучкой", "Видео и мультики → Мультик", "мультики тикток tiktok сценарий герои озвучка субтитры ролик вертикальный нейросеть ии", "TOON"),
    SettingEntry("Мультики: персонажи и внешность", "Видео и мультики → Мультик → Каст", "персонаж внешность волосы борода очки рост каст создать своего героя библиотека голос язык", "TOON"),
    SettingEntry("Мультики: детализированный фон", "Видео и мультики → Мультик → Оформление", "фон обои шторы тени свет виньетка детализированный реалистичный рендер палитра цвета сцены", "TOON"),
    SettingEntry("Мультики: реквизит и атмосфера", "Видео и мультики → Мультик → Сцена", "реквизит стол окно лампа телевизор растение чашка бункер погода дождь снег туман время суток ночь вечер эмоция", "TOON"),
    SettingEntry("Мультики: озвучка офлайн и голоса", "Видео и мультики → Мультик → Озвучка", "озвучка офлайн голос sherpa движок ирина дмитрий денис руслан языки транскрипция произношение ударение", "TOON"),
    SettingEntry("Видео: подсветка слов и платформы", "Видео и мультики → Монтаж → Субтитры", "подсветка ключевое слово акцент karaoke тикток shorts reels платформа безопасная зона раскадровка склейка автосцены", "VIDEO"),
    SettingEntry("Ассистент: погода и болтовня", "Ещё → Ассистент", "ассистент погода город температура болтать просто общаться привет как дела живой разговор", "ASSISTANT"),
    SettingEntry("Язык интерфейса", "Ещё → Язык", "язык интерфейса перевод английский русский немецкий испанский китайский арабский", "LANGUAGE"),
    SettingEntry("Умные функции", "Ещё → Умные функции", "умные функции авто режим предохранитель корзина автовыбор модели карта проекта", "SMART"),
    SettingEntry("Управление телефоном", "Ещё → Управление телефоном", "управление телефоном агент экран нажимает служба доступности помощник фон mika", "PHONE"),
    SettingEntry("Обучение", "Ещё → Обучение", "обучение уроки практика тесты подсказки", "LEARN"),
    SettingEntry("Оформление и темы", "Ещё → Оформление и темы", "тема цвет шрифт фон анимации оформление размер текста", "APPEARANCE"),
    SettingEntry("Размышления и инструменты", "Агент → Размышления и инструменты", "инструменты тумблеры размышления глубина", "TOOLS"),
    SettingEntry("Роли моделей", "Агент → Роли моделей", "планирование выполнение 9router роутер модели", "MODELROLES"),
    SettingEntry("Подбор локальной модели", "Агент → Подбор локальной модели", "локальные модели рейтинг подбор озу", "LOCALMODELS"),
    SettingEntry("Живой режим", "Агент → Живой режим", "живой режим голосовое планирование", "LIVE"),
    SettingEntry("Локальные панели", "Ещё → Локальные панели", "виджеты localhost desktop lm studio панели", "WIDGETS"),
    SettingEntry("Экспорт и загрузка истории с ПК", "Чат → ⋮ → Экспорт истории на ПК", "синхронизация пк экспорт импорт полный ответ", "CHAT"),
    SettingEntry("Как работает нейронка", "Агент → Как работает нейронка", "объяснение контекст инструменты размышления", "HOWAI"),
    SettingEntry("Хранилище и очистка места", "Проект → Хранилище", "хранилище место память размер папки кэш очистить удалить освободить гигабайты поиск файлов", "STORAGE"),
    SettingEntry("Автосинхронизация с ПК", "Проект → Автосинхронизация", "автосинхронизация синхронизация пк компьютер расписание реальное время история файлы отправка", "AUTOSYNC"),
    SettingEntry("Использование и расход токенов", "Ещё → Использование и расход", "использование расход токены стоимость цена запросы статистика изменения кода график", "USAGE"),
    SettingEntry("Тактильные подсказки (вибрация)", "Ещё → Тактильные подсказки", "вибрация вибро тактильные подсказки отдача импульсы rumble haptic", "RUMBLE"),
    SettingEntry("Подключения и удалённый сервер", "Агент → Подключения и удалённый сервер", "подключения ssh сервер удалённый lm studio llama.cpp ollama локальная модель пароль ключ", "CONNECTIONS"),
    SettingEntry("Агенты Chat", "Агент → Агенты Chat", "агенты chat сохранённые цели инструкции роли", "AGENTS"),
    SettingEntry("Спасибо автору", "Ещё → Спасибо автору", "спасибо автору поддержать поддержка отблагодарить донат кофе ссылки карта крипта cloudtips tribute", "SUPPORT"),
)

/** Поиск по всем разделам и настройкам: нажми на результат, и откроется нужный экран, прокрутив к разделу. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSearchScreen(onBack: () -> Unit, onOpen: (SettingEntry) -> Unit) {
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val result = SearchLogic.search(SETTING_INDEX, q)
    val found = result.entries
    val similar = if (q.isNotBlank() && (found.isEmpty() || result.partial)) SearchLogic.similarWords(SETTING_INDEX, q) else emptyList()
    Scaffold(
        topBar = {
            AppTopBar(
                title = { Text("Поиск") },
                navigationIcon = { IconButton(onClick = onBack) { androidx.compose.material3.Icon(backIcon(), contentDescription = "Назад") } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                label = { Text("Что ищем: тема, прокси, ключ, лимит…") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (found.isEmpty()) Text("Ничего не нашлось. Попробуй другое слово: «тема», «ключ», «лимит», «обновление».", style = MaterialTheme.typography.bodyMedium)
            else if (result.partial) Text("Точного совпадения нет, показано то, что подошло хотя бы по одному слову.", style = MaterialTheme.typography.bodySmall)
            if (similar.isNotEmpty()) {
                Text("Похожие слова:", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    similar.forEach { w -> AssistChip(onClick = { q = w }, label = { Text(w) }) }
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found) { e ->
                    Card(
                        onClick = { onOpen(e) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleSmall)
                            Text(e.where, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
