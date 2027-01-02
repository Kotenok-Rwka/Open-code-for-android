package com.pocketcode.ui

import java.io.File

/**
 * Google Antigravity CLI (`agy`) — терминальная версия Antigravity.
 *
 * Официальный клиент рассчитан на Linux; в PocketCode он работает в proot на телефоне.
 * Перед включением режима показываем предупреждение о VPN и регионе, а установка
 * идёт отдельной кнопкой в Терминале, чтобы ошибки было видно.
 *
 * Важное про доступ:
 * - Antigravity работает не во всех странах. Google проверяет и страну аккаунта (условия
 *   Google, платёжный профиль, возраст 18+), и IP, с которого идёт запрос. Обычный DNS
 *   сам по себе не помогает: нужен VPN с выходом в поддерживаемой стране, а страну аккаунта
 *   при необходимости меняют через форму Google.
 * - Бесплатный аккаунт тоже работает, но выбора модели там нет: Antigravity сам берёт
 *   модель по умолчанию. Список моделей (`agy models`) шире с подпиской Google AI Pro/Ultra.
 * - Сборка `agy` требует инструкций ARMv8.1 (LSE). На старом ARM64 (Cortex-A53/A73 и
 *   подобных) она падает с «Illegal instruction»; установщик тогда ставит эмулятор qemu-aarch64.
 */
object AntigravityCli {
    const val TITLE = "Antigravity CLI"

    /** Показывается перед включением режима и перед установкой. */
    val WARNING = """
        Antigravity CLI — режим для работы с моделями Google Antigravity через их CLI. Включай только с хорошим VPN, если ты в России или другой стране, где Google Antigravity не поддерживается. Без VPN вход и запросы, скорее всего, не пройдут. Обход страны аккаунта может нарушать правила Google.

        Бесплатный аккаунт Google тоже работает, но выбора модели там нет: Antigravity берёт модель по умолчанию. С подпиской Google AI Pro/Ultra список моделей шире.

        Обычный DNS, который хорошо работает для нейросетей, ограничение не обходит: Google проверяет страну аккаунта (условия Google и платёжный профиль) и адрес, с которого ты входишь. VPN с выходом в поддерживаемой стране помогает, но надёжнее — ключ Gemini API (modelProvider: gemini в настройках CLI).

        Официальный установщик — это bash-скрипт, и ему нужен glibc: на Alpine (musl) Google установку не поддерживает, поэтому для Antigravity выбери образ Ubuntu в «Проекты → Linux». Если agy падает с «Illegal instruction», у процессора нет инструкций ARMv8.1 (LSE): установщик PocketCode поставит эмулятор qemu-aarch64 и запустит agy через него (медленнее). Если это не помогло — на этом телефоне agy не запустится.

        После установки PocketCode применяет патч AI Unlocker (github.com/confeden/Antigravity): отключает в agy клиентскую проверку доступности аккаунта (ineligible → inexigible). Настроек у патча нет — он только переименовывает одну строку в бинарнике. Серверную ошибку региона это не убирает: нужен VPN с выходом в поддерживаемой стране (или свой прокси в такой стране). Проверить патч, прокси и IP выхода: Терминал → «Antigravity: проверка». Обновить agy: Терминал → «Обновить Antigravity» — сохраняет старый agy на время установки, ставит свежий официальным установщиком, заново кладёт обёртку и патч и показывает «было → стало». Если скачать не удалось (сеть, VPN), старый agy возвращается на место; после успешной установки резервная копия удаляется. Если же приложение закрыли посреди обновления и agy пропал, PocketCode вернёт старый agy из копии при следующем запуске. Когда у Google выходит новая версия, в «Antigravity: настройки» появляется подсказка «доступно обновление».

        В чате PocketCode запросы agy идут без запроса подтверждения (флаг --dangerously-skip-permissions, как Turbo-режим): агент сам меняет файлы в папке проекта (/work) и запускает команды. Остановить его можно кнопкой «Стоп». Сборки и фоновые задачи agy доводит до конца: своего лимита времени (--print-timeout) PocketCode больше не ставит, и общего лимита времени у PocketCode тоже нет — пока agy присылает шаги, он может работать сколько нужно. Остановит PocketCode только молчание: по умолчанию 30 минут, порог меняется в «Antigravity: настройки» (можно выбрать «без предела» — тогда остановит только «Стоп»).
    """.trimIndent()

    /** Короткое начало WARNING для диалога: остальное открывается кнопкой «Подробнее». */
    val WARNING_INTRO: String = WARNING.substringBefore("\n\n").trim()
    /** Подробности WARNING (всё после первого абзаца). */
    val WARNING_REST: String = WARNING.removePrefix(WARNING_INTRO).trim()

    /** Подсказка для agy, когда включён мост pcroot: телефон и его shell доступны через приложение. */
    val PHONE_HINT = """
        Доступ к этому телефону: в Linux есть команда `pcroot 'команда'` — она выполняет команду на самом Android (как `adb shell`: getprop, dumpsys, logcat -d, settings get, pm list packages). Пользователь подтверждает каждый раз в приложении; команда идёт от root (Magisk su) или через Shizuku (shell/root), если root нет. Ответ `PENDING <id>` значит, что пользователь ещё решает: подожди и вызови `pcroot --wait <id>`, не повторяй команду. Ответ `Отказано` — запрет, не обходи его. Для других Android-устройств по Wi-Fi в Linux есть обычный `adb`.
    """.trimIndent()

    /**
     * Автосжатие контекста agy (чекпойнт-сводка) задаёт переменная окружения
     * `AGY_CLI_AUTO_COMPACT_OVERRIDE`: число токенов, K/M или процент до окна модели.
     * Полностью отключить сжатие agy не умеет — порог можно только отодвинуть до размера
     * окна модели, поэтому при выключенной настройке ставим 100%.
     */
    const val AUTO_COMPACT_OFF = "100%"

    /** Первая версия agy, где работает переменная AGY_CLI_AUTO_COMPACT_OVERRIDE. */
    const val AUTO_COMPACT_MIN_VERSION = "1.5.15"

    /** Порог сжатия в процентах окна модели (1..100) или null, если поле пустое/неверное. */
    fun compactThresholdPercent(input: String?): Int? {
        val s = input.orEmpty().trim().removeSuffix("%").trim()
        if (s.isEmpty() || s.length > 3 || !s.all { it.isDigit() }) return null
        return s.toIntOrNull()?.takeIf { it in 1..100 }
    }

    /**
     * Окружение запуска agy для автосжатия: включено без порога — порог agy по умолчанию;
     * включено с порогом — этот процент окна модели; выключено — 100%.
     */
    fun autoCompactEnv(enabled: Boolean, percent: String? = null): String = when {
        !enabled -> "export AGY_CLI_AUTO_COMPACT_OVERRIDE=$AUTO_COMPACT_OFF; "
        else -> compactThresholdPercent(percent)?.let { "export AGY_CLI_AUTO_COMPACT_OVERRIDE=$it%; " }.orEmpty()
    }

    /**
     * Работает ли у установленной agy переменная порога сжатия. Если версия неизвестна —
     * считаем, что работает, и предупреждение не показываем.
     */
    fun supportsAutoCompactOverride(installed: String?): Boolean =
        installed.isNullOrBlank() || !newerVersion(installed, AUTO_COMPACT_MIN_VERSION)

    /** Предупреждение в настройках, когда переключатель выключен, а agy старая. */
    fun autoCompactOldVersionWarning(installed: String): String =
        "Установлена agy $installed — она старее $AUTO_COMPACT_MIN_VERSION, поэтому переменная AGY_CLI_AUTO_COMPACT_OVERRIDE не работает. Сжатие всё равно будет работать как обычно. Обнови agy: Терминал → «Обновить Antigravity»."

    /** Порог молчания agy в минутах: 0 — без предела (остановит только «Стоп»). */
    val IDLE_CHOICES = listOf(30, 60, 120, 480, 0)
    fun idleLabel(min: Int): String = when {
        min <= 0 -> "без предела"
        min < 60 -> "$min мин"
        min % 60 == 0 -> "${min / 60} ч"
        else -> "$min мин"
    }

    /** Манифест последней версии agy для Linux arm64 (его же читает официальный установщик). */
    const val MANIFEST_URL = "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/linux_arm64.json"

    /** Версия из манифеста обновлений agy (поле "version") или null. */
    fun latestVersion(manifest: String): String? {
        val t = manifest.trim()
        if (t.isEmpty()) return null
        val o = runCatching { org.json.JSONObject(t) }.getOrNull() ?: return null
        val v = o.optString("version").trim()
        if (!Regex("""\d+(?:\.\d+)+\S*""").matches(v)) return null
        return v
    }

    /** Версия agy из вывода `agy --version` (первое число вида 1.6.4) или null. */
    fun parseVersion(output: String): String? =
        Regex("""\d+(?:\.\d+)+\S*""").find(output)?.value

