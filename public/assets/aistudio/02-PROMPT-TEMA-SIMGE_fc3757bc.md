# AI STUDIO PROMPT 2/2 — TEMA, YAZI TİPİ, SİMGE, TV AFİŞİ, ODAK (T1–T9)

> **Kullanım:** PROMPT 1 (H1–H7) bittikten SONRA, `=== PROMPT BAŞLANGICI ===` satırından sonrasını AI Studio'ya yapıştır.
> Aşağıdaki dosya içerikleri KIZILKAN ELITE v18.7.42 ile **birebir aynı** görünümü üretmek için hazırlandı;
> ay-yıldız geometrisi ELITE `tools/make-icons.py` ile aynı (Türk Bayrağı Kanunu oranları). Önizleme: `onizleme.png`.

---

=== PROMPT BAŞLANGICI ===

Sen bu projenin (KIZILKAN Player — Kotlin + Jetpack Compose) kıdemli Android geliştiricisisin. Görev: uygulamanın temasını,
yazı tipini, simgesini ve TV afişini **ana uygulama KIZILKAN ELITE ile aynı kimliğe** getirmek ve kanıtlanmış görsel hataları düzeltmek.

## Kurallar
1. Hiçbir ekranı, özelliği veya ayarı kaldırma. 4 tema (Netflix, Türk Bayrağı, Modern, Vu IPTV) ve tema seçici aynen kalır.
2. Aşağıda içeriği verilen dosyaları **harfi harfine** yaz (renk kodu, pathData, sayı değiştirme).
3. `build.gradle.kts` signingConfigs'e dokunma. Yeni kütüphane ekleme.
4. Bitince tablo ver: Madde | Değişen/silinen dosyalar | Doğrulama.

---

## T1 — 🔴 Yazı tiplerinde Türkçe harfler YOK + başlık fontu en ince kalınlıkta

**KANIT** (fontTools ile dosyalar incelendi):
| Dosya | Gerçek font | Eksik harfler |
|---|---|---|
| `res/font/outfit.ttf` (32 KB) | **Outfit Thin** (en ince) | ğ Ğ ş Ş İ |
| `res/font/plus_jakarta_sans.ttf` (29 KB) | Plus Jakarta Sans Regular | ğ Ğ ş Ş İ |
| `res/font/jetbrains_mono.ttf` (57 KB) | JetBrains Mono Regular | ğ Ğ ş Ş İ |

Üçü de yalnız temel Latin harflerini içeren kırpılmış kopya. Android eksik harfi başka fonttan çizdiği için "Değiştir", "Şifre",
"İptal", "Ayarlar" gibi kelimelerde harfler **karışık fontla** görünür; Bold/SemiBold başlıklar ince fonttan **sahte kalınlaştırılır**.
ELITE sistem fontunu kullanır (tüm Türkçe harfler + gerçek kalınlıklar).

**DÜZELTME**
1. `app/src/main/java/com/example/ui/theme/Type.kt` dosyasını aşağıdakiyle DEĞİŞTİR (eski font adları korunur, başka dosya kırılmaz):

