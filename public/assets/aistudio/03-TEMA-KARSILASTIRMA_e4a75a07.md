# KIZILKAN ELITE v18.7.42 ↔ AI Studio (`b9a4c83`) — TEMA KARŞILAŞTIRMASI

Görsel: `karsilastirma.png` (simge, TV afişi, 4 temanın renkleri yan yana).
Kaynaklar: ELITE `frontend/src/theme/themes.ts`, `src/hooks/useTVFocus.ts`, `app.json`, `tools/make-icons.py` ·
AI Studio `ui/theme/Color.kt`, `Theme.kt`, `Type.kt`, `ui/tv/RemoteKeyDispatcher.kt`, `res/values/*`, `res/drawable/*`, `res/font/*`.

## 1. Özet tablo

| Konu | ELITE | AI Studio ŞU AN | Düzeltme sonrası (Prompt 2) | Durum |
|---|---|---|---|---|
| Tema sayısı | 4 (Netflix, Türk Bayrağı, Modern, Vu IPTV) | 4, aynı adlar | 4 | ✅ eşit |
| Ana renkler (zemin/yüzey/yükseltilmiş/marka) | — | ELITE ile **birebir** kopyalanmış | aynı | ✅ |
| Yazı 3 (`onSurfaceTertiary`) | var (#999999 / #F2D8DC / #C8D0D8 / #B5C1DE) | **YOK** (`secondary`'ye kaymış) | `textTertiary` eklendi | ✅ düzeldi |
| Ters yüzey (`surfaceInverse`) | var | YOK | eklendi | ✅ |
| Netflix "ikincil" | yok | `#B81D24` (uydurma, siyahta düşük kontrast) | kalır ama uyarılarda `warning` kullanılır (T8) | ⚠️→✅ |
| Uyarı rengi | ayrı rol yok | var (sarı/turuncu) | korunur | ➕ AI Studio'da fazladan iyi |
| Material3 kart/diyalog/menü rolleri | RN, gerekmez | **verilmemiş → mor-gri varsayılan** | tüm `surfaceContainer*` rolleri tema rengine bağlandı | 🔴→✅ |
| Açık renk üstünde yazı | — | `onSecondary` hep beyaz (3 temada okunmaz) | parlaklığa göre siyah/beyaz | 🔴→✅ |
| **Yazı tipi** | Sistem fontu (Roboto), tüm Türkçe harfler | Outfit **Thin** + Plus Jakarta + JetBrains Mono, **ğ Ğ ş Ş İ YOK** | sistem fontu + monospace | 🔴→✅ |
| Yazı boyutları | 11/12/14/16/20/24/32 | 10.5–28, TV'de ×1.12 | korunur (TV büyütmesi iyi) | ➕ |
| Köşe yuvarlaklığı | 6 / 12 / 20 | 8 / 12 / 16 / 22 | 6 / 12 / 20 | ✅ eşitlendi |
| TV odak çerçevesi | 4 dp, marka rengi, %10 büyüme, parlama, %20 dolgu | 2.5 dp, büyüme yok, parlama yok | 4 dp + parlama + kartlarda %6 büyüme | 🔴→✅ |
| TV odak rengi | her temada marka rengi | Türk Bayrağı beyaz, diğerleri marka | Netflix de beyaz (kırmızı düğmede görünür olsun) | ⚠️ bilinçli fark |
| Olası çift odak | yok | `clickable` + ayrıca `focusable` | fazlası kaldırıldı | ⚠️ cihazda doğrula |
| Durum çubuğu | `StatusBar style="light"` sabit | `enableEdgeToEdge()` otomatik → açık temalı telefonda **görünmez simgeler** | koyu stil sabit | 🔴→✅ |
| Açılış ekranı | `#0A0000` + ay-yıldız | siyah pencere, tanım yok | `#0A0000` + ay-yıldız (Android 12+ sistem splash) | ✅ |
| `colors.xml` | — | şablon mor/turkuaz kalıntıları | KIZILKAN renkleri | ✅ |
| **Uygulama simgesi** | Kırmızı ay-yıldız, bayrak kanunu oranları, `#0A0000` | Beyaz "K" + kırmızı ok + oynat üçgeni | ELITE ile **aynı geometri** (vektör) | 🔴→✅ |
| Temalı simge (Android 13+) | — | tam renkli ön plan kullanılıyor | ayrı tek renk ay-yıldız | ✅ |
| Eski Android (7.x) simgesi | PNG | eski "K" webp | vektör ay-yıldız | ✅ |
| TV afişi | yok (simge kullanılıyor) | "K-Play" + yayın dalgaları | ay-yıldız + KIZILKAN / PLAYER | ➕ ELITE'ten de iyi |
| Tema dışı sabit renk | az | ~110 (çoğu oynatıcı üstü yarı saydam katman — doğru) | marka vurguları temaya bağlanır (T9) | ⚠️→✅ |

## 2. Değerlendirme

- **Renk paleti zaten doğru kopyalanmıştı.** Asıl sorun paletin Material3'e eksik bağlanması (mor-gri kartlar/diyaloglar),
  okunmayan yazı rengi ve **Türkçe harfi olmayan fontlar**. Bunlar kullanıcının her ekranda gördüğü kalite sorunları.
- **Simge ve afiş** tamamen farklı bir marka gibi duruyordu; düzeltmeyle ELITE ile aynı kimliğe geliyor.
- **AI Studio'nun iyi yaptıkları korunuyor:** ayrı uyarı rengi, TV'de yazıyı %12 büyütme, TV afişi, odak dolgusu.
- **Bilinçli fark:** Netflix temasında TV odak çerçevesi beyaz. ELITE marka rengi kullanıyor; ama kırmızı düğmenin üstünde kırmızı
  çerçeve kayboluyor. İstersen ELITE'e de aynısını uygulayabiliriz (onaya bağlı, kodlanmadı).
- **Doğrulama sınırı:** Bu değerlendirme kod ve dosya incelemesine dayanıyor. AI Studio APK'sı cihazda açılmadı; çift odak maddesi
  ve gerçek renk görünümü cihazda kontrol edilmeli.