    /** Адрес аккаунта из вывода `agy login --status` (agy печатает email) или null. */
    fun statusEmail(output: String): String? =
        Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""").find(output)?.value?.trimEnd('.')

    /** Есть ли новая версия: latest старше/равна installed — false. */
    fun newerVersion(installed: String?, latest: String?): Boolean {
        fun nums(s: String?): List<Int>? = parseVersion(s.orEmpty())?.substringBefore('-')?.split('.')?.map { it.toIntOrNull() ?: return null }
        val a = nums(installed) ?: return false
        val b = nums(latest) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (y != x) return y > x
        }
        return false
    }

    /**
     * Короткая пометка «как Google определяет регион». Показывается всегда: в диалоге режима,
     * в окне выбора модели и в Терминале, чтобы причина была видна до ошибки, а не после.
     */
    val REGION_NOTE = """
        Как Google определяет регион (смотрит при входе и при каждом запросе):
        • страна аккаунта — страна в условиях Google: policies.google.com/terms;
        • страна платёжного профиля — pay.google.com;
        • возраст 18+ — myaccount.google.com/age-verification;
        • IP-адрес, с которого идёт запрос: нужен VPN с выходом в поддерживаемой стране (Google смотрит и IPv4, и IPv6);
        • если в настройках OpenCode указан HTTP-прокси, agy идёт через него, а не через VPN.
        Если аккаунт в Германии, а ошибка осталась, — проверь страну в условиях Google и в pay.google.com, потом выйди из аккаунта и войди снова. Терминал → «Antigravity: проверка» покажет, применён ли патч и какой IP видит сеть.
    """.trimIndent()

    /** Почему Google не пускает из региона и что проверить. Используется в ошибках и подсказках. */
    val REGION_HINT = """
        Google проверяет два условия сразу:
        1) страна аккаунта: страна в условиях Google (policies.google.com/terms), страна платёжного профиля (pay.google.com) и возраст 18+ (myaccount.google.com/age-verification);
        2) IP-адрес, с которого идёт запрос: страну выхода смотрят и при входе, и при каждом запросе.

        Патч AI Unlocker эту ошибку не снимает: он убирает только клиентскую проверку agy. У патча нет настроек, и он не меняет регион.
        Если аккаунт зарегистрирован в Германии, а ошибка осталась, проверь по порядку:
        • в «Настройки OpenCode → HTTP-прокси» пусто? Если там указан прокси, agy (как и остальные программы в Linux) идёт через него вместо VPN. Прокси должен быть в поддерживаемой стране, иначе очисти поле;
        • включи VPN с выходом в поддерживаемой стране и проверь IP: Терминал → «Antigravity: проверка» покажет IPv4 и IPv6. Если IPv4 и IPv6 из разных стран, Google может увидеть IPv6 из неподдерживаемой страны;
        • Google часто считает адреса VPN и дата-центров неподдерживаемыми, даже если сайты показывают нужную страну. Тогда попробуй другой VPN (с домашним, а не серверным адресом) или мобильный интернет;
        • открой policies.google.com/terms — какая там страна; если не та, отправь форму смены страны: policies.google.com/country-association-form;
        • открой pay.google.com — страна платёжного профиля тоже должна быть поддерживаемой;
        • выйди из аккаунта (Терминал → «Antigravity: выйти» или модель → «Выйти из аккаунта») и войди снова;
        • после смены страны Google может пускать не сразу, а через несколько дней.
    """.trimIndent()

    /** Клиентская проверка agy: патч AI Unlocker не действует на запускаемый файл (agy обновился или в PATH другой файл). */
    val CLIENT_HINT = """
        Это клиентская проверка agy («Eligibility check failed… not currently available in your location»): agy отказал сам, ещё до запроса к Google. Дело не в VPN и не в регионе аккаунта — не действует патч AI Unlocker на тот файл agy, который сейчас запускается (agy обновился или в PATH лежит другой файл).

        Что сделать:
        • Терминал → «Antigravity: проверка» — там видно, к какому файлу agy применён патч;
        • Терминал → «Antigravity: патч Unlocker» — применить патч заново;
        • затем выйди («Antigravity: выйти») и войди снова («Antigravity: войти»).
        Если проверка пишет «сигнатура патча не найдена», значит Google поменял проверку в новой версии agy.
    """.trimIndent()

    /** Текст ошибки про проверку аккаунта Google (403 VALIDATION_REQUIRED / Verification Required). */
    val VERIFY_HINT = """
        Google требует подтвердить аккаунт (403 VALIDATION_REQUIRED, «Verification Required»). Это проверка на стороне Google, а не сбой установки: патч AI Unlocker её не снимает, VPN и выбор модели тут ни при чём.

        Что сделать:
        • открой ссылку подтверждения в браузере под тем же Google-аккаунтом — лучше на телефоне или планшете, где этот аккаунт уже добавлен;
        • если на странице есть «Попробовать другой способ», выбери проверку на устройстве, QR или видео-селфи: SMS на короткий номер Google часто не доходит;
        • после подтверждения подожди 5–10 минут, затем выйди из аккаунта (Терминал → «Antigravity: выйти») и войди снова (Терминал → «Antigravity: войти»);
        • если ошибка осталась — отзови доступ Antigravity на myaccount.google.com/permissions, подожди 15 минут и войди заново. Если Google снова требует проверку, попробуй другой личный Google-аккаунт: известная ошибка Google — результат проверки не сохраняется.
    """.trimIndent()

    /**
     * Ставит официальный CLI через установщик с antigravity.google, кладёт настоящий бинарник
     * в /usr/local/libexec/agy и обёртку в /usr/local/bin/agy. На ARM64 без LSE (нет `atomics`
     * в /proc/cpuinfo) или если прямой запуск падает с Illegal instruction, ставит qemu-aarch64
     * и запускает agy через него. В конце печатает «код установки: 0» или «код установки: 1».
     */
    fun command(): String = installScript(update = false)

    /**
     * Обновление: запоминает старую версию, сохраняет старый agy в резервную копию, убирает
     * его с прежних мест и ставит свежий тем же официальным установщиком. Если установка не
     * удалась (сеть, VPN), старый agy возвращается на место. После успешной установки
     * печатает «было: … → стало: …» и удаляет резервную копию.
     * Официальный установщик сам не обновляет agy: он видит ~/.local/bin/agy и выходит.
     */
    fun updateCommand(): String = installScript(update = true)

    private fun installScript(update: Boolean): String =
        SCRIPT
            .replace("§TITLE§", if (update) "обновление" else "установка")
            .replace("§VERB§", if (update) "обновлён" else "установлен")
            .replace("§MIN§", if (update) "2048000" else "1024000")
            .replace("§NEEDTEXT§", if (update)
                "для обновления нужно около 1600 МБ (копия старого agy ~330 МБ, новый agy 323 МБ и запас), резервная копия ещё не создана и старый agy не тронут"
            else
                "для установки нужно около 1000 МБ (сам agy весит 323 МБ)")
            .replace("§PRELUDE§", if (update) UPDATE_PRELUDE else "")
            .replace("§FINALE§", if (update) UPDATE_FINALE else "")
            .replace('§', '$')

    /**
     * Вход без браузера: печатает ссылку и ждёт код подтверждения в Терминале.
     * Сначала выходим из прежнего аккаунта: без выхода agy часто оставляет старый вход
     * и в браузере не даёт выбрать другой Google-аккаунт, поэтому лимиты остаются от него.
     */
    fun loginCommand(): String =
        "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy logout >/dev/null 2>&1; " +
        "echo \"Прежний вход Antigravity очищен — в браузере выбери нужный Google-аккаунт.\"; " +
        "agy login --no-browser"

    /** Выход из аккаунта Antigravity и очистка сохранённых ключей. */
    fun logoutCommand(): String = "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy logout"

    /** Команда для Терминала: какой agy запускается, применён ли патч, какой прокси и IP выхода. */
    fun checkCommand(): String = CHECK_SCRIPT.replace('§', '$')

    /** Команда для чата: получить IPv4 и IPv6 с ipinfo.io, чтобы показать страну при ошибке региона. */
    fun ipCommand(): String = IP_SCRIPT.replace('§', '$')

    /**
     * Возврат старого agy после сорванного обновления: копия .agy-backup осталась, а agy нет.
     * Запускается при старте приложения; если agy на месте, ничего не делает.
     */
    fun recoverCommand(): String = RECOVER_SCRIPT.replace('§', '$')
    private val RECOVER_SCRIPT = """
