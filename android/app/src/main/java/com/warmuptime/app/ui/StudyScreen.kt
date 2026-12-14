package com.warmuptime.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.core.Label
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.StudyLogger
import com.warmuptime.app.service.MonitorState
import java.util.Locale

/** Этап 0: сбор данных для проверки и калибровки детектора. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudyScreen() {
    val context = LocalContext.current
    val store = SettingsStore.get(context)
    val logger = StudyLogger.get(context)
    val settings by store.settings.collectAsStateWithLifecycle()
    val monitor by MonitorState.state.collectAsStateWithLifecycle()
    val stats by logger.stats.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Режим исследования", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Приложение пишет показания датчиков каждые 10 секунд в CSV. Отмечайте, что вы делаете, " +
                "и по этим данным можно проверить точность и подобрать пороги детектора.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionCard("Запись") {
            SwitchRow(
                "Записывать данные",
                settings.studyMode,
                { on -> store.update { it.copy(studyMode = on) } },
                hint = if (settings.monitoringEnabled) null else "Запись идёт, только когда включено отслеживание",
            )
        }

        SectionCard("Что вы сейчас делаете?") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label.entries.forEach { label ->
                    FilterChip(
                        selected = settings.currentLabel == label,
                        onClick = { store.update { it.copy(currentLabel = label) } },
                        label = { Text(label.title) },
                    )
                }
            }
            Text(
                "Детектор сейчас видит: ${monitor.posture.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        monitor.lastWindow?.let { w ->
            SectionCard("Последнее окно датчиков") {
                StatRow("Замеров акселерометра", w.accelSamples.toString())
                StatRow("СКО ускорения, м/с²", "%.3f".format(Locale.US, w.accelMagStd))
                StatRow("Гравитация x / y / z", "%.2f / %.2f / %.2f".format(Locale.US, w.gravityX, w.gravityY, w.gravityZ))
                StatRow("Гироскоп, рад/с", "%.3f".format(Locale.US, w.gyroMagMean))
                StatRow("Шаги", w.steps.toString())
            }
        }

        SectionCard("Точность по вашим меткам") {
            StatRow("Записано окон", stats.rows.toString())
            StatRow("Окон с меткой", stats.labeled.toString())
            StatRow("Совпадение", if (stats.labeled > 0) "${stats.accuracyPercent}%" else "—")
            StatRow("Ложное «сидит»", stats.falseSitting.toString())
            StatRow("Пропущенное сидение", stats.missedSitting.toString())
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val files = logger.files()
                if (files.isEmpty()) {
                    Toast.makeText(context, "Пока нет записанных данных", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
                val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "text/csv"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Отправить данные"))
            }) { Text("Отправить CSV") }
            OutlinedButton(onClick = { logger.clear() }) { Text("Очистить") }
        }
    }
}
