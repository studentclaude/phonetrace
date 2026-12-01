package com.phonetrace.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonetrace.app.system.Capabilities
import com.phonetrace.app.ui.OnboardingViewModel
import com.phonetrace.app.ui.components.Notice
import com.phonetrace.app.ui.components.SectionCard
import com.phonetrace.app.ui.theme.LocalStatus

@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = viewModel()) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var daily by rememberSaveable { mutableStateOf(false) }
    val permission by vm.permission.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Adım ${step + 1} / 4", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        when (step) {
            0 -> {
                ScreenHeader("PhoneTrace'e hoş geldiniz")
                SectionCard {
                    Text(
                        "PhoneTrace, kendi telefonunuzda ekranın açılıp açılmadığını, kilit ekranından çıkılıp çıkılmadığını ve " +
                            "hangi uygulamaların ön plana geldiğini kronolojik olarak gösterir. Olayları Türkçe açıklar ve " +
                            "manuel kullanım ihtimali taşıyan olay dizilerini gerekçeleriyle listeler.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "Kimin kullandığını, fiziksel dokunmayı veya yetkisiz erişimi kanıtlayamaz; bu konularda kesin sonuç vermez.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            1 -> {
                ScreenHeader("Gizlilik")
                SectionCard(title = "Toplanan") {
                    Text("• Ekran açılma/kapanma, kilit ekranı gösterilme/gizlenme\n• Ön plana gelen uygulama adları ve süreleri\n• Cihaz açılış/kapanış, saat değişikliği, izin durumu\n• İsteğe bağlı: şarj olayları ve ivmeölçer hareketi (canlı izlemede)")
                }
                SectionCard(title = "Asla toplanmayan") {
                    Text("• Mesaj, bildirim içeriği, şifre, klavye girişi\n• Tarayıcı geçmişi, kamera, mikrofon\n• Diğer uygulamaların ekran içeriği (Erişilebilirlik Hizmeti kullanılmaz)")
                }
                Text(
                    "Veriler yalnızca bu cihazda kalır, yedeklenmez ve uygulamanın internet izni yoktur. Tüm kayıtları istediğiniz an görebilir ve silebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            2 -> {
                ScreenHeader("Kullanım erişimi izni")
                SectionCard {
                    Text(
                        "Android, kullanım geçmişine erişimi yalnızca Ayarlar üzerinden kullanıcının vermesine izin verir. " +
                            "Açılan listede PhoneTrace'i seçip \"Kullanım erişimine izin ver\" seçeneğini açın.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (permission) Notice(Icons.Filled.CheckCircle, "İzin verildi.", LocalStatus.current.normal)
                    else Notice(Icons.Filled.Warning, "İzin henüz verilmedi.", LocalStatus.current.possible)
                    OutlinedButton(onClick = { context.startActivity(Capabilities.usageAccessIntent()) }) { Text("Android ayarlarını aç") }
                }
            }
            else -> {
                ScreenHeader("Kayıt tercihi")
                SectionCard {
                    ToggleRow(
                        "Günlük mod",
                        "Açarsanız günlük aktivite geçmişi düzenli olarak içe aktarılır. Kapalıyken yalnızca gece oturumları ve sizin istediğiniz analizler çalışır.",
                        daily,
                    ) { daily = it }
                    Text("Bu tercihi Ayarlar'dan istediğiniz zaman değiştirebilirsiniz.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (step < 3) {
            Button(
                onClick = { step++ },
                enabled = step != 2 || permission,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (step == 2 && !permission) "Devam etmek için izni verin" else "Devam") }
        } else {
            Button(onClick = { vm.finish(daily, onDone) }, modifier = Modifier.fillMaxWidth()) { Text("Başla") }
        }
        if (step > 0) TextButton(onClick = { step-- }) { Text("Geri") }
    }
}

@Composable
fun LockScreen(error: String?, onUnlock: () -> Unit) {
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        ) {
            androidx.compose.material3.Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("PhoneTrace kilitli", style = MaterialTheme.typography.headlineSmall)
            Text("Geçmiş ve raporlar biyometrik kilit ile korunuyor.", style = MaterialTheme.typography.bodyMedium)
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Kilidi aç") }
        }
    }
}