```kotlin
package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Yazı tipi düzeltmesi.
 * Önceki sürümdeki outfit.ttf / plus_jakarta_sans.ttf / jetbrains_mono.ttf dosyaları kırpılmış
 * (yalnız temel Latin) kopyalardı: ğ Ğ ş Ş İ harfleri YOKTU ve outfit.ttf aslında "Outfit Thin"
 * (en ince) idi. Android eksik harfi başka fonttan çizdiği için "Değiştir", "Şifre", "İptal"
 * gibi kelimelerde harfler karışık görünüyordu; kalın başlıklar sahte kalınlaştırılıyordu.
 *
 * ELITE gibi sistem fontu (Roboto / cihazın fontu) kullanılır: tüm Türkçe harfler + gerçek
 * kalınlıklar + APK'da ek dosya yok. Eski adlar korunur ki başka dosyalar kırılmasın.
 */
val OutfitFontFamily: FontFamily = FontFamily.Default
val PlusJakartaFontFamily: FontFamily = FontFamily.Default
val JetBrainsMonoFontFamily: FontFamily = FontFamily.Monospace

fun buildKizilkanTypography(isTv: Boolean): Typography {
    val scale = if (isTv) 1.12f else 1.0f
    return Typography(
        displaySmall = TextStyle(
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (28 * scale).sp,
            lineHeight = (34 * scale).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (22 * scale).sp,
            lineHeight = (28 * scale).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (18 * scale).sp,
            lineHeight = (24 * scale).sp
        ),
        titleLarge = TextStyle(
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (17 * scale).sp,
            lineHeight = (22 * scale).sp
        ),
        titleMedium = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (15 * scale).sp,
            lineHeight = (20 * scale).sp
        ),
        titleSmall = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (13 * scale).sp,
            lineHeight = (18 * scale).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (15 * scale).sp,
            lineHeight = (21 * scale).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (13 * scale).sp,
            lineHeight = (18 * scale).sp
        ),
        bodySmall = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (11.5f * scale).sp,
            lineHeight = (16 * scale).sp
        ),
        labelLarge = TextStyle(
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (13 * scale).sp,
            lineHeight = (18 * scale).sp
        ),
        labelMedium = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (11.5f * scale).sp,
            lineHeight = (15 * scale).sp
        ),
        labelSmall = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (10.5f * scale).sp,
            lineHeight = (14 * scale).sp
        )
    )
}
```
2. Şu 3 dosyayı **SİL**: `app/src/main/res/font/outfit.ttf`, `plus_jakarta_sans.ttf`, `jetbrains_mono.ttf`
   (kodda `R.font.` referansı kalmadığını doğrula; yalnız Type.kt kullanıyordu).

---

## T2 — 🔴 Material3 kart/diyalog/menü renkleri temaya uymuyor + açık renk üstünde beyaz yazı

**KANIT** `ui/theme/Theme.kt`:
- `darkColorScheme(...)` içinde `surfaceContainer*`, `surfaceBright/Dim`, `inverseSurface`, `tertiary`, `secondaryContainer`,
  `errorContainer`, `surfaceTint` **verilmemiş**. Material3 (BOM 2024.09 → M3 1.3) `Card`, `AlertDialog`, `DropdownMenu`,
  `NavigationBar`, `NavigationRail`, `FilterChip` gibi bileşenlerde bu rolleri kullanır → `containerColor` verilmeyen yerlerde
  **varsayılan mor-gri Material renkleri** görünür (projede 72 Card, 5 AlertDialog, 46 FilterChip, 1 NavigationBar/Rail var).
- `onSecondary = Color.White` sabit; oysa Türk Bayrağı `#F2D8DC`, Modern `#C8D0D8`, Vu IPTV `#B5C1DE` **açık renk** →
  bu zeminlerde beyaz yazı okunmaz.
- `primaryContainer = palette.primarySoft` yarı saydam; zemine göre rengi değişiyor.

**DÜZELTME** `Theme.kt` ve `Color.kt` dosyalarını aşağıdakilerle DEĞİŞTİR.
(Color.kt'ye ELITE'teki `textTertiary`, `surfaceInverse`, `onSurfaceInverse` eklendi — varsayılan değerli ve SONDA, mevcut çağrılar kırılmaz.
Netflix temasında TV odak çerçevesi beyaz yapıldı: kırmızı düğme üstünde kırmızı çerçeve görünmüyordu. Türk Bayrağı teması zaten beyazdı.
Köşe yarıçapları ELITE ile aynı: 6/12/20.)

