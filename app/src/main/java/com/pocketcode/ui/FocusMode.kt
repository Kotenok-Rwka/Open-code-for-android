package com.pocketcode.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketcode.session.UiItem

/**
 * Последние строки для экрана «Только вывод»: хвост последнего ответа агента и свежая активность
 * (инструмент или заметка), без повторов соседних строк. Пусто — агент ещё ничего не написал.
 */
fun focusLines(items: List<UiItem>, running: Boolean, maxLines: Int = 14): List<String> {
    fun linesOf(text: String) = text.lines().map { it.trimEnd() }.filter { it.isNotBlank() && !it.startsWith("⏳") }
    val answerIdx = items.indexOfLast { it is UiItem.Assistant && it.text.isNotBlank() && !it.text.startsWith("⏳") }
    val activityIdx = items.indexOfLast { it is UiItem.Notice || it is UiItem.Tool || it is UiItem.Error }
    val activity = if (activityIdx > answerIdx) when (val a = items[activityIdx]) {
        is UiItem.Notice -> a.text
        is UiItem.Tool -> "🔧 " + a.name + ": " + a.description.replace(Regex("\\s+"), " ").trim() +
            (if (a.output == null) " …" else if (a.isError) " · ошибка" else " · готово")
        is UiItem.Error -> "Ошибка: " + a.text
        else -> null
    } else null
    val answer = (items.getOrNull(answerIdx) as? UiItem.Assistant)?.let { linesOf(it.text) }.orEmpty()
    val room = (maxLines - (if (activity != null) 1 else 0)).coerceAtLeast(0)
    val out = answer.takeLast(room) + listOfNotNull(activity)
    if (out.isEmpty()) return if (running) listOf("⏳ OpenCode запускается и думает…") else emptyList()
    val dedup = ArrayList<String>()
    for (s in out) if (dedup.lastOrNull() != s) dedup += s
    return dedup.takeLast(maxLines)
}

/**
 * «Только вывод»: весь интерфейс убран, остаётся живой текст последнего ответа агента.
 * Закрывается только кнопкой или системной «Назад»; работа агента сама окно не закрывает.
 */
@Composable
fun FocusOverlay(vm: ChatController, onExit: () -> Unit) {
    BackHandler { onExit() }
    val view = LocalView.current
    // Экран не гаснет, пока открыт режим фокуса: удобно следить за длинной задачей.
    DisposableEffect(view) {
        val prev = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }
    val running = vm.running
    val needsInput = vm.approval != null || vm.pendingQuestionCard() != null
    val lines = focusLines(vm.items, running)
    val (status, statusColor) = when {
        needsInput -> "Нужен твой ответ — закрой окно и ответь" to Color(0xFFFFC857)
        running -> "Агент работает…" to Color(0xFF7CF7D4)
        lines.isNotEmpty() -> "Готово" to Color(0xFF5B6B85)
        else -> "Ожидание" to Color(0xFF5B6B85)
    }
    val scroll = rememberScrollState()
    LaunchedEffect(lines) {
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF05080F))) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PocketCode · только вывод", color = Color(0xFF5B6B85), fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(status, color = statusColor, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                if (lines.isEmpty()) {
                    Text("…", color = Color(0xFF7CF7D4), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                } else {
                    Text(
                        lines.joinToString("\n") { "$ " + it },
                        color = Color(0xFF7CF7D4),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (running) OutlinedButton(onClick = { vm.stop() }) { Text("Стоп") }
                Button(onClick = onExit) { Text("Закрыть") }
            }
        }
    }
}
