# PhoneTrace — Akıllı Telefon Aktivite Günlüğü

Kendi Android telefonunuzun aktivite geçmişini Android'in resmi kullanım geçmişinden (UsageEvents) okuyan, olayları kronolojik olarak gösteren ve anlaşılır Türkçe raporlara dönüştüren, tamamen çevrimdışı bir uygulama.

Örnek rapor:

> 00.48'de telefonun ekranı kapandı. 02.14'te ekran yeniden açıldı ancak kilit ekranından çıkış kaydedilmedi. 03.42'de kilit ekranı gizlendi ve ardından WhatsApp ön plana geldi. Bu olay dizisi manuel kullanım ihtimali taşıyor. İşlemi kimin gerçekleştirdiği belirlenemiyor.

## Özellikler
- **Gece modu:** Oturumu siz başlatır ve bitirirsiniz; bitince olay sayısı, ekran aktivitesi, kilit ekranı olayları, uygulama geçişleri ve incelenmesi önerilen aktiviteler raporlanır.
- **Günlük mod:** Açık tercihle sistem geçmişi ~30 dakikada bir içe aktarılır.
- **Zaman aralığı analizi:** Android'in hâlâ sakladığı geçmiş bir tarih/saat aralığını seçip analiz edin.
- **Kural tabanlı analiz:** Her değerlendirme dört kategoriden birine girer — Normal sistem aktivitesi (yeşil, ✓), Nedeni belirsiz (mavi, ⓘ), Olası kullanıcı etkileşimi (amber, kişi ikonu), İncelenmesi önerilen (kırmızı, ⚠). Gözlemler, çıkarım ve gerekçe ayrı gösterilir; ilgili olaylara tıklanabilir. Güven yüzdesi üretilmez.
- Zaman çizelgesi (tarih, saat aralığı, uygulama, olay türü filtreleri), olay detayı, günlük/haftalık istatistik ve uygulama kullanım grafikleri, gece oturumu karşılaştırması.
- İsteğe bağlı **canlı izleme** (görünür bildirim + Durdur): şarj bağlantısı olayları ve kullanıcı açarsa ivmeölçer hareketi.
- Biyometrik/ekran kilidi koruması, CSV/JSON/PDF dışa aktarma, 7/30/90 gün saklama, tüm kayıtları silme, açık/koyu/sistem teması.

## Kaydedilen olaylar ve kaynakları
| Olay | Kaynak |
|---|---|
| Ekran etkileşimli/etkileşimsiz, kilit ekranı gösterildi/gizlendi | UsageEvents (API 28+) |
| Uygulama ön plana geldi/ayrıldı ve süreleri | UsageEvents |
| Cihaz açılış/kapanış | UsageEvents (API 29+); yoksa açılış sayacından türetilir |
| Saat / saat dilimi değişikliği | `TIME_SET`, `TIMEZONE_CHANGED` yayınları + monotonik saat karşılaştırması |
| Şarj bağlandı/çıkarıldı | Yalnızca canlı izleme açıkken (Android 8+ bu yayınları arka planda iletmez) |
| Pil durumu | İzleme etkinken her senkronda anlık okuma |
| İzleme başlangıç/bitiş/kesinti, izin kaldırıldı/verildi | Uygulama |

Her olay için benzersiz ID, zaman damgası, tür, veri kaynağı, paket adı (varsa), oturum ID'si ve doğrulama durumu (Sistem kaydı / Canlı gözlem / Türetilmiş) saklanır.

