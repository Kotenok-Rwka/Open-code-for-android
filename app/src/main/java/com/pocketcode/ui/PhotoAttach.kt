package com.pocketcode.ui

/**
 * Прикрепление фото к сообщению: лимит, имена файлов и подсказки для режимов.
 * В обычном режиме фото уходит в модель как картинка (base64). В Antigravity и OpenCode
 * фото сохраняется файлом в проект: agy открывает его инструментом чтения, а OpenCode
 * получает его флагом -f при запуске.
 */
object PhotoAttach {
    /** Сколько фото можно приложить к одному сообщению. */
    const val MAX_PHOTOS = 12

    /** Папка с приложенными фото внутри проекта. */
    const val REL_DIR = ".pocketcode/photos"

    /** Та же папка, как её видит Linux: proot монтирует проект в /work. */
    const val GUEST_DIR = "/work/.pocketcode/photos"

    /** Имя файла фото: photo-<время>-<номер>.jpg */
    fun fileName(ts: Long, index: Int): String = "photo-$ts-$index.jpg"

    /** Путь к фото внутри Linux для подсказки агенту. */
    fun guestPath(name: String): String = "$GUEST_DIR/$name"

    /** Подсказка к запросу для Antigravity: где лежат фото и что с ними сделать. */
    fun agyNote(names: List<String>): String {
        if (names.isEmpty()) return ""
        val list = names.joinToString("\n") { "- " + guestPath(it) }
        return "[Пользователь приложил фото. Файлы лежат в папке проекта:\n$list\n" +
            "Открой каждый файл инструментом чтения, чтобы увидеть изображение, и учти его в ответе.]"
    }

    /** Флаги -f для `opencode run`: по одному на каждое фото. */
    fun opencodeFlags(names: List<String>): String =
        names.joinToString("") { " -f '" + guestPath(it).replace("'", "") + "'" }

    /** Строка в пузыре сообщения пользователя. */
    fun userLabel(count: Int): String = if (count > 0) "📷 Фото: $count\n" else ""

    /** Подсказка в поле ввода: куда уйдут приложенные фото. */
    fun modeHint(antigravity: Boolean, openCode: Boolean): String = when {
        antigravity -> "агент посмотрит файл в проекте"
        openCode -> "прикрепится к запросу OpenCode"
        else -> "отправится модели вместе с сообщением"
    }
}
