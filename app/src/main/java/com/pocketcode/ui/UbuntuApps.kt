package com.pocketcode.ui

import com.pocketcode.linux.LinuxPkgs
import com.pocketcode.linux.RootFsChoice

/**
 * Каталог программ для режима «Ubuntu как компьютер»: человек нажимает «Поставить», и приложение само
 * выполняет apt в Ubuntu. Только программы без графики: они работают в терминале, а Xvfb + VNC на телефоне
 * тяжёлые и нужен отдельный VNC-клиент. Размер указан классом, точные мегабайты зависят от зеркала и версии.
 */
object UbuntuApps {
    enum class Size(val label: String) { SMALL("маленькая"), MEDIUM("средняя"), HEAVY("тяжёлая, место и время") }

    data class App(
        val id: String,
        val title: String,
        val about: String,
        val packages: List<String>,
        val category: String,
        val size: Size = Size.SMALL,
        /** Команда, по которой видно, что программа встала; пусто — достаточно dpkg. */
        val check: String = "",
    )

    val CATEGORIES = listOf("Редакторы и файлы", "Система", "Программирование", "Сеть", "Медиа и документы")

    val ALL: List<App> = listOf(
        App("nano", "nano", "Простой текстовый редактор: открыть файл, поправить, Ctrl+O сохранить, Ctrl+X выйти", listOf("nano"), CATEGORIES[0], check = "nano --version"),
        App("vim", "vim", "Редактор для опытных: быстрый, но с особым управлением", listOf("vim-tiny"), CATEGORIES[0], check = "vim --version"),
        App("mc", "Midnight Commander", "Файловый менеджер в терминале: две панели, как на компьютере", listOf("mc"), CATEGORIES[0], Size.MEDIUM, "mc --version"),
        App("tree", "tree", "Показывает папки деревом", listOf("tree"), CATEGORIES[0], check = "tree --version"),
        App("less", "less", "Листать длинный вывод и файлы", listOf("less"), CATEGORIES[0], check = "less --version"),

        App("htop", "htop", "Что сейчас нагружает систему: процессы и память", listOf("htop"), CATEGORIES[1], check = "htop --version"),
        App("neofetch", "neofetch", "Показывает систему и версию Ubuntu", listOf("neofetch"), CATEGORIES[1], check = "neofetch --version"),
        App("tmux", "tmux", "Несколько окон в одном терминале, не теряются при обрыве", listOf("tmux"), CATEGORIES[1], check = "tmux -V"),
        App("ncdu", "ncdu", "Что занимает место: диски и папки по размеру", listOf("ncdu"), CATEGORIES[1], check = "ncdu --version"),
        App("zip", "zip и unzip", "Работа с архивами .zip", listOf("zip", "unzip"), CATEGORIES[1], check = "zip -v"),

        App("python", "Python 3 и pip", "Язык Python, менеджер пакетов pip и виртуальные окружения", listOf("python3", "python3-pip", "python3-venv"), CATEGORIES[2], Size.MEDIUM, "python3 --version"),
        App("node", "Node.js и npm", "JavaScript вне браузера (версия из Ubuntu, не новейшая)", listOf("nodejs", "npm"), CATEGORIES[2], Size.MEDIUM, "node --version"),
        App("git", "git", "Версии кода, клонирование репозиториев с GitHub", listOf("git"), CATEGORIES[2], Size.MEDIUM, "git --version"),
        App("build", "Компиляторы C и C++", "gcc, g++, make: собирать программы из исходников", listOf("build-essential"), CATEGORIES[2], Size.HEAVY, "gcc --version"),
        App("go", "Go", "Язык Go от Google", listOf("golang-go"), CATEGORIES[2], Size.HEAVY, "go version"),
        App("java", "Java (JDK 17)", "Для Java и сборки Android-проектов", listOf("openjdk-17-jdk-headless"), CATEGORIES[2], Size.HEAVY, "java -version"),
        App("php", "PHP", "Язык PHP для командной строки", listOf("php-cli"), CATEGORIES[2], Size.MEDIUM, "php --version"),
        App("sqlite", "SQLite", "Лёгкая база данных в одном файле", listOf("sqlite3"), CATEGORIES[2], check = "sqlite3 --version"),

        App("curl", "curl и wget", "Скачивать файлы и обращаться к сайтам из терминала", listOf("curl", "wget"), CATEGORIES[3], check = "curl --version"),
        App("ssh", "SSH-клиент", "Заходить на другие компьютеры и серверы по ssh", listOf("openssh-client"), CATEGORIES[3], check = "ssh -V"),
        App("net", "Сетевые утилиты", "ping, ip, dig: проверка связи и DNS", listOf("iputils-ping", "iproute2", "dnsutils"), CATEGORIES[3], Size.MEDIUM, "ping -V"),
        App("nmap", "nmap", "Проверка открытых портов (только в своих сетях)", listOf("nmap"), CATEGORIES[3], Size.MEDIUM, "nmap --version"),

        App("ffmpeg", "ffmpeg", "Конвертация и обрезка видео и звука", listOf("ffmpeg"), CATEGORIES[4], Size.HEAVY, "ffmpeg -version"),
        App("imagemagick", "ImageMagick", "Менять размер и формат картинок из терминала", listOf("imagemagick"), CATEGORIES[4], Size.MEDIUM, "convert -version"),
        App("pandoc", "pandoc", "Переводит документы между форматами: Markdown, HTML, docx", listOf("pandoc"), CATEGORIES[4], Size.HEAVY, "pandoc --version"),
        App("jq", "jq", "Разбор и красивый вывод JSON", listOf("jq"), CATEGORIES[4], check = "jq --version"),
    )

    fun byCategory(category: String): List<App> = ALL.filter { it.category == category }

    fun find(id: String): App? = ALL.firstOrNull { it.id == id }

    /** Установка в Ubuntu: обновление индекса и apt install без лишних рекомендованных пакетов. */
    fun installCommand(app: App): String =
        LinuxPkgs.install(RootFsChoice.UBUNTU.name, *app.packages.toTypedArray()) + " 2>&1" +
            (if (app.check.isNotBlank()) " && echo '--- Готово, проверка:' && (" + app.check + " 2>&1 | head -n 2)" else " && echo '--- Готово'")

    /** Что можно написать в терминале, чтобы работать как на компьютере. */
    val CHEATS: List<Pair<String, String>> = listOf(
        "apt-get update" to "Обновить список пакетов (делать перед установкой)",
        "apt-get install -y имя" to "Поставить программу",
        "apt-cache search слово" to "Найти программу по слову",
        "apt-get remove -y имя" to "Удалить программу",
        "ls -la" to "Показать файлы в папке",
        "cd /work" to "Перейти в папку проекта (она видна как /work)",
        "pwd" to "Где я сейчас",
        "cat файл" to "Показать содержимое файла",
        "nano файл" to "Открыть файл в редакторе (нужен nano и режим TTY)",
        "df -h" to "Сколько места осталось",
        "free -m" to "Сколько свободной памяти",
        "lsb_release -a" to "Версия Ubuntu",
    )

    /** Ubuntu установлена и выбрана: только тогда экран показывает каталог. */
    fun ready(linuxInstalled: Boolean, installedFlavor: String): Boolean =
        linuxInstalled && installedFlavor == RootFsChoice.UBUNTU.name
}
