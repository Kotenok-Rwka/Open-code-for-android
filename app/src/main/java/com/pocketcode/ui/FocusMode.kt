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
    val lastAssistantIdx = items.indexOfLast { it is UiItem.Assistant && it.text.isNotBlank() && !it.text.startsWith("⏳") }
    val lastActivityIdx = items.indexOfLast { it is UiItem.Notice || it is UiItem.Tool || it is UiItem.Error }
    val out = ArrayList<String>()
    if (lastActivityIdx > lastAssistantIdx) {
        when (val it = items[lastActivityIdx]) {
            is UiItem.Notice -> out += it.text
            is UiItem.Tool -> out += "🔧 " + it.name + ": " + it.description.replace(Regex("\\s+"), " ").trim() +
                (if (it.output == null) " …" else if (it.isError) " · ошибка" else " · готово")
            is UiItem.Error -> out += "Ошибка: " + it.text
            else -> {}
        }
    }
    if (lastAssistantIdx >= 0) {
        val text = (items[lastAssistantIdx] as UiItem.Assistant).text
        val lines = text.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (out.isEmpty()) {
            out += lines.filterNot { it.startsWith("⏳") }.takeLast(maxLines)
        } else {
            val room = (maxLines - out.size).coerceAtLeast(0)
            if (room > 0) out.addAll(0, lines.filterNot { it.startsWith("⏳") }.takeLast(room))
        }
    } else if (out.isEmpty() && running) {
        out += "⏳ OpenCode запускается и думает…"
    }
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
    val status = when {
        needsInput -> "Нужен твой ответ — закрой окно и ответь"
        running -> "Агент работает…"
        lines.isNotEmpty() -> "Готово"
        else -> "Ожидание"
    }
    val statusColor = when {
        needsInput -> Color(0xFFFFC857)
        running -> Color(0xFF7CF7D4)
        else -> Color(0xFF5B6B85)
    }
    val scroll = rememberScrollState()
    LaunchedEffect(lines) { scroll.animateScrollTo(scroll.maxValue) }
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
