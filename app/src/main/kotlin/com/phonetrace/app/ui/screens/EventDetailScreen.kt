package com.phonetrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonetrace.app.ui.EventDetailViewModel
import com.phonetrace.app.ui.components.SectionCard

@Composable
fun EventDetailScreen(id: String, onBack: () -> Unit, vm: EventDetailViewModel = viewModel()) {
    LaunchedEffect(id) { vm.load(id) }
    val e by vm.event.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Olay detayı", onBack = onBack) }
        val ev = e
        if (ev == null) {
            if (loaded) item { Text("Olay bulunamadı (silinmiş olabilir).") }
        } else {
            item {
                SectionCard(title = ev.type.label) {
                    Text(explain(ev.type), style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                SectionCard(title = "Kayıt bilgileri") {
                    Field("Zaman", "${dateTime(ev.timestamp)}.${hms(ev.timestamp).takeLast(2)}")
                    Field("Zaman damgası (epoch ms)", ev.timestamp.toString())
                    Field("Olay türü", "${ev.type.label} (${ev.type.name})")
                    Field("Veri kaynağı", ev.source.label)
                    Field("Doğrulama durumu", ev.verification.label)
                    ev.packageName?.let { Field("Uygulama", "${vm.label(it)} ($it)") }
                    ev.className?.let { Field("Ekran sınıfı", it) }
                    Field("Oturum ID", ev.sessionId ?: "—")
                    ev.detail?.let { Field("Ayrıntı", it) }
                    Field("Olay ID", ev.id)
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