`app/src/main/java/com/example/ui/theme/Color.kt`:
```kotlin
package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * KIZILKAN tema paleti — ELITE v18.7.42 frontend/src/theme/themes.ts ile birebir.
 *
 * ELITE alan adı  ->  burada
 *   surface            -> background
 *   surfaceSecondary   -> surface
 *   surfaceTertiary    -> surfaceElevated
 *   onSurface          -> textPrimary
 *   onSurfaceSecondary -> textSecondary
 *   onSurfaceTertiary  -> textTertiary   (YENİ — önceki sürümde yoktu)
 *   surfaceInverse     -> surfaceInverse (YENİ)
 *   onSurfaceInverse   -> onSurfaceInverse (YENİ)
 *   brandPrimary       -> primary
 *   border / success / error -> border / success / danger
 *
 * Yeni alanlar varsayılan değerli SONA eklendi: mevcut çağrılar derlenmeye devam eder.
 */
data class KizilkanPalette(
    val id: String,
    val displayName: String,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val primarySoft: Color,
    val secondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val focusRing: Color,
    val focusFill: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val textTertiary: Color = textSecondary,
    val surfaceInverse: Color = Color(0xFFFFFFFF),
    val onSurfaceInverse: Color = background
)

object KizilkanPalettes {
    val Netflix = KizilkanPalette(
        id = "netflix",
        displayName = "Netflix",
        background = Color(0xFF000000),
        surface = Color(0xFF141414),
        surfaceElevated = Color(0xFF262626),
        primary = Color(0xFFE50914),
        primarySoft = Color(0x33E50914),
        secondary = Color(0xFFB81D24),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB3B3B3),
        border = Color(0xFF262626),
        // TV odağı: kırmızı düğme üstünde kırmızı çerçeve kaybolur -> beyaz çerçeve + kırmızı dolgu
        focusRing = Color(0xFFFFFFFF),
        focusFill = Color(0x40E50914),
        success = Color(0xFF2E7D32),
        warning = Color(0xFFF59E0B),
        danger = Color(0xFFD32F2F),
        textTertiary = Color(0xFF999999),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF000000)
    )

    val TurkishFlag = KizilkanPalette(
        id = "turkish_flag",
        displayName = "Türk Bayrağı",
        background = Color(0xFF1A0205),
        surface = Color(0xFF2E040C),
        surfaceElevated = Color(0xFF4A0A16),
        primary = Color(0xFFE30A17),
        primarySoft = Color(0x38E30A17),
        secondary = Color(0xFFF2D8DC),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFE0B3B9),
        border = Color(0xFF4A0A16),
        focusRing = Color(0xFFFFFFFF),
        focusFill = Color(0x40E30A17),
        success = Color(0xFF2E7D32),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFFF4D4D),
        textTertiary = Color(0xFFF2D8DC),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF1A0205)
    )

    val Modern = KizilkanPalette(
        id = "modern",
        displayName = "Modern",
        background = Color(0xFF121212),
        surface = Color(0xFF1E2024),
        surfaceElevated = Color(0xFF2A2E35),
        primary = Color(0xFF0A84FF),
        primarySoft = Color(0x330A84FF),
        secondary = Color(0xFFC8D0D8),
        textPrimary = Color(0xFFF5F5F5),
        textSecondary = Color(0xFFA0AAB5),
        border = Color(0xFF2A2E35),
        focusRing = Color(0xFF0A84FF),
        focusFill = Color(0x300A84FF),
        success = Color(0xFF32D74B),
        warning = Color(0xFFFFD60A),
        danger = Color(0xFFFF453A),
        textTertiary = Color(0xFFC8D0D8),
        surfaceInverse = Color(0xFFF5F5F5),
        onSurfaceInverse = Color(0xFF121212)
    )

    val VuIptv = KizilkanPalette(
        id = "vu_iptv",
        displayName = "Vu IPTV",
        background = Color(0xFF070D1F),
        surface = Color(0xFF0F1934),
        surfaceElevated = Color(0xFF1A2547),
        primary = Color(0xFFFF7A00),
        primarySoft = Color(0x33FF7A00),
        secondary = Color(0xFFB5C1DE),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF8E9BB8),
        border = Color(0xFF1A2547),
        focusRing = Color(0xFFFF7A00),
        focusFill = Color(0x33FF7A00),
        success = Color(0xFF00C853),
        warning = Color(0xFFFACC15),
        danger = Color(0xFFFF3D00),
        textTertiary = Color(0xFFB5C1DE),
        surfaceInverse = Color(0xFFFFFFFF),
        onSurfaceInverse = Color(0xFF070D1F)
    )

    val all = listOf(Netflix, TurkishFlag, Modern, VuIptv)

    fun byId(id: String): KizilkanPalette = all.firstOrNull { it.id == id } ?: Netflix
}
```