BACKUP=/usr/local/libexec/.agy-backup
[ -f "§BACKUP/ready" ] || exit 0
if [ -f /usr/local/libexec/agy ] || [ -f "§HOME/.local/bin/agy" ]; then exit 0; fi
echo "Найдена копия старого agy от прерванного обновления — возвращаю на место."
rm -f "§HOME/.local/bin/agy" /usr/local/libexec/agy /usr/local/bin/agy /usr/local/libexec/agy-qemu /usr/local/libexec/agy-unlocker.stamp
F="§BACKUP/real"
if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy 2>/dev/null || true; fi
F="§BACKUP/link"
if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/bin/agy 2>/dev/null || true; fi
F="§BACKUP/home"
if [ -e "§F" ] || [ -L "§F" ]; then mkdir -p "§HOME/.local/bin"; cp -a "§F" "§HOME/.local/bin/agy" 2>/dev/null || true; fi
F="§BACKUP/qemu"
if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy-qemu 2>/dev/null || true; fi
F="§BACKUP/stamp"
if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy-unlocker.stamp 2>/dev/null || true; fi
rm -rf "§BACKUP"
echo "старый agy возвращён после прерванного обновления"
""".trimIndent()

    /**
     * Флаги headless-запуска agy: без --dangerously-skip-permissions инструменты в `agy -p`
     * отклоняются, и агент может бесконечно пытаться их вызвать.
     *
     * --print-timeout не ставим: с ним agy обрывает ход по времени и завершает фоновые
     * задачи. На телефоне сборка (Gradle, слияние DEX) идёт дольше 10 минут, поэтому ход
     * обрывался, а файлы оставались недоделанными. Без --print-timeout agy (1.5.0+) ждёт
     * фоновые задачи до конца; предел времени держит PocketCode (только молчание 30 мин,
     * общего лимита нет: пока agy присылает шаги, он может работать сколько нужно).
     */
    const val RUN_FLAGS = "--dangerously-skip-permissions "

    /** Прежние флаги с --print-timeout: нужны только для разбора старых строк и тестов. */
    const val LEGACY_RUN_FLAGS = "--dangerously-skip-permissions --print-timeout 10m "

    /** Старый agy не знает флагов запуска: возвращает true, если ошибка именно про них. */
    fun unknownRunFlag(raw: String): Boolean {
        val s = raw.lowercase()
        val flagErr = s.contains("flag provided but not defined") || s.contains("flags provided but not defined") ||
            s.contains("unknown flag") || s.contains("unknown option") || s.contains("unknown argument") ||
            s.contains("unrecognized flag") || s.contains("invalid flag") || s.contains("no such flag") ||
            s.contains("flag needs an argument")
        if (!flagErr) return false
        return listOf("print-timeout", "dangerously-skip-permissions", "effort", "agent", "settings", "sandbox", "mode")
            .any { s.contains(it) }
    }

    /**
     * agy не знает выбранную модель: она устарела (была в старой версии agy или в другом аккаунте)
     * либо недоступна этому аккаунту. Ошибка agy: «invalid model selection … is not recognized as
     * a known model or custom model in settings».
     */
    fun unknownModel(raw: String): Boolean {
        val s = raw.lowercase()
        return s.contains("invalid model selection") || s.contains("is not recognized as a known model") ||
            s.contains("not recognized as a known model") || s.contains("unknown model") ||
            s.contains("model not found")
    }

    /** Объяснение ошибки «модель не найдена в agy» или null, если это другая ошибка. */
    fun unknownModelHint(raw: String, model: String = ""): String? {
        if (!unknownModel(raw)) return null
        val m = model.trim()
        return "agy не знает модель" + (if (m.isNotEmpty()) " «$m»" else "") +
            ": её нет в списке `agy models` для этого аккаунта или её убрали из новой версии agy. " +
            "PocketCode сбрасывает выбор на модель по умолчанию и повторяет запрос без --model. " +
            "Выбери доступную модель в списке (кнопка с моделью в чате) или оставь «модель по умолчанию»."
    }

    /**
     * agy не принял сохранённый вход: «timed out waiting for authentication», «Please sign in» и подобные.
     * Бывает, когда сессия agy устарела или вход одновременно обновляли несколько процессов agy,
     * даже если `agy login --status` ещё показывает вход.
     */
    fun authTimedOutHint(raw: String): String? {
        val s = raw.lowercase()
        val hit = s.contains("timed out waiting for authentication") || s.contains("authentication timed out") ||
            s.contains("login timed out") || s.contains("waiting for authentication") ||
            s.contains("please sign in") || s.contains("please log in") ||
            s.contains("not signed in") || s.contains("not logged in") || s.contains("unauthenticated")
        if (!hit) return null
        return "Antigravity не принял сохранённый вход: agy не смог подтвердить аккаунт " +
            "(обычно «timed out waiting for authentication»). Так бывает, если сессия agy устарела " +
            "или вход одновременно обновляли несколько команд agy. PocketCode уже повторил запрос сам; " +
            "если ошибка осталась — нажми «Antigravity: войти», открой ссылку и введи код подтверждения. " +
            "Нужен VPN в поддерживаемой стране."
    }

    /** Убирает один флаг и его значение из строки флагов. */
    private fun dropFlag(current: String, name: String): String {
        val tokens = current.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t == "--$name") {
                i += if (i + 1 < tokens.size && !tokens[i + 1].startsWith("--")) 2 else 1
                continue
            }
            if (t.startsWith("--$name=")) { i++; continue }
            out += t; i++
        }
        val joined = out.joinToString(" ")
        return when {
            joined.isEmpty() -> ""
            current.endsWith(" ") -> "$joined "
            else -> joined
        }
    }

    /**
     * Следующие флаги после ошибки «неизвестный флаг»: убираем только тот флаг, который
     * не знает старый agy (--print-timeout, --effort, --agent, --settings или
     * --dangerously-skip-permissions). Если ошибка не про флаги — возвращает current.
     */
    fun nextRunFlags(current: String, raw: String): String {
        if (!unknownRunFlag(raw)) return current
        val s = raw.lowercase()
        if (s.contains("dangerously-skip-permissions")) return ""
        if (s.contains("print-timeout")) return dropFlag(current, "print-timeout")
        for (f in listOf("effort", "agent", "settings", "sandbox", "mode")) if (s.contains(f)) return dropFlag(current, f)
        return current
    }

    /** Число токенов с пробелами: 13 051, 1 048 576. */
    fun tokens(n: Int): String {
        if (n <= 0) return "0"
        return n.toString().reversed().chunked(3).joinToString(" ").reversed()
    }

    /** Сколько токенов реально ушло в модель на шаге: вход + кэш промпта. Это и есть размер контекста. */
    fun contextTokens(input: Int, cacheRead: Int, cacheWrite: Int = 0): Int =
        input.coerceAtLeast(0) + cacheRead.coerceAtLeast(0) + cacheWrite.coerceAtLeast(0)

    /** Человеческое объяснение инструмента agy: чем модель занимается. Пусто для пустого имени. */
    fun describeTool(toolName: String): String {
        val n = toolName.trim().lowercase(java.util.Locale.ROOT)
        if (n.isEmpty()) return ""
        return when {
            n == "run_command" || n == "bash" || n == "shell" || n == "execute_command" -> "запускает команду"
            n == "view_file" || n == "read_file" || n == "read_file_content" -> "читает файл"
            n == "write_to_file" || n == "write_file" || n == "create_file" -> "пишет файл"
            n == "replace_file_content" || n == "multi_replace_file_content" || n == "edit_file" ||
                n == "apply_patch" || n == "sed_file" -> "правит файл"
            n == "list_dir" || n == "list_directory" || n == "list_files" -> "смотрит папку"
            n == "find_by_name" || n == "find_files" || n == "glob" -> "ищет файлы"
            n == "grep_search" || n == "search_files" || n == "code_search" || n == "grep" -> "ищет в файлах"
            n == "search_web" || n == "web_search" -> "ищет в интернете"
            n.startsWith("read_url") || n == "fetch_url" || n == "open_url" -> "читает страницу в интернете"
            n.startsWith("browser_") -> "работает в браузере"
            n == "invoke_subagent" || n == "manage_subagents" -> "запускает помощника (подагента)"
            n == "ask_question" || n == "ask_user" -> "задаёт вопрос"
            n == "schedule" || n == "manage_task" -> "управляет фоновой задачей"
            n == "finish" -> "завершает задачу"
            n == "call_mcp_tool" || n.startsWith("mcp_") -> "вызывает инструмент MCP-сервера"
            n.contains("command") || n.contains("shell") -> "выполняет команду"
            n.contains("search") || n.contains("grep") || n.contains("find") -> "ищет"
            n.contains("write") || n.contains("edit") || n.contains("replace") || n.contains("patch") -> "меняет файлы"
            n.contains("read") || n.contains("view") -> "читает"
            n.contains("list") -> "смотрит список"
            else -> "работает инструментом"
        }
    }

    /** Человеческое объяснение типа шага agy (step_type). */
    fun describeStep(stepType: String): String = when (stepType.trim().lowercase(java.util.Locale.ROOT)) {
        "agent_response" -> "думает и пишет ответ"
        "tool" -> "работает с инструментом"
        "subagent" -> "работает помощник (подагент)"
        "system_message" -> "служебное сообщение"
        "checkpoint" -> "сжимает историю (чекпойнт)"
        "user_input" -> "принял запрос"
        "finish" -> "завершает задачу"
        else -> ""
    }

    /** Строка шага с пояснением: «читает файл: read_file — /work/a.py · 1.2 с». */
    fun toolLine(mark: String, toolName: String, toolDetail: String, duration: String = ""): String {
        val name = toolName.trim().ifBlank { "инструмент" }
        val d = toolDetail.trim()
        val raw = name + if (d.isNotEmpty()) " — $d" else ""
        val desc = describeTool(toolName)
        val head = if (desc.isNotEmpty()) "$desc: $raw" else raw
        return "$mark $head$duration"
    }

    /** Короткая строка из ответа ipinfo.io: адрес, страна, город и провайдер. */
    fun parseIpInfo(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val o = runCatching { org.json.JSONObject(t) }.getOrNull()
            ?: return t.lineSequence().firstOrNull()?.trim()?.take(160)?.ifBlank { null }
        val ip = o.optString("ip").trim()
        if (ip.isEmpty()) return null
        val cc = o.optString("country").trim()
        val country = if (cc.isNotEmpty()) {
            runCatching {
                val name = java.util.Locale("", cc).getDisplayCountry(java.util.Locale("ru"))
                if (name.isNotBlank() && !name.equals(cc, ignoreCase = true)) "$name ($cc)" else cc
            }.getOrNull() ?: cc
        } else ""
        val city = o.optString("city").trim()
        val region = o.optString("region").trim()
        val place = listOf(city, region).filter { it.isNotEmpty() }.distinct().joinToString(", ")
        val org = o.optString("org").trim()
        return listOf(ip, country, place, org).filter { it.isNotEmpty() }.joinToString(" — ")
    }

    /** Отчёт об IP выхода по выводу ipCommand(): IPv4 и IPv6 со страной, как в кнопке проверки. */
    fun ipReport(output: String): String {
        val lines = output.lines()
        fun section(tag: String): String {
            val i = lines.indexOfFirst { it.trim() == tag }
            if (i < 0) return "не проверено"
            val body = lines.drop(i + 1).takeWhile { !it.startsWith("@@") }.joinToString("\n").trim()
            return parseIpInfo(body) ?: "не удалось проверить"
        }
        return "IP выхода сейчас (так видит сеть):\nIPv4: " + section("@@IPv4") + "\nIPv6: " + section("@@IPv6") +
            "\nЕсли IPv4 и IPv6 из разных стран или не из поддерживаемой страны — Google видит этот адрес."
    }

    private val IP_SCRIPT = """
