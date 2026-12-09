package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.KizilkanPalettes
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.tvFocusSurface

private val AVATAR_COLORS = listOf(
    Color(0xFFE30A17),
    Color(0xFFFB8C00),
    Color(0xFF43A047),
    Color(0xFF1E88E5),
    Color(0xFF8E24AA),
    Color(0xFFEC407A),
    Color(0xFF00ACC1),
    Color(0xFFFDD835)
)

@Composable
fun WelcomeWizardScreen(
    selectedThemeId: String,
    onSelectTheme: (String) -> Unit,
    onCompleteAndAddPlaylist: (profileName: String, pin: String?, themeId: String) -> Unit,
    onSkipToHome: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var profileName by remember { mutableStateOf("Ana Profil") }
    var selectedAvatarIdx by remember { mutableStateOf(0) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf("") }

    val gradientTopColor = palette.primary.copy(alpha = 0.22f).compositeOver(palette.background)

    Surface(
        color = palette.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("welcome_wizard_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            gradientTopColor,
                            palette.background,
                            palette.background
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Brand + Step Indicator
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "KIZILKAN PLAYER",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = palette.primary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(palette.primary))
                    Box(modifier = Modifier.width(36.dp).height(2.dp).background(palette.border))
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(palette.border))
                }

                Text(
                    text = "Kişisel IPTV deneyiminiz başlıyor",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Adım 1/2 — İlk profilinizi ve temanızı seçin, ardından M3U, Xtream veya MAG listenizi ekleyin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
            }

            // Profile Name
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "PROFİL BİLGİLERİ",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Profil Adı") },
                        placeholder = { Text("Örn: Mustafa, Aile, Çocuk") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("welcome_name_input")
                    )

                    Text(
                        text = "AVATAR RENGİ",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AVATAR_COLORS.forEachIndexed { idx, color ->
                            val selected = selectedAvatarIdx == idx
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .then(
                                        if (selected) Modifier.border(3.dp, palette.textPrimary, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { selectedAvatarIdx = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= 10 && it.all(Char::isDigit)) {
                                pinInput = it
                                pinError = ""
                            }
                        },
                        label = { Text("Ebeveyn / Profil PIN (İsteğe Bağlı — 4-10 rakam)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = pinError.isNotEmpty(),
                        supportingText = if (pinError.isNotEmpty()) {
                            { Text(pinError, color = palette.danger) }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("welcome_pin_input")
                    )
                }
            }

            // Live 4-Theme Selector (exact v18.7.42 themes.ts palettes)
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "TEMA SEÇİMİ",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        KizilkanPalettes.all.chunked(2).forEach { rowPalettes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowPalettes.forEach { pal ->
                                    val isSelected = pal.id == selectedThemeId
                                    Surface(
                                        color = pal.background,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) pal.primary else pal.border
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .tvFocusSurface(
                                                selected = isSelected,
                                                baseBackground = pal.background,
                                                onClick = { onSelectTheme(pal.id) }
                                            )
                                            .testTag("welcome_theme_${pal.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(pal.primary))
                                                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(pal.surfaceElevated))
                                            }
                                            Text(
                                                text = pal.displayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = pal.textPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                if (rowPalettes.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Primary CTA + Skip
            Button(
                onClick = {
                    val trimmedPin = pinInput.trim()
                    if (trimmedPin.isNotEmpty() && trimmedPin.length < 4) {
                        pinError = "PIN en az 4 rakam olmalıdır."
                        return@Button
                    }
                    onCompleteAndAddPlaylist(
                        profileName.trim().ifBlank { "Ana Profil" },
                        trimmedPin.ifEmpty { null },
                        selectedThemeId
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("welcome_continue_btn")
            ) {
                Icon(Icons.Default.AddCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Devam Et ve Liste Ekle", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onSkipToHome,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("welcome_skip_btn")
            ) {
                Text("Şimdilik Atla", color = palette.textSecondary)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Yalnızca yasal aboneliğinizle kullanın.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
        }
        }
    }
}
