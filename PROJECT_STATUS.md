# Durum

## Tamamlanan
- `:core`: model, normalizasyon + deterministik ID ile tekilleştirme, SyncPlanner, kural tabanlı Türkçe analiz, istatistik, CSV/JSON/rapor metni.
- `:app`: Room/DataStore, SyncEngine (izin, saat, yeniden başlatma, kesinti, silme tabanı), WorkManager, canlı izleme servisi (şarj + ivmeölçer), 9 ekran, biyometrik kilit, CSV/JSON/PDF dışa aktarma, saklama süresi, tümünü silme.
- GitHub Actions: core + app unit test, lint, debug APK, INTERNET izni kontrolü, etiketle Release.

## Testler
- CI #1 yeşil (core 34 + Robolectric 11 test, lint geçti).
- Emülatör/enstrümantasyon testi yok.

## Bilinen sorunlar / doğrulanamayanlar
- Gerçek cihaz davranışları (README listesi), pil tüketimi, sensör davranışı doğrulanmadı.

## Sıradaki adım
- Gerçek cihaz geri bildirimine göre eşik ve metin ayarı; isteğe bağlı emülatör testi.
