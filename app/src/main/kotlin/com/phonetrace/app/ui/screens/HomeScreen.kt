package com.phonetrace.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.phonetrace.app.system.Capabilities
import com.phonetrace.app.ui.HomeViewModel
import com.phonetrace.app.ui.Routes
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.components.StatTile
import com.phonetrace.app.ui.lastNightRange
import com.phonetrace.app.ui.navigateTab
import com.phonetrace.app.ui.theme.LocalStatus
import com.phonetrace.core.model.EventType

@Composable
fun HomeScreen(nav: NavHostController, vm: HomeViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val todayCount by vm.todayCount.collectAsStateWithLifecycle()
    val warnings by vm.warnings.collectAsStateWithLifecycle()
    val live by vm.liveRunning.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val status = LocalStatus.current

    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.startNight(live = true) { nav.navigateTab(Routes.NIGHT) }
    }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("PhoneTrace", "Telefon aktivite günlüğünüz") }
        if (ui.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!ui.permission) {
            item {
                SectionCard {
                    Notice(
                        Icons.Filled.Warning,
                        "Kullanım erişimi izni verilmemiş. Bu izin olmadan ekran, kilit ve uygulama olayları alınamaz ve yeni kayıt yapılmaz.",
                        status.review,
                    )
                    Button(onClick = { context.startActivity(Capabilities.usageAccessIntent()) }) { Text("İzni Android ayarlarından ver") }
                }
            }
        }
        item {
            SectionCard(title = "İzleme durumu") {
                val a = active
                val text = when {
                    a != null -> "Gece oturumu devam ediyor (başlangıç ${dateTime(a.startTime)})." +
                        if (a.liveMonitoring) (if (live) " Canlı izleme açık." else " Canlı izleme beklenmedik şekilde durdu.") else ""
                    settings.dailyMode -> "Günlük kayıt açık. Sistem geçmişi düzenli aralıklarla içe aktarılıyor."
                    else -> "Sürekli izleme kapalı. Geçmiş yalnızca uygulamayı açtığınızda veya analiz istediğinizde sorgulanır."
                }
                Text(text, style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    StatTile("Bugünkü olay", todayCount.toString())
                    StatTile("Bugünkü kayıt kapsamı", "${dur(ui.coverageTodayMs)} / ${dur(ui.elapsedTodayMs)}")
                }
                Text(
                    "Kapsam, sistem geçmişinin eksiksiz sorgulandığı doğrulanmış süredir.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "Son aktivite") {
                val e = latest
                if (e == null) {
                    Text("Henüz kayıt yok.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        "${dateTime(e.timestamp)} — ${e.type.label}" + (e.packageName?.let { " (${vm.label(it)})" } ?: ""),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    OutlinedButton(onClick = { nav.navigate(Routes.event(e.id)) }) { Text("Ayrıntılar") }
                }
            }
        }
        item {
            SectionCard(title = "Hızlı işlemler") {
                if (active == null) {
                    Button(onClick = { vm.startNight(false) { nav.navigateTab(Routes.NIGHT) } }, modifier = Modifier.fillMaxWidth()) {
                        Text("Gece oturumunu başlat")
                    }
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.startNight(true) { nav.navigateTab(Routes.NIGHT) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Canlı izlemeyle başlat") }
                } else {
                    Button(onClick = { nav.navigateTab(Routes.NIGHT) }, modifier = Modifier.fillMaxWidth()) { Text("Gece oturumuna git") }
                }
                OutlinedButton(
                    onClick = { lastNightRange(settings).let { nav.navigate(Routes.report(it.start, it.end)) } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Son geceyi analiz et") }
                OutlinedButton(onClick = { nav.navigate(Routes.SESSIONS) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Zaman aralığı analizi ve oturum geçmişi")
                }
            }
        }
        if (warnings.isNotEmpty()) {
            item {
                SectionCard(title = "Son 24 saatteki uyarılar") {
                    warnings.take(5).forEach { w ->
                        Notice(
                            if (w.type == EventType.PERMISSION_REVOKED) Icons.Filled.Warning else Icons.Filled.Info,
                            "${dateTime(w.timestamp)} — ${w.type.label}. ${w.detail.orEmpty()}",
                            status.possible,
                        )
                    }
                }
            }
        }
    }
}
