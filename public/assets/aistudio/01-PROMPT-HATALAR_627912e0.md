# AI STUDIO PROMPT 1/2 — KRİTİK HATA DÜZELTMELERİ (H1–H7)

> **Kullanım:** Bu dosyanın `=== PROMPT BAŞLANGICI ===` satırından sonraki TAMAMINI AI Studio sohbetine yapıştır.
> Tek seferde çok gelirse H1–H4'ü bir mesajda, H5–H7'yi ikinci mesajda ver.
> Kaynak: `mkizilkan/KIZILKAN-PLAYER-GOOGLE-AI-STUDIO` commit `b9a4c83` (08.12.2026), satır satır kod incelemesi.
> Hazırlayan: Claude (KIZILKAN ELITE v18.7.42 ile karşılaştırarak).

---

=== PROMPT BAŞLANGICI ===

Sen bu projenin (KIZILKAN Player — saf Kotlin + Jetpack Compose IPTV oynatıcı) kıdemli Android geliştiricisisin.
Aşağıda kod incelemesinde **kanıtlanmış** 7 hata var. Her biri için: KANIT (dosya:satır), NEDEN ÖNEMLİ, TAM DÜZELTME ve KABUL TESTİ verdim.

## Çalışma kuralları (HARFİYEN uy)

1. **Hiçbir mevcut özelliği kaldırma, azaltma veya basitleştirme.** Sadece tarif edilen hatayı düzelt.
2. **Sahte / simülasyon / "TODO" bırakma.** Her düzeltme gerçekten çalışan kod olsun. Yapamadığın bir şey varsa AÇIKÇA söyle.
3. `build.gradle.kts` içindeki `signingConfigs` bloklarına ve `signingConfig = ...` atamalarına **dokunma** (AI Studio bunları gerektiriyor).
4. Yeni kütüphane ekleme (gerekmiyor; hepsi mevcut bağımlılıklarla yapılabilir).
5. Her hatayı bitirince o hatanın KABUL TESTİ'ni yaz/çalıştır; sonra bir sonrakine geç.
6. Sonunda bana bir tablo ver: Hata | Değişen dosyalar | Test sonucu | Kalan risk.
7. Kullanıcı arayüzü metinleri **Türkçe** kalacak.

---

## H1 — 🔴 Aynı hesapları birleştirince SUNUCU KODU BAĞLANTISI SİLİNİYOR

**KANIT**
- `data/iptv/CatalogRepository.kt:112` ve `:480` — `serverCodeSourcesJson` alanına **nesne** yazılıyor:
  `ServerCodeBinding.toJson()` → `{"v":2,"panelName":"...","code":"...","sources":[{...}],"validatedHosts":[...]}`
- `data/iptv/AccountMergeManager.kt:99-101` — aynı alan **metin listesi** gibi okunuyor:
  `allMembers.flatMap { HttpClients.parseStringList(it.serverCodeSourcesJson) }`
- `data/net/HttpClients.kt:122-131` — `parseStringList` içeride `JSONArray(json)` çağırıyor; `{` ile başlayan nesne
  verilince **hata fırlatır ve `emptyList()` döner**.
- Sonuç: `mergedServerCodes` daima boş → `AccountMergeManager.kt:108` birincil listeye `serverCodeSourcesJson = "[]"` yazar →
  `ServerCodeBinding.fromJson("[]")` `null` döner (`FirebaseDnsModels.kt:155`).

**NEDEN ÖNEMLİ**
Kullanıcının aynı aboneliği farklı mağaza/panel adlarıyla birden çok kez eklediği olur (gerçek veride 11 kopya görüldü).
Her kopyanın sunucu kodu FARKLI panellere bağlıdır; DNS ölünce `ServerCodeResolver` bu panellerden güncel DNS'i çeker.
Birleştirme bu bağlantıyı sildiği için birleştirilen hesapta **otomatik DNS tazeleme tamamen kaybolur**.