`app/src/main/java/com/example/ui/theme/Theme.kt`:
```kotlin
package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

val LocalKizilkanPalette = compositionLocalOf { KizilkanPalettes.Netflix }
val LocalIsTvMode = compositionLocalOf { false }

/** ELITE RADIUS: sm=6, md=12, lg=20 */
private val KizilkanShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

/** Açık zeminde koyu, koyu zeminde beyaz yazı (okunabilirlik). */
private fun Color.readableOn(): Color =
    if (luminance() > 0.5f) Color(0xFF111111) else Color.White

@Composable
fun KizilkanTheme(
    themeId: String = "netflix",
    isTvMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = KizilkanPalettes.byId(themeId)

    // Material3 1.2+ kart/diyalog/menü/alt çubuk için surfaceContainer* rollerini kullanır.
    // Verilmezse varsayılan MOR-GRİ Material renkleri görünür (tema rengi değil).
    val colorScheme = darkColorScheme(
        primary = palette.primary,
        onPrimary = palette.primary.readableOn(),
        primaryContainer = palette.primarySoft.compositeOver(palette.surface),
        onPrimaryContainer = palette.textPrimary,
        inversePrimary = palette.primary,
        secondary = palette.secondary,
        onSecondary = palette.secondary.readableOn(),
        secondaryContainer = palette.surfaceElevated,
        onSecondaryContainer = palette.textPrimary,
        tertiary = palette.warning,
        onTertiary = palette.warning.readableOn(),
        tertiaryContainer = palette.surfaceElevated,
        onTertiaryContainer = palette.textPrimary,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textSecondary,
        surfaceTint = Color.Transparent,
        inverseSurface = palette.surfaceInverse,
        inverseOnSurface = palette.onSurfaceInverse,
        error = palette.danger,
        onError = palette.danger.readableOn(),
        errorContainer = palette.danger.copy(alpha = 0.22f).compositeOver(palette.surface),
        onErrorContainer = palette.textPrimary,
        outline = palette.border,
        outlineVariant = palette.border,
        scrim = Color(0xCC000000),
        surfaceBright = palette.surfaceElevated,
        surfaceDim = palette.background,
        surfaceContainerLowest = palette.background,
        surfaceContainerLow = palette.surface,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surfaceElevated,
        surfaceContainerHighest = palette.surfaceElevated
    )

    CompositionLocalProvider(
        LocalKizilkanPalette provides palette,
        LocalIsTvMode provides isTvMode
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildKizilkanTypography(isTvMode),
            shapes = KizilkanShapes,
            content = content
        )
    }
}
```

---

## T3 — ⚠️ Telefon açık temadayken durum çubuğu simgeleri görünmüyor

**KANIT** `MainActivity.kt:104` → `enableEdgeToEdge()` parametresiz. Varsayılan `SystemBarStyle.auto` telefonun açık/koyu ayarına göre
simge rengini seçer. Uygulama HER ZAMAN koyu olduğu için telefon açık temadayken saat/pil simgeleri **koyu zemin üstüne koyu** çizilir.

**DÜZELTME**
```kotlin
import androidx.activity.SystemBarStyle
// ...
enableEdgeToEdge(
    statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
)
```

---

## T4 — Açılış ekranı ve pencere zemini

**KANIT** `res/values/themes.xml` → `windowBackground` = siyah, `colorPrimary` sabit `#E50914`; Android 12+ açılış ekranı tanımı yok;
`res/values/colors.xml` şablondan kalma mor/turkuaz renkler (`purple_200`, `teal_700`…) içeriyor.

**DÜZELTME** Aşağıdaki 3 dosyayı yaz (ELITE açılış zemini `#0A0000` + ay-yıldız):

`app/src/main/res/values/colors.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN marka renkleri (ELITE ile aynı). Şablondan kalan mor/turkuaz renkler kaldırıldı. -->
<resources>
    <color name="kizilkan_bg">#FF0A0000</color>
    <color name="kizilkan_red">#FFE30A17</color>
    <color name="kizilkan_netflix_red">#FFE50914</color>
    <color name="black">#FF000000</color>
    <color name="white">#FFFFFFFF</color>
</resources>
```

