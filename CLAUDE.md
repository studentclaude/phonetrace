# PhoneTrace — kalıcı kurallar

## Mimari
- `:core` saf Kotlin/JVM: model, UsageEvents normalizasyonu (deterministik ID ile tekilleştirme), `SyncPlanner`, `RuleBasedAnalyzer` (ActivityAnalyzer arayüzü), Türkçe metin, istatistik, CSV/JSON. Android SDK gerektirmez; iş mantığı burada test edilir.
- `:app` Android: Compose + Material 3, MVVM (ViewModel + StateFlow), Room, DataStore, WorkManager. DI elle: `AppContainer`.
- Birincil veri kaynağı `UsageStatsManager.queryEvents` (geçmiş). Sürekli servis yalnızca kullanıcı "canlı izleme"yi açarsa (şarj olayları, ivmeölçer) — görünür bildirim + durdur düğmesi.

## Değişmez kurallar
- İnternet izni yok, üçüncü taraf veri gönderimi yok, AI API yok (v1). Yedekleme kapalı.
- Accessibility Service, bildirim/mesaj/klavye/tarayıcı içeriği, kamera/mikrofon, gizli izleme, uygulama gizleme YOK.
- Tek başına ekran açılması veya uygulamanın ön plana gelmesi manuel kullanım kanıtı değildir. Güven yüzdesi üretme. Kayıt yoksa ve kapsam doğrulanmamışsa "kullanılmadı" deme. Gözlem ≠ çıkarım.
- Test fixture'ları yalnızca `src/test`; üretimde sahte veri yok.
- Sürümler `gradle/libs.versions.toml`'da (nowinandroid ile uyumlu set). Yeni bağımlılık eklemeden önce gerekçelendir.

## Ortam notu
- Bulut oturumunda dl.google.com engelli: `:app` yalnızca GitHub Actions'da derlenir. `:core` yerelde scratchpad'deki ayrı settings ile test edilir.
