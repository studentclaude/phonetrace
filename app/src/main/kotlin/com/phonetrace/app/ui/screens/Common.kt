package com.phonetrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.phonetrace.core.model.EventType
import com.phonetrace.core.text.TurkishText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

val ScreenPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
val zone: ZoneId get() = ZoneId.systemDefault()

fun hm(ts: Long) = TurkishText.hhmm(ts, zone)
fun hms(ts: Long) = TurkishText.hhmmss(ts, zone)
fun dateTime(ts: Long) = TurkishText.dateTime(ts, zone)
fun dur(ms: Long) = TurkishText.duration(ms)

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
            Spacer(Modifier.width(4.dp))
        }
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun DatePick(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("Tamam") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    ) { DatePicker(state = state) }
}

@Composable
fun TimePick(initialMinute: Int, onDismiss: () -> Unit, onPicked: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = initialMinute / 60, initialMinute = initialMinute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPicked(state.hour * 60 + state.minute); onDismiss() }) { Text("Tamam") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
        text = { TimePicker(state = state) },
    )
}

fun minuteText(m: Int) = "%02d.%02d".format(m / 60, m % 60)

/** Olay türünün ne anlama geldiği ve sınırlamaları. */
fun explain(type: EventType): String = when (type) {
    EventType.SCREEN_INTERACTIVE -> "Ekran etkileşimli duruma geçti. Bildirim, arama, şarj veya kaldırınca uyandırma gibi nedenlerle kendiliğinden de olabilir; tek başına kullanım kanıtı değildir."
    EventType.SCREEN_NON_INTERACTIVE -> "Ekran etkileşimsiz duruma geçti (kapandı). Zaman aşımı veya güç tuşu ile olabilir."
    EventType.KEYGUARD_SHOWN -> "Kilit ekranı gösterildi."
    EventType.KEYGUARD_HIDDEN -> "Kilit ekranı gizlendi. Kilit manuel olarak açılmış olabileceği gibi yüz tanıma, Smart Lock veya kilitsiz ekran ayarı nedeniyle de gizlenebilir."
    EventType.APP_FOREGROUND -> "Uygulamanın bir ekranı ön plana geldi. Alarm, arama veya bildirimler uygulamaları kendiliğinden açabilir; kullanıcının açtığı kesin değildir."
    EventType.APP_BACKGROUND -> "Uygulamanın ekranı ön plandan ayrıldı."
    EventType.DEVICE_STARTUP -> "Android cihaz açılışını kaydetti."
    EventType.DEVICE_SHUTDOWN -> "Android cihaz kapanışını kaydetti."
    EventType.BOOT_DETECTED -> "Sistem açılış sayacındaki değişiklikten yeniden başlatma türetildi; zaman yaklaşık olabilir."
    EventType.POWER_CONNECTED, EventType.POWER_DISCONNECTED -> "Canlı izleme sırasında şarj bağlantısındaki değişiklik gözlendi."
    EventType.BATTERY_STATUS -> "Senkronizasyon sırasında okunan anlık pil durumu."
    EventType.MONITORING_STARTED, EventType.MONITORING_STOPPED -> "PhoneTrace izleme durumu değişti."
    EventType.MONITORING_INTERRUPTED -> "İzlemede kesinti tespit edildi. Bu aralıkta bazı olaylar kaydedilmemiş olabilir."
    EventType.PERMISSION_REVOKED -> "Kullanım erişimi izni kaldırıldı; sistem geçmişi sorgulanamadı."
    EventType.PERMISSION_GRANTED -> "Kullanım erişimi izni verildi."
    EventType.TIME_CHANGED -> "Sistem saati değişti. Bu noktaya yakın zaman damgaları tutarsız olabilir."
    EventType.TIMEZONE_CHANGED -> "Saat dilimi değişti. Zamanlar cihazın güncel saat dilimine göre gösterilir."
    EventType.MOTION_DETECTED -> "İvmeölçerde eşik üzerinde hareket algılandı. Telefonun yerinden oynaması (ör. yatakta) dahil pek çok nedeni olabilir; fiziksel dokunma kanıtı değildir."
}