`app/src/main/res/values/themes.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Açılış zemini ELITE açılış ekranıyla aynı (#0A0000): tema yüklenene kadar beyaz/siyah flaş olmaz. -->
    <style name="Theme.KizilkanPlayer" parent="Theme.AppCompat.NoActionBar">
        <item name="android:windowBackground">@color/kizilkan_bg</item>
        <item name="android:colorBackground">@color/kizilkan_bg</item>
        <item name="android:statusBarColor">@android:color/transparent</item>
        <item name="android:navigationBarColor">@android:color/transparent</item>
        <item name="android:windowLightStatusBar">false</item>
        <item name="colorPrimary">@color/kizilkan_red</item>
        <item name="colorPrimaryDark">@color/kizilkan_bg</item>
        <item name="colorAccent">@color/kizilkan_red</item>
    </style>
</resources>
```

`app/src/main/res/values-v31/themes.xml` (YENİ klasör/dosya):
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Android 12+ sistem açılış ekranı: koyu zemin + ay-yıldız (ELITE splash ile aynı görünüm). -->
    <style name="Theme.KizilkanPlayer" parent="Theme.AppCompat.NoActionBar">
        <item name="android:windowBackground">@color/kizilkan_bg</item>
        <item name="android:colorBackground">@color/kizilkan_bg</item>
        <item name="android:statusBarColor">@android:color/transparent</item>
        <item name="android:navigationBarColor">@android:color/transparent</item>
        <item name="android:windowLightStatusBar">false</item>
        <item name="android:windowSplashScreenBackground">@color/kizilkan_bg</item>
        <item name="android:windowSplashScreenAnimatedIcon">@drawable/ic_launcher_foreground</item>
        <item name="android:windowSplashScreenIconBackgroundColor">@color/kizilkan_bg</item>
        <item name="colorPrimary">@color/kizilkan_red</item>
        <item name="colorPrimaryDark">@color/kizilkan_bg</item>
        <item name="colorAccent">@color/kizilkan_red</item>
    </style>
</resources>
```
`purple_*` / `teal_*` renklerine kodda referans varsa (`R.color.purple_500` vb.) `kizilkan_red` / `kizilkan_bg` ile değiştir.

---

## T5 — 🔴 Uygulama simgesi ELITE'ten farklı (ay-yıldız olmalı)

**KANIT** Mevcut `ic_launcher_foreground.xml` = beyaz "K" + kırmızı ok + oynat üçgeni + halka; `ic_launcher_background.xml` = koyu kırmızı radyal
degrade. ELITE simgesi: koyu zemin `#0A0000` üstünde **kırmızı (#E30A17) ay-yıldız**, Türk Bayrağı Kanunu oranlarında, yıldızın bir ucu hilale bakar.
Ayrıca `mipmap-anydpi-v26/ic_launcher.xml` içindeki `<monochrome>` tam renkli ön planı kullanıyor (Android 13 temalı simgede halka+ok silueti çıkar).

**DÜZELTME**
1. Şu dosyaları **SİL** (eski K simgesinin bitmap kopyaları; 12 dosya):
   `res/mipmap-mdpi|hdpi|xhdpi|xxhdpi|xxxhdpi/ic_launcher.webp` ve `.../ic_launcher_round.webp`
2. Aşağıdaki 7 dosyayı yaz (tamamı vektör; her ekran yoğunluğunda keskin; minSdk 24 dahil hepsini kapsar):

`app/src/main/res/drawable/ic_launcher_foreground.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN ay-yildiz (Turk Bayragi Kanunu oranlari) - ELITE ile ayni geometri -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#E30A17"
        android:pathData="M64.067,43.256 A20.09,20.09 0 1,0 64.067,64.744 A16.072,16.072 0 1,1 64.067,43.256 Z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M62.828,54 L69.769,56.255 L69.769,63.554 L74.059,57.649 L81,59.904 L76.71,54 L81,48.096 L74.059,50.351 L69.769,44.446 L69.769,51.745 Z" />
</vector>
```

`app/src/main/res/drawable/ic_launcher_monochrome.xml` (YENİ):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN ay-yildiz (Turk Bayragi Kanunu oranlari) - ELITE ile ayni geometri -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M64.067,43.256 A20.09,20.09 0 1,0 64.067,64.744 A16.072,16.072 0 1,1 64.067,43.256 Z" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M62.828,54 L69.769,56.255 L69.769,63.554 L74.059,57.649 L81,59.904 L76.71,54 L81,48.096 L74.059,50.351 L69.769,44.446 L69.769,51.745 Z" />
</vector>
```

`app/src/main/res/drawable/ic_launcher_background.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN ay-yildiz (Turk Bayragi Kanunu oranlari) - ELITE ile ayni geometri -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#0A0000"
        android:pathData="M0,0h108v108h-108z" />
