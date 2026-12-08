# İLK KARŞILAŞTIRMADA ATLANAN FARKLAR (ek inceleme, 08.12.2026)

İlk özellik tablosu ana alanları (oynatıcı, katalog, birleştirme, tarama, medya, yedek, TV, tanılama) kapsıyordu ama
**ekran ekran / ayar ayar** eşleştirme yapılmamıştı. Bu belge o eşleştirmenin sonucudur.
Her "yok" iki tarafta da kodda aranarak doğrulandı (yalnız ad aramasıyla yetinilmedi; örneğin ELITE'te rakamla kanal açma
ilk aramada "yok" çıktı, `plugins/withTvRemoteKeys.js:127`'de bulundu → fark DEĞİL).

## A. ELITE'te var, AI Studio'da YOK

| # | Özellik | ELITE kanıtı | AI Studio durumu | Önem |
|---|---|---|---|---|
| A1 | **Hesap bilgi kartı** (Sağlayıcı Bilgilerim): bitiş, kalan gün, max/aktif bağlantı, paket, MAC, port, protokol, saat dilimi, izinli/yasaklı oynatıcılar, duyurular, M3U linki üret + kopyala + görüntü testi | `app/(tabs)/settings.tsx` `AccountInfoCard` | **DÜZELTME (ilk sürümdeki iddia yanlıştı):** "Kayıtlı Listelerim" kartında `Bitiş: …` ve `Bağlantı: a/m` **gösteriliyor** (`PlaylistToolsScreens.kt` ~359-360). Ama bitiş HAM yazılıyor (Xtream'de Unix sayısı), kalan gün yok; ayrıntılı hesap kartı (paket, kalan gün, M3U linki + kopyala + görüntü testi vb.) yok. Tarih/kalan gün düzeltmesi Prompt 3 (L2) içinde. | ⚠️ |
| A2 | Kurtarılabilir listeler ekranı (Room'da kalmış, menüden düşmüş listeleri geri alma) | `app/recoverable-playlists.tsx` | yok | 🔴 |
| A3 | Otomatik liste yenileme (genel ana anahtar + liste başına) ve "Tümünü Güncelle" | settings "Otomatik Yenileme (Tümü)", "Tümünü Güncelle" | yok — yalnız elle yenileme | 🔴 |
| A4 | İzleyeceğim (watchlist) | `favorites.tsx:211`, `stats.tsx:204` | yok | ⚠️ |
| A5 | Kayıtlarım listesi (yapılan kayıtları görme/oynatma/silme) | settings "Kayıtlarım" | kayıt yapılıyor ama **liste ekranı yok**; yalnız son dosya yolu bir bildirimde | ⚠️ |
| A6 | Ebeveyn: kategori kilitleme | `ParentalContext.tsx` `lockedCategories`, settings:940 | farklı yöntem: anahtar kelime engeli (kategori seçerek kilitleme yok) | ⚠️ |
| A7 | Uygulama simgesine uzun bas → Ara / Favoriler / EPG kısayolları | settings "Ana Ekran Kısayolları", `withShortcutIcons.js` | yok (yalnız kanal başına ana ekrana sabitleme var) | ⚪ |
| A8 | Bildirim paneli medya kontrolü | settings "Bildirim Paneli Kontrolü" | yok (MediaSession yok — H5b ile gelir) | ⚠️ |
| A9 | "Aynı Hesap Analizi" her zaman görünür + kopya varsa otomatik öneri şeridi | settings `merge-duplicates-btn`, `merge-banner` | yalnız Liste Yönetimi ekranında; otomatik öneri yok | ⚪ |
| A10 | Tanılama bölümleri: Native Core telemetri, Player tanılama, Tarama tanılama | `app/stats.tsx` | yalnız maskeli uçuş kaydı raporu | ⚠️ |
| A11 | Desteklenen formatlar bilgi kartı | settings | yok | ⚪ |

## B. AI Studio'da var, ELITE'te YOK (ELITE'e taşınmaya aday)

| # | Özellik | AI Studio kanıtı | Değer |
|---|---|---|---|
| B1 | Wi-Fi + QR ile cihazdan cihaza liste aktarımı | `data/transfer/LanTransferManager.kt`, `PlaylistTransferScreen.kt` | ⭐ yüksek (telefon → TV kurulumu) |
| B2 | Google Drive "gelen kutusu" ile liste gönder/al | `sendPlaylistsToDriveInbox` / `receivePlaylistsFromDriveInbox` | orta |
| B3 | Oynatıcı kontrollerini kilitleme (yanlış dokunmayı önler) | `PlaybackUiState.isLocked` | orta (telefon/tablet) |
| B4 | Tek kanalı ana ekrana kısayol olarak sabitleme | `requestPinShortcut`, `pinCurrentChannelShortcut` | orta |
| B5 | İki TV ana ekran düzeni (Klasik + yeni) | `TvClassicHomeScreen.kt`, `TvHomeScreen.kt` | düşük |
| B6 | Ebeveyn anahtar kelime engeli | `configureParental` | düşük (A6'nın alternatifi; ikisi birlikte olabilir) |

## C. 🔴 Yeni kritik bulgu: Google Drive girişi CI APK'larında büyük ihtimalle ÇALIŞMIYOR

**KANIT**
- `data/backup/GoogleDriveBackupClient.kt:44-53` → `Identity.getAuthorizationClient(activity).authorize(...)` (Google Identity yetkilendirme API'si).
- Bu API, uygulamanın **paket adı + imza sertifikası SHA-1** değerinin bir Google Cloud projesinde "Android OAuth istemcisi" olarak
  kayıtlı olmasını ister. Kayıt yoksa giriş `DEVELOPER_ERROR` ile reddedilir.
- CI her derlemede yeni rastgele anahtar ürettiği için (H2) SHA-1 her seferinde değişiyor → kayıt mümkün değil.

**Düzeltme (H2'den sonra, kullanıcı yapar):**
1. Sabit anahtarın SHA-1'ini al:
   `keytool -list -v -keystore "%USERPROFILE%\kizilkan-aistudio-debug.keystore" -storepass android -alias androiddebugkey`
2. Google Cloud Console → (`firebase-applet-config.json`'daki proje: `gen-lang-client-…`) → API'ler ve Hizmetler → Kimlik Bilgileri →
   **OAuth istemci kimliği oluştur → Android** → paket adı `com.aistudio.kizilkanplayer.kzpltr` + SHA-1.
3. Aynı projede **Google Drive API**'nin etkin olduğunu kontrol et.

**Doğrulama sınırı:** Bu bulgu koda ve Google'ın belgelenmiş davranışına dayanıyor; cihazda "Google Drive Bağla" denenmedi.
Telefonda deneyip hata mesajını bana iletirsen kesinleştiririm.

## C2. Liste görünümü ve sıralama

| Konu | ELITE | AI Studio |
|---|---|---|
| Türe göre görünüm | Her türün simgesi + okunaklı etiketi ("Xtream Codes", "MAG / Stalker", "M3U URL") | Ham iç ad büyük harfle (`XTREAM`, `STALKER`, `M3U_URL`); simge yok |
| Kullanıcı sıralaması | 15+ mod, sabitleme, sürükle-bırak + ▲▼ özel sıra | **Yok.** `sortOrder` hiç yazılmıyor (hep 0) → "son güncellenen üstte"; yenileyince sıra zıplıyor |
| Tür süzgeci | Yok | Yok |
| Bitiş gösterimi | Tarih + kalan gün | Ham değer (Xtream'de Unix sayısı) |

→ Düzeltme: **`05-PROMPT-LISTE-GORUNUM-SIRALAMA.md`** (Prompt 3). ELITE'te de tür süzgeci yok; istenirse ELITE'e ayrıca eklenebilir (onaya bağlı).

## D. Tema karşılaştırmasında kapsanmayanlar

- **Boşluk ölçeği:** ELITE'te sabit bir ölçek var (4/8/12/16/24/32/48). AI Studio'da her ekran kendi `dp` değerini kullanıyor; ortak ölçek yok.
  Görsel tutarlılık için ileride bir `Spacing` nesnesi önerilir (bu pakette kodlanmadı).
- Animasyonlar ve simge seti (Material Icons) iki tarafta da karşılaştırılmadı.
