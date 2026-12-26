package com.glowroutine.app.data.drive

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.DriveSyncHistoryPayload
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest

sealed class DriveResult<out T> {
    data class Success<T>(val data: T) : DriveResult<T>()
    data class NeedsConsent(val intent: Intent) : DriveResult<Nothing>()
    data class Error(val message: String) : DriveResult<Nothing>()
}

class DriveApiClient(private val context: Context) {

    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun getConfiguredAndroidClientId(): String =
        context.getString(com.glowroutine.app.R.string.google_android_client_id)

    fun getSignInClient(): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_FILE_SCOPE))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun getSignedInAccount(): GoogleSignInAccount? =
        GoogleSignIn.getLastSignedInAccount(context)

    fun hasDrivePermission(account: GoogleSignInAccount?): Boolean =
        account != null && GoogleSignIn.hasPermissions(account, Scope(DRIVE_FILE_SCOPE))

    suspend fun getAccessToken(account: Account): DriveResult<String> = withContext(Dispatchers.IO) {
        try {
            val token = GoogleAuthUtil.getToken(context, account, "oauth2:$DRIVE_FILE_SCOPE")
            DriveResult.Success(token)
        } catch (recoverable: UserRecoverableAuthException) {
            val intent = recoverable.intent
            if (intent != null) DriveResult.NeedsConsent(intent)
            else DriveResult.Error("Google Drive permission needed.")
        } catch (e: Exception) {
            DriveResult.Error(e.localizedMessage ?: "Failed to obtain Drive token.")
        }
    }

    suspend fun syncHistoryAndPhotos(
        token: String,
        localRecords: List<DailyRecord>,
        pendingPhotos: List<Pair<String, String>>,
        onPhotoUploaded: (localPath: String, driveFileId: String) -> Unit,
        onRemoteMerged: (List<DailyRecord>) -> Unit,
    ): DriveResult<Int> = withContext(Dispatchers.IO) {
        try {
            val rootId = ensureFolder(token, "Gloxy", null)
            val syncFolderId = ensureFolder(token, "sync", rootId)
            val photosFolderId = ensureFolder(token, "Photos", rootId)

            val existingHistoryId = findFileId(token, "routine_history.json", syncFolderId)
            val remoteRecords = if (existingHistoryId != null) {
                downloadHistoryJson(token, existingHistoryId)
            } else {
                emptyList()
            }

            if (remoteRecords.isNotEmpty()) {
                onRemoteMerged(remoteRecords)
            }

            val mergedMap = linkedMapOf<String, DailyRecord>()
            remoteRecords.forEach { mergedMap[it.date] = it }
            localRecords.forEach { local ->
                val remote = mergedMap[local.date]
                if (remote == null || local.updatedAtEpochMs >= remote.updatedAtEpochMs) {
                    val combinedPhotos = ((remote?.photoPaths ?: emptyList()) + local.photoPaths).distinct()
                    mergedMap[local.date] = local.copy(photoPaths = combinedPhotos, syncedToDrive = true)
                }
            }

            val payload = DriveSyncHistoryPayload(
                exportedAtEpochMs = System.currentTimeMillis(),
                records = mergedMap.values.sortedByDescending { it.date },
            )
            val jsonBytes = json.encodeToString(payload)
            uploadOrUpdateJsonFile(
                token = token,
                fileName = "routine_history.json",
                parentFolderId = syncFolderId,
                existingFileId = existingHistoryId,
                jsonContent = jsonBytes,
            )

            var uploadedCount = 0
            pendingPhotos.forEach { (localPath, date) ->
                val file = File(localPath)
                if (file.exists()) {
                    val existingPhotoId = findFileId(token, file.name, photosFolderId)
                    val fileId = existingPhotoId ?: uploadPhotoFile(
                        token = token,
                        file = file,
                        date = date,
                        parentFolderId = photosFolderId,
                    )
                    if (fileId != null) {
                        onPhotoUploaded(localPath, fileId)
                        uploadedCount++
                    }
                }
            }

            DriveResult.Success(uploadedCount)
        } catch (e: Exception) {
            DriveResult.Error(e.localizedMessage ?: "Google Drive sync error")
        }
    }

    private fun ensureFolder(token: String, name: String, parentId: String?): String {
        findFileId(token, name, parentId, mimeFilter = FOLDER_MIME)?.let { return it }
        val parentsJson = if (parentId != null) """"parents":["$parentId"],""" else ""
        val metadata = """{"name":"$name",$parentsJson"mimeType":"$FOLDER_MIME"}"""
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files")
            .header("Authorization", "Bearer $token")
            .post(metadata.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Folder create failed (${resp.code}): $body")
            return json.parseToJsonElement(body).jsonObject["id"]!!.jsonPrimitive.content
        }
    }

    private fun findFileId(
        token: String,
        name: String,
        parentId: String?,
        mimeFilter: String? = null,
    ): String? {
        val parts = mutableListOf("name = '${name.replace("'", "\\'")}'", "trashed = false")
        if (parentId != null) parts.add("'$parentId' in parents")
        if (mimeFilter != null) parts.add("mimeType = '$mimeFilter'")
        val q = URLEncoder.encode(parts.joinToString(" and "), "UTF-8")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)&pageSize=1")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            val files = json.parseToJsonElement(body).jsonObject["files"]?.jsonArray ?: return null
            return files.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
        }
    }

    private fun downloadHistoryJson(token: String, fileId: String): List<DailyRecord> {
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return runCatching {
                json.decodeFromString<DriveSyncHistoryPayload>(body).records
            }.getOrDefault(emptyList())
        }
    }

    private fun uploadOrUpdateJsonFile(
        token: String,
        fileName: String,
        parentFolderId: String,
        existingFileId: String?,
        jsonContent: String,
    ) {
        val metadata = if (existingFileId == null) {
            """{"name":"$fileName","parents":["$parentFolderId"],"mimeType":"application/json"}"""
        } else {
            """{"name":"$fileName","mimeType":"application/json"}"""
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addPart(
                metadata.toRequestBody("application/json; charset=utf-8".toMediaType())
            )
            .addPart(
                jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType())
            )
            .build()

        val url = if (existingFileId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart"
        }
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
        val request = if (existingFileId == null) builder.post(body).build() else builder.patch(body).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("History upload failed (${resp.code}): ${resp.body?.string()}")
            }
        }
    }

    fun deleteFile(token: String, fileId: String): Boolean {
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        return runCatching {
            client.newCall(request).execute().use { resp ->
                resp.isSuccessful || resp.code == 404
            }
        }.getOrDefault(false)
    }

    private fun uploadPhotoFile(
        token: String,
        file: File,
        date: String,
        parentFolderId: String,
    ): String? {
        val metadata = """{"name":"${file.name}","description":"Gloxy skin log $date","parents":["$parentFolderId"]}"""
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addPart(metadata.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(file.asRequestBody("image/jpeg".toMediaType()))
            .build()
        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $token")
            .post(multipart)
            .build()
        client.newCall(request).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return null
            return json.parseToJsonElement(respBody).jsonObject["id"]?.jsonPrimitive?.content
        }
    }

    @Suppress("DEPRECATION")
    fun getAppSigningSha1(): String {
        return runCatching {
            val pkgInfo = context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES,
            )
            val sig = pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull() ?: return "Unavailable"
            val digest = MessageDigest.getInstance("SHA-1").digest(sig.toByteArray())
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrDefault("Unavailable")
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
