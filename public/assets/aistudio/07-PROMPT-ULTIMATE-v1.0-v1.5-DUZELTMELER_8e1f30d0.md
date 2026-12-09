# PROMPT 5 — ULTIMATE v1.0.0 → v1.5.0'da bulunan hatalar ve yapılan düzeltmeler (AI Studio için)

**Tarih:** 09.12.2026 · **Kaynak:** `KIZILKAN-PLAYER-ULTIMATE` (gizli depo), commit `5f7151e` (v1.0.0) … `3bc81ca` (v1.5.0)
**Başlangıç noktası:** AI Studio deposu `KIZILKAN-PLAYER-GOOGLE-AI-STUDIO` commit `b9a4c83` (08.12.2026), geçmişsiz içe aktarıldı.

## Nasıl kullanılır

1. AI Studio'da KIZILKAN Player (Kotlin) projesini aç.
2. Aşağıdaki `=== PROMPT BAŞLANGICI ===` ile `=== PROMPT SONU ===` arasını **olduğu gibi** yapıştır.
   Çok uzun gelirse üç mesaja böl: (Bölüm 0–2) → (Bölüm 3–4) → (Bölüm 5–7). Her mesajın sonuna "devam edeceğim, henüz kodlama" yaz;
   son parçada kodlamaya izin ver.
3. AI Studio önce **kontrol tablosunu** vermeli (Bölüm 7). Tabloyu oku; sonra "onaylıyorum, kodla" de.
4. Test kırmızıysa "testi silmeden/atlamadan düzelt" de.
5. GitHub'a gönderince commit numarasını Claude'a ver → satır satır yeniden değerlendirilir.

> Bu dosyada **gerçek hesap bilgisi, sunucu adresi, şifre, MAC veya imza anahtarı YOKTUR** ve eklenmemelidir.
> Önceki prompt'lar (01–06) AI Studio'da uygulandıysa bazı maddeler zaten düzelmiş olabilir; AI Studio bunu kontrol edip
> "zaten düzeltilmiş" diye raporlamalıdır.

---

=== PROMPT BAŞLANGICI ===

# Görev

Bu proje (KIZILKAN Player — saf Kotlin + Jetpack Compose, Room, Media3, LibMPV, OkHttp, DataStore) commit `b9a4c83`'te
ayrı bir depoya ("ULTIMATE") alındı ve orada 9 sürüm boyunca (v1.0.0 → v1.5.0) incelenip düzeltildi. Aşağıda **ne bulunduğu
(kanıtıyla), neden sorun olduğu, nasıl düzeltildiği ve nasıl test edildiği** madde madde yazılıdır.

Senden istenen:

1. **Önce KONTROL ET, kodlama yapma.** Her madde için bu depodaki güncel kodda sorun hâlâ var mı? Dosya + satır + kısa kod alıntısı
   ile kanıtla. Sonucu Bölüm 7'deki tablo biçiminde ver. Emin olamadığın yerde "doğrulanamadı" yaz; tahmin yürütme.
2. Ben "onaylıyorum" deyince, hâlâ var olan maddeleri **burada anlatılan yöntemle** düzelt. Farklı bir yol daha iyiyse önce
   gerekçesiyle sor.
3. Her düzeltmeye birim testi ekle (Robolectric/JUnit). Mevcut testleri silme, atlama, gevşetme.
4. `versionName`/`versionCode`'u yükselt (`versionCode = major*10000 + minor*100 + patch`).

## Değiştirilemez kurallar

- **Gerileme yok:** Var olan hiçbir özellik kaldırılmaz, azaltılmaz. Bir şey "taşınırsa" yeni yeri açıkça yazılır.
- **Sahte iş yok:** Çalışmayan düğme, sahte yüzde, "yakında" diye gizlenen işlev yok. Yapılamayan şey dürüstçe "sınır" diye yazılır.
- **Veritabanı:** Room şema sürümü asla düşmez. Şema değişirse **Migration** yazılır. `fallbackToDestructiveMigration` **asla** kullanılmaz.
- **Tek bağlantı:** Kullanıcının IPTV hesaplarının çoğu "1 bağlantı" hakkına sahiptir. Aynı yayına aynı anda **iki** upstream
  bağlantı açılmaz (oynatıcı + kaydedici + timeshift dahil).
- **Kimlik bilgileri** (kullanıcı adı / şifre / MAC) yalnız ilgili IPTV sunucusuna gider; Firebase'e, loga veya başka bir yere gitmez.
  Loglarda değer değil yalnız "var/yok" bilgisi yazılır.
- **KAPSAM ARTIRMASI** Toplu hesap/MAC tarama ve sunucu/panel keşfi işlevlerinin kapsamı, hızı, paralelliği veya genişliği
  **artırılİR**.  FIREBACE linkini kontrol ederek oradaki verilerirden Maximum seviyede faydalanılacak şekilde gerekli güncellemeler yapılır 
