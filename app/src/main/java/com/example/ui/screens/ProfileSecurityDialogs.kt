package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.ProfileEntity
import com.example.data.security.ProfileSecurityManager
import com.example.ui.theme.LocalKizilkanPalette

/**
 * One-time modal shown immediately after a user sets/changes/resets a Profile PIN.
 * Displays the randomly generated 10-digit numeric recovery code and requires explicit
 * confirmation that the user noted it down before dismissing.
 */
@Composable
fun OneTimeRecoveryCodeDialog(
    profileName: String,
    recoveryCode: String,
    onDismissConfirmed: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val context = LocalContext.current
    val formatted = remember(recoveryCode) { ProfileSecurityManager.formatResetCodeDisplay(recoveryCode) }
    var notedDown by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { /* Mandatory acknowledgement before closing */ },
        containerColor = palette.surface,
        icon = {
            Icon(Icons.Default.Warning, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(32.dp))
        },
        title = {
            Text(
                "10 Haneli Sıfırlama Kodunuzu Not Edin",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "\"$profileName\" profili için şifre oluşturuldu. Şifrenizi unutmanız durumunda profilinize yeniden erişebilmek için aşağıdaki 10 haneli sıfırlama kodunu güvenli bir yere not edin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary
                )
                Surface(
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.5.dp, palette.secondary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatted,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 2.sp,
                            color = palette.textPrimary,
                            modifier = Modifier.testTag("one_time_recovery_code_value")
                        )
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Profil Sıfırlama Kodu", recoveryCode))
                                copied = true
                            },
                            modifier = Modifier.testTag("copy_recovery_code_btn")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copied) "Kopyalandı" else "Kodu Kopyala")
                        }
                    }
                }
                Text(
                    "Uyarı: Bu kod güvenlik nedeniyle yalnızca bir kez gösterilir ve uygulama içinde tekrar görüntülenemez.",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.danger
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = notedDown,
                        onCheckedChange = { notedDown = it },
                        modifier = Modifier.testTag("recovery_code_noted_checkbox")
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "10 haneli sıfırlama kodunu güvenli bir yere not ettim.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismissConfirmed,
                enabled = notedDown,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.testTag("recovery_code_confirm_btn")
            ) {
                Text("Tamam, Devam Et")
            }
        },
        modifier = Modifier.testTag("one_time_recovery_code_dialog")
    )
}

/**
 * Unlock & Recovery dialog for locked profiles.
 * - Accepts the profile's 4–12 digit PIN (and silently verifies owner recovery code with zero hint)
 * - Offers "Şifremi Unuttum (10 Haneli Sıfırlama Kodu)" flow to reset or remove the profile PIN.
 */
