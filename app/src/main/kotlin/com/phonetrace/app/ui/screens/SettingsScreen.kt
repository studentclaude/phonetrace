package com.phonetrace.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonetrace.app.BuildConfig
import com.phonetrace.app.data.ThemeMode
import com.phonetrace.app.system.Capabilities
import com.phonetrace.app.ui.SettingsViewModel
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val permission by vm.permission.collectAsStateWithLifecycle()
    val count by vm.eventCount.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var timeDialog by rememberSaveable { mutableStateOf("") }
    val bioAvailable = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(vm::exportCsv) }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportJson) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(vm::exportLast24hPdf) }

    when (timeDialog) {
        "start" -> TimePick(s.nightStartMinute, { timeDialog = "" }) { vm.setNightWindow(true, it, s.nightEndMinute) }
        "end" -> TimePick(s.nightEndMinute, { timeDialog = "" }) { vm.setNightWindow(true, s.nightStartMinute, it) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Tüm kayıtlar silinsin mi?") },
            text = { Text("$count olay, tüm oturumlar ve kapsam bilgisi kalıcı olarak silinir. Bu işlem geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteAll(); confirmDelete = false }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } },
        )
    }

    LazyColumn(contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Ayarlar ve gizlilik") }
        message?.let { m -> item { Notice(Icons.Filled.Info, m, MaterialTheme.colorScheme.primary) } }
        item {
            SectionCard(title = "İzinler") {
                Text(if (permission) "Kullanım erişimi: verildi" else "Kullanım erişimi: verilmedi — veri toplanmıyor")
                OutlinedButton(onClick = { context.startActivity(Capabilities.usageAccessIntent()) }) {
                    Text(if (permission) "İzni Android ayarlarında yönet" else "İzni ver")
                }
                Text(
                    "İzni kaldırdığınızda PhoneTrace yeni sistem kaydı alamaz ve bunu kayıt kesintisi olarak işaretler.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "Kayıt") {
                ToggleRow(
                    "Günlük mod",
                    "Açıkken sistem geçmişi yaklaşık 30 dakikada bir içe aktarılır. Android zamanlamayı geciktirebilir; olay zamanları yine de korunur.",
                    s.dailyMode,
                ) { vm.setDaily(it) }
                ToggleRow(
                    "Hareket analizi",
                    "Varsayılan kapalı. Yalnızca gece oturumunda canlı izleme açıkken ivmeölçer kullanılır. Fiziksel dokunma kanıtı değildir.",
                    s.motionEnabled,
                ) { vm.setMotion(it) }
                ToggleRow("Gece zaman aralığı", "\"Son geceyi analiz et\" için kullanılır.", s.nightWindowEnabled) {
                    vm.setNightWindow(it, s.nightStartMinute, s.nightEndMinute)
                }
                if (s.nightWindowEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { timeDialog = "start" }) { Text("Başlangıç ${minuteText(s.nightStartMinute)}") }
                        OutlinedButton(onClick = { timeDialog = "end" }) { Text("Bitiş ${minuteText(s.nightEndMinute)}") }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Güvenlik") {
                ToggleRow(
                    "Biyometrik kilit",
                    if (bioAvailable) "Geçmiş ve raporları açmak için parmak izi, yüz veya ekran kilidi istenir."
                    else "Cihazda ekran kilidi veya biyometri ayarlı değil.",
                    s.biometricLock,
                    enabled = bioAvailable || s.biometricLock,
                ) { vm.setBiometric(it) }
            }
        }
        item {
            SectionCard(title = "Görünüm") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = s.theme == t, onClick = { vm.setTheme(t) },
                            shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                        ) { Text(t.label) }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Veri saklama") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(7, 30, 90).forEachIndexed { i, d ->
                        SegmentedButton(selected = s.retentionDays == d, onClick = { vm.setRetention(d) }, shape = SegmentedButtonDefaults.itemShape(i, 3)) {
                            Text("$d gün")
                        }
                    }
                }
                Text("Kayıtlı olay: $count", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            SectionCard(title = "Dışa aktarma") {
                Text(
                    "Dosyalar yalnızca seçtiğiniz konuma kaydedilir. Uygulamanın internet izni yoktur.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { csv.launch("phonetrace-olaylar.csv") }) { Text("CSV") }
                    OutlinedButton(onClick = { json.launch("phonetrace-olaylar.json") }) { Text("JSON") }
                    OutlinedButton(onClick = { pdf.launch("phonetrace-son-24-saat.pdf") }) { Text("PDF (24 sa)") }
                }
            }
        }
        item {
            SectionCard(title = "Gizlilik") {
                Text(
                    "PhoneTrace yalnızca Android'in resmi kullanım geçmişini okur. Mesaj, bildirim içeriği, klavye girişi, şifre, " +
                        "tarayıcı geçmişi, kamera veya mikrofon verisi toplamaz; Erişilebilirlik Hizmeti kullanmaz. Veriler yalnızca bu " +
                        "cihazda, uygulamanın özel depolama alanında tutulur ve yedeklenmez.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Tüm kayıtları sil") }
            }
        }
        item { Text("Sürüm ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
