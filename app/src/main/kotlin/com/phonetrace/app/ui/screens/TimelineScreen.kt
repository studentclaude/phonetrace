package com.phonetrace.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.phonetrace.app.ui.EventGroup
import com.phonetrace.app.ui.Routes
import com.phonetrace.app.ui.TimelineViewModel
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.core.model.ActivityEvent
import com.phonetrace.core.text.TurkishText
import java.time.LocalDate

fun groupIcon(e: ActivityEvent): ImageVector = when (EventGroup.entries.firstOrNull { e.type in it.types }) {
    EventGroup.SCREEN -> Icons.Filled.Phone
    EventGroup.LOCK -> Icons.Filled.Lock
    EventGroup.APP -> Icons.Filled.DateRange
    EventGroup.SYSTEM -> Icons.Filled.Settings
    else -> Icons.Filled.Info
}

@Composable
fun TimelineScreen(nav: NavHostController, vm: TimelineViewModel = viewModel()) {
    val f by vm.filter.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var appMenu by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }

    if (pickDate) DatePick(f.date, { pickDate = false }) { vm.update(f.copy(date = it)) }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ScreenHeader("Zaman çizelgesi", "${events.size} olay") }
                IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, contentDescription = "Yenile") }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.update(f.copy(date = f.date.minusDays(1))) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Önceki gün")
                }
                TextButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f)) {
                    Text(TurkishText.date(f.date) + if (f.date == LocalDate.now()) " (bugün)" else "")
                }
                IconButton(onClick = { vm.update(f.copy(date = f.date.plusDays(1))) }, enabled = f.date < LocalDate.now()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Sonraki gün")
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EventGroup.entries) { g ->
                    FilterChip(
                        selected = g in f.groups,
                        onClick = { vm.update(f.copy(groups = if (g in f.groups) f.groups - g else f.groups + g)) },
                        label = { Text(g.label) },
                    )
                }
            }
        }
        item {
            Box {
                OutlinedButton(onClick = { appMenu = true }) {
                    Text("Uygulama: " + (f.app?.let { p -> apps.firstOrNull { it.first == p }?.second ?: p } ?: "Tümü"))
                }
                DropdownMenu(expanded = appMenu, onDismissRequest = { appMenu = false }) {
                    DropdownMenuItem(text = { Text("Tümü") }, onClick = { vm.update(f.copy(app = null)); appMenu = false })
                    apps.forEach { (pkg, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { vm.update(f.copy(app = pkg)); appMenu = false })
                    }
                }
            }
        }
        item {
            Column {
                Text("Saat aralığı: %02d.00 – %02d.00".format(f.fromHour, f.toHour), style = MaterialTheme.typography.bodyMedium)
                RangeSlider(
                    value = f.fromHour.toFloat()..f.toHour.toFloat(),
                    onValueChange = { r -> vm.update(f.copy(fromHour = r.start.toInt(), toHour = r.endInclusive.toInt().coerceAtLeast(r.start.toInt() + 1))) },
                    valueRange = 0f..24f,
                    steps = 23,
                )
            }
        }
        if (events.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "Bu filtrelere uyan kayıt yok. Kayıt bulunmaması, kayıt kapsamı doğrulanmadıkça telefonun kullanılmadığı anlamına gelmez.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        items(events, key = { it.id }) { e ->
            Row(
                Modifier.fillMaxWidth().clickable { nav.navigate(Routes.event(e.id)) }.padding(vertical = 8.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(groupIcon(e), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.type.label + (e.packageName?.let { " · ${vm.label(it)}" } ?: ""), style = MaterialTheme.typography.bodyLarge)
                    Text("${hms(e.timestamp)} · ${e.verification.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
        }
    }
}