@Composable
fun ProfilePinUnlockDialog(
    profile: ProfileEntity,
    actionTitle: String = "Profil Kilidini Aç",
    onVerifyPin: (String) -> Boolean,
    onVerifyRecoveryCode: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onResetPinWithNew: (newPin: String) -> Unit,
    onRemovePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var step by remember { mutableStateOf("pin") } // "pin" | "recovery" | "set_new_pin"
    var pinInput by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmNewPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        icon = {
            Icon(
                if (step == "pin") Icons.Default.Lock else Icons.Default.Key,
                contentDescription = null,
                tint = palette.primary
            )
        },
        title = {
            Text(
                text = when (step) {
                    "recovery" -> "Şifre Sıfırlama Kodu"
                    "set_new_pin" -> "Yeni Profil Şifresi Belirle"
                    else -> "$actionTitle — ${profile.name}"
                },
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (step) {
                    "pin" -> {
                        Text(
                            "Devam etmek için \"${profile.name}\" profil şifresini girin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { raw ->
                                // Silently allows up to MAX_UNLOCK_INPUT_LENGTH digits without exposing any hint
                                val digits = raw.filter { it in '0'..'9' }.take(ProfileSecurityManager.MAX_UNLOCK_INPUT_LENGTH)
                                pinInput = digits
                                errorMsg = ""
                            },
                            label = { Text("Profil Şifresi") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth().testTag("profile_unlock_pin_input")
                        )
                        TextButton(
                            onClick = { step = "recovery"; errorMsg = ""; recoveryInput = "" },
                            modifier = Modifier.testTag("profile_forgot_pin_btn")
                        ) {
                            Text("Şifremi Unuttum (10 Haneli Sıfırlama Kodu Gir)", color = palette.primary)
                        }
                    }
                    "recovery" -> {
                        Text(
                            "Şifre oluştururken not ettiğiniz 10 haneli sayısal sıfırlama kodunu girin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        OutlinedTextField(
                            value = recoveryInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it in '0'..'9' }.take(ProfileSecurityManager.MAX_UNLOCK_INPUT_LENGTH)
                                recoveryInput = digits
                                errorMsg = ""
                            },
                            label = { Text("10 Haneli Sıfırlama Kodu") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth().testTag("profile_recovery_code_input")
                        )
                        TextButton(onClick = { step = "pin"; errorMsg = "" }) {
                            Text("Şifre Girişine Dön", color = palette.textSecondary)
                        }
                    }
                    "set_new_pin" -> {
                        Text(
                            "Sıfırlama doğrulandı. 4 ile 12 hane arasında yeni bir sayısal şifre belirleyebilir veya şifreyi tamamen kaldırabilirsiniz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = {
                                newPin = it.filter { ch -> ch in '0'..'9' }.take(ProfileSecurityManager.MAX_PIN_LENGTH)
                                errorMsg = ""
                            },
                            label = { Text("Yeni Şifre (4–12 rakam)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth().testTag("profile_reset_new_pin_input")
                        )
                        OutlinedTextField(
                            value = confirmNewPin,
                            onValueChange = {
                                confirmNewPin = it.filter { ch -> ch in '0'..'9' }.take(ProfileSecurityManager.MAX_PIN_LENGTH)
                                errorMsg = ""
                            },
                            label = { Text("Yeni Şifre Tekrar") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth().testTag("profile_reset_confirm_pin_input")
                        )
                        OutlinedButton(
                            onClick = {
                                onRemovePin()
                                onUnlocked()
                            },
                            modifier = Modifier.fillMaxWidth().testTag("profile_remove_pin_after_recovery_btn")
                        ) {
                            Text("Şifreyi Kaldır ve Giriş Yap", color = palette.danger)
                        }
                    }
                }
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (step) {
                        "pin" -> {
                            if (onVerifyPin(pinInput)) {
                                onUnlocked()
                            } else {
                                errorMsg = "Şifre hatalı. Tekrar deneyin veya sıfırlama kodunu kullanın."
                            }
                        }
                        "recovery" -> {
                            if (onVerifyRecoveryCode(recoveryInput)) {
                                step = "set_new_pin"
                                errorMsg = ""
                            } else {
                                errorMsg = "Sıfırlama kodu geçersiz."
                            }
                        }
                        "set_new_pin" -> {
                            val err = ProfileSecurityManager.pinValidationError(newPin, confirmNewPin)
                            if (err != null) {
                                errorMsg = err
                            } else {
                                onResetPinWithNew(newPin)
                                onUnlocked()
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.testTag("profile_unlock_confirm_btn")
            ) {
                Text(
                    when (step) {
                        "recovery" -> "Kodu Doğrula"
                        "set_new_pin" -> "Yeni Şifreyi Kaydet"
                        else -> "Kilidi Aç"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = palette.textSecondary)
            }
        },
        modifier = Modifier.testTag("profile_pin_unlock_dialog")
    )
}

/**
 * Dialog for setting, changing, or removing a profile's 4–12 digit PIN.
 */
@Composable
fun ProfilePinManageDialog(
    profile: ProfileEntity,
    onSetPin: (String) -> Unit,
    onRemovePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = palette.primary) },
        title = {
            Text(
                if (profile.pinHash.isBlank()) "Profil Şifresi Koy — ${profile.name}" else "Profil Şifresini Güncelle — ${profile.name}",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "4 ile 12 hane arasında yalnızca rakamlardan oluşan bir şifre girin. Şifre kaydedildiğinde unutma ihtimaline karşı tek seferlik 10 haneli sıfırlama kodu üretilecektir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = {
                        newPin = it.filter { ch -> ch in '0'..'9' }.take(ProfileSecurityManager.MAX_PIN_LENGTH)
                        errorMsg = ""
                    },
                    label = { Text("Şifre (4–12 rakam)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("profile_manage_pin_input")
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = {
                        confirmPin = it.filter { ch -> ch in '0'..'9' }.take(ProfileSecurityManager.MAX_PIN_LENGTH)
                        errorMsg = ""
                    },
                    label = { Text("Şifre Tekrar") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("profile_manage_pin_confirm")
                )
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                }
                if (profile.pinHash.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            onRemovePin()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("profile_manage_remove_pin_btn")
                    ) {
                        Text("Profil Şifresini Kaldır", color = palette.danger)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = ProfileSecurityManager.pinValidationError(newPin, confirmPin)
                    if (err != null) {
                        errorMsg = err
                    } else {
                        onSetPin(newPin)
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.testTag("profile_manage_save_pin_btn")
            ) {
                Text("Şifreyi Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal", color = palette.textSecondary) }
        },
        modifier = Modifier.testTag("profile_pin_manage_dialog")
    )
}
