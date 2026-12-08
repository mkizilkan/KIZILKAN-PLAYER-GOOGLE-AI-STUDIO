# AI STUDIO PROMPT 3 — "KAYITLI LİSTELERİM": TÜR SİMGESİ, OKUNAKLI ETİKET, SIRALAMA (L1–L8)

> **Kullanım:** Prompt 1 (H1–H7) ve Prompt 2 (T1–T9) bittikten SONRA, `=== PROMPT BAŞLANGICI ===` ile `=== PROMPT SONU ===`
> arasını AI Studio'ya yapıştır.
> Hedef: KIZILKAN ELITE'teki "Playlist Yönetimi ve Sıralama" deneyimini AI Studio'ya getirmek (ELITE: `app/playlist-select.tsx`,
> `src/utils/playlistManagement.ts`). **Veritabanı şeması DEĞİŞMEZ** (mevcut `sortOrder` sütunu kullanılır, ek bilgiler DataStore'da).

---

=== PROMPT BAŞLANGICI ===

Sen bu projenin (KIZILKAN Player — Kotlin + Jetpack Compose) kıdemli Android geliştiricisisin.
Görev: "Kayıtlı Listelerim" ekranını (`ui/screens/PlaylistToolsScreens.kt` → `PlaylistSelectScreen`, ~satır 267) ve listelerin
uygulama genelindeki sırasını iyileştirmek.

## Kurallar
1. Mevcut düğmeler/işlevler (Seç, Düzenle, Yenile, Sil, Ekle, Sağlık) aynen kalır; hiçbir özellik kaldırılmaz.
2. **Room şeması değişmez** (Entity'ye alan ekleme, version artırma YOK). Var olan `PlaylistEntity.sortOrder` kullanılır;
   sabitleme / eklenme / son kullanım bilgisi DataStore'da tutulur.
3. Yeni kütüphane ekleme (`material-icons-extended` zaten bağımlılıklarda var).
4. Tüm metinler Türkçe. TV kumandasıyla (D-pad) her düğmeye ulaşılabilmeli; mevcut `Modifier.tvFocusSurface` kullanılır.
5. Bitince tablo ver: Madde | Değişen dosyalar | Test | Kalan risk.

---

## Mevcut durum (KANIT)

| # | Sorun | Kanıt |
|---|---|---|
| 1 | Tür, ham iç ad olarak büyük harfle yazılıyor: `XTREAM`, `STALKER`, `M3U_URL`, `M3U_FILE` | `PlaylistToolsScreens.kt` ~354: `"${pl.source.uppercase()} • …"` |
| 2 | Türe özel simge/renk yok; tüm kartlar aynı | aynı ekran |
| 3 | Bitiş tarihi ham yazılıyor. Xtream'de `exp_date` Unix saniyesi olduğu için ekranda `Bitiş: 1767225600` gibi bir sayı çıkar; kalan gün yok, süresi dolmuş hesap ayırt edilmez | ~359: `add("Bitiş: ${pl.expDate}")`; `XtreamClient.kt:97` ham `exp_date` |
| 4 | **Kullanıcı sıralama yapamıyor.** `sortOrder` hiçbir yerde değiştirilmiyor: yeni listede hep `0` (`CatalogRepository.kt` `sortOrder = existing?.sortOrder ?: 0`) | `Daos.kt:31` `ORDER BY sortOrder ASC, lastUpdatedAt DESC` |
| 5 | Hepsi `0` olduğu için liste **"son güncellenen üstte"** sıralanıyor → bir listeyi yenileyince sırası değişiyor (zıplayan sıra) | aynı sorgu |
| 6 | Sabitleme, tür süzgeci, sıralama seçeneği yok | ekranda yok |

---

## L1 — Tür simgesi ve okunaklı etiket

Yeni dosya `ui/screens/PlaylistSourceUi.kt`:

```kotlin
package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Router
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.KizilkanPalette

data class PlaylistSourceUi(val label: String, val shortLabel: String, val icon: ImageVector, val tint: Color)

fun playlistSourceUi(source: String, palette: KizilkanPalette): PlaylistSourceUi = when (source) {
    "xtream"   -> PlaylistSourceUi("Xtream Codes", "Xtream", Icons.Filled.Dns, palette.primary)
    "stalker"  -> PlaylistSourceUi("MAG / Stalker", "MAG", Icons.Filled.Router, palette.warning)
    "m3u_url"  -> PlaylistSourceUi("M3U Bağlantısı", "M3U", Icons.Filled.Link, palette.success)
    "m3u_file" -> PlaylistSourceUi("M3U Dosyası", "Dosya", Icons.AutoMirrored.Filled.InsertDriveFile, palette.textSecondary)
    else       -> PlaylistSourceUi(source.ifBlank { "Liste" }, "Liste", Icons.AutoMirrored.Filled.PlaylistPlay, palette.textSecondary)
}
```
(Kullanılan Compose sürümünde `automirrored` paketinde `InsertDriveFile` yoksa `Icons.Filled.InsertDriveFile` kullan; derleme uyarısı kabul edilebilir.)
Kartta: solda 40 dp yuvarlak zemin (`tint.copy(alpha = 0.18f)`) içinde 22 dp simge (`tint`); adın altında küçük etiket çipi
(`label`, `tint` renkli). `pl.source.uppercase()` metni **kaldırılır**, yerine `label` yazılır. `contentDescription = label`.

---

## L2 — Bitiş tarihini okunur göster (kalan gün + renk)

Yeni dosya `data/iptv/PlaylistExpiry.kt` (saf Kotlin, JUnit ile test edilir):

```kotlin
package com.example.data.iptv

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object PlaylistExpiry {
    private val unlimitedWords = listOf("unlimited", "sınırsız", "sinirsiz", "never", "null")
    private val patterns = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd",
        "dd.MM.yyyy HH:mm", "dd.MM.yyyy", "dd/MM/yyyy", "dd-MM-yyyy",
        "MMMM d, yyyy, h:mm a", "MMMM d, yyyy", "d MMMM yyyy"
    )
    private val locales = listOf(Locale.US, Locale.forLanguageTag("tr-TR"))

    /** null = bilinmiyor / sınırsız. Yıl 2000–2100 dışıysa (ör. bozuk "0002") bilinmiyor sayılır. */
    fun parseMs(raw: String?): Long? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty() || v == "0" || unlimitedWords.any { v.equals(it, ignoreCase = true) }) return null
        v.toLongOrNull()?.let { n ->
            if (n <= 0L) return null
            val ms = if (n > 100_000_000_000L) n else n * 1000L
            return ms.takeIf { saneYear(it) }
        }
        for (p in patterns) for (loc in locales) {
            val d = runCatching {
                SimpleDateFormat(p, loc).apply { isLenient = false; timeZone = TimeZone.getDefault() }.parse(v)
            }.getOrNull() ?: continue
            if (saneYear(d.time)) return d.time
        }
        return null
    }

    fun isUnlimited(raw: String?): Boolean {
        val v = raw?.trim().orEmpty()
        return v == "0" || unlimitedWords.any { v.equals(it, ignoreCase = true) }
    }

    fun remainingDays(expMs: Long, now: Long = System.currentTimeMillis()): Int =
        Math.floorDiv(expMs - now + 86_399_999L, 86_400_000L).toInt()

    private fun saneYear(ms: Long): Boolean {
        val y = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)
        return y in 2000..2100
    }
}
```

Kartta gösterim (UI tarafında):
- `parseMs` ≠ null → `Bitiş: 31.12.2026 · 23 gün kaldı` (`dd.MM.yyyy`, tr-TR).
  Renk: kalan ≤ 0 → `palette.danger` ve metin `Süresi doldu (31.12.2026)`; 1–7 gün → `palette.warning`; diğer → `palette.textSecondary`.
- `isUnlimited` → `Bitiş: Sınırsız`.
- Çözülemeyen ama boş olmayan değer → ham metin (`Bitiş: <ham>`); **asla** Unix sayısı gösterilmez.
- `Bağlantı: a/m` ve `+N Yedek DNS` mevcut haliyle kalır.

---

## L3 — Sıralama seçenekleri

Yeni dosya `ui/screens/PlaylistSorting.kt` (saf mantık, test edilebilir):

```kotlin
package com.example.ui.screens

import com.example.data.db.PlaylistEntity
import com.example.data.iptv.PlaylistExpiry
import java.text.Collator
import java.util.Locale

enum class PlaylistSortMode(val key: String, val label: String) {
    MANUAL("manual", "Özel sıra (benim düzenim)"),
    NAME_ASC("name_asc", "Ad (A → Z)"),
    NAME_DESC("name_desc", "Ad (Z → A)"),
    ADDED_DESC("added_desc", "En son eklenen"),
    ADDED_ASC("added_asc", "İlk eklenen"),
    LAST_USED_DESC("last_used_desc", "Son kullanılan"),
    LAST_REFRESH_DESC("last_refresh_desc", "Son güncellenen"),
    TOTAL_DESC("total_desc", "En çok içerik"),
    LIVE_DESC("live_desc", "En çok canlı kanal"),
    VOD_DESC("vod_desc", "En çok film"),
    SERIES_DESC("series_desc", "En çok dizi"),
    EXPIRY_ASC("expiry_asc", "Bitişi en yakın"),
    EXPIRY_DESC("expiry_desc", "Bitişi en uzak"),
    MAX_CONN_DESC("max_conn_desc", "En çok bağlantı hakkı"),
    TYPE("type", "Türe göre (Xtream · MAG · M3U)");

    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.key == k } ?: MANUAL }
}

data class PlaylistLocalMeta(val addedAt: Long = 0L, val lastUsedAt: Long = 0L)

// SECONDARY: büyük/küçük harf farkını yok sayar, Türkçe harfleri (ç ğ ı ö ş ü) ayrı harf olarak tutar.
private val trCollator: Collator = Collator.getInstance(Locale.forLanguageTag("tr-TR")).apply { strength = Collator.SECONDARY }
private val typeRank = mapOf("xtream" to 0, "stalker" to 1, "m3u_url" to 2, "m3u_file" to 3)

fun sortPlaylists(
    input: List<PlaylistEntity>,
    mode: PlaylistSortMode,
    pinnedFirst: Boolean,
    pinned: Set<String>,
    meta: Map<String, PlaylistLocalMeta>
): List<PlaylistEntity> {
    val manual = compareBy<PlaylistEntity>({ it.sortOrder }, { trCollator.getCollationKey(it.name) })
    val byMode: Comparator<PlaylistEntity> = when (mode) {
        PlaylistSortMode.MANUAL -> manual
        PlaylistSortMode.NAME_ASC -> Comparator { a, b -> trCollator.compare(a.name, b.name) }
        PlaylistSortMode.NAME_DESC -> Comparator { a, b -> trCollator.compare(b.name, a.name) }
        PlaylistSortMode.ADDED_DESC -> compareByDescending { meta[it.id]?.addedAt ?: 0L }
        PlaylistSortMode.ADDED_ASC -> compareBy { meta[it.id]?.addedAt ?: Long.MAX_VALUE }
        PlaylistSortMode.LAST_USED_DESC -> compareByDescending { meta[it.id]?.lastUsedAt ?: 0L }
        PlaylistSortMode.LAST_REFRESH_DESC -> compareByDescending { it.lastUpdatedAt }
        PlaylistSortMode.TOTAL_DESC -> compareByDescending { it.liveCount + it.vodCount + it.seriesCount }
        PlaylistSortMode.LIVE_DESC -> compareByDescending { it.liveCount }
        PlaylistSortMode.VOD_DESC -> compareByDescending { it.vodCount }
        PlaylistSortMode.SERIES_DESC -> compareByDescending { it.seriesCount }
        PlaylistSortMode.EXPIRY_ASC -> compareBy { PlaylistExpiry.parseMs(it.expDate) ?: Long.MAX_VALUE }   // bilinmeyen sona
        PlaylistSortMode.EXPIRY_DESC -> compareByDescending { PlaylistExpiry.parseMs(it.expDate) ?: Long.MIN_VALUE }
        PlaylistSortMode.MAX_CONN_DESC -> compareByDescending { it.maxConnections }
        PlaylistSortMode.TYPE -> compareBy<PlaylistEntity> { typeRank[it.source] ?: 9 }.then(manual)
    }
    val stable = byMode.then(manual)   // eşitlikte özel sıra → ad: sıra asla zıplamaz
    val full = if (pinnedFirst) compareBy<PlaylistEntity> { if (it.id in pinned) 0 else 1 }.then(stable) else stable
    return input.sortedWith(full)
}
```

---

## L4 — Ayarlar (DataStore) ve ViewModel

1. `AppPreferences`'a anahtarlar ekle (mevcut `stringPreferencesKey` / `booleanPreferencesKey` düzeniyle):
   - `PLAYLIST_SORT_MODE` (string, varsayılan `"manual"`)
   - `PLAYLIST_PINNED_FIRST` (boolean, varsayılan `true`)
   - `PLAYLIST_PINNED_IDS` (`stringSetPreferencesKey`)
   - `PLAYLIST_LOCAL_META_JSON` (string: `{"<id>":{"addedAt":…, "lastUsedAt":…}}`)
   Ayar verisi sınıfına (`AppSettings` veya eşdeğeri) bu dört alanı ekle; JSON'u güvenli ayrıştır (bozuksa boş harita, çökme yok).
2. `MainViewModel`:
   - `val sortedPlaylists: StateFlow<List<PlaylistEntity>> = combine(playlists, settingsFlow) { list, s -> sortPlaylists(list, s.mode, s.pinnedFirst, s.pinned, s.meta) }.stateIn(...)`
   - `fun setPlaylistSortMode(mode)`, `fun setPinnedFirst(b)`, `fun togglePinned(id)`
   - `fun movePlaylist(id: String, delta: Int)` (−1 yukarı, +1 aşağı), `fun moveToTop(id)`, `fun moveToBottom(id)`:
     o anki **görünen** sırayı al, öğeyi taşı, `saveManualOrder(ids)` çağır, mod `MANUAL` değilse `MANUAL`'a geçir.
   - `fun saveManualOrder(ids: List<String>)`: tek `db.withTransaction { ids.forEachIndexed { i, id -> playlistDao().updateSortOrder(id, i) } }`.
   - `selectPlaylist(id)` içinde `lastUsedAt = now` yaz. Liste ekleme başarıyla bitince `addedAt` yoksa `now` yaz.
     `deletePlaylist(id)` içinde pinned ve meta'dan da sil.
   - **Tek seferlik geçiş:** Uygulama açılışında tüm listelerin `sortOrder`'ı aynıysa (bugünkü durum: hepsi 0), o anki görünen sırayı
     (`lastUpdatedAt DESC`) `saveManualOrder` ile 0,1,2… olarak sabitle. Bayrak: `PLAYLIST_ORDER_MIGRATED_V1 = true`.
     Ayrıca o an `addedAt`'ı olmayan listelere `addedAt = lastUpdatedAt` ver (yaklaşık; FlightRecorder'a `PLAYLIST_ORDER_BOOTSTRAP` yaz).
3. `PlaylistDao`'ya **yalnız sorgu** ekle (şema değişmez):

```kotlin
@Query("UPDATE playlists SET sortOrder = :order WHERE id = :id")
suspend fun updateSortOrder(id: String, order: Int)

@Query("SELECT COALESCE(MAX(sortOrder), -1) FROM playlists")
suspend fun maxSortOrder(): Int
```
4. `CatalogRepository`'deki yeni liste oluşturma noktalarında (Xtream, M3U URL, M3U dosya, MAG, toplu içe aktarma, aktarım/yedekten yükleme):
   `sortOrder = existing?.sortOrder ?: (db.playlistDao().maxSortOrder() + 1)` → yeni liste **sona** eklenir, mevcut sıra bozulmaz.
   Yedekten geri yüklemede mevcut `optInt("sortOrder", i)` davranışı korunur.
5. Uygulamada listelerin gösterildiği **her yerde** (Kayıtlı Listelerim, mobil ana ekrandaki liste seçici, TV ana ekranı/klasik TV
   ekranındaki liste geçişi, Hoş geldin sihirbazı vb.) `viewModel.playlists` yerine `viewModel.sortedPlaylists` kullan
   (`grep "playlists"` ile tara; birleştirme, yedekleme, tarama gibi **arka plan mantığında** sıralamaya gerek yok, onlara dokunma).

---

## L5 — Ekran: üst çubuk, süzgeç, sıralama diyaloğu

`PlaylistSelectScreen` imzasına ekle (çağrı yeri `MainActivity.kt:458`):
`sortMode, pinnedFirst, pinnedIds, onSortModeChange, onPinnedFirstChange, onTogglePin, onMove(id, delta), onMoveTop(id), onMoveBottom(id)`
ve `playlists` parametresine artık `sortedPlaylists` geçir.

1. Başlığın altına **süzgeç çipleri**: `Tümü (N)` · `Xtream (n)` · `MAG (n)` · `M3U (n)` (`m3u_url` + `m3u_file` birlikte). Sayı 0 olan çip gizlenir.
   Süzgeç yalnız ekranda tutulur (`rememberSaveable`), kalıcı değildir.
2. Başlık satırına **"Sırala"** düğmesi (`Icons.Filled.Sort`): `AlertDialog` içinde 15 seçenek radyo listesi + `Sabitlenenleri en üstte tut`
   onay kutusu. Seçili mod düğmenin altında küçük yazıyla görünür (`Sıra: Ad (A → Z)`).
3. **"Sırayı düzenle"** düğmesi (`Icons.Filled.SwapVert`): düzenleme modunu açar/kapatır (mod otomatik `MANUAL` olur).

---

## L6 — Kart düzeni

Her kart (mevcut Seç / Düzenle / Yenile / Sil düğmeleri **korunur**):
```
[◉ simge]  Liste Adı                     [📌]  (aktifse ✓)
           [Xtream Codes]  1.240 Canlı • 18.300 Film • 2.100 Dizi
           Bitiş: 31.12.2026 · 23 gün kaldı • Bağlantı: 0/2 • +3 Yedek DNS
```
- Sayılar `tr-TR` binlik ayırıcıyla (`NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR"))`).
- "Sırala" simgesi: `Icons.AutoMirrored.Filled.Sort` (yoksa `Icons.Filled.Sort`).
- Sabitleme düğmesi (`Icons.Filled.PushPin` / `Icons.Outlined.PushPin`): dokununca `onTogglePin`. Sabitli kartta ince `palette.primary` sol kenar çizgisi.
- **Düzenleme modunda** kartın sağında 4 küçük düğme: `⤒ En üste` · `▲` · `▼` · `⤓ En alta` (ilk satırda yukarı düğmeleri, son satırda
  aşağı düğmeleri devre dışı). Kumandayla kullanılabilsin diye sürükle-bırak YERİNE düğme. (Telefonda isteğe bağlı: uzun basınca
  sürükle-bırak — eklenirse düğmeler yine kalır.)
- Taşıma sonrası odak **taşınan kartta** kalmalı (TV'de kullanıcı arka arkaya ▲ basabilsin): `LazyListState.animateScrollToItem` +
  `FocusRequester` ile.

---

## L7 — Telemetri

FlightRecorder: `PLAYLIST_SORT_CHANGED (mode, pinnedFirst)`, `PLAYLIST_ORDER_SAVED (count)`, `PLAYLIST_PIN_TOGGLED (pinned)`,
`PLAYLIST_ORDER_BOOTSTRAP (count)`. Liste adı/kimlik bilgisi yazılmaz; yalnız sayılar ve mod.

---

## L8 — Testler ve kabul

**Birim testleri** (`app/src/test/.../PlaylistSortingTest.kt`, `PlaylistExpiryTest.kt`):
- `parseMs("1767225600")` → 2026-01-01 civarı; `parseMs("1767225600000")` aynı gün; `parseMs("0")` / `"null"` / `""` → null; `isUnlimited("0")` true.
- `parseMs("2026-12-31 23:59:59")`, `"31.12.2026"`, `"December 31, 2026, 11:59 pm"`, `"31 Aralık 2026"` → aynı gün; `"0002-11-30"` → null.
- `sortPlaylists`: NAME_ASC Türk alfabesine göre doğru: `Cem` < `Çağ` < `Dora`, `Işık` < `İzmir` (Türk alfabesinde ı, i'den önce gelir),
  `Ozan` < `Ömer` < `Pınar`, `Sena` < `Şule` < `Tuna`, `Uğur` < `Ümit` < `Veli` (tr-TR `Collator`; test geçmezse karşılaştırıcıyı
  Türk alfabesi sırasıyla açıkça yaz, testi gevşetme);
  eşit değerlerde `sortOrder` sırası korunur; `pinnedFirst=true` iken sabitli liste her modda en üstte; EXPIRY_ASC'de bilinmeyen sonda.
- `movePlaylist` sonrası `sortOrder` 0..n-1 ardışık ve tekrarsız.

**Elle kabul:**
1. 5+ liste (Xtream, MAG, M3U karışık) ile ekranı aç: her kartta doğru simge/etiket, Xtream bitişi tarih + kalan gün.
2. "Sırayı düzenle" → bir listeyi ▲▲ ile üste taşı → uygulamayı kapat/aç → sıra aynı.
3. Bir listeyi **yenile** → sırası DEĞİŞMEMELİ (bugünkü zıplama hatası gitti).
4. Yeni liste ekle → listenin **sonuna** gelir.
5. Bir listeyi sabitle → her sıralama modunda en üstte; "Sabitlenenleri en üstte" kapatınca normal yerine döner.
6. TV kumandasıyla: süzgeç çipleri, Sırala, Sırayı düzenle, ▲▼ düğmeleri odaklanıyor; taşıdıktan sonra odak aynı kartta.
7. Ana ekrandaki/TV'deki liste seçicilerde aynı sıra görünüyor.

=== PROMPT SONU ===