## İzinler
- `PACKAGE_USAGE_STATS` — yalnızca **Ayarlar > Kullanım erişimi** ekranından kullanıcı verebilir. Kaldırılırsa veri toplama durur ve kesinti kaydedilir.
- `RECEIVE_BOOT_COMPLETED` — yeniden başlatma sonrası senkron.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` — yalnızca canlı izleme için.
- `USE_BIOMETRIC`, `WAKE_LOCK` — androidx.biometric ve WorkManager kütüphanelerinden gelir. Uygulama kodu wake lock almaz; WorkManager iş çalıştırırken kısa süreli kullanır.
- **İnternet izni yoktur.** CI her derlemede APK'da `INTERNET` izni olmadığını doğrular.

## Gizlilik
Erişilebilirlik Hizmeti, bildirim/mesaj içeriği, klavye, şifre, tarayıcı geçmişi, kamera ve mikrofon kullanılmaz. Veriler uygulamanın özel deposundadır, yedekleme kapalıdır (`allowBackup=false`, veri çıkarma kuralları tümünü hariç tutar). Uygulama gizlenemez; gizli izleme özelliği yoktur.

## Sınırlamalar (önemli)
- Android, UsageEvents geçmişini **sınırlı süre** saklar (cihaza göre değişir, genellikle birkaç gün). Daha eski aralıklar analiz edilemez.
- Kilit ekranının gizlenmesi yüz tanıma, Smart Lock veya kilitsiz ekran ayarıyla da olabilir; bir uygulamanın ön plana gelmesi alarm/arama nedeniyle otomatik olabilir. Rapor bu yüzden **kimin** kullandığını söylemez.
- Kayıt kapsamı doğrulanamayan aralıklar için "kullanılmadı" sonucu üretilmez.
- WorkManager kesin zamanlama garanti etmez; olaylar sistem geçmişinden geldiği için zamanları yine doğrudur. Zorla durdurma periyodik işleri uygulama tekrar açılana kadar durdurur; bu süre "izleme kesintisi" olarak işaretlenir.
- Ekran kapalıyken ivmeölçer verisi, wake lock kullanılmadığı için cihaz donanımına bağlı olarak gecikebilir veya kaybolabilir. Hareket, fiziksel dokunma kanıtı değildir.
- Pil tüketimi ölçülmedi; değer iddia edilmez.

## Kurulum
1. GitHub'da **Actions** sekmesinden son başarılı "Android CI" çalışmasını açın ve `phonetrace-debug-apk` artifact'ini indirin; ya da **Releases** sayfasından `phonetrace-debug.apk` dosyasını indirin.
2. Telefonda bilinmeyen kaynaktan yüklemeye izin verip APK'yı açın (minimum Android 10 / API 29).
3. Uygulamadaki adımları izleyin ve **Kullanım erişimi** iznini verin.

## Kullanım
- **Uyumadan önce:** Gece sekmesi → "Gece oturumunu başlat" (şarj olayları için "Canlı izleme"yi açabilirsiniz).
- **Uyanınca:** "Oturumu bitir ve raporu gör". Rapor; özet, olayların anlatımı, kapsam uyarıları ve gerekçeli değerlendirmeleri içerir.
- Oturum başlatmayı unuttuysanız: Ana sayfa → "Son geceyi analiz et" veya Oturum geçmişi → "Zaman aralığı analizi".

## Gerçek cihazda test edilmesi gerekenler
Bulut ortamında doğrulanamadı:
- UsageEvents'te `SCREEN_INTERACTIVE`, `KEYGUARD_*`, `DEVICE_STARTUP/SHUTDOWN` olaylarının üretici yazılımlarında (Samsung, Xiaomi vb.) gerçekten gelmesi ve saklama süresi.
- Kullanım erişimi izninin kaldırılması/verilmesi ve kesinti uyarıları.
- Yeniden başlatma sonrası açılış kaydı ve canlı izlemenin durduğunun gösterilmesi.
- Saat/saat dilimi elle değiştirildiğinde uyarı ve olay zamanları.
- Canlı izleme bildirimi, Durdur düğmesi, şarj olayları; Android 14+ özel kullanım ön plan servisi.
- İvmeölçer hareket eşiği (1,5 m/s²) ve ekran kapalıyken davranış; pil tüketimi.
- Biyometrik kilit (parmak izi/yüz/PIN), PDF/CSV/JSON dosya kaydı.
- Agresif pil yöneticilerinin WorkManager'ı geciktirmesi.

## Geliştirme
- `:core` — saf Kotlin: model, normalizasyon ve tekilleştirme, `SyncPlanner`, `RuleBasedAnalyzer` (`ActivityAnalyzer` arayüzü ile ileride isteğe bağlı AI sağlayıcıları eklenebilir), Türkçe metin, istatistik, dışa aktarma.
- `:app` — Jetpack Compose + Material 3, MVVM, Room, DataStore, WorkManager, BiometricPrompt.
- Komutlar: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
