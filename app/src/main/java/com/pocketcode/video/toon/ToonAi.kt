package com.pocketcode.video.toon

import com.pocketcode.video.GenPreset
import kotlin.math.ceil

/**
 * Режим «ИИ рисует и анимирует»: раскладка мультика режется на короткие сцены,
 * по каждой сцене строится подробное описание для видео-нейросети, а голос и субтитры
 * остаются отдельно. Чистая логика без Android — покрывается unit-тестами.
 */

/** Кусок ролика, который нейросеть рисует одним видео: отрезок времени и реплики в нём. */
class ToonAiScene(
    val index: Int,
    val start: Double,
    val end: Double,
    val lines: List<ToonLine>,
) {
    val seconds: Double get() = (end - start).coerceAtLeast(0.5)
}

object ToonAi {
    /** Самый длинный один запрос к видео-нейросети: длиннее сцены выходят дороже и чаще ломаются. */
    const val MAX_SCENE_SEC = 8.0

    /**
     * Режет готовую раскладку на сцены по 1–8 секунд. Границы — посередине пауз между репликами,
     * поэтому слово не обрывается на смене сцены. При смене места действия («Сцена: …») сцена начинается заново.
     */
    fun scenes(plan: ToonPlan, maxSec: Double = MAX_SCENE_SEC): List<ToonAiScene> {
        if (plan.clips.isEmpty()) return emptyList()
        val bounds = ArrayList<Double>()
        bounds += 0.0
        for (i in 0 until plan.clips.size - 1) {
            bounds += (plan.clips[i].end + plan.clips[i + 1].start) / 2.0
        }
        bounds += plan.total.coerceAtLeast(plan.clips.last().end + 0.4)
        if (bounds.size < 2) return emptyList()
        // Сначала считаем отрезки, потом склеиваем слишком короткие (< 0.2 с): иначе такой кусок
        // выпал бы из видео, а голос и субтитры остались бы на всю длину ролика.
        class Range(var start: Double, var end: Double, val gStart: Int, var gEnd: Int)
        val ranges = ArrayList<Range>()
        var gStart = 0
        while (gStart < plan.clips.size) {
            var gEnd = gStart
            while (gEnd + 1 < plan.clips.size) {
                // Если добавить следующую реплику, сцена закончится на границе gEnd+2.
                val dur = bounds[gEnd + 2] - bounds[gStart]
                val curScene = plan.clips[gEnd].line.scene
                val nextScene = plan.clips[gEnd + 1].line.scene
                val sceneBreak = curScene != null && nextScene != null && curScene != nextScene
                if (sceneBreak || dur > maxSec) break
                gEnd++
            }
            ranges += Range(bounds[gStart], bounds[gEnd + 1], gStart, gEnd)
            gStart = gEnd + 1
        }
        val merged = ArrayList<Range>()
        for (r in ranges) {
            if (r.end - r.start < 0.2 && merged.isNotEmpty()) {
                val prev = merged.last()
                prev.end = r.end
                prev.gEnd = r.gEnd
            } else if (r.end - r.start < 0.2 && ranges.size > 1) {
                // Короткий первый кусок: приклеиваем его к следующему.
                val next = ranges[ranges.indexOf(r) + 1]
                next.start = r.start
            } else {
                merged += r
            }
        }
        return merged.mapIndexed { i, r ->
            ToonAiScene(i, r.start, r.end, plan.clips.subList(r.gStart, r.gEnd + 1).map { it.line })
        }
    }

    /** Длительность запроса: ближайшая допустимая у модели не короче нужного, иначе самая длинная. */
    fun pickDuration(needSec: Double, preset: GenPreset): Int {
        val allowed = preset.durations.filter { it > 0 }.sorted()
        val want = ceil(needSec).toInt().coerceAtLeast(1)
        if (allowed.isEmpty()) return want
        return allowed.firstOrNull { it >= want } ?: allowed.last()
    }

    /** Как нейросеть описывает место действия. */
    fun place(scene: ToonScene?): String = when (scene) {
        ToonScene.NIGHT -> "ночь, снег, уличный фонарь, холодный синий свет"
        ToonScene.SEA -> "море днём, пирс, солнечные блики на воде"
        ToonScene.ROOM -> "комната, уютный интерьер, тёплый свет"
        ToonScene.CITY -> "городская улица вечером, витрины, огни"
        ToonScene.GAS -> "заправка и мотель у трассы ночью"
        ToonScene.TENT -> "лесной лагерь, палатки, костёр"
        ToonScene.BUNKER -> "тёмный бункер-убежище, тусклая лампа"
        null -> "уютная комната"
    }

    private val hairPalette = listOf(
        0xFF3B2A20.toInt() to "тёмно-каштановые",
        0xFF6B4326.toInt() to "каштановые",
        0xFFB5651D.toInt() to "рыжие",
        0xFFB5382B.toInt() to "рыжие",
        0xFF1E1E24.toInt() to "чёрные",
        0xFFE5C07B.toInt() to "светло-русые",
        0xFFC9A66B.toInt() to "русые",
        0xFF8A8A92.toInt() to "серые",
        0xFFC9C9CF.toInt() to "седые",
        0xFFF2F0EA.toInt() to "белые",
    )

