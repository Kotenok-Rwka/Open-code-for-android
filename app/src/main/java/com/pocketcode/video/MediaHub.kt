package com.pocketcode.video

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketcode.ui.AppTopBar
import com.pocketcode.ui.Text
import com.pocketcode.ui.backIcon
import com.pocketcode.video.toon.ToonMaker
import com.pocketcode.video.toon.ToonScreen

/** Что можно сделать в разделе «Видео и мультики». */
enum class MediaTab(val label: String) {
    CARTOON("Мультик"),
    AI_VIDEO("ИИ-видео"),
    EDIT("Монтаж"),
}

/** Один раздел «Видео и мультики»: внутри выбираешь мультик, ИИ-видео или монтаж. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaHubScreen(
    v: VideoPipeline,
    toon: ToonMaker,
    gen: VideoGenerator?,
    initialTab: MediaTab,
    onBack: () -> Unit,
    share: suspend (String) -> Uri,
    toGallery: suspend (String) -> String,
    onOpenLinux: () -> Unit,
    onAsk: (String) -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    BackHandler { onBack() }
    Scaffold(topBar = {
        AppTopBar(
            title = { Text("Видео и мультики", maxLines = 1) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(backIcon(), contentDescription = "Назад") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaTab.values().forEach { t ->
                    FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) })
                }
            }
            Text(
                when (tab) {
                    MediaTab.CARTOON -> "ИИ придумывает сценарий, рисует и анимирует сцены, а голос отдельно озвучивает героев."
                    MediaTab.AI_VIDEO -> "Ролик по описанию через нейросеть по вашему ключу: fal.ai, Replicate или Google Gemini."
                    MediaTab.EDIT -> "Монтаж своего видео: паузы, субтитры, переходы, нарезка клипов и отделка."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    MediaTab.CARTOON -> ToonScreen(
                        v = toon, share = share, toGallery = toGallery, onBack = onBack,
                        gen = gen, embedded = true, onOpenGen = { tab = MediaTab.AI_VIDEO },
                    )
                    MediaTab.AI_VIDEO -> if (gen != null) {
                        VideoGenScreen(
                            g = gen, v = v, onBack = onBack,
                            onEdit = { rel -> v.select(rel); tab = MediaTab.EDIT },
                            onAsk = onAsk, embedded = true, onOpenCartoon = { tab = MediaTab.CARTOON },
                        )
                    } else {
                        Text("Создание видео нейросетью недоступно", modifier = Modifier.padding(16.dp))
                    }
                    MediaTab.EDIT -> VideoScreen(
                        v = v, onBack = onBack, onOpenLinux = onOpenLinux, onAsk = onAsk, gen = null, embedded = true,
                    )
                }
            }
        }
    }
}