</vector>
```

`app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` ve **aynı içerikle** `ic_launcher_round.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
```

`app/src/main/res/mipmap-anydpi/ic_launcher.xml` ve **aynı içerikle** `ic_launcher_round.xml` (YENİ klasör — Android 7.0/7.1 için kare vektör simge):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN ay-yildiz (Turk Bayragi Kanunu oranlari) - ELITE ile ayni geometri -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#0A0000"
        android:pathData="M0,0h108v108h-108z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M66.483,40.678 A24.912,24.912 0 1,0 66.483,67.322 A19.93,19.93 0 1,1 66.483,40.678 Z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M64.947,54 L73.554,56.797 L73.554,65.846 L78.873,58.525 L87.48,61.322 L82.161,54 L87.48,46.678 L78.873,49.475 L73.554,42.154 L73.554,51.203 Z" />
</vector>
```
3. `AndroidManifest.xml`'de `android:icon="@mipmap/ic_launcher"` ve `android:roundIcon="@mipmap/ic_launcher_round"` aynen kalır.
   `util/ShortcutHelper.kt:41` `R.mipmap.ic_launcher` kullanıyor — değişiklik gerekmez.

---

## T6 — Android TV afişi ELITE kimliğine

**KANIT** `res/drawable/tv_banner.xml` = "K-Play" işareti + yayın dalgaları. TV ana ekranında uygulama ELITE'ten farklı görünüyor.

