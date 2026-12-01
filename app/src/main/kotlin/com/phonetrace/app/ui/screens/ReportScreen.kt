package com.phonetrace.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.phonetrace.app.ui.ReportViewModel
import com.phonetrace.app.ui.Routes
import com.phonetrace.app.ui.components.CategoryBadge
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.components.StatTile
import com.phonetrace.app.ui.theme.LocalStatus
import com.phonetrace.core.analysis.Category
import com.phonetrace.core.analysis.Finding
import com.phonetrace.core.model.SessionMode

@Composable
fun ReportScreen(start: Long, end: Long, sessionId: String?, nav: NavHostController, vm: ReportViewModel = viewModel()) {
    LaunchedEffect(start, end, sessionId) { vm.load(start, end, sessionId) }
    val report by vm.report.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var showNormal by rememberSaveable { mutableStateOf(false) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let(vm::exportPdf)
    }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val kind = session?.let { s -> runCatching { SessionMode.valueOf(s.mode).label }.getOrNull() } ?: "Akıllı rapor"
            ScreenHeader(kind, "${dateTime(start)} – ${dateTime(end)}", onBack = { nav.popBackStack() })
        }
        message?.let { m -> item { Notice(Icons.Filled.Info, m, MaterialTheme.colorScheme.primary) } }
        val r = report
        if (r == null) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp)) { CircularProgressIndicator() } }
            return@LazyColumn
        }
        val s = r.summary
        item {
            SectionCard(title = "Özet") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    StatTile("Olay", s.totalEvents.toString())
                    StatTile("Ekran açılma", s.screenOnCount.toString())
                    StatTile("Ekran süresi", dur(s.screenOnMillis))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    StatTile("Kilit göst./gizl.", "${s.keyguardShownCount}/${s.keyguardHiddenCount}")
                    StatTile("Uygulama geçişi", s.appTransitionCount.toString())
                    StatTile("Farklı uygulama", s.distinctApps.toString())
                }
                Text(
                    "Doğrulanmış kayıt kapsamı: ${dur(s.coveredMillis)} / ${dur(s.rangeMillis)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Category.entries.reversed()) { c ->
                        Column { CategoryBadge(c); Text("${s.categoryCounts[c] ?: 0} bulgu", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Ne oldu?") {
                Text(r.narrativeText.ifEmpty { "Anlatılacak olay yok." }, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (r.coverageNotes.isNotEmpty()) {
            item {
                SectionCard(title = "Kayıt kapsamı uyarıları") {
                    r.coverageNotes.forEach { Notice(Icons.Filled.Info, it, LocalStatus.current.uncertain) }
                }
            }
        }
        val important = r.findings.filter { it.category != Category.NORMAL }
        val normal = r.findings.filter { it.category == Category.NORMAL }
        item { Text("Değerlendirmeler", style = MaterialTheme.typography.titleMedium) }
        if (important.isEmpty()) item { Text("Belirsiz, olası etkileşim veya incelenmesi önerilen bulgu yok.", style = MaterialTheme.typography.bodyMedium) }
        items(important) { FindingCard(it, nav) }
        if (normal.isNotEmpty()) {
            item {
                TextButton(onClick = { showNormal = !showNormal }) {
                    Text(if (showNormal) "Normal sistem aktivitelerini gizle" else "Normal sistem aktivitelerini göster (${normal.size})")
                }
            }
            if (showNormal) items(normal) { FindingCard(it, nav) }
        }
        item {
            SectionCard {
                Text(r.disclaimer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Analiz motoru: ${r.engine}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            OutlinedButton(onClick = { pdf.launch("phonetrace-rapor-$start.pdf") }, modifier = Modifier.fillMaxWidth()) { Text("PDF olarak dışa aktar") }
        }
    }
}

@Composable
private fun FindingCard(f: Finding, nav: NavHostController) {
    SectionCard {
        CategoryBadge(f.category)
        Text(
            (if (f.end - f.start > 60_000) "${hm(f.start)}–${hm(f.end)} · " else "${hm(f.start)} · ") + f.title,
            style = MaterialTheme.typography.titleMedium,
        )
        Text("Gözlemler", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        f.observations.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        Text("Çıkarım", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(f.inference, style = MaterialTheme.typography.bodyMedium)
        Text("Gerekçe", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(f.reasoning, style = MaterialTheme.typography.bodyMedium)
        if (f.eventIds.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(f.eventIds.withIndex().toList()) { (i, id) ->
                    AssistChip(onClick = { nav.navigate(Routes.event(id)) }, label = { Text("Olay ${i + 1}") })
                }
            }
        }
    }
}
