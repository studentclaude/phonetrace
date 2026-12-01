package com.phonetrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonetrace.app.ui.StatsViewModel
import com.phonetrace.app.ui.components.BarList
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.components.StatTile
import com.phonetrace.core.text.TurkishText

@Composable
fun StatsScreen(vm: StatsViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.load() }
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val primary = MaterialTheme.colorScheme.primary

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("İstatistikler", "Kaydedilmiş olaylara göre") }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Günlük", "Haftalık").forEachIndexed { i, label ->
                    SegmentedButton(selected = tab == i, onClick = { tab = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
        }
        if (ui.loading) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp)) { CircularProgressIndicator() } }
            return@LazyColumn
        }
        if (tab == 0) {
            val today = ui.days.lastOrNull()
            if (today != null) {
                item {
                    SectionCard(title = "Bugün") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            StatTile("Ekran süresi", dur(today.screenOnMillis))
                            StatTile("Ekran açılma", today.screenOnCount.toString())
                            StatTile("Kilit gizlenme", today.unlockCount.toString())
                        }
                    }
                }
            }
            item {
                SectionCard(title = "Son 7 gün · ekran süresi") {
                    BarList(
                        ui.days.map { TurkishText.date(it.date) to it.screenOnMillis.toFloat() },
                        { dur(it.toLong()) }, primary, "Kayıt yok.",
                    )
                }
            }
            item {
                SectionCard(title = "Son 7 gün · kilit ekranı gizlenme sayısı") {
                    BarList(ui.days.map { TurkishText.date(it.date) to it.unlockCount.toFloat() }, { it.toInt().toString() }, primary, "Kayıt yok.")
                }
            }
            item {
                SectionCard(title = "Bugün en çok kullanılan uygulamalar") {
                    BarList(
                        today?.appMillis?.entries?.sortedByDescending { it.value }?.take(8)?.map { vm.label(it.key) to it.value.toFloat() }.orEmpty(),
                        { dur(it.toLong()) }, primary, "Bugün uygulama kullanımı kaydedilmedi.",
                    )
                }
            }
        } else {
            item {
                SectionCard(title = "Son 4 hafta · ekran süresi") {
                    BarList(
                        ui.weeks.map { "${TurkishText.date(it.from)} – ${TurkishText.date(it.to)}" to it.screenOnMillis.toFloat() },
                        { dur(it.toLong()) }, primary, "Kayıt yok.",
                    )
                }
            }
            ui.week?.let { w ->
                item {
                    SectionCard(title = "Son 7 gün") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            StatTile("Ekran süresi", dur(w.screenOnMillis))
                            StatTile("Ekran açılma", w.screenOnCount.toString())
                            StatTile("Olay", w.eventCount.toString())
                        }
                    }
                }
                item {
                    SectionCard(title = "Son 7 gün en çok kullanılan uygulamalar") {
                        BarList(
                            w.appMillis.entries.sortedByDescending { it.value }.take(10).map { vm.label(it.key) to it.value.toFloat() },
                            { dur(it.toLong()) }, primary, "Uygulama kullanımı kaydedilmedi.",
                        )
                    }
                }
            }
        }
        item {
            Text(
                "İstatistikler yalnızca PhoneTrace'in içe aktardığı kayıtlardan hesaplanır; kayıt kapsamı dışındaki süreler dahil değildir.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