**DÜZELTME** `app/src/main/res/drawable/tv_banner.xml` dosyasını DEĞİŞTİR (320×180; solda ay-yıldız, sağda "KIZILKAN / PLAYER";
yazılar font gerektirmeyen vektör yollarına çevrildi, alt kenarda kırmızı şerit):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- KIZILKAN ay-yildiz (Turk Bayragi Kanunu oranlari) - ELITE ile ayni geometri -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="320dp"
    android:height="180dp"
    android:viewportWidth="320"
    android:viewportHeight="180">
    <path
        android:fillColor="#0A0000"
        android:pathData="M0,0h320v180h-320z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M0,174h320v6h-320z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M97.388,69.308 A38.693,38.693 0 1,0 97.388,110.692 A30.954,30.954 0 1,1 97.388,69.308 Z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M95.002,90 L108.37,94.344 L108.37,108.399 L116.632,97.028 L130,101.372 L121.738,90 L130,78.628 L116.632,82.972 L108.37,71.601 L108.37,85.656 Z" />
    <path
        android:fillColor="#FFFFFFFF"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="0.9"
        android:pathData="M148.95302013422818 94.0V69.0H151.63758389261744V83.59731543624162L151.03355704697987 83.29530201342281L163.61744966442953 69.0H166.9731543624161L156.8724832214765 80.47651006711409L157.00671140939596 78.56375838926175L167.5771812080537 94.0H164.35570469798657L155.83221476510067 81.68456375838926L151.63758389261744 86.4496644295302V94.0ZM171.8993288590604 94.0V69.0H174.58389261744966V94.0ZM179.27516778523488 94.0V92.18791946308725L193.5704697986577 71.51677852348993H180.11409395973155V69.0H197.0939597315436V70.81208053691276L182.83221476510067 91.48322147651007H197.39597315436242V94.0ZM202.08724832214764 94.0V69.0H204.7718120805369V94.0ZM211.6778523489933 94.0V69.0H214.36241610738256V91.48322147651007H225.43624161073828V94.0ZM230.496644295302 94.0V69.0H233.18120805369125V83.59731543624162L232.57718120805367 83.29530201342281L245.16107382550334 69.0H248.5167785234899L238.4161073825503 80.47651006711409L238.55033557046977 78.56375838926175L249.1208053691275 94.0H245.89932885906038L237.37583892617448 81.68456375838926L233.18120805369125 86.4496644295302V94.0ZM250.85906040268455 94.0 259.986577181208 69.0H262.8724832214765L272.0 94.0H269.18120805369125L267.03355704697987 87.89261744966443H255.85906040268455L253.67785234899327 94.0ZM256.7315436241611 85.3758389261745H266.09395973154363L261.0268456375839 71.01342281879195H261.8322147651007ZM276.32214765100673 94.0V69.0H278.6711409395973L293.33557046979865 90.04026845637584H292.4295302013423V69.0H295.1140939597315V94.0H292.76510067114094L278.1006711409396 72.8255033557047H279.00671140939596V94.0Z" />
    <path
        android:fillColor="#E30A17"
        android:pathData="M148.53557046979867 120.0V107.0H153.00268456375838Q154.2765100671141 107.0 155.23624161073826 107.49731543624162Q156.1959731543624 107.99463087248323 156.7281879194631 108.89328859060403Q157.26040268456376 109.79194630872483 157.26040268456376 110.97852348993288Q157.26040268456376 112.16510067114093 156.7281879194631 113.05503355704698Q156.1959731543624 113.94496644295302 155.244966442953 114.44228187919464Q154.29395973154362 114.93959731543625 153.00268456375838 114.93959731543625H149.93154362416107V120.0ZM149.93154362416107 113.63087248322148H153.07248322147652Q153.91006711409395 113.63087248322148 154.53825503355705 113.30805369127518Q155.16644295302012 112.98523489932886 155.51543624161073 112.38322147651007Q155.86442953020133 111.78120805369127 155.86442953020133 110.96107382550336Q155.86442953020133 110.14093959731544 155.51543624161073 109.54765100671142Q155.16644295302012 108.95436241610739 154.53825503355705 108.63154362416108Q153.91006711409395 108.30872483221476 153.07248322147652 108.30872483221476H149.93154362416107ZM165.2557046979866 120.0V107.0H166.651677852349V118.69127516778524H172.41006711409398V120.0ZM178.67785234899327 120.0 183.4241610738255 107.0H184.9248322147651L189.6711409395973 120.0H188.20536912751678L187.08859060402685 116.82416107382551H181.2778523489933L180.1436241610738 120.0ZM181.73154362416108 115.51543624161074H186.6L183.96510067114093 108.04697986577182H184.38389261744965ZM200.10939597315434 120.0V113.96241610738255L195.55503355704695 107.0H197.10805369127516L201.08657718120804 113.05503355704698H200.52818791946308L204.48926174496643 107.0H206.0422818791946L201.50536912751676 113.96241610738255V120.0ZM213.26979865771813 120.0V107.0H221.6456375838926V108.30872483221476H214.66577181208052V112.82818791946309H221.296644295302V114.13691275167785H214.66577181208052V118.69127516778524H221.6456375838926V120.0ZM229.4489932885906 120.0V107.0H233.9161073825503Q235.18993288590602 107.0 236.14966442953016 107.49731543624162Q237.10939597315434 107.99463087248323 237.641610738255 108.89328859060403Q238.1738255033557 109.79194630872483 238.1738255033557 110.97852348993288Q238.1738255033557 112.35704697986577 237.44966442953017 113.33422818791946Q236.7255033557047 114.31140939597316 235.48657718120805 114.71275167785235L238.5228187919463 120.0H236.88255033557044L233.70671140939595 114.3986577181208L234.6489932885906 114.93959731543625H230.844966442953V120.0ZM230.844966442953 113.63087248322148H233.98590604026845Q234.82348993288588 113.63087248322148 235.45167785234895 113.30805369127518Q236.07986577181205 112.98523489932886 236.42885906040266 112.38322147651007Q236.77785234899326 111.78120805369127 236.77785234899326 110.96107382550336Q236.77785234899326 110.14093959731544 236.42885906040266 109.54765100671142Q236.07986577181205 108.95436241610739 235.45167785234895 108.63154362416108Q234.82348993288588 108.30872483221476 233.98590604026845 108.30872483221476H230.844966442953Z" />