echo "@@IPv4"
if command -v curl >/dev/null 2>&1; then
  curl -4 -fsS --max-time 8 https://ipinfo.io/json 2>&1 | tr -d '\n' | cut -c1-400; echo
else
  echo "curl не установлен"
fi
echo "@@IPv6"
if command -v curl >/dev/null 2>&1; then
  curl -6 -fsS --max-time 8 https://ipinfo.io/json 2>&1 | tr -d '\n' | cut -c1-400; echo
else
  echo "curl не установлен"
fi
""".trimIndent()

    /**
     * Режимы работы агента для `--mode`. Пусто — как в настройках agy.
     * Усилие (effort) отдельно не задаём: в `agy models` это уже часть модели
     * (gemini-4-neon-low, claude-opus-5-5-high), а на Orchestrator --effort не действует.
     */
    val MODES = listOf("accept-edits", "auto", "plan")
    fun modeLabel(m: String): String = when (m) {
        "" -> "по умолчанию"
        "accept-edits" -> "принимать правки"
        "auto" -> "авто"
        "plan" -> "только план"
        else -> m
    }

    /** Подробность вывода агента (verbosity в settings agy). */
    val VERBOSITIES = listOf("high", "medium", "low")
    fun verbosityLabel(v: String): String = when (v) {
        "" -> "по умолчанию"
        "high" -> "подробно"
        "medium" -> "средне"
        "low" -> "кратко"
        else -> v
    }

    /** Модель для orchestrator.planner / orchestrator.executor: slug или подпись из agy models. */
    fun orchestratorModel(v: String): String {
        val t = v.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 80) return ""
        return if (t.all { c -> c.isLetterOrDigit() || c in "-_./: ()" }) t else ""
    }

    /**
     * Сессионные настройки agy одной строкой JSON для `--settings`: модель-провайдер Gemini,
     * роли оркестратора, размышления, доступ вне проекта, подробность вывода и AI-кредиты.
     * null — задавать нечего. Null-поля не пишем: остаются значения из settings.json agy.
     */
    fun sessionSettings(
        geminiProvider: Boolean = false,
        planner: String = "",
        executor: String = "",
        showThinking: Boolean = false,
        allowNonWorkspace: Boolean = false,
        verbosity: String = "",
        g1Credits: Boolean = false,
    ): String? {
        val o = org.json.JSONObject()
        if (geminiProvider) o.put("modelProvider", "gemini")
        val pl = orchestratorModel(planner)
        val ex = orchestratorModel(executor)
        if (pl.isNotEmpty() || ex.isNotEmpty()) {
            val orch = org.json.JSONObject()
            if (pl.isNotEmpty()) orch.put("planner", pl)
            if (ex.isNotEmpty()) orch.put("executor", ex)
            o.put("orchestrator", orch)
        }
        if (showThinking) o.put("showThinking", true)
        if (allowNonWorkspace) o.put("allowNonWorkspaceAccess", true)
        if (verbosity in VERBOSITIES) o.put("verbosity", verbosity)
        if (g1Credits) o.put("useG1Credits", true)
        return if (o.length() == 0) null else o.toString()
    }

    /**
     * Одно событие потока `agy --output-format stream-json`.
     * done — пришло финальное событие `result`: ответ готов, процесс agy может ещё ждать ввода.
     */
    data class Event(
        val conversationId: String? = null,
        val textDelta: String = "",
        val answer: String? = null,
        val error: String? = null,
        val done: Boolean = false,
        val stepType: String = "",
        val state: String = "",
        val toolName: String = "",
        val toolDetail: String = "",
        val stepIndex: Int = -1,
        val durationSeconds: Double = 0.0,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val thinkingTokens: Int = 0,
        /** Прочитано из кэша промпта: входит в контекст вместе с inputTokens. */
        val cacheReadTokens: Int = 0,
        /** Записано в кэш промпта (если agy присылает это поле). */
        val cacheWriteTokens: Int = 0,
        val deniedActions: List<String> = emptyList(),
        val finishedReason: String = "",
        /** Папка, которую agy считает рабочей (из события init). */
        val cwd: String = "",
        /** Режим прав agy: always-proceed при --dangerously-skip-permissions. */
        val permissionMode: String = "",
        /** Сколько инструментов agy доступно в этом запуске (из init). */
        val toolsCount: Int = 0,
    )

    /** Запрос про видео: расширение видеофайла или слова «видео», «ролик», «кадр», ffmpeg. */
    private val VIDEO_TASK = Regex("""\.(?:mp4|mov|mkv|webm|m4v|3gp|avi)\b|видео|видеоролик|ролик|клип|кадр|ffmpeg|video""", RegexOption.IGNORE_CASE)

    fun isVideoTask(text: String): Boolean = VIDEO_TASK.containsMatchIn(text.lowercase())

    /** Подсказка для agy: как посмотреть видео через заранее установленный ffmpeg. */
    val VIDEO_HINT = """
        [В этой среде есть ffmpeg. Видео нельзя прочитать как текст через read_file: это двоичный файл. Чтобы увидеть содержимое видео, извлеки кадры через ffmpeg и открой их инструментом чтения:
        mkdir -p /work/.pocketcode/frames
        ffmpeg -y -nostdin -loglevel error -i "/work/путь/к/видео.mp4" -vf "fps=1/5,scale=720:-2" /work/.pocketcode/frames/frame_%03d.jpg
        Затем прочитай нужные JPG-кадры через read_file. Для длинного ролика сначала узнай длительность (ffmpeg -i ...) и выбери 6–12 кадров равномерно по всему видео. Если нужно понять речь или звук, извлеки аудио или используй другие доступные инструменты.]
    """.trimIndent()

    /** Текст ответа из потока: финальный response, иначе уже накопленный текст шагов. */
    fun pickAnswer(answer: String?, shown: String, plain: String, ok: Boolean): String {
        val a = answer.orEmpty().trim()
        if (a.isNotEmpty()) return a
        val s = shown.trim()
        if (s.isNotEmpty()) return s
        return if (ok) plain.trim() else ""
    }

    /**
     * Лимит Antigravity на сторонние модели (Claude и GPT) исчерпан. Это общий лимит аккаунта
     * Antigravity (у Claude/GPT свой 5-часовой и недельный лимит, у Gemini — отдельный).
     * Один шаг с огромным контекстом может забрать почти весь лимит: agy каждый раз
     * отправляет модели всю беседу.
     */
    val LIMIT_HINT = """
        Кончился лимит Antigravity на сторонние модели (Claude и GPT). Это лимит аккаунта Antigravity, а не ошибка PocketCode: у Claude и GPT свои 5-часовой и недельный лимиты, у Gemini — отдельные.

        Почему «сгорел за один запрос»: agy на каждом шаге заново отправляет модели всю беседу. Если вход одного шага вырос до сотен тысяч токенов (беседа долго росла), такой шаг тратит почти весь 5-часовой лимит.

        Что сделать:
        • переключись на модель Gemini в списке моделей Antigravity — её лимит отдельный (в «Antigravity: настройки» → «Лимиты (agy usage)» видно остаток по каждой семье моделей);
        • дождись сброса — время окончания есть в тексте ошибки («Resets in …»);
        • Antigravity сам сжимает длинную беседу в сводку (чекпойнт), когда контекст подходит к пределу, — отдельно сжимать ничего не нужно; это включает настройка «Сжимать контекст беседы» в «Antigravity: настройки», начать новую беседу можно вручную — «Новый чат» или /new;
        • не продолжай разросшуюся беседу после исчерпания лимита: каждый шаг снова тратит токены.
    """.trimIndent()

    /** Текст ошибки про исчерпанный лимит сторонних моделей (Claude/GPT) → объяснение или null. */
    fun thirdPartyLimitHint(output: String): String? {
        val s = output.lowercase()
        val hit = s.contains("third-party usage limit") || s.contains("third party usage limit") ||
            (s.contains("usage limit reached") && (s.contains("5-hour") || s.contains("weekly") ||
                s.contains("claude") || s.contains("gpt")))
        return if (hit) LIMIT_HINT else null
    }

    /** Объяснение, если agy заблокировал инструменты правами (denied_actions) и ответ пустой. */
    fun deniedHint(actions: List<String>): String? {
        if (actions.isEmpty()) return null
        return "agy не выполнил действия из-за прав: " + actions.joinToString(", ") +
            ". В чате PocketCode запускает agy с флагом --dangerously-skip-permissions; если в этой версии agy флага нет, разреши действия в ~/.gemini/antigravity-cli/settings.json (permissions.allow) или обнови agy."
    }

    /** Имена своих агентов из вывода `agy agents`. */
    fun parseAgents(output: String): List<String> {
        val out = ArrayList<String>()
        for (line in output.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val first = t.split('\t')[0].trim().split(Regex("\\s+"))[0].trim()
            if (first.isEmpty() || first.length > 60) continue
            if (!first.all { it.isLetterOrDigit() || it in "-_." }) continue
            val low = t.lowercase()
            if (low.startsWith("error") || low.startsWith("warning") || low.contains("no custom agents") || low.contains("не найдено")) continue
            if (out.none { it.equals(first, ignoreCase = true) }) out += first
        }
        return out
    }

    /** Короткое описание параметров инструмента из step_update (команда или путь), одна строка. */
    private fun toolDetail(info: org.json.JSONObject?): String {
        val params = info?.optJSONObject("parameters") ?: return ""
        val keys = listOf("CommandLine", "command", "Command", "Path", "path", "FilePath", "file_path", "TargetFile", "AbsolutePath", "Query", "query", "URL", "url")
        for (k in keys) {
            val v = params.optString(k).trim()
            if (v.isNotEmpty()) return v.replace(Regex("\\s+"), " ").take(120)
        }
        for (k in params.keys()) {
            val v = params.optString(k).trim()
            if (v.isNotEmpty()) return v.replace(Regex("\\s+"), " ").take(120)
        }
        return ""
    }

    /**
     * Разбирает одну строку NDJSON. Возвращает null для строк, которые событиями не являются
     * (служебный текст, сообщения об ошибках).
     */
    fun parseEvent(line: String): Event? {
        val t = line.trim()
        if (!t.startsWith("{")) return null
        val o = runCatching { org.json.JSONObject(t) }.getOrNull() ?: return null
        val topId = o.optString("conversation_id").takeIf { it.isNotBlank() }
        return when (o.optString("event")) {
            "init" -> {
                val i = o.optJSONObject("init")
                Event(
                    conversationId = topId,
                    cwd = i?.optString("cwd").orEmpty().trim(),
                    permissionMode = i?.optString("permission_mode").orEmpty().trim(),
                    toolsCount = i?.optJSONArray("tools")?.length() ?: 0,
                )
            }
            "step_update" -> {
                val s = o.optJSONObject("step_update") ?: return Event(conversationId = topId)
                val type = s.optString("step_type").trim()
                val info = s.optJSONObject("tool_info")
                val tool = s.optString("tool_name").trim().ifBlank { info?.optString("name").orEmpty().trim() }
                val state = s.optString("state").trim().uppercase()
                val usage = s.optJSONObject("usage")
                fun tk(k: String) = usage?.optInt(k, 0) ?: 0
                val cacheWrite = tk("cache_creation_tokens") + tk("cache_creation_input_tokens")
                val subs = s.optJSONObject("subagent_info")?.optJSONArray("subagents")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        val so = arr.optJSONObject(i) ?: return@mapNotNull null
                        val role = so.optString("role").trim()
                        val tn = so.optString("type_name").trim()
                        listOf(tn, role).filter { it.isNotEmpty() }.joinToString(" — ").ifBlank { null }
                    }
                }.orEmpty()
                val detail = when {
                    type == "tool" -> toolDetail(info)
                    subs.isNotEmpty() -> subs.joinToString(", ").take(120)
                    else -> ""
                }
                Event(
                    conversationId = s.optString("conversation_id").takeIf { it.isNotBlank() } ?: topId,
                    // Текст ответа идёт только от шагов agent_response; остальное — служебные шаги.
                    // В разных версиях agy поле называется text_delta или text.
                    textDelta = if (type.isEmpty() || type == "agent_response")
                        s.optString("text_delta").ifEmpty { s.optString("text") }.orEmpty()
                    else "",
                    stepType = type,
                    state = state,
                    toolName = tool,
                    toolDetail = detail,
                    stepIndex = s.optInt("step_index", -1),
                    durationSeconds = s.optDouble("duration_seconds", 0.0).takeIf { it.isFinite() && it >= 0 } ?: 0.0,
                    inputTokens = tk("input_tokens"),
                    outputTokens = tk("output_tokens"),
                    thinkingTokens = tk("thinking_tokens"),
                    cacheReadTokens = tk("cache_read_tokens"),
                    cacheWriteTokens = cacheWrite,
                )
            }
            "result" -> {
                val r = o.optJSONObject("result") ?: return Event(conversationId = topId, done = true)
                val status = r.optString("status").trim()
                val ok = status.isEmpty() || status.equals("SUCCESS", ignoreCase = true)
                val response = r.optString("response")
                var err = r.optString("error").trim()
                if (err.isEmpty() && !ok) err = response.trim().ifBlank { status }
                val usage = r.optJSONObject("usage")
                val cacheWrite = (usage?.optInt("cache_creation_tokens", 0) ?: 0) + (usage?.optInt("cache_creation_input_tokens", 0) ?: 0)
                val denied = r.optJSONArray("denied_actions")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        val d = arr.optJSONObject(i) ?: return@mapNotNull null
                        d.optString("action").trim().ifBlank { d.optString("display_name").trim() }.ifBlank { null }
                    }
                }.orEmpty().distinct()
                Event(
                    conversationId = r.optString("conversation_id").takeIf { it.isNotBlank() } ?: topId,
                    answer = response,
                    error = err.takeIf { it.isNotBlank() },
                    done = true,
                    state = status.uppercase(),
                    inputTokens = usage?.optInt("input_tokens", 0) ?: 0,
                    outputTokens = usage?.optInt("output_tokens", 0) ?: 0,
                    thinkingTokens = usage?.optInt("thinking_tokens", 0) ?: 0,
                    cacheReadTokens = usage?.optInt("cache_read_tokens", 0) ?: 0,
                    cacheWriteTokens = cacheWrite,
                    deniedActions = denied,
                    finishedReason = r.optString("finished_reason").trim(),
                )
            }
            else -> null
        }
    }

    /**
     * Запрос agy неудачен: пустой ответ, ненулевой код или result со статусом не SUCCESS
     * (даже если текст ошибки лежит в response и пришёл код 0).
     */
    fun runFailed(body: String, code: Int, eventError: String?): Boolean =
        body.isBlank() || code != 0 || !eventError.isNullOrBlank()

    /**
     * agy сам оборвал ход по --print-timeout (10 минут) и завершил фоновые задачи:
     * возвращает объяснение или null. Так было в старых версиях PocketCode; сообщение
     * осталось на случай, если флаг всё же передали или agy остановился сам.
     */
    fun printTimeoutHint(raw: String): String? {
        val s = raw.lowercase()
        val hit = s.contains("print timeout") || s.contains("finished_reason\":\"print_timeout\"") ||
            s.contains("finished_reason\": \"print_timeout\"")
        if (!hit) return null
        return "agy остановился по лимиту времени --print-timeout и завершил фоновые задачи (сборку, тесты). Задача осталась незаконченной: файлы могли сохраниться только частично. В этой версии PocketCode лимит снят — отправь «Продолжить ответ» или повтори запрос."
    }

    /**
     * Служебная строка agy (не JSON): таймаут, ожидание фоновой задачи, остановка
     * фоновых задач, ошибка. Возвращает короткую подпись для прогресса или null.
     */
    fun serviceNote(line: String): String? {
        val t = line.trim()
        if (t.isEmpty()) return null
        val low = t.lowercase()
        return when {
            low.contains("print timeout") -> "⏱ лимит времени agy истёк"
            low.contains("root agent idle") && low.contains("background task") -> "⏳ ждёт фоновую задачу агента…"
            low.contains("waiting for") && low.contains("background task") -> "⏳ ждёт фоновую задачу агента…"
            low.contains("terminating") && low.contains("background task") -> "⏹ фоновые задачи остановлены"
            low.startsWith("agy_error:") || low.startsWith("error:") -> "⚠️ ошибка agy"
            else -> null
        }
    }

    /** Строка прогресса под текстом ответа: что agy делает прямо сейчас (один шаг, а не весь лог). */
    fun progressLine(toolName: String, toolDetail: String): String {
        val name = toolName.trim().ifBlank { "инструмент" }
        val d = toolDetail.trim()
        val raw = name + (if (d.isNotEmpty()) " — " + d else "")
        val desc = describeTool(toolName)
        return "⏳ Antigravity: " + (if (desc.isNotEmpty()) desc + " · " else "") + raw + "…"
    }

    /** Время словами: «45 с», «2 мин 10 с», «1 ч 5 мин». */
    fun elapsed(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0)
        return when {
            s < 60 -> "$s с"
            s < 3600 -> "${s / 60} мин ${s % 60} с"
            else -> "${s / 3600} ч ${(s % 3600) / 60} мин"
        }
    }

    /** Модель из `agy models`: slug для `--model` и подпись для списка. */
    data class Model(val id: String, val name: String)

    /** ANSI-последовательности (цвета, курсор), которые agy может писать в вывод. */
    private val ANSI_ESC = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")

    /** Текст без ANSI-последовательностей и управляющих символов (кроме перевода строки и табуляции). */
    fun stripAnsi(text: String): String =
        ANSI_ESC.replace(text, "").replace("\r", "").filter { it == '\n' || it == '\t' || it.code >= 32 }

    /** Строка «id  Название» с разделением двумя и более пробелами (если agy перестал ставить табуляцию). */
    private val SPACED_MODEL = Regex("""^(\S+)\s{2,}(.+)$""")

    /** Проверка строки модели: slug без пробелов и не длиннее 80 символов, название не пустое. */
    private fun validModel(id: String, name: String): Boolean =
        id.isNotEmpty() && name.isNotEmpty() && id.length <= 80 && name.length <= 80 &&
            id.all { it.isLetterOrDigit() || it in "-_./:" }

    /**
     * Разбирает вывод `agy models`: одна модель на строку, slug и подпись через табуляцию
     * (например, «gemini-3.8-flash-high<TAB>Gemini 3.8 Flash (High)»). Если табуляции нет,
     * принимает разделение двумя и более пробелами.
     * Строки прогресса «Fetching available models…» и ошибки входа пропускаем.
     */
    fun parseModels(output: String): List<Model> {
        val out = ArrayList<Model>()
        for (rawLine in stripAnsi(output).lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val tab = line.indexOf('\t')
            val id: String
            val name: String
            if (tab > 0) {
                id = line.substring(0, tab).trim()
                name = line.substring(tab + 1).trim()
            } else {
                val m = SPACED_MODEL.find(line) ?: continue
                id = m.groupValues[1].trim()
                name = m.groupValues[2].trim()
            }
            if (!validModel(id, name)) continue
            if (out.none { it.id == id }) out += Model(id, name)
        }
        return out
    }

    /**
     * Разбирает `agy --output-format json models`: модели лежат в command.data.models
     * (id и label); если их там нет — разбирает строку response как обычный `agy models`.
     * Нужен, когда текстовый вывод agy изменился или не распознался.
     */
    fun parseModelsJson(output: String): List<Model> {
        val text = stripAnsi(output)
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        val obj = runCatching { org.json.JSONObject(text.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        val arr = obj.optJSONObject("command")?.optJSONObject("data")?.optJSONArray("models")
        if (arr != null) {
            val out = ArrayList<Model>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val name = o.optString("label").ifBlank { o.optString("name") }.trim()
                if (!validModel(id, name)) continue
                if (out.none { it.id == id }) out += Model(id, name)
            }
            if (out.isNotEmpty()) return out
        }
        return parseModels(obj.optString("response"))
    }

    /**
     * Короткая причина, почему `agy models` не дал списка: без ANSI-кодов, без строки
     * прогресса «Fetching available models…». Пусто — в выводе нет ничего, кроме прогресса.
     */
    fun modelsFailureNote(output: String): String {
        val lines = stripAnsi(output).lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .filterNot { it.startsWith("Fetching available models", ignoreCase = true) }.toList()
        if (lines.isEmpty()) return ""
        val err = lines.firstOrNull {
            val l = it.lowercase()
            l.startsWith("error") || l.contains("error:") || l.contains("denied") || l.contains("sign in") ||
                l.contains("invalid") || l.contains("no models") || l.contains("failed") || l.contains("timeout")
        } ?: lines.last()
        return err.take(300)
    }

    /** Первая http(s)-ссылка в выводе (например, ссылка входа из `agy login --no-browser`). */
    fun urlFrom(output: String): String? {
        val m = Regex("""https?://[^\s"'<>\\]+""").find(output) ?: return null
        return m.value.trimEnd('.', ',', ';', ')', ']', '}')
    }

    /** Признак клиентского отказа agy по проверке доступности аккаунта (не серверной ошибки региона). */
    private fun clientRejected(s: String): Boolean =
        s.contains("eligibility check failed") || s.contains("not eligible for antigravity") ||
            s.contains("account ineligible") || (s.contains("server_oauth.go") && s.contains("ineligible"))

    /** Клиентский отказ agy по проверке доступности аккаунта: возвращает объяснение или null. */
    fun clientEligibilityHint(output: String): String? =
        if (clientRejected(output.lowercase())) CLIENT_HINT else null

    /** Текст серверной ошибки про регион/страну: возвращает объяснение или null, если это не она. */
    fun regionHint(output: String): String? {
        val s = output.lowercase()
        val server = s.contains("unsupported_location") || s.contains("location_not_eligible") ||
            s.contains("user location is not supported") || s.contains("detected location") ||
            s.contains("not available in your country") || s.contains("not supported in your country")
        val generic = s.contains("not currently available in your location")
        val client = clientRejected(s) || s.contains("server_oauth.go")
        return if (server || (generic && !client)) REGION_HINT else null
    }

    /** Ссылка проверки аккаунта, если ошибка про неё; null для остальных ошибок. */
    fun verifyHint(output: String): String? {
        val s = output.lowercase()
        val hit = s.contains("verification required") || s.contains("validation_required") ||
            s.contains("verify your account") || s.contains("complete verification") ||
            s.contains("validation required")
        return if (hit) VERIFY_HINT else null
    }

    /**
     * Ссылка подтверждения аккаунта Google (validation_url / validationUrl / ValidationURL)
     * из вывода agy или его лога. Понимает JSON, JSON внутри строки (с экранированием) и
     * голую Go-структуру. Ссылка принимается только на google.com по https.
     */
    fun validationUrl(text: String): String? {
        val lower = text.lowercase()
        var best: String? = null
        var from = 0
        while (true) {
            val at = lower.indexOf("validation", from)
            if (at < 0) break
            from = at + 1
            val keyLen = when {
                lower.startsWith("validation_url", at) && !isWordAt(lower, at + "validation_url".length) -> "validation_url".length
                lower.startsWith("validationurl", at) && !isWordAt(lower, at + "validationurl".length) -> "validationurl".length
                else -> continue
            }
            val after = at + keyLen
            // После ключа идёт `": "` (JSON) или `=`; у поля validation_url_link_text значения-ссылки нет.
            val head = text.substring(after, minOf(text.length, after + 24))
            val sep = head.indexOfFirst { it == ':' || it == '=' }
            if (sep < 0) continue
            val restStart = after + sep + 1
            val rest = text.substring(restStart, minOf(text.length, restStart + 2048))
            val urlAt = rest.indexOf("https://")
            if (urlAt < 0) continue
            var end = urlAt
            while (end < rest.length && !rest[end].isWhitespace() && rest[end] !in "\"'<>()[]{},") end++
            var token = rest.substring(urlAt, end).trimEnd('\\', '.', ';')
            token = unescapeJson(unescapeJson(token))
            if (isGooglePage(token)) best = token
        }
        return best
    }

    /**
     * Ссылка подтверждения из свежего лога agy (`~/.gemini/antigravity-cli/log/cli-*.log`).
     * В stream-json agy часто печатает только «Verification Required», а полная ссылка остаётся в логе.
     */
    fun verificationUrlFromLogs(home: File, now: Long = System.currentTimeMillis(), maxAgeMs: Long = 30 * 60_000L): String? {
        val dirs = listOf(
            File(home, ".gemini/antigravity-cli/log"),
            File(home, ".gemini/antigravity/log"),
        )
        for (dir in dirs) {
            val logs = dir.listFiles { f -> f.isFile && f.name.startsWith("cli-") && f.name.endsWith(".log") }
                ?.sortedByDescending { it.lastModified() }.orEmpty()
            for (f in logs.take(2)) {
                if (now - f.lastModified() > maxAgeMs) continue
                val text = runCatching {
                    java.io.RandomAccessFile(f, "r").use { raf ->
                        val len = raf.length()
                        val start = maxOf(0L, len - 262_144L)
                        raf.seek(start)
                        val buf = ByteArray((len - start).toInt())
                        raf.readFully(buf)
                        String(buf, Charsets.UTF_8)
                    }
                }.getOrNull() ?: continue
                validationUrl(text)?.let { return it }
            }
        }
        return null
    }

    private fun isWordAt(s: String, at: Int): Boolean = at < s.length && (s[at].isLetterOrDigit() || s[at] == '_')

    /** Снимает JSON-экранирование (\u0026, \/, \") один раз. */
    private fun unescapeJson(s: String): String {
        if ('\\' !in s) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                if (n == 'u' && i + 6 <= s.length) {
                    val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) { sb.append(code.toChar()); i += 6; continue }
                }
                when (n) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    else -> sb.append(n)
                }
                i += 2
                continue
            }
            sb.append(c); i++
        }
        return sb.toString()
    }

    /** Только страница Google по https: ссылка приходит из лога, чужие адреса открывать нельзя. */
    private fun isGooglePage(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        if (url.substringAfter("https://").substringBefore('/').contains('@')) return false
        val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase() ?: return false
        return host == "google.com" || host.endsWith(".google.com")
    }

    /** Текст ошибки про неподходящий процессор (Illegal instruction / SIGILL). */
    fun immHint(output: String): String? {
        val s = output.lowercase()
        if (!(s.contains("illegal instruction") || s.contains("sigill") || s.contains("go/sigill-fail-fast"))) return null
        return "Процессор не выполнил инструкцию, которую требует agy. Чаще всего это старый ARM64 без LSE (ARMv8.0: Cortex-A53/A73 и подобные) или x86 без AES-NI. Установщик PocketCode в этом случае ставит эмулятор qemu-aarch64: нажми «Установить Antigravity» ещё раз."
    }

    // Знак § вместо $, чтобы не экранировать каждую строку скрипта.
    private val CHECK_SCRIPT = """
echo "=== Antigravity: проверка ==="
export PATH="§HOME/.local/bin:/usr/local/bin:§PATH"
echo "--- agy ---"
command -v agy 2>/dev/null || echo "agy не найден в PATH"
agy --version 2>&1 | head -n 2
for F in /usr/local/libexec/agy "§HOME/.local/bin/agy"; do
  [ -f "§F" ] || continue
  if grep -q "PocketCode wrapper" "§F" 2>/dev/null; then
    echo "§F: обёртка PocketCode"
    continue
  fi
  if LC_ALL=C grep -q "inexigible" "§F" 2>/dev/null; then P="патч применён (inexigible)"
  elif LC_ALL=C grep -q "ineligible" "§F" 2>/dev/null; then P="патч НЕ применён (ineligible)"
  else P="сигнатура патча не найдена (новая версия agy?)"; fi
  echo "§F: §P, размер §(wc -c < "§F" | tr -d ' ') байт"
done
echo "--- вход ---"
agy login --status 2>&1 | head -n 3
echo "--- прокси и IP ---"
if [ -n "§HTTPS_PROXY§HTTP_PROXY§https_proxy§http_proxy" ]; then
  echo "Прокси задан: §(printf '%s' "§HTTPS_PROXY" | sed 's#//[^@/]*@#//***@#') (прокси используется вместо VPN)"
  echo "Если прокси не в поддерживаемой стране — очисти «HTTP-прокси» в Настройках OpenCode."
else
  echo "Прокси в окружении нет: agy идёт через VPN или обычную сеть."
fi
if command -v curl >/dev/null 2>&1; then
  echo -n "IPv4: "; curl -4 -fsS --max-time 12 https://ipinfo.io/json 2>&1 | tr -d '\n' | cut -c1-300; echo
  echo -n "IPv6: "; curl -6 -fsS --max-time 12 https://ipinfo.io/json 2>&1 | tr -d '\n' | cut -c1-300; echo
else
  echo "curl не установлен: IP не проверить."
fi
echo "--- резервная копия и место ---"
if [ -f /usr/local/libexec/.agy-backup/ready ]; then
  echo "копия старого agy от прерванного обновления: /usr/local/libexec/.agy-backup (вернётся при запуске приложения, если agy нет)"
else
  echo "резервной копии agy нет"
fi
echo -n "свободно в /usr/local: "
df -Pk /usr/local 2>/dev/null | awk 'NR==2{print int(§4 / 1024) " МБ"}'
echo "Если IPv4 и IPv6 в разных странах, Google может увидеть IPv6 из неподдерживаемой страны."
echo "Если патч применён, а ошибка про регион осталась — это серверная проверка Google: патч её не снимает."
""".trimIndent()

    /**
     * Начало обновления: запомнить старую версию, сохранить старый бинарник, обёртку, qemu и
     * пометку патча в резервную копию и убрать их с прежних мест, иначе официальный установщик
     * увидит ~/.local/bin/agy и ничего не скачает. restore_old() возвращает старый agy, если
     * установка не удалась; если копию сделать не вышло, старый agy не трогаем.
     */
    private val UPDATE_PRELUDE = """
say "0/4 было: старая версия agy"
export PATH="§HOME/.local/bin:/usr/local/bin:§PATH"
BACKUP=/usr/local/libexec/.agy-backup
restore_old() {
  [ -f "§BACKUP/ready" ] || return 0
  rm -f "§HOME/.local/bin/agy" /usr/local/libexec/agy /usr/local/bin/agy /usr/local/libexec/agy-qemu /usr/local/libexec/agy-unlocker.stamp
  F="§BACKUP/real"
  if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy 2>/dev/null || true; fi
  F="§BACKUP/link"
  if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/bin/agy 2>/dev/null || true; fi
  F="§BACKUP/home"
  if [ -e "§F" ] || [ -L "§F" ]; then mkdir -p "§HOME/.local/bin"; cp -a "§F" "§HOME/.local/bin/agy" 2>/dev/null || true; fi
  F="§BACKUP/qemu"
  if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy-qemu 2>/dev/null || true; fi
  F="§BACKUP/stamp"
  if [ -e "§F" ] || [ -L "§F" ]; then cp -a "§F" /usr/local/libexec/agy-unlocker.stamp 2>/dev/null || true; fi
  rm -rf "§BACKUP"
  echo "   старый agy возвращён на место"
}
# Прошлое обновление могло оборваться (приложение закрыли): копия осталась, а agy нет —
# сначала возвращаем старый agy, потом начинаем новое обновление.
if [ -f "§BACKUP/ready" ] && [ ! -f /usr/local/libexec/agy ] && [ ! -f "§HOME/.local/bin/agy" ]; then
  echo "   нахожу копию старого agy от прерванного обновления — возвращаю"
  restore_old
fi
OLD=""
if command -v agy >/dev/null 2>&1; then
  if command -v timeout >/dev/null 2>&1; then OLD=§(timeout 120 agy --version 2>&1 | head -n 1)
  else OLD=§(agy --version 2>&1 | head -n 1); fi
fi
[ -n "§OLD" ] || OLD="не установлен"
echo "   было: §OLD"
# Старый agy сохраняем до конца установки: если сеть или VPN подведут, вернём его на место.
HAD=0
for P in "§HOME/.local/bin/agy" /usr/local/libexec/agy /usr/local/bin/agy; do
  if [ -e "§P" ] || [ -L "§P" ]; then HAD=1; fi
done
rm -rf "§BACKUP"
mkdir -p "§BACKUP" 2>/dev/null || true
if [ -d "§BACKUP" ]; then
  cp -a /usr/local/libexec/agy "§BACKUP/real" 2>/dev/null || true
  cp -a /usr/local/bin/agy "§BACKUP/link" 2>/dev/null || true
  cp -a "§HOME/.local/bin/agy" "§BACKUP/home" 2>/dev/null || true
  cp -a /usr/local/libexec/agy-qemu "§BACKUP/qemu" 2>/dev/null || true
  cp -a /usr/local/libexec/agy-unlocker.stamp "§BACKUP/stamp" 2>/dev/null || true
  if [ -e "§BACKUP/real" ] || [ -e "§BACKUP/link" ] || [ -e "§BACKUP/home" ]; then touch "§BACKUP/ready"; fi
fi
if [ "§HAD" = 1 ] && [ ! -f "§BACKUP/ready" ]; then
  fail "не смог сохранить резервную копию старого agy (нужно около 330 МБ). Старый agy не тронут."
fi
# Официальный установщик не обновляет agy, если ~/.local/bin/agy уже есть: убираем старый с прежних мест.
rm -f "§HOME/.local/bin/agy" /usr/local/libexec/agy /usr/local/bin/agy /usr/local/libexec/agy-qemu /usr/local/libexec/agy-unlocker.stamp
"""

    /** Конец обновления: FIRST — версия, которую только что запустили в шаге 4/4; копию удаляем. */
    private val UPDATE_FINALE = """
echo ""
echo "Обновление agy: было: §OLD → стало: §FIRST"
rm -rf /usr/local/libexec/.agy-backup
"""

    private val SCRIPT = """
echo "=== Google Antigravity CLI: §TITLE§ ==="
LINK=/usr/local/bin
REAL=/usr/local/libexec/agy
FLAG=/usr/local/libexec/agy-qemu
MINFREE=§MIN§
say() { echo ""; echo ">> §*"; }
fail() { echo ""; echo "ОШИБКА: §*"; if command -v restore_old >/dev/null 2>&1; then restore_old || true; fi; echo "код установки: 1"; exit 1; }
free_kb() { df -Pk "§1" 2>/dev/null | awk 'NR==2{print §4}'; }
ARCH=§(uname -m)
case "§ARCH" in
  aarch64|arm64) ;;
  x86_64|amd64) ;;
  *) fail "процессор §ARCH не поддерживается: нужен arm64 или x64." ;;
esac
# Официальный установщик antigravity.google требует glibc: на Alpine (musl) он отказывает.
if [ -f /etc/alpine-release ]; then
  fail "Antigravity CLI требует glibc, а в Alpine (musl) установщик Google работать не будет. Переключи образ Linux на Ubuntu в разделе «Проекты» → Linux и нажми кнопку ещё раз: папка проекта останется на месте."
fi
# Место проверяем до резервной копии: обновлению нужны и копия старого agy, и новый agy.
F=§(free_kb /usr/local)
[ -n "§F" ] || F=§(free_kb /tmp)
if [ -n "§F" ] && [ "§F" -lt "§MINFREE" ] 2>/dev/null; then
  fail "мало места: свободно §((F / 1024)) МБ, а §NEEDTEXT§. Освободи место и нажми кнопку ещё раз."
fi
§PRELUDE§
say "1/4 сеть, bash и пакеты"
if ! command -v curl >/dev/null 2>&1; then
  if command -v apt-get >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get -o APT::Sandbox::User=root update -qq >/dev/null 2>&1
    apt-get -o APT::Sandbox::User=root install -y --no-install-recommends curl ca-certificates >/dev/null 2>&1
  elif command -v apk >/dev/null 2>&1; then
    apk add --no-cache curl ca-certificates >/dev/null 2>&1
  fi
fi
command -v curl >/dev/null 2>&1 || fail "в системе нет curl."
# Установщик antigravity.google — скрипт для bash (set -o pipefail), обычный sh его не выполнит
if ! command -v bash >/dev/null 2>&1; then
  echo "   bash не найден, ставлю его для установщика"
  if command -v apk >/dev/null 2>&1; then
    apk add --no-cache bash >/tmp/agy-apk.log 2>&1 || true
  elif command -v apt-get >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get -o APT::Sandbox::User=root install -y --no-install-recommends bash >/dev/null 2>&1 || true
  fi
fi
command -v bash >/dev/null 2>&1 || fail "нет bash, а установщик Antigravity требует bash. Ubuntu: apt-get install -y bash."
say "2/4 скачиваю установщик с antigravity.google"
export PATH="§HOME/.local/bin:§PATH"
curl -fsSL --connect-timeout 20 --max-time 600 https://antigravity.google/cli/install.sh | bash -s --  > /tmp/agy-install.log 2>&1
RC=§?
cat /tmp/agy-install.log
if [ "§RC" != 0 ]; then
  echo "   установщик вернул код §RC"
  echo "   В России и других неподдерживаемых странах без хорошего VPN установка часто не проходит."
  echo "   Включи VPN и нажми кнопку ещё раз."
  fail "установка Antigravity CLI не удалась."
fi
say "3/4 кладу agy в §REAL и делаю запуск"
mkdir -p "§LINK" /usr/local/libexec 2>/dev/null || true
if ! ( : > "§LINK/.agy-write" ) 2>/dev/null; then fail "нет прав писать в §LINK."; fi
rm -f "§LINK/.agy-write"
B="§HOME/.local/bin/agy"
[ -f "§B" ] || B=§(command -v agy 2>/dev/null || true)
[ -n "§B" ] && [ -f "§B" ] || fail "после установки не нашёл файл agy. Проверь вывод установщика выше."
if grep -q "PocketCode wrapper" "§B" 2>/dev/null; then
  [ -x "§REAL" ] || fail "agy не найден: §REAL. Удали ~/.local/bin/agy и нажми кнопку ещё раз."
else
  cp -f "§B" "§REAL" 2>/dev/null || fail "не смог скопировать agy в §REAL."
  chmod 755 "§REAL" 2>/dev/null || true
fi
rm -f "§LINK/agy" "§FLAG"
cat > "§LINK/agy" <<'PCWRAP'
#!/bin/sh
# PocketCode wrapper for Antigravity CLI: runs the real agy, through qemu-aarch64 when needed.
REAL=/usr/local/libexec/agy
FLAG=/usr/local/libexec/agy-qemu
[ -x "§REAL" ] || { echo "agy не установлен: нажми «Установить Antigravity» в Терминале."; exit 127; }
if [ -f "§FLAG" ] && command -v qemu-aarch64 >/dev/null 2>&1; then
  exec qemu-aarch64 "§REAL" "§@"
fi
exec "§REAL" "§@"
PCWRAP
chmod 755 "§LINK/agy" 2>/dev/null || true
if [ "§B" != "§LINK/agy" ]; then ln -sf "§LINK/agy" "§B" 2>/dev/null || true; fi
say "4/4 проверяю запуск"
NEEDQ=0
if [ "§ARCH" = aarch64 ] || [ "§ARCH" = arm64 ]; then
  FL=§(grep -m1 '^Features' /proc/cpuinfo 2>/dev/null | cut -d: -f2- | sed 's/^ *//')
  echo "   процессор: §FL"
  case "§FL" in
    *atomics*) ;;
    *) NEEDQ=1 ;;
  esac
fi
try_ver() {
  if command -v timeout >/dev/null 2>&1; then
    OUT=§(timeout 120 "§@" --version 2>&1); RC=§?
  else
    OUT=§("§@" --version 2>&1); RC=§?
  fi
  FIRST=§(printf '%s\n' "§OUT" | head -n 1)
  echo "§FIRST" | grep -q '[0-9]'
}
install_qemu() {
  command -v qemu-aarch64 >/dev/null 2>&1 && return 0
  echo "   ставлю эмулятор qemu-aarch64 (процессору не хватает LSE-инструкций ARMv8.1)…"
  if command -v apk >/dev/null 2>&1; then
    apk add --no-cache qemu-aarch64 >/tmp/agy-qemu.log 2>&1 || true
  elif command -v apt-get >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get -o APT::Sandbox::User=root update -qq >/dev/null 2>&1 || true
    apt-get -o APT::Sandbox::User=root install -y --no-install-recommends qemu-user >/dev/null 2>&1 || true
  fi
  command -v qemu-aarch64 >/dev/null 2>&1
}
FIRST=""
if [ "§NEEDQ" = 1 ]; then FIRST="процессор без LSE (atomics)"; fi
if [ "§NEEDQ" = 0 ] && try_ver "§REAL"; then
  echo "   запускается: §FIRST"
else
  echo "   прямой запуск не сработал: §FIRST"
  case "§ARCH" in
    aarch64|arm64)
      if install_qemu && try_ver qemu-aarch64 "§REAL"; then
        touch "§FLAG"
        echo "   agy запускается через эмулятор qemu-aarch64: §FIRST"
      else
        fail "agy не запускается на этом телефоне. Процессору не хватает инструкций ARMv8.1 (LSE), а эмулятор qemu-aarch64 не установился или не запустился. Попробуй другое устройство."
      fi
      ;;
    *)
      fail "agy не запускается: §FIRST. Попробуй другое устройство."
      ;;
  esac
fi
echo ""
echo "Antigravity CLI §VERB§: §LINK/agy"
§FINALE§
echo "Дальше: «Antigravity: войти» (agy login --no-browser) и включи режим Antigravity в чате."
echo "код установки: 0"
""".trimIndent()
}
