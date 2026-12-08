package com.example.data.backup

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.net.HttpClients
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.coroutines.resume

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsResolution(val pendingIntent: PendingIntent) : DriveAuthOutcome
    data class Failed(
        val message: String,
        val statusCode: Int? = null,
        val signingSha1: String = ""
    ) : DriveAuthOutcome
}

/**
 * Real Google Drive OAuth2 + REST v3 client for AES-256-GCM encrypted backups.
 * Uses the least-privilege `drive.file` scope provisioned via Google Play Services Identity API,
 * so the app can only read/write its own encrypted backup files.
 */
object GoogleDriveBackupClient {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val UPLOAD_URL =
        "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size"
    private const val FILES_BASE_URL = "https://www.googleapis.com/drive/v3/files"

    fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

    @Suppress("DEPRECATION")
    fun readAppSigningSha1(context: Context): String = runCatching {
        val pm = context.packageManager
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val info = pi.signingInfo
            val sigs = if (info?.hasMultipleSigners() == true) info.apkContentsSigners else info?.signingCertificateHistory
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            pi.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes == null) return@runCatching ""
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrDefault("")

    suspend fun authorize(activity: Activity): DriveAuthOutcome =
        suspendCancellableCoroutine { cont ->
            runCatching {
                Identity.getAuthorizationClient(activity)
                    .authorize(buildAuthorizationRequest())
                    .addOnSuccessListener { result ->
                        if (!cont.isActive) return@addOnSuccessListener
                        val pending = result.pendingIntent
                        val token = result.accessToken
                        when {
                            result.hasResolution() && pending != null ->
                                cont.resume(DriveAuthOutcome.NeedsResolution(pending))
                            !token.isNullOrBlank() ->
                                cont.resume(DriveAuthOutcome.Authorized(token))
                            else ->
                                cont.resume(DriveAuthOutcome.Failed("Google Drive erişim jetonu alınamadı."))
                        }
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) {
                            val code = (e as? ApiException)?.statusCode
                            val sha1 = readAppSigningSha1(activity)
                            val detailMsg = if (code == 10 || e.message?.contains("DEVELOPER_ERROR", true) == true) {
                                "Bu derlemenin imza parmak izi Google Cloud'da kayıtlı değil (SHA-1: ${sha1.ifBlank { "okunamadı" }})."
                            } else {
                                buildString {
                                    append(e.localizedMessage ?: "Google Drive yetkilendirmesi başlatılamadı.")
                                    if (code != null) append(" (Kod: $code)")
                                    if (sha1.isNotBlank()) append(" · SHA-1: $sha1")
                                }
                            }
                            cont.resume(DriveAuthOutcome.Failed(detailMsg, statusCode = code, signingSha1 = sha1))
                        }
                    }
            }.onFailure { e ->
                if (cont.isActive) {
                    val code = (e as? ApiException)?.statusCode
                    val sha1 = readAppSigningSha1(activity)
                    cont.resume(
                        DriveAuthOutcome.Failed(
                            e.localizedMessage ?: "Bu cihazda Google Play Hizmetleri bulunamadı.",
                            statusCode = code,
                            signingSha1 = sha1
                        )
                    )
                }
            }
        }

    fun extractTokenFromIntent(activity: Activity, data: Intent?): Result<String> = runCatching {
        val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
        val token = result.accessToken
        require(!token.isNullOrBlank()) { "Google Drive onayı iptal edildi veya jeton alınamadı." }
        token
    }

    suspend fun uploadEncryptedBackup(
        accessToken: String,
        fileName: String,
        encryptedEnvelopeJson: String
    ): DriveBackupFile = withContext(Dispatchers.IO) {
        val boundary = "kizilkan-drive-${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", fileName)
            put("mimeType", "application/json")
        }.toString()

        val multipartBody = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata).append("\r\n")
            append("--$boundary\r\n")
            append("Content-Type: application/json\r\n\r\n")
            append(encryptedEnvelopeJson).append("\r\n")
            append("--$boundary--")
        }

        val req = Request.Builder()
            .url(UPLOAD_URL)
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()

        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive yükleme hatası (HTTP ${resp.code}): ${body.take(180)}")
            }
            val o = JSONObject(body)
            DriveBackupFile(
                id = o.optString("id"),
                name = o.optString("name", fileName),
                modifiedTime = o.optString("modifiedTime", ""),
                sizeBytes = o.optString("size", "0").toLongOrNull() ?: encryptedEnvelopeJson.length.toLong()
            )
        }
    }

    suspend fun listBackups(accessToken: String): List<DriveBackupFile> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("name contains 'kizilkan-backup' and trashed = false", "UTF-8")
        val url = "$FILES_BASE_URL?q=$q&orderBy=modifiedTime%20desc&pageSize=20&fields=files(id,name,modifiedTime,size)"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive listeleme hatası (HTTP ${resp.code}): ${body.take(180)}")
            }
            val arr = JSONObject(body).optJSONArray("files") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DriveBackupFile(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            modifiedTime = o.optString("modifiedTime"),
                            sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }
    }

    suspend fun downloadBackup(accessToken: String, fileId: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$FILES_BASE_URL/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive indirme hatası (HTTP ${resp.code}): ${body.take(180)}")
            }
            body
        }
    }

    suspend fun uploadTransferInbox(
        accessToken: String,
        fileName: String,
        encryptedCode: String
    ): DriveBackupFile = uploadEncryptedBackup(
        accessToken = accessToken,
        fileName = fileName,
        encryptedEnvelopeJson = encryptedCode
    )

    suspend fun listTransferInbox(accessToken: String): List<DriveBackupFile> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("name contains 'kizilkan-transfer-' and trashed = false", "UTF-8")
        val url = "$FILES_BASE_URL?q=$q&orderBy=modifiedTime%20desc&pageSize=15&fields=files(id,name,modifiedTime,size)"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        HttpClients.apiClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive gelen kutusu okunamadı (HTTP ${resp.code}): ${body.take(180)}")
            }
            val arr = JSONObject(body).optJSONArray("files") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DriveBackupFile(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            modifiedTime = o.optString("modifiedTime"),
                            sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }
    }

    suspend fun deleteFile(accessToken: String, fileId: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$FILES_BASE_URL/$fileId")
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        HttpClients.apiClient.newCall(req).execute().use { resp ->
            resp.isSuccessful || resp.code == 404
        }
    }
}