**DÜZELTME**
1. `AccountMergeManager` içine saf (Android'siz, test edilebilir) bir birleştirici ekle:

```kotlin
// AccountMergeManager.kt — companion object içine (saf fonksiyon, JUnit ile test edilir)
companion object {
    private fun originKey(o: PanelOrigin): String =
        listOf(
            HttpClients.canonicalEndpointKey(o.baseUrl),
            o.panelName.trim().lowercase(java.util.Locale.ROOT),
            o.realCode?.trim().orEmpty()
        ).joinToString("|")

    /**
     * Tüm üyelerin ServerCodeBinding'lerini birleştirir.
     * - Tohum: birincilin bağlaması (yoksa ilk geçerli bağlama).
     * - sources: TÜM üyelerin kaynaklarının birleşimi (baseUrl|panelName|realCode ile tekilleştirilir).
     *   Kaynağı olmayan eski bağlamalarda codeSource + panelName'den köken türetilir.
     * - validatedHosts / selectedHosts: birleşim (sıra korunur, tekrar yok).
     * - autoResolve = true, allowDirectoryAlternatives = true (ölü DNS'te tüm paneller sorulsun).
     * Hiçbir üyede bağlama yoksa null döner (alan olduğu gibi bırakılır).
     */
    fun mergeServerCodeBindings(primary: PlaylistEntity, others: List<PlaylistEntity>): ServerCodeBinding? {
        val members = listOf(primary) + others
        val bindings = members.mapNotNull { ServerCodeBinding.fromJson(it.serverCodeSourcesJson) }
        if (bindings.isEmpty()) return null
        val seed = ServerCodeBinding.fromJson(primary.serverCodeSourcesJson) ?: bindings.first()

        val origins = LinkedHashMap<String, PanelOrigin>()
        for (b in bindings) {
            val list = b.sources.ifEmpty {
                if (b.codeSource.isNotBlank() && b.panelName.isNotBlank()) {
                    listOf(
                        PanelOrigin(
                            source = if (b.codeSource.contains("masteriptv", ignoreCase = true))
                                DirectorySource.MASTERIPTV else DirectorySource.SPLAYER,
                            baseUrl = b.codeSource,
                            panelName = b.panelName,
                            realCode = b.code.takeIf { it.isNotBlank() },
                            hosts = emptyList()
                        )
                    )
                } else emptyList()
            }
            for (o in list) {
                val k = originKey(o)
                val prev = origins[k]
                origins[k] = if (prev == null) o
                else prev.copy(hosts = (prev.hosts + o.hosts).distinct())
            }
        }
        return seed.copy(
            sources = origins.values.toList(),
            validatedHosts = bindings.flatMap { it.validatedHosts }.distinct(),
            selectedHosts = bindings.flatMap { it.selectedHosts }.distinct(),
            autoResolve = true,
            allowDirectoryAlternatives = true
        )
    }
}
```

2. `executeMerge` içinde HATALI satırları değiştir:

```kotlin
// ESKİ (sil):
// val mergedServerCodes = allMembers
//     .flatMap { HttpClients.parseStringList(it.serverCodeSourcesJson) }
//     .distinct()
// ...
// serverCodeSourcesJson = HttpClients.encodeStringList(mergedServerCodes),

// YENİ:
val mergedBinding = mergeServerCodeBindings(primary, duplicates)
...
serverCodeSourcesJson = mergedBinding?.toJson() ?: primary.serverCodeSourcesJson,
```

3. Telemetri: `DUPLICATE_MERGE_OK` olayının `details`'ine `"serverCodeSources" to (mergedBinding?.sources?.size ?: 0)` ekle.
4. Birleştirme önizleme diyaloğunda (UI) her grup için "Sunucu kodu kaynağı: N panel" satırı göster ki kullanıcı kodların korunduğunu görsün.
5. `ServerCodeResolver` / yenileme akışının birleşik bağlamadaki **tüm** `sources` listesini sorduğunu doğrula
   (tek panel sorulup bırakılıyorsa paralel sorgula, ilk başarılı DNS'i kullan, diğer DNS'leri yedeğe ekle).

**KABUL TESTİ** (`app/src/test/java/com/example/AccountMergeServerCodeTest.kt`, saf JUnit4):
- İki `PlaylistEntity` oluştur; her birinin `serverCodeSourcesJson`'u farklı panel adlı, farklı `realCode`'lu birer
  `ServerCodeBinding(...).toJson()` olsun. `mergeServerCodeBindings(a, listOf(b))` → `sources.size == 2`,
  `toJson()` sonucu `ServerCodeBinding.fromJson(...)` ile geri okunabilir ve `!= null`.
- Aynı kaynak iki üyede varsa `sources.size == 1` (tekilleştirme), `hosts` birleşmiş.
- Hiçbir üyede bağlama yoksa (`"[]"`) → `null` ve `executeMerge` birincilin alanını DEĞİŞTİRMEZ.
- Eski biçim (sources boş, yalnız codeSource+panelName) → 1 türetilmiş köken.

---

## H2 — 🔴 Her CI derlemesi YENİ RASTGELE İMZA ANAHTARIYLA imzalanıyor (güncelleme üstüne kurulmuyor)

**KANIT**
- `.github/workflows/build-apk.yml` "Prepare debug keystore" adımı: depoda `debug.keystore` yok, `debug.keystore.base64` yok →
  her çalışmada `keytool -genkeypair` ile **yeni** anahtar üretiliyor.
- `app/build.gradle.kts`: `versionCode = 1`, `versionName = "1.0"` sabit.

**NEDEN ÖNEMLİ**
Android, farklı anahtarla imzalı APK'yı öncekinin üstüne kurmaz. Kullanıcı her yeni sürümde uygulamayı **kaldırmak** zorunda kalır
→ **tüm listeler, favoriler, izleme geçmişi silinir**. Sabit versionCode da sürümleri ayırt etmeyi ve eski sürümün yanlışlıkla
yeninin üstüne kurulmasını (veritabanı sürümü düşmesi → çökme) engellemeyi imkânsız kılar.

**DÜZELTME**
1. `.github/workflows/build-apk.yml` dosyasını, bu paketteki `ci/.github/workflows/build-apk.yml` ile değiştir
   (anahtar `secrets.DEBUG_KEYSTORE_BASE64`'ten gelir; secret yoksa derleme **bilerek durur**; birim testleri çalışır;
   APK'nın imza parmak izi loga yazılır; dosya adı run numarası içerir).
2. `app/build.gradle.kts` → `defaultConfig` içinde (signingConfigs'e DOKUNMADAN):

```kotlin
val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
versionCode = ciRun ?: 1
versionName = if (ciRun != null) "1.0.$ciRun" else "1.0-local"
```

3. Ayarlar → Hakkında ekranında `BuildConfig.VERSION_NAME` ve `BuildConfig.VERSION_CODE` göster (buildConfig zaten açık).

**KABUL TESTİ**
- İki ardışık CI çalışmasının "Verify APK signature" adımındaki `SHA-256 digest` değerleri **aynı** olmalı.
- Telefonda run N kuruluyken run N+1 APK'sı "Güncelle" olarak kurulmalı, veriler durmalı.

> Not (kullanıcı yapacak, sen yapamazsın): anahtar dosyası PC'de bir kez üretilip `DEBUG_KEYSTORE_BASE64` adlı GitHub Secret'a
> eklenecek. Komutlar `00-OKU-BENI.md` içinde.
>
> **Bağlantılı sorun — Google Drive:** `data/backup/GoogleDriveBackupClient.kt:44-53` `Identity.getAuthorizationClient().authorize()`
> kullanıyor; bu API paket adı + imza SHA-1'inin Google Cloud'da Android OAuth istemcisi olarak kayıtlı olmasını ister. Rastgele
> anahtarla bu kayıt imkânsız. Senden istenen: Drive yetkilendirme hatasında `ApiException.statusCode`'u FlightRecorder'a
> `DRIVE_AUTH_FAILED` olarak yaz ve kullanıcıya "Bu derlemenin imza parmak izi Google Cloud'da kayıtlı değil (SHA-1: …)" mesajını
> **gerçek SHA-1 değeriyle** göster (PackageManager'dan imza sertifikasını okuyup SHA-1 hesapla). Kaydı kullanıcı yapacak.

---

## H3 — 🔴 Veritabanı şeması değişince TÜM VERİ SİLİNİYOR

**KANIT**
- `data/db/AppDatabase.kt:65` → `.fallbackToDestructiveMigration(dropAllTables = true)`
- `data/db/AppDatabase.kt:28-29` → `version = 4, exportSchema = false`
- Yalnız `MIGRATION_3_4` var.

**NEDEN ÖNEMLİ**
İleride bir Entity'ye alan eklenip migration yazılması unutulursa Room hiçbir uyarı vermeden **bütün tabloları siler**:
listeler, katalog, favoriler, izleme geçmişi, profiller, PIN'ler. Kullanıcı bunu "uygulama her şeyi unuttu" diye yaşar.
Kural: **şema sürümü asla düşürülmez, her değişikliğe migration yazılır, sessiz silme yoktur.**

**DÜZELTME**
1. `.fallbackToDestructiveMigration(dropAllTables = true)` satırını **sil**. Yerine hiçbir fallback koyma.
2. `exportSchema = true` yap ve şemayı depoya yazdır — `app/build.gradle.kts`:

```kotlin
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}
```
   `app/schemas/com.example.data.db.AppDatabase/4.json` oluşup commit edilmeli.
3. `AppDatabase` companion'una açıklama ekle: *"Yeni Entity alanı = version+1 + MIGRATION_x_y + addMigrations(...). Destructive fallback YASAK."*
4. Açılışta migration hatası olursa (IllegalStateException) uygulama çökmesin: `MainActivity`/ViewModel'de veritabanı açılışını
   yakala, FlightRecorder'a `DB_MIGRATION_FAILED` yaz ve kullanıcıya "Veritabanı güncellenemedi — verileriniz silinmedi.
   Yedekten geri yükleyebilir veya destek için tanı raporunu paylaşabilirsiniz" ekranı göster (veriyi SİLME).
5. Tanı raporuna (`FlightRecorder.exportJson`) `dbVersion` alanı ekle.

**KABUL TESTİ**
- `app/src/test/.../RoomMigrationPolicyTest.kt`: `AppDatabase.kt` kaynak metninde `fallbackToDestructiveMigration` geçmediğini
  ve `exportSchema = true` olduğunu doğrulayan basit metin testi (kaynak dosyayı `File("src/main/java/...")` ile oku).
- `MIGRATION_3_4` için Robolectric testi: v3 şemasıyla boş DB oluştur → migrate → `profiles.recoveryCodeHash` kolonu var.

---

## H4 — 🔴 Media3 ile canlı kayıt İKİNCİ BAĞLANTI açıyor (tek kullanıcılı hesapta yayın kopar)

**KANIT**
- `player/PlaybackCoordinator.kt:656-664` → motor MPV değilse **her durumda** `streamRecorder.startDirectRecording(req.title, url, ...)`.
- `player/LiveStreamRecorder.kt:85-131` → `startDirectRecording` OkHttp ile **aynı IPTV adresine yeni bir istek** açıyor.
- Media3 + Timeshift açıkken bile `resolvedUrl` asıl sunucu adresi kalıyor (`PlaybackCoordinator.kt:387-397` Media3 yolunda
  `resolvedUrl` localhost'a güncellenmiyor) → Timeshift'in bağlantısı + kaydedicinin bağlantısı = **2 upstream**.

**NEDEN ÖNEMLİ**
Kullanıcı hesaplarının çoğu "1 bağlantı" (max_connections=1). İkinci bağlantı açılınca sunucu ya kaydı ya da izlenen yayını keser
(çoğunlukla ikisini de). Projenin kendi kuralı da (PlaybackCoordinator.kt:33) "Single upstream IPTV connection rule".

**DÜZELTME**
1. `LiveTimeshiftManager`'a segment dinleyicisi ekle:

```kotlin
// LiveTimeshiftManager.kt
@Volatile var onSegmentClosed: ((File) -> Unit)? = null
// ingest döngüsünde, segment kapatılıp map'e konduktan hemen sonra:
//   segments[seq] = currentFile
//   segmentDurations[seq] = ...
//   onSegmentClosed?.invoke(currentFile)      // <-- EKLE (pruneOldSegments'tan ÖNCE)
```

2. `LiveStreamRecorder`'a "tee" kaydı ekle (ek bağlantı YOK; timeshift'in yazdığı TS segmentlerini sırayla dosyaya ekler):

```kotlin
fun startTimeshiftTeeRecording(channelTitle: String, timeshift: LiveTimeshiftManager) {
    stop()
    val file = buildOutputFile(channelTitle)
    val queue = kotlinx.coroutines.channels.Channel<File>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    _state.value = RecordingState(isRecording = true, elapsedSeconds = 0, activeFilePath = file.absolutePath)
    startTimer(file)
    timeshift.onSegmentClosed = { seg -> queue.trySend(seg) }
    teeActive = true
    teeStopHook = {                       // sınıfa ekle: private var teeStopHook: (() -> Unit)? = null
        timeshift.onSegmentClosed = null
        queue.close()
    }
    flightRecorder.log("recorder", "REC_START_TEE", "Canlı kayıt (tek bağlantı, timeshift tee): ${file.name}")
    recordJob = scope.launch {
        try {
            FileOutputStream(file, true).use { out ->
                var total = 0L
                for (seg in queue) {
                    if (!seg.exists()) continue          // budanmış olabilir; atla, kaydı kesme
                    seg.inputStream().use { input -> total += input.copyTo(out, 64 * 1024) }
                    _state.update { it.copy(bytesWritten = total) }
                }
            }
        } catch (t: Throwable) {
            _state.update { it.copy(isRecording = false, error = "Kayıt durdu: ${t.message}") }
            timerJob?.cancel()
        }
    }
}
```
   **DİKKAT — mevcut `stop()` (LiveStreamRecorder.kt:149-168) önce `mpvStopHook`'u çağırıp HEMEN `recordJob?.cancel()` yapıyor.**
   Tee kaydında bu, kuyrukta bekleyen son segmentleri kaybettirir. `stop()`'u şöyle ayır:
   - `private var teeActive = false` ekle; `startTimeshiftTeeRecording` içinde `true` yap.
   - `stop()` içinde `teeActive` ise: `teeStopHook?.invoke(); teeStopHook = null` (dinleyici null + `queue.close()`), `recordJob`'u **iptal ETME**
     (`for (seg in queue)` döngüsü kuyruk boşalınca kendiliğinden biter ve dosyayı kapatır), `recordJob = null`, `teeActive = false`.
   - `teeActive` değilse mevcut davranış aynen kalır (MPV / direct).
   - `stop()` ana thread'de çağrılabilir; içinde `runBlocking`/`join` KULLANMA.

3. `PlaybackCoordinator.toggleRecording()` karar ağacını değiştir:

```kotlin
val maxConn = req.playlist?.maxConnections ?: 1
when {
    st.engine == ActiveEngine.MPV && activeMpvView != null ->
        streamRecorder.startMpvRecording(...)                              // MPV stream-record: ek bağlantı yok
    timeshiftManager.isRunning() ->
        streamRecorder.startTimeshiftTeeRecording(req.title, timeshiftManager)  // tek bağlantı
    maxConn >= 2 ->
        streamRecorder.startDirectRecording(req.title, url, st.resolvedHeaders) // hesap 2+ bağlantıya izin veriyor
    else -> {
        // Tek bağlantılı hesap: önce oynatıcıyı tek-bağlantılı timeshift ingest'ine al, sonra tee kaydı başlat.
        _uiState.update { it.copy(statusBanner = "Tek bağlantılı hesap: kayıt için Timeshift açılıyor…") }
        media3Controller.hardStop()                        // ÖNCE mevcut bağlantıyı kapat (tek upstream)
        startWithTimeshift(url, st.resolvedHeaders, st.engine, loadGeneration)
        streamRecorder.startTimeshiftTeeRecording(req.title, timeshiftManager)
    }
}
```
4. Her dal FlightRecorder'a hangi yolun seçildiğini yazsın: `REC_PATH` (`mpv|tee|direct|tee_forced`, `maxConn`).
5. Kanal değiştirilince / oynatıcı kapanınca kayıt düzgün kapanıp dosya yolu bildirilsin (mevcut davranış korunsun).

**KABUL TESTİ**
- Birim testi: sahte `LiveTimeshiftManager` ile 3 segment dosyası "kapat" → tee kaydı dosyası = 3 segmentin bayt birleşimi.
- Karar ağacı testi: (MEDIA3, timeshift açık) → `tee`; (MEDIA3, kapalı, maxConn=1) → `tee_forced`; (MEDIA3, kapalı, maxConn=2) → `direct`.
- Cihazda: max_connections=1 hesapta Media3 ile kayıt başlat → yayın donmamalı, kayıt dosyası oynatılabilir olmalı.

---

## H5 — 🔴 Arka plan servisi yok: uzun işler uygulama arka plana geçince öldürülebilir

**KANIT**
- `AndroidManifest.xml`: hiçbir `<service>`, `FOREGROUND_SERVICE*` izni, `POST_NOTIFICATIONS` izni yok.
- Liste ekleme/yenileme, EPG, Drive yedekleme `viewModelScope.launch` içinde (`MainViewModel.kt:770, 897, 902, 1178, 1632`);
  indirmeler `DownloadManager`'ın kendi `CoroutineScope`'unda (`DownloadManager.kt:31`) — süreç öldürülünce hepsi yarıda kalır.

**NEDEN ÖNEMLİ**
Büyük bir katalogu eklemek / film indirmek dakikalar sürer. Kullanıcı ana ekrana dönünce veya ekran kapanınca Android
(özellikle Xiaomi/OnePlus/Oppo) süreci dondurur/öldürür → yarım katalog, yarım indirme, bozuk yedek.

**DÜZELTME (H5a — kesin yapılacak)**
1. `KeepAliveService` (foregroundServiceType = `dataSync`) ekle. İş mantığı servise TAŞINMAZ; servis yalnız süreci ayakta tutar
   ve kalıcı bildirimde ilerlemeyi gösterir. Referans sayımlı:

```kotlin
object KeepAlive {
    private val holders = java.util.concurrent.ConcurrentHashMap<String, String>() // token -> etiket
    fun acquire(context: Context, token: String, label: String) { holders[token] = label; KeepAliveService.sync(context, holders.values.toList()) }
    fun release(context: Context, token: String) { holders.remove(token); KeepAliveService.sync(context, holders.values.toList()) }
}
```
   - `sync` boş liste alınca servis `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`.
   - Bildirim: kanal "Arka plan işleri", içerik: aktif işlerin Türkçe etiketleri ("Liste güncelleniyor: X", "İndiriliyor: Film Y %42").
   - Android 14+: `startForeground(id, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)`.
   - Android 15+: `onTimeout(startId, fgsType)` geri çağrısında `stopSelf()` ve FlightRecorder'a `KEEPALIVE_TIMEOUT` yaz (6 saat sınırı).
   - Servis başlatma hatası (`ForegroundServiceStartNotAllowedException`) yakalanır, telemetriye yazılır, iş yine de denenir.
2. Manifest:

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<service
    android:name=".service.KeepAliveService"
    android:exported="false"
    android:foregroundServiceType="dataSync" />
```
3. Şu işleri `try { KeepAlive.acquire(...) ; iş } finally { KeepAlive.release(...) }` ile sar:
   liste ekleme/yenileme (`addOrRefreshXtream`, `addOrRefreshM3uUrl`, `importM3uSafFile`, `addOrRefreshStalker`, `refreshPlaylist`),
   arka plan film/dizi zenginleştirme (`enrichStalkerVodAndSeries`), EPG yenileme, Drive yükleme/geri yükleme, aktif indirmeler.
4. Android 13+'ta ilk uzun işte bildirim izni iste (reddedilirse iş yine çalışır, yalnız bildirim görünmez).

**DÜZELTME (H5b — ayrı adım, H1–H4 bittikten sonra)** Arka planda ses/oynatma:
`PlaybackService : MediaSessionService` (foregroundServiceType=`mediaPlayback`) ekle; Media3 ExoPlayer örneğinin sahibi bu servis olsun,
`Media3PlayerController` oynatıcıyı servisten alsın. Ayarlar'a "Arka planda oynatmaya devam et" anahtarı (varsayılan kapalı).
Anahtar kapalıyken davranış bugünküyle aynı kalmalı (PiP korunur).

**KABUL TESTİ**
- Büyük bir listeyi ekle → ana ekrana dön → 2 dk bekle → uygulamaya dön: ekleme tamamlanmış ya da hâlâ sürüyor olmalı (yarıda ölmemeli).
- `adb shell dumpsys activity services com.aistudio.kizilkanplayer.kzpltr` iş sürerken servisi göstermeli, iş bitince göstermemeli.

---

## H6 — ⚠️ Birleştirmede kullanıcı adı küçük harfe çevriliyor (farklı hesaplar tek sanılabilir)

**KANIT** `data/iptv/AccountMergeManager.kt:41` → `val u = pl.username.trim().lowercase()`

**NEDEN ÖNEMLİ** Xtream panellerinin çoğunda kullanıcı adı harf duyarlıdır (`Ali123` ≠ `ali123`). İki ayrı hesap aynı
`exp_date + created_at`'e sahipse (aynı panelde aynı anda açılmış toplu hesaplarda olur) yanlışlıkla birleştirilip biri **silinir**.

**DÜZELTME** `lowercase()` kaldır: `val u = pl.username.trim()`. (MAC adresinde `uppercase()` doğru, kalsın.)

**KABUL TESTİ** `computeIdentityKey` için: `Ali123/p` ve `ali123/p` (aynı exp/created) → farklı anahtar.

---

## H7 — ⚠️ Yerel medya listesi yalnız bellekte: uygulama kapanınca kayboluyor

**KANIT**
- `ui/viewmodel/MainViewModel.kt:1199-1204` `addLocalMediaEntry` yalnız `_catalogState.localFiles`'a ekliyor.
- `localFiles` başka hiçbir yerde kaydedilmiyor/yüklenmiyor (DataStore'da, Room'da yok).
- Seçimde `takePersistableUriPermission` alınıyor (`MediaAndProfileScreens.kt:112`, `SecondaryScreens.kt:240`) ama liste kaybolduğu için anlamsız.

**DÜZELTME**
1. `AppPreferences` (DataStore) içinde `local_media_json` anahtarı: `[{uri,name,mime,addedAt}]`.
2. `addLocalMediaEntry` → listeyi kaydet. ViewModel açılışında yükle.
3. Yüklerken `contentResolver.persistedUriPermissions` ile izni kaybolmuş girdileri ele (sessiz değil: FlightRecorder `LOCAL_MEDIA_PERMISSION_LOST`).
4. Listeden "Kaldır" seçeneği: girdiyi sil + `releasePersistableUriPermission`.

**KABUL TESTİ** Dosya ekle → uygulamayı tamamen kapat (son uygulamalardan kaydır) → aç: dosya listede, oynatılabiliyor.

---

## Son adım
Tüm değişikliklerden sonra:
1. Projeyi derle, birim testlerini çalıştır; kırmızı test varsa düzelt (testi silerek/atlayarak DEĞİL).
2. Bana tabloyu ver: Hata | Değişen dosyalar | Eklenen testler | Sonuç | Kalan risk.
3. Yapmadığın veya emin olmadığın her şeyi açıkça yaz.

=== PROMPT SONU ===
