package com.pocketcode.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketcode.session.UiItem

/**
 * «Только вывод»: весь интерфейс убран, остаётся бегущая строка последнего вывода агента.
 * Закрывается сама, когда задача закончилась, или кнопкой (в том числе системной «Назад»).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusOverlay(vm: ChatController, onExit: () -> Unit) {
    BackHandler { onExit() }
    val running = vm.running
    // Если открыли во время работы, закрываемся сами, когда работа закончилась.
    var seenRunning by remember { mutableStateOf(running) }
    LaunchedEffect(running) {
        if (running) seenRunning = true else if (seenRunning) onExit()
    }
    // Агент ждёт подтверждения или ответа на вопрос — в фокусе ответить нельзя,
    // поэтому показываем обычный интерфейс, иначе задача зависнет до таймаута.
    val needsInput = vm.approval != null || vm.pendingQuestionCard() != null
    LaunchedEffect(needsInput) { if (needsInput) onExit() }
    val answer = vm.items.lastOrNull { it is UiItem.Assistant }?.let { (it as UiItem.Assistant).text }.orEmpty()
    val line = answer.lineSequence().lastOrNull { it.isNotBlank() } ?: if (running) "…" else ""
    Box(Modifier.fillMaxSize().background(Color(0xFF05080F))) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Text("PocketCode · только вывод", color = Color(0xFF5B6B85), fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                "$ " + line,
                color = Color(0xFF7CF7D4),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
            )
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.stop() }) { Text("Стоп") }
            Button(onClick = onExit) { Text("Закрыть") }
        }
    }
}
