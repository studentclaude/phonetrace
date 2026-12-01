package com.phonetrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.phonetrace.app.ui.Routes
import com.phonetrace.app.ui.SessionSummary
import com.phonetrace.app.ui.SessionsViewModel
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.theme.LocalStatus
import com.phonetrace.core.analysis.Category
import com.phonetrace.core.model.SessionMode
import com.phonetrace.core.model.SessionStatus
import com.phonetrace.core.model.TimeRange
import com.phonetrace.core.text.TurkishText
import java.time.LocalDate

@Composable
fun SessionsScreen(nav: NavHostController, vm: SessionsViewModel = viewModel()) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val comparison by vm.comparison.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var fromDate by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(1).toString()) }
    var fromMin by rememberSaveable { mutableIntStateOf(23 * 60) }
    var toDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var toMin by rememberSaveable { mutableIntStateOf(7 * 60) }
    var dialog by rememberSaveable { mutableStateOf("") }

    when (dialog) {
        "fd" -> DatePick(LocalDate.parse(fromDate), { dialog = "" }) { fromDate = it.toString() }
        "td" -> DatePick(LocalDate.parse(toDate), { dialog = "" }) { toDate = it.toString() }
        "ft" -> TimePick(fromMin, { dialog = "" }) { fromMin = it }
        "tt" -> TimePick(toMin, { dialog = "" }) { toMin = it }
    }
    val rangeStart = LocalDate.parse(fromDate).atStartOfDay(zone).plusMinutes(fromMin.toLong()).toInstant().toEpochMilli()
    val rangeEnd = minOf(LocalDate.parse(toDate).atStartOfDay(zone).plusMinutes(toMin.toLong()).toInstant().toEpochMilli(), System.currentTimeMillis())

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Oturum geçmişi", "Gece oturumları ve aralık analizleri", onBack = { nav.popBackStack() }) }
        message?.let { m -> item { Notice(Icons.Filled.Warning, m, LocalStatus.current.review) } }
        item {
            SectionCard(title = "Zaman aralığı analizi") {
                Text(
                    "Android'in kullanım geçmişinde bulunan bir aralığı seçin. Sistem bu geçmişi sınırlı süre saklar; eski aralıklarda kayıt bulunmayabilir.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Başlangıç", Modifier.weight(1f))
                    OutlinedButton(onClick = { dialog = "fd" }) { Text(TurkishText.date(LocalDate.parse(fromDate))) }
                    OutlinedButton(onClick = { dialog = "ft" }) { Text(minuteText(fromMin)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Bitiş", Modifier.weight(1f))
                    OutlinedButton(onClick = { dialog = "td" }) { Text(TurkishText.date(LocalDate.parse(toDate))) }
                    OutlinedButton(onClick = { dialog = "tt" }) { Text(minuteText(toMin)) }
                }
                val valid = rangeEnd > rangeStart
                if (!valid) Text("Bitiş başlangıçtan sonra olmalı.", color = MaterialTheme.colorScheme.error)
                Button(
                    enabled = valid,
                    onClick = { vm.analyzeRange(TimeRange(rangeStart, rangeEnd)) { s -> nav.navigate(Routes.report(s.startTime, s.endTime!!, s.id)) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Aralığı analiz et") }
            }
        }
        if (selected.size == 2) {
            item { Button(onClick = { vm.compare() }, modifier = Modifier.fillMaxWidth()) { Text("Seçili iki oturumu karşılaştır") } }
        }
        if (comparison.size == 2) item { ComparisonCard(comparison) }
        if (sessions.isEmpty()) item { Text("Henüz oturum yok.", style = MaterialTheme.typography.bodyMedium) }
        items(sessions, key = { it.id }) { s ->
            val done = s.endTime != null
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(runCatching { SessionMode.valueOf(s.mode).label }.getOrDefault(s.mode), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${dateTime(s.startTime)} – ${s.endTime?.let(::dateTime) ?: "devam ediyor"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            runCatching { SessionStatus.valueOf(s.status).label }.getOrDefault(s.status) +
                                (s.endTime?.let { " · ${dur(it - s.startTime)}" } ?: "") + if (s.liveMonitoring) " · canlı izleme" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (done) Checkbox(checked = s.id in selected, onCheckedChange = { vm.toggle(s.id) })
                }
                if (done) OutlinedButton(onClick = { nav.navigate(Routes.report(s.startTime, s.endTime!!, s.id)) }) { Text("Raporu aç") }
            }
        }
    }
}

@Composable
private fun ComparisonCard(items: List<SessionSummary>) {
    val (a, b) = items
    SectionCard(title = "Karşılaştırma") {
        Row(Modifier.fillMaxWidth()) {
            Text("", Modifier.weight(1.4f))
            Text(TurkishText.date(TurkishText.dateOf(a.session.startTime, zone)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(TurkishText.date(TurkishText.dateOf(b.session.startTime, zone)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        }
        val rows = listOf(
            "Süre" to { s: SessionSummary -> dur(s.report.summary.rangeMillis) },
            "Olay" to { s: SessionSummary -> s.report.summary.totalEvents.toString() },
            "Ekran açılma" to { s: SessionSummary -> s.report.summary.screenOnCount.toString() },
            "Ekran süresi" to { s: SessionSummary -> dur(s.report.summary.screenOnMillis) },
            "Kilit gizlendi" to { s: SessionSummary -> s.report.summary.keyguardHiddenCount.toString() },
            "Uygulama geçişi" to { s: SessionSummary -> s.report.summary.appTransitionCount.toString() },
            Category.REVIEW.label to { s: SessionSummary -> (s.report.summary.categoryCounts[Category.REVIEW] ?: 0).toString() },
            Category.POSSIBLE_INTERACTION.label to { s: SessionSummary -> (s.report.summary.categoryCounts[Category.POSSIBLE_INTERACTION] ?: 0).toString() },
            "Doğrulanmış kapsam" to { s: SessionSummary -> dur(s.report.summary.coveredMillis) },
        )
        rows.forEach { (label, f) ->
            Row(Modifier.fillMaxWidth()) {
                Text(label, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium)
                Text(f(a), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(f(b), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