    private val shirtPalette = listOf(
        0xFFE5533D.toInt() to "красная футболка",
        0xFF3D7BE5.toInt() to "синяя футболка",
        0xFF3DB27A.toInt() to "зелёная футболка",
        0xFF9B59D0.toInt() to "фиолетовая футболка",
        0xFFEFB43A.toInt() to "жёлтая футболка",
        0xFF2FA7B8.toInt() to "бирюзовая футболка",
        0xFF5C6B7A.toInt() to "серая футболка",
        0xFF2B4A7A.toInt() to "тёмно-синяя тельняшка",
        0xFFF2F0EA.toInt() to "белая футболка",
    )

    private fun nearest(argb: Int, palette: List<Pair<Int, String>>): String {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        var best = palette.first().second
        var bestD = Int.MAX_VALUE
        for ((c, name) in palette) {
            val dr = r - ((c shr 16) and 0xFF)
            val dg = g - ((c shr 8) and 0xFF)
            val db = b - (c and 0xFF)
            val d = dr * dr + dg * dg + db * db
            if (d < bestD) { bestD = d; best = name }
        }
        return best
    }

    /** Описание героя словами по его внешности: одна и та же строка идёт во все сцены. */
    fun heroText(name: String, c: ToonCharacter?): String {
        val female = ToonLooks.isFemale(name)
        val parts = ArrayList<String>()
        parts += if (female) "женщина" else "мужчина"
        val look = c?.look
        if (look != null) {
            when (look.style) {
                HairStyle.BALD -> parts += "лысый"
                HairStyle.SHORT -> parts += "волосы ${nearest(look.hair, hairPalette)}, короткие"
                HairStyle.LONG -> parts += "волосы ${nearest(look.hair, hairPalette)}, длинные"
                HairStyle.BUN -> parts += "волосы ${nearest(look.hair, hairPalette)}, собраны в пучок"
                HairStyle.CAP -> parts += "волосы ${nearest(look.hair, hairPalette)}, на голове кепка"
            }
            parts += nearest(look.shirt, shirtPalette)
            if (look.glasses) parts += "в очках"
            if (look.beard) parts += "с бородой"
        }
        return "$name — ${parts.joinToString(", ")}"
    }

    /** Подробное описание сцены для видео-нейросети: место, герои, действие, стиль, без текста в кадре. */
    fun prompt(
        scene: ToonAiScene,
        script: ToonScript,
        heroes: List<String>,
        cast: Map<String, ToonCharacter>,
        style: String,
        total: Int,
    ): String {
        val sb = StringBuilder()
        val st = style.trim().ifEmpty { "яркий 2D мультфильм, плоские персонажи, как в TikTok" }
        sb.append("Вертикальный анимационный ролик, стиль: $st.\n")
        sb.append("Сцена ${scene.index + 1} из $total")
        if (script.title.isNotBlank()) sb.append(" истории «${script.title.trim()}»")
        sb.append(".\n")
        val loc = scene.lines.lastOrNull { it.scene != null }?.scene ?: script.scene
        sb.append("Место действия: ${place(loc)}.\n")
        val allHeroes = (heroes + scene.lines.filter { !it.narrator }.map { it.speaker }).distinct()
        if (allHeroes.isNotEmpty()) {
            sb.append("Одни и те же герои во всех сценах, сохраняй их внешность: ")
            sb.append(allHeroes.joinToString("; ") { heroText(it, cast[it]) })
            sb.append(".\n")
        }
        val action = scene.lines.joinToString(" ") { if (it.narrator) it.sub else "${it.speaker}: ${it.sub}" }
        sb.append("Что происходит: $action\n")
        sb.append("Покажи это действием, жестами и мимикой героев, плавной анимацией и лёгким движением камеры. ")
        sb.append("Без надписей, субтитров, логотипов и текста в кадре. Вертикальный формат 9:16, как ролик для TikTok.")
        if (scene.index == total - 1 && script.choice != null) {
            sb.append(" В конце — короткая пауза: герои задумались, ожидая выбор зрителей.")
        }
        return sb.toString()
    }

    /** Субтитры рядом с роликом в формате SRT: их можно включить в плеере или вшить позже. */
    fun srt(subs: List<SubChunk>): String {
        val sb = StringBuilder()
        subs.forEachIndexed { i, s ->
            sb.append(i + 1).append('\n')
            sb.append(srtTime(s.start)).append(" --> ").append(srtTime(s.end)).append('\n')
            sb.append(s.text).append("\n\n")
        }
        return sb.toString()
    }

    private fun srtTime(sec: Double): String {
        val ms = (sec.coerceAtLeast(0.0) * 1000.0).toLong()
        val h = ms / 3_600_000
        val m = (ms / 60_000) % 60
        val s = (ms / 1000) % 60
        val r = ms % 1000
        return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", h, m, s, r)
    }
}