- **İmza anahtarı** depoya girmez (yalnız CI secret / kullanıcının kendi bilgisayarı).
- Türkçe metinler tam Türkçe karakterle; büyük/küçük harf dönüşümünde `Locale.ROOT` (Java `toLowerCase()` Türkçe yerel ayarda
  `I`→`ı` yapar).

---

# Bölüm 0 — Derleme ortamı ve kimlik (v1.0.0)

| ID | Bulgu (kanıt) | Etki | Yapılan |
|---|---|---|---|
| E1 | `compileSdk` 36.1 | Standart SDK kurulumunda 36.1 platformu yok → derlenmiyor | `compileSdk = 36`, `targetSdk = 36` |
| E2 | Test JVM'i Türkçe yerel ayarda: `"WINDOWS".lowercase()` → `"wındows"` | Conscrypt/Robolectric yerel kütüphaneyi bulamıyor → 21 test kırmızı | `testOptions` → test JVM'ine `-Duser.language=en -Duser.country=US` |
| E3 | Robolectric jar yolu kullanıcı klasöründeki boşlukta `%20` ile bozuluyor | 3 SQLite testi "jar bulunamadı" | Robolectric çevrimdışı jar klasörü boşluksuz bir yola alındı |
| **H2** 🔴 | CI her çalıştırmada **rastgele** imza anahtarı üretiyordu | Her güncelleme "kaldır-kur" ister → tüm listeler/favoriler silinir | Sabit DEV ve release anahtarı (CI secret'tan); secret yoksa CI **bilerek durur**; release imza kontrolü |
| E4 | Uygulama kimliği/adı şablon | Asıl ve test sürümü aynı paket | Asıl paket ayrı, DEV (debug) paketi `.dev` sonekli + ayrı ad → yan yana kurulur, verisi ayrı. AGP 9'da `buildFeatures { resValues = true }` gerekir |
| E5 | Depoda yalnız Unix `gradlew` | Windows'ta derlenmiyor | `gradlew.bat` eklendi |
| E6 | `.gitignore` | Anahtar/APK depoya girebilir | `*.keystore *.jks *.p12 *.pem *.apk *.aab` |

---

# Bölüm 1 — Ayarlar, tema, simge (v1.1.0) ve sıkışan düğmeler (v1.1.1)

| ID | Bulgu (kanıt) | Etki | Yapılan |
|---|---|---|---|
| G1 | Hoş geldin sihirbazının zemini üstte yalnız %22 opak degrade | Arkadaki ana ekran başlığı sihirbazın içinden görünüyor, yazılar üst üste biniyor | Önce opak `palette.background`, degrade onun üstünde |
| G2 | Parametresiz `enableEdgeToEdge()` | Açık temalı telefonda saat/pil simgeleri koyu zeminde koyu (okunmuyor); gezinme çubuğu içeriği örtüyor | `enableEdgeToEdge(SystemBarStyle.dark(...), SystemBarStyle.dark(...))`; tüm tam ekran modallar, detay ekranı ve global arama `navigationBarsPadding()` |
| G3 | Seçili çip `#4A4458`, kapalı anahtar izi `#36343B` = Material 3 varsayılan mor | Tema rengiyle uyumsuz mor öğeler | Tüm `surfaceContainer*`, `secondaryContainer`, `tertiary`, `inverseSurface`, `onX` rolleri paletten verildi |
| **G4** 🔴 | Ayarlar'da 3+ seçenek tek `Row` içinde, etiket `weight(1f)` almıyor | **"LibMPV" motoru ve timeshift "Kapalı" seçeneği sıfır genişliğe sıkışıp ekranda GÖRÜNMÜYORDU**; yazılar harf harf kırılıyor; anahtar kart dışına taşıyor | Ortak ayar bileşenleri: bölüm başlığı, simgeli satır (metin daima `weight(1f)`), AÇIK/KAPALI etiketli anahtar, eşit genişlikli bölmeli seçici, alt alta seçenek kartları, sarılan çipler (`FlowRow`), 2×2 tema kartları |
| G5 | Ayarlar'da 7 farklı boşluk değeri | Düzensiz görünüm | Tek boşluk ölçeği 4/8/12/16/24/32/48 dp |
| G6 | Ayarlar düzensiz; başlıktaki "Flight Recorder" düğmesi sıkışıp dev boşluk yaratıyor | Kullanılmaz düzen | Ekran yeniden düzenlendi: Hızlı araçlar → Tema → Oynatıcı → Açılış → TV/kumanda → Profiller → Ebeveyn → Yedekleme → Firebase/çoklu hesap → Tanılama → Hakkında (`BuildConfig.VERSION_NAME`). **Tüm ayarlar ve tüm `testTag`'ler korundu** |
| G7 | 3 özel font: `ğ Ğ ş Ş İ` glifi yok; başlık "Thin"; etiketler monospace | Türkçe harfler bozuk | Sistem fontu; 3 `.ttf` silindi |
| G8 | Sihirbazda "TEMA SEÇİMİ (v18.7.42 PALETLERİ)" (başka ürünün sürümü), "Türk Bayr…" kesik | Anlamsız/kesik metin | "TEMA SEÇİMİ"; tam ad |
| T4 | Pencere zemini siyah, Android 12+ açılış (splash) tanımı yok, şablon mor/turkuaz renkler | Açılışta beyaz/mor parlama | Koyu kırmızı-siyah zemin + `values-v31` splash + marka renkleri |
| T5/T6 | Simge "K + ok", TV afişi "K-Play" | Marka uyumsuz | Ay-yıldız (bayrak kanunu oranları) uyarlanabilir + tek renk simge; TV afişi ay-yıldız + KIZILKAN |
| Y1 | Kayıtlı Listelerim: başlık + 2 düğme tek `Row`, başlık `weight` almıyor | "Ekle" dikey hapa dönüşüyor | Başlık tek satır, altında eşit genişlikli 2 düğme |
| **Y2** 🔴 | 4 işlem tek `Row` → "Sil" ~0 genişlik (kırmızı nokta) **ve tek dokunuşla onaysız siliyor** | Yanlışlıkla liste silme | 2×2 eşit genişlik; **silme onay ister** |
| Y3 | `Bitiş: 1806181200` (ham Unix saniyesi) | Okunmuyor | "Bitiş: GG.AA.YYYY · N gün kaldı"; ≤7 gün sarı, geçmiş kırmızı "Süresi doldu"; sınırsız; bozuk yıl (ör. 0002) "bilinmiyor" |
| Y4 | `XTREAM` / `M3U_URL` ham iç adlar | Kullanıcıya anlamsız | Simge + "Xtream Codes" / "MAG / Stalker" / "M3U Bağlantısı" / "M3U Dosyası"; sayılar tr-TR binlik ayraçlı |
| Y5 | 10 riskli tek-`Row` (oynatıcı kurtarma kartı, uyku zamanlayıcı, altyazı boyutu, ses senkronu, film/dizi detay düğmeleri, proxy düğmeleri, yerel medya türleri, MAG profil çipleri ×2, aktarım sekmeleri) | Dar ekranda sıkışma | `FlowRow` (sığmazsa alt satır; sığanlarda görünüm aynı) |

**Kabul testi (kalıcı koruma):** dar ekranda (~320 dp) liste ekranındaki her düğme ≥ 48 dp; ham Unix saniyesi görünmez; "Sil" onaysız silmez.
**Tuzak:** Dosyada `androidx.annotation.OptIn` import edilmişse `@file:OptIn(...)` AndroidX'inkine bağlanır → Kotlin deneysel API için `@file:kotlin.OptIn(...)` yaz.
**Dürüstlük notu:** "PIN etiketleri tutarsız" diye bir ilk tespit YANLIŞTI (sihirbaz alanı 10, ebeveyn PIN alanı 6 hane; her etiket kendi alanını doğru söylüyor) — değiştirilmedi.

---

# Bölüm 2 — Açılış, "Kim izliyor?", ana ekran (v1.2.0)

| ID | Bulgu (kanıt) | Etki | Yapılan |
|---|---|---|---|
| S1 | ViewModel StateFlow'ları ilk anda **varsayılan** değerle başlıyor (kurulum yok / liste yok) | Açılışta sihirbaz bir an görünüp kayboluyor; açılış kararları yanlış veriyle veriliyor | `startupReady`: DataStore ayarları **ve** Room listeleri gerçekten okunana kadar markalı açılış ekranı (en az 0,9 sn, belirsiz ilerleme çubuğu — sahte yüzde yok). Açılış kararları `startupReady` olmadan verilmez |
| S2 | "Kim izliyor?" ekranı yok | — | Her soğuk açılışta profil ekranı "kapı modunda": geri oku yok, geri tuşu uygulamadan çıkar; ilk kurulumda (sihirbaz zaten profil sorar) gösterilmez |
| **S3** 🔴 GÜVENLİK | Profil kartı PIN'i `isLocked && !active` koşuluyla soruyor | Son kullanılan (etkin) PIN'li profile **PIN'siz** giriliyor | Kapı modunda koşul `isLocked && (!active || startupGate)` → etkin profil de PIN ister |
| S4 | "Açılışta son kanal" profil seçiminden önce tetikleniyor | PIN'li profilin kanalı PIN'den önce oynuyor | Son kanal yalnız profil seçilip (gerekiyorsa PIN doğrulanıp) kapı geçildikten sonra açılır |
| S5 | Ana ekran üst çubuğu: sabit "KIZILKAN Player" başlığı ile logo yazısı üst üste | Görsel bozukluk | ELITE tarzı başlık: ay-yıldız + parlayan "KIZILKAN", etkin liste adı (dokununca liste seçici), renkli sayaç rozetleri (Canlı/Film/Dizi), yayın/çoklu ekran/yenile/EPG/"daha fazla" menüsü; Canlı/Filmler/Diziler sekmeleri; alt sekme çubuğu **Canlı TV / Arama / Favoriler / Ayarlar** (tablette yan ray) |

**Taşınan (kaldırılmayan) işlevler:** "Liste ekle" yüzen düğmesi → "daha fazla" menüsü + boş ekran düğmesi + Ayarlar → Listelerim. Yerel medya, TV arşivi, aktarım, indirmeler, istatistik, profil değiştir → "daha fazla" menüsü.
**Kabul testi:** PIN'li etkin profil kapıda PIN'siz seçilemez; alt sekmeler ve bölüm sekmeleri ≥ 48 dp ve doğru işlevi çağırır.

---

# Bölüm 3 — Veri güvenliği (v1.3.0) — EN ÖNEMLİ BÖLÜM

| ID | Bulgu (kanıt) | Etki | Yapılan |
|---|---|---|---|
| **H3** 🔴 | `AppDatabase`: `.fallbackToDestructiveMigration(dropAllTables = true)` | İleride tek bir migration unutulursa **tüm listeler, favoriler, profiller, izleme geçmişi SESSİZCE silinir** | Destructive kaldırıldı. `exportSchema = true` + `ksp { arg("room.schemaLocation", "$projectDir/schemas") }` → şema JSON'u depoda. Veritabanı ViewModel'den ÖNCE arka planda açılıp doğrulanır (`DatabaseGate`); açılamazsa **"Veritabanı açılamadı"** ekranı: Tekrar dene / Yedekle / Yedekle ve sıfırla (onaylı; **yedek alınamazsa hiçbir şey silinmez**) / Kapat |
| **H1** 🔴 | `AccountMergeManager.executeMerge`: `serverCodeSourcesJson` bir JSON **nesnesi** (`ServerCodeBinding`) ama `parseStringList` (dizi okuyucu) ile okunuyor → istisna → boş liste → `"[]"` yazılıyor | Aynı hesapları birleştirmek, birincil hesabın **sunucu kodu bağını SİLİYOR** → DNS ölünce otomatik tazeleme çalışmıyor | `mergeServerCodeSources`: her üyenin `ServerCodeBinding`'i okunur; birincilin kodu/tercihleri korunur, panel kaynakları (aynı kaynak+adres+panel ise sunucular birleşir) ve doğrulanmış sunucular birleştirilir. Hiç bağ yoksa birincilin değeri aynen kalır; eski dizi biçimi de desteklenir |
| **H6** 🔴 | Hesap kimlik anahtarı `pl.username.trim().lowercase()` | "Ali" ve "ali" (farklı abonelikler) aynı hesap sayılıp birleştirmede biri **silinebilir** | Kullanıcı adı ve şifre **harf duyarlı**; yalnız sunucu adı küçültülür |
| H7 | `addLocalMediaEntry` listeyi yalnız bellekteki duruma yazıyor | Uygulama kapanınca seçilen tüm yerel dosyalar kayboluyor (kalıcı okuma izni alınıyor ama liste tutulmuyor) | DataStore'da ayrı anahtar (`local_media_json`), en çok 500 giriş; açılışta geri yüklenir (izni geri alınmış giriş gösterilmez ama kayıtta kalır). Medya Merkezi'nde satır başına **"Listeden kaldır"** (izni bırakır, **dosyayı silmez**) |

**Referans kod — H1 (birleşim):**
```kotlin
fun mergeServerCodeSources(primary: PlaylistEntity, duplicates: List<PlaylistEntity>): String {
    val members = listOf(primary) + duplicates
    val bindings = members.mapNotNull { ServerCodeBinding.fromJson(it.serverCodeSourcesJson) }
    if (bindings.isEmpty()) {
        // Eski biçim (düz dize dizisi) veya boş: dizi birleşimi; o da yoksa birincile dokunma.
        val legacy = members.flatMap { HttpClients.parseStringList(it.serverCodeSourcesJson) }.distinct()
        return if (legacy.isNotEmpty()) HttpClients.encodeStringList(legacy) else primary.serverCodeSourcesJson
    }
    val base = ServerCodeBinding.fromJson(primary.serverCodeSourcesJson) ?: bindings.first()
    val origins = LinkedHashMap<String, PanelOrigin>()
    (listOf(base) + bindings).flatMap { it.sources }.forEach { origin ->
        val key = "${origin.source.key}|${HttpClients.canonicalEndpointKey(origin.baseUrl)}|${origin.panelName.trim()}"
        val prev = origins[key]
        origins[key] = if (prev == null) origin else prev.copy(
            realCode = prev.realCode ?: origin.realCode,
            hosts = (prev.hosts + origin.hosts).distinct()
        )
    }
    fun union(pick: (ServerCodeBinding) -> List<String>): List<String> {
        val seen = LinkedHashMap<String, String>()
        (listOf(base) + bindings).flatMap(pick).forEach { h ->
            if (h.isNotBlank()) seen.putIfAbsent(HttpClients.canonicalEndpointKey(h), h)
        }
        return seen.values.toList()
    }
    return base.copy(
        code = base.code.ifBlank { bindings.firstOrNull { it.code.isNotBlank() }?.code.orEmpty() },
        preferredServer = base.preferredServer.ifBlank { bindings.firstOrNull { it.preferredServer.isNotBlank() }?.preferredServer.orEmpty() },
        sources = origins.values.toList(),
        validatedHosts = union { it.validatedHosts },
        selectedHosts = base.selectedHosts.ifEmpty { union { it.selectedHosts } }
    ).toJson()
}
```

**Referans kod — H6 (kimlik anahtarı):**
```kotlin
"xtream" -> {
    val u = pl.username.trim()   // harf DUYARLI — lowercase() YOK
    val p = pl.password.trim()
    if (u.isEmpty() || p.isEmpty()) null else "xtream|$u|$p|$exp|$created"
}
"stalker" -> {
    val mac = pl.stalkerMac.trim().uppercase()
    if (mac.isEmpty()) null else "stalker|$mac|$exp|$created"
}
```

**Kabul testleri:** temiz kurulum açılır; **migration yolu olmayan eski sürüm dosyası açılışta HATA verir ve içindeki veri yerinde kalır**;
"yedekle ve sıfırla" önce kopyalar (yedekte veri var), sonra temiz açılır; kapı hata ekranı gösterir (çökmez);
H1: birincil bağ korunur / tüm üyelerin kaynakları+sunucuları birleşir / birincilde yoksa kopyanınki alınır / bağ yoksa dokunulmaz;
H6: harf farkı = ayrı hesap; H7: kaydet-yükle gidiş-dönüş, bozuk veri toleransı, 500 sınırı.
**Tuzak:** Veritabanını arka planda açınca mevcut "ilk açılış" UI testleri sihirbazı **beklemeli** (`waitUntil`), iddia gevşetilmez.

---

# Bölüm 4 — Ayarlar eksikleri ve güvenlik açıkları (v1.4.0)

## 4a. Kapatılan güvenlik açıkları 🔴

1. **Gizli Öğeler PIN'siz açılıyordu:** Ana aktivite bu ekrana `parentalPin = ""` geçiyordu → ebeveyn PIN'i tanımlıyken bile gizli/kilitli
   kategoriler PIN'siz yönetilebiliyordu. Düzeltme: PIN düz metin olarak ekrana verilmez; **hash'li PIN ViewModel'de doğrulanır**
   (`requirePin` + `onVerifyPin`). Test: yanlış PIN reddedilir, doğru PIN sonrası işlem yapılır.
2. **Global arama ebeveyn filtresini deliyordu:** `globalSearch` sonuçları hiçbir filtreden geçmiyordu → gizli/yetişkin içerik aramada çıkıyordu.
   Düzeltme: ebeveyn kelimeleri, +18 filtresi ve kilitli kategoriler aramada da uygulanır.
3. **"Tümü" listesinde istisna:** Seçili kalmış kilitli kategori "Tümü"de PIN'siz gösterilebiliyordu → istisna kaldırıldı.

## 4b. Eklenen özellikler (ELITE'te vardı, burada yoktu)

| Özellik | Davranış |
|---|---|
| Hesap Bilgileri ekranı | Durum, bitiş (renkli + kalan gün), oluşturulma, bağlantı (etkin/en çok), deneme hesabı; sunucu / kullanıcı adı / şifre (**gizli, "göster" ile**) / MAC / M3U linki kopyala; **canlı hesap sorgusu** (sonuç veritabanına da yazılır); **DNS testi** (ana + tüm yedekler) + "Ana yap" / "En hızlıyı ana yap" (eski ana yedeğe geçer, **hiçbir DNS silinmez**); **görüntü testi** (ilk canlı kanaldan TS eşitleme baytı / HLS başlığı — **oynatıcı açıkken yapılmaz**, tek bağlantı); hız testi (ilk yanıt + Mbps); sağlayıcı bilgisi (yayın sunucusu, portlar, protokol, saat dilimi, sunucu saati, çıkış biçimleri, panel mesajı) |
| Otomatik yenileme | Genel anahtar + varsayılan aralık; liste başına "Genel / Kapalı / 5 dk … 1 ay". Denetçi dakikada bir bakar; **uygulama önde, profil seçili, oynatıcı kapalı** iken süresi gelenleri **sırayla** yeniler |
| Tümünü Güncelle | Sıralı toplu yenileme (aynı anda tek liste), ilerleme, durdurma, hatalıların raporu. **Tuzak:** tekli `refreshPlaylist` önceki işi iptal ediyor → toplu yenilemede bekleyen sıralı sürüm (`refreshPlaylistAwait`) kullanılmalı |
| Listelerim düzeni | Arama, tür süzgeci (Tümü/Xtream/MAG/M3U/Süresi dolan), sıralama (Elle/Ad/Tür/Bitiş/Son güncellenen), 📌 sabitle, Elle modda ▲▼ |
| Kayıtlarım | Kayıt klasöründeki dosyalar: tarih/boyut, oynat, **onaylı** sil |
| Sahipsiz katalog | Listesi silinmiş/yarım kalmış katalog kayıtlarını say ve temizle (yeni DAO okuma sorgusu; şema değişmez). Kimlik bilgisi olmadan "geri getirme" mümkün değil — dürüstçe böyle etiketlendi |
| Tampon ince ayarı | 0 / 0,3 / 0,45 / 1 / 1,5 / 2,5 / 4 / 6 sn; Media3 `LoadControl` ve MPV `readahead`'e uygulanır; değerler LoadControl kurallarına uyar (test) |
| Ana ekran kısayolları | Simgeye basılı tutunca Ara / Favoriler / EPG — **her biri kendi Intent eylemiyle** (aynı eylem kullanılırsa açık uygulamaya iletilmez) ve kendi simgesiyle; kapatılabilir |
| Profilden çık | "Kim izliyor?" kapısını yeniden açar (PIN'li profil yine PIN ister) |
| Kilitli kategoriler | Gizli Öğeler'de kategori başına Kilitle; ebeveyn PIN'iyle oturum boyunca açılır; "Tümü"de ve aramada çıkmaz; 🔒 rozeti |
| +18 gizle | Ebeveyn kilidinden **bağımsız**, PIN istemeyen anahtar (kategori/kanal adı + arama) |

**Sınırlar (dürüst):** otomatik yenileme yalnız uygulama açıkken; görüntü testi MAG'de yok (akış adresi oynatma anında üretilir);
hız testi MAG/M3U'da yok; Medya Merkezi dosya seçiciyle (SAF) çalışır, otomatik MediaStore taraması yok.
**Tuzaklar:** paletinde `error` anahtarı yoksa olmayan anahtar uydurma (`danger` gibi var olanı kullan); tema kimliğini koddan oku, uydurma.

---

# Bölüm 5 — Kayıt, arka plan, Firebase panel gösterimi, TV odağı (v1.5.0)

| ID | Bulgu (kanıt) | Etki | Yapılan |
|---|---|---|---|
| **H4** 🔴 | `toggleRecording` Media3'te `startDirectRecording` ile yayına **ikinci HTTP bağlantısı** açıyor (oynatıcı zaten bağlı) | "1 bağlantı" hesapta oynatma düşer veya kayıt boş kalır | Canlı Media3 kaydı **tek bağlantı**: timeshift yerel aktarıcısının (localhost relay) okuduğu baytlar aynı anda dosyaya da yazılır ("tee"). Aktarıcı kapalıysa: önce mevcut motor bağlantısı kapatılır, sonra aktarıcı açılır (MAG'de link **yeniden çözülür** — `play_token` tek kullanımlık). Aktarıcı hata verirse kayıt durdurulur (`REC_TEE_ABORTED`). MPV kaydı (zaten aynı bağlantı) ve VOD kaydı değişmedi |
| **H5a** 🔴 | Manifestte hiç servis / FGS izni yok | Uzun işler (liste ekleme/yenileme, EPG, yedek, indirme) uygulama arkaya geçince sistem tarafından öldürülüyor | `KeepAliveService` (ön plan, `dataSync`): Xtream/M3U/M3U dosyası/MAG ekleme-yenileme, aktarım, Firebase ekleme, film-dizi zenginleştirme, Tümünü Güncelle, EPG, Drive yedek/geri yükleme, indirmeler. Bildirimde etkin işlerin adı. **İş mantığı servise taşınmaz**, servis yalnız süreci ayakta tutar. **KAPSAM SINIRI: toplu tarama ve toplu sonuç içe aktarma SARILMADI** |
| H5b | `media3-session` bağımlılığı var ama kullanılmıyor | Arka planda oynatma yok | `PlaybackService : MediaSessionService` + köprü; Ayarlar → Oynatıcı → "Arka planda oynatmaya devam et" (**varsayılan KAPALI**; kapalıyken davranış eskisiyle aynı). Açıkken medya bildirimi (oynat/duraklat, kanal adı); Android 13+ bildirim izni istenir. Oynatıcının sahibi servis DEĞİL, mevcut Media3 denetleyicisidir (tek bağlantı kuralı orada); servis oynatıcıyı **asla serbest bırakmaz**. Yalnız Media3 motorunda |
| F1 | Firebase panel kaydından yalnız `Hosts` okunuyor | Panel bilgisi kayboluyor | Panel kaydına ad, logo, bitiş, tema rengi, WhatsApp/Telegram/Web, User-Agent, kapalı bayrağı, DNS sınırı. **Güvenlik:** bağlantılar yalnız `http/https/tg`, logo yalnız `http(s)`, renk yalnız `#RRGGBB`. Birleştirmede boş alan doluyu ezmez (sıradan bağımsız) |
| F2/F3 | Panel kartında yalnız ad + kod | Kullanıcı paneli tanıyamıyor | Kartta logo, görünen ad (+gerçek ad), panel bitişi + kalan gün, DNS sınırı, iletişim düğmeleri; rehber listesinde logo + KAPALI / SÜRESİ DOLMUŞ rozeti |
| **F4** 🔴 | `resolveHosts` panel adını **birebir** arıyor | Ad biçiminde harf/boşluk farkı olunca kullanıcı **kendi** panelini "bulunamadı" görüyor | `resolveHostsNormalized`: önce birebir; olmazsa `Master/Servers.json` içinde **aynı panelin** normalize adı. Başka panele asla geçmez. DNS kendini onarma ve tek-kod çözümü bunu kullanır. Tarama hızı/paralelliği değişmedi |
| F5 | — | — | Kapalı/süresi dolmuş panelde kırmızı uyarı; panel gizlenmez, ekleme engellenmez |
| F6 | — | — | Panelin `user_agent`'ı yalnız kullanıcının eklediği o Xtream listesinin başlıklarına yazılır. **Sınır:** MAG ekleme yolunda başlık parametresi yok → uygulanmadı |
| F7 | — | — | Panel rengi yalnız kenarlık vurgusu; geçersizse tema rengi |
| **T7** | `tvFocusSurface`: 2,5 dp çerçeve, parlama yok; ayrıca `clickable` + sonradan bir de `.focusable(interactionSource)` | Kumandayla odak zor görülüyor; aynı öğede **ikinci odak hedefi** → bir öğe için iki kez basmak gerekiyor | Odakta 4 dp çerçeve + `shadow(18.dp)` parlama; fazladan `focusable` kaldırıldı (test: tek odak hedefi). **Bilerek yapılmadı:** odakta büyütme (1.06) — onlarca listede kırpma riski; cihazda görüldükten sonra karar |

**Referans kod — H5a servisi (önemli tuzaklarla):**
```kotlin
object KeepAlive {   // referans sayımlı: her iş bir token alır, bitince bırakır
    private val holders = ConcurrentHashMap<String, String>() // token -> Türkçe etiket
    private val _labels = MutableStateFlow<List<String>>(emptyList())
    val labels: StateFlow<List<String>> = _labels.asStateFlow()
    fun acquire(context: Context, token: String, label: String) {
        val wasEmpty = holders.isEmpty()
        holders[token] = label; _labels.value = holders.values.toList()
        if (wasEmpty) runCatching {   // yalnız boştan dolu'ya geçişte başlat
            ContextCompat.startForegroundService(context.applicationContext,
                Intent(context.applicationContext, KeepAliveService::class.java))
        }.onFailure { lastStartError = "${it::class.java.simpleName}: ${it.message}" }
    }
    fun release(token: String) { holders.remove(token); _labels.value = holders.values.toList() }
}
// Servis onStartCommand'da İLK İŞ startForeground (liste boş olsa bile; 5 sn kuralı), sonra labels'ı izler:
// liste boşalınca KENDİNİ kapatır (stopForeground + stopSelf). Android 15 için onTimeout da kendini kapatır.
```
- 🔴 **Tuzak:** Ön plan servisini **dışarıdan `stopService` ile durdurma.** Servis `startForeground`'u çağırmadan durdurulursa uygulama
  çöker ("startForeground çağrılmadı"). Servis kendi listesini izleyip kendini kapatır.
- **Tuzak:** ViewModel'deki sarıcı `private suspend inline fun <T> keepAlive(label: String, block: suspend () -> T): T` **inline**
  olmalı; yoksa bloğun içindeki `return@launch` derlenmez. Bırakma `finally` içinde.
- Manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`;
  `KeepAliveService` (`exported=false`, `foregroundServiceType="dataSync"`), `PlaybackService` (`exported=true`,
  `foregroundServiceType="mediaPlayback"`, intent-filter `androidx.media3.session.MediaSessionService`).

**Referans kod — H4 tee (timeshift yöneticisinde):**
```kotlin
private val teeLock = Any()
@Volatile private var teeOut: java.io.OutputStream? = null
@Volatile var teeError: String? = null
fun startTee(file: File): Boolean { /* aktarıcı çalışmıyorsa false; synchronized içinde BufferedOutputStream(64 KB) aç */ }
fun stopTee() { synchronized(teeLock) { runCatching { teeOut?.flush(); teeOut?.close() }; teeOut = null } }
private fun writeTee(buf: ByteArray, len: Int) {
    if (teeOut == null) return
    synchronized(teeLock) {
        val t = teeOut ?: return
        try { t.write(buf, 0, len) } catch (e: Exception) { teeError = e.message ?: e::class.java.simpleName; runCatching { t.close() }; teeOut = null }
    }
}
// Upstream'den okunan HER parça önce segmente, sonra writeTee'ye yazılır. stop() içinde stopTee() çağrılır.
```

**Referans kod — F4:**
```kotlin
suspend fun resolveHostsNormalized(baseUrl: String, panelName: String): List<String> {
    runCatching { resolveHosts(baseUrl, panelName) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    val cleanBase = FirebaseDnsDirectory.trimBase(baseUrl).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
    val serversJson = getJsonText("$cleanBase/Master/Servers.json")
    val hosts = FirebaseDnsDirectory.findHostsByNormalizedName(cleanBase, serversJson, panelName)
    if (hosts.isEmpty()) throw IOException("Panel için sunucu kaydı bulunamadı.")
    return hosts
}
// findHostsByNormalizedName: panelNameKey(ad) == panelNameKey(aranan) olan İLK ve TEK paneli döndürür; benzer adlı başka panele geçmez.
```

**Kabul testleri:** F1 güvenli ayrıştırma (geçersiz şema/renk reddedilir); F1 birleştirme sırası fark etmeden dolu alan korunur;
F4 aynı panel bulunur / farklı panele geçilmez; KeepAlive referans sayımı (iki iş → biri biter → servis sürer → ikisi biter → boş);
tee aktarıcı yokken başlamaz; T7 tek odak hedefi.

---

# Bölüm 6 — Genel tuzaklar (gerçek hatalardan öğrenildi)

1. **Compose'da tek `Row`'a 3+ öğe koyma.** Son öğe sıfır genişliğe sıkışıp görünmez olur (LibMPV ve "Kapalı" seçeneği kullanıcıdan
   böyle gizlenmişti). Eşit `weight`, alt alta kart veya `FlowRow` kullan; satır metni her zaman `weight(1f)`.
2. **Lazy listeler yalnız görünen öğeleri çizer.** UI testinde ekran dışındaki öğeye `performScrollToNode` ile kaydır; testi gevşetme.
3. **Aynı `@OptIn` iki kez yazılamaz** (tekrarlanabilir değil).
4. **Aynı işlevin iki ekranı olabilir:** yerel medyada uygulamanın kullandığı ekran `MediaCenterScreen`, `LocalMediaScreen` eski kopya.
   Birini düzeltince diğerini de ara.
5. **"Yok" demeden önce koddan doğrula** (grep + dosyayı oku).
6. **Derleme geçti ≠ çalışıyor.** Açılış, yaşam döngüsü veya servis koduna dokunan değişiklik gerçek cihazda açılıp logcat'te
   `FATAL` olmadığı görülmeden "tamam" denmez.
7. **Sessiz çıkış bırakma:** her erken `return` bir sebep kodu ile loga yazılsın (değer değil, sebep).

---

# Bölüm 7 — Benden beklenen ilk yanıt (KODLAMADAN ÖNCE)

Aşağıdaki tabloyu **tüm ID'ler için** doldur (E1–E6, H2, G1–G8, T4–T6, Y1–Y5, S1–S5, H3, H1, H6, H7, 4a-1/2/3, 4b her satır, H4, H5a, H5b, F1–F7, T7):

| ID | Bu depoda durum (VAR / ZATEN DÜZELTİLMİŞ / DOĞRULANAMADI / UYGULANAMAZ) | Kanıt (dosya:satır + kısa alıntı) | Yapılacak değişiklik (dosyalar) | Risk / yan etki | Eklenecek test |
|---|---|---|---|---|---|

Ardından:
- Uygulama sırası önerisi (önce 🔴 veri güvenliği ve güvenlik açıkları: H3 → H1 → H6 → S3 → 4a → H4 → H5a, sonra diğerleri).
- Room şemasını değiştirecek bir madde varsa **ayrıca belirt** ve Migration planını yaz (şema değişikliği beklenmiyor).
- Yeni bağımlılık gerekiyorsa **ayrıca belirt**; benim onayım olmadan ekleme (beklenen: yok — `media3-session` zaten var).
- Önerilen `versionName` / `versionCode`.

Ben "onaylıyorum" yazana kadar kod değiştirme.

=== PROMPT SONU ===

---

## Ek — AI Studio'dan gelen yanıtı değerlendirirken bakılacaklar (kullanıcı için)

| Kontrol | Neden |
|---|---|
| Tabloda her ID için **dosya:satır** kanıtı var mı? | Kanıtsız "düzeltildi" yanıltıcı olabilir |
| `fallbackToDestructiveMigration` kodda kalmış mı? | Kalırsa bir gün tüm veri silinebilir |
| Kayıt kodunda yayına ikinci bağlantı açan bir yol kaldı mı? | "1 kullanıcı" hesaplarda oynatma düşer |
| Toplu tarama koduna hız/paralellik eklenmiş mi? | Kapsam sınırı — eklenmemeli |
| Silinen/atlanan test var mı? | Kırmızı test silinerek geçirilmez |
| `versionCode` yükselmiş mi? | Eski sürümün üstüne kurulabilmesi için |
