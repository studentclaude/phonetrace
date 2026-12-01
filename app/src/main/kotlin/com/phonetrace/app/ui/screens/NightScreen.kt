package com.phonetrace.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.phonetrace.app.system.Capabilities
import com.phonetrace.app.ui.NightViewModel
import com.phonetrace.app.ui.Routes
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.components.StatTile
import com.phonetrace.app.ui.theme.LocalStatus
import kotlinx.coroutines.delay

@Composable
fun NightScreen(nav: NavHostController, vm: NightViewModel = viewModel()) {
    val active by vm.active.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val live by vm.liveRunning.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val count by vm.sessionEventCount.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hasAccel = remember { Capabilities.hasAccelerometer(context) }
    var liveChoice by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active?.id) {
        while (active != null) { now = System.currentTimeMillis(); delay(30_000) }
    }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start(true) }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Gece modu", "Oturumu siz başlatır, siz bitirirsiniz") }
        message?.let { m -> item { Notice(Icons.Filled.Warning, m, LocalStatus.current.review) } }
        val a = active
        if (a == null) {
            item {
                SectionCard(title = "Yeni gece oturumu") {
                    Text(
                        "Oturum boyunca ekran, kilit ekranı ve uygulama olayları Android'in kendi kullanım geçmişinden alınır; " +
                            "bunun için sürekli çalışan bir servis gerekmez. Oturumu bitirdiğinizde rapor hazırlanır.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    ToggleRow(
                        "Canlı izleme",
                        "Şarj bağlantısı olayları yalnızca uygulama çalışırken alınabilir. Açarsanız kalıcı bir bildirim ve Durdur düğmesi gösterilir.",
                        liveChoice,
                    ) { liveChoice = it }
                    ToggleRow(
                        "Hareket analizi (ivmeölçer)",
                        if (hasAccel) "Varsayılan olarak kapalıdır, yalnızca canlı izlemede çalışır. Hareket kaydı fiziksel dokunma kanıtı değildir."
                        else "Bu cihazda ivmeölçer bulunamadı.",
                        settings.motionEnabled && liveChoice && hasAccel,
                        enabled = liveChoice && hasAccel,
                    ) { vm.setMotion(it) }
                    Button(
                        enabled = !busy,
                        onClick = {
                            if (liveChoice && Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.start(liveChoice)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Gece oturumunu başlat") }
                }
            }
        } else {
            item {
                SectionCard(title = "Oturum devam ediyor") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        StatTile("Başlangıç", dateTime(a.startTime))
                        StatTile("Geçen süre", dur(now - a.startTime))
                    }
                    StatTile("Kaydedilen olay (son senkron)", count.toString())
                    Text(
                        "Olaylar Android tarafından kaydedilir ve oturum bitince içe aktarılır; bu sayı gecikmeli güncellenebilir.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (a.liveMonitoring) {
                        if (live) {
                            Text("Canlı izleme açık" + if (a.motionEnabled) " (şarj + hareket)." else " (şarj).")
                        } else {
                            Notice(
                                Icons.Filled.Warning,
                                "Canlı izleme durdu (yeniden başlatma, zorla durdurma veya sistem kısıtlaması). Şarj/hareket olayları bu süre için eksik olabilir.",
                                LocalStatus.current.possible,
                            )
                            OutlinedButton(onClick = { vm.restartLive() }) { Text("Canlı izlemeyi yeniden başlat") }
                        }
                    }
                    Button(
                        enabled = !busy,
                        onClick = { vm.stop { s -> nav.navigate(Routes.report(s.startTime, s.endTime ?: System.currentTimeMillis(), s.id)) } },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Oturumu bitir ve raporu gör") }
                }
            }
        }
        item {
            OutlinedButton(onClick = { nav.navigate(Routes.SESSIONS) }, modifier = Modifier.fillMaxWidth()) { Text("Oturum geçmişi") }
        }
    }
}

@Composable
fun ToggleRow(title: String, description: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