</vector>
```

---

## T7 — 🔴 TV'de odak zayıf ve olası "çift odak" (kumandada bir öğe için iki basış)

**KANIT** `ui/tv/RemoteKeyDispatcher.kt:130-180` `Modifier.tvFocusSurface`:
- Odak çerçevesi 2.5 dp, varsayılan büyüme `scaleOnFocus = 1.0f` (hiç büyümüyor), parlama yok → TV'de 3 metreden hangi öğede
  olduğun zor seçiliyor. ELITE: 4 dp çerçeve + %10 büyüme + parlama + `color+"33"` dolgu.
- Zincirde `.clickable(interactionSource = …)` **ve ardından** `.focusable(interactionSource = …)` var. Compose 1.7'de `clickable`
  zaten odaklanabilir; ikinci `focusable` aynı öğeye **ikinci bir odak hedefi** ekler. D-pad'de bir öğede iki kez durma riski var.
  **(Bu madde kod incelemesine dayanıyor; cihazda doğrula.)**

**DÜZELTME**
1. Zincirin sonundaki `.focusable(interactionSource = interactionSource)` satırını kaldır (`clickable`/`combinedClickable` aynı
   `interactionSource` ile odağı zaten yönetiyor; `onFocusChanged` onlardan ÖNCE kalmalı).
2. Odaklıyken: `borderWidth = 4.dp`; `.shadow(elevation = 18.dp, shape = shape, ambientColor = palette.focusRing, spotColor = palette.focusRing)`
   ekle (yalnız `isFocused` iken); `scaleOnFocus` varsayılanını kartlar için `1.06f` yap. Satır/listelerde taşma oluyorsa ilgili
   çağrıda `scaleOnFocus = 1.0f` geçerek kapat (liste kırpması bozulmasın).
3. Kabul: TV'de (veya klavye ok tuşlarıyla) ana ekranda sağ-sol-yukarı-aşağı gez: her basışta odak **bir** öğe ilerlemeli ve
   odaklanan öğe 3 m'den açıkça seçilmeli.

---

## T8 — Uyarı rengi tutarlılığı (küçük)

**KANIT** `palette.secondary` Theme.kt dışında 4 yerde "uyarı/dikkat" anlamında kullanılıyor (`BulkAccountScanForms.kt:597`,
`MediaAndProfileScreens.kt:417`, `ProfileSecurityDialogs.kt:73, 92`). Netflix'te bu renk koyu kırmızı `#B81D24` (siyah zeminde düşük kontrast),
diğer temalarda açık pembe/gri — anlam temadan temaya değişiyor.
**DÜZELTME** Bu 4 kullanımda `palette.secondary` → `palette.warning` (her temada sarı/turuncu uyarı rengi tanımlı).

---

## T9 — Sabit renk taraması (bilgi + küçük düzeltme)

Tema dışı sabit renk sayısı: `PlayerOverlay.kt` 33, `WelcomeWizardScreen.kt` 9, `MobileHomeScreen.kt` 9, `TvClassicHomeScreen.kt` 8,
`MultiViewScreen.kt` 8 … (toplam ~110). Oynatıcı üstü yarı saydam siyah katmanlar (`0xCC000000` vb.) DOĞRU, kalsın.
**Yalnız** marka/vurgu rengi olarak kullanılan sabitleri (`0xFFE50914`, `0xFFE30A17`, `0xFFFF7A00`, `0xFFF59E0B`, `0xFF43A047`, `0xFF2E7D32`)
ekran içinde vurgu amaçlıysa `palette.primary / warning / success` ile değiştir ki tema değişince onlar da değişsin.
Profil avatar renk listesi (`MediaAndProfileScreens.kt:353`) ve hoş geldin sihirbazındaki bayrak kırmızısı (`WelcomeWizardScreen.kt:59`) bilinçli — kalsın.

---

## Son adım
1. Derle; 4 temayı tek tek seçip ana ekran, ayarlar, bir diyalog ve oynatıcı ekranına bak.
2. Türkçe harf testi: Ayarlar ekranında "Değiştir · Şifre · İptal · Ğ Ş İ" yazılarının hepsi aynı fontta.
3. Simge: ana ekran, son uygulamalar, Android 13+ "temalı simgeler" açık/kapalı; TV ana ekranında afiş.
4. Tablo ver: Madde | Değişen/silinen dosyalar | Doğrulama | Kalan risk.

=== PROMPT SONU ===
