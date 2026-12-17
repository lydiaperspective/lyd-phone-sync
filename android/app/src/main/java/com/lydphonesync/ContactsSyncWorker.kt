package com.lydphonesync

import android.content.Context
import android.provider.ContactsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ContactsSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val store = SecureStore(applicationContext)
            val server = store.get("server_url") ?: return@withContext Result.failure()
            val token = store.get("device_token") ?: return@withContext Result.failure()
            val profile = store.get("selected_profile") ?: return@withContext Result.failure()
            val encodedKey = store.get("backup_data_key") ?: return@withContext Result.failure()
            val key = SecretKeySpec(Base64.getDecoder().decode(encodedKey), "AES")
            setProgress(workDataOf("stage" to "Reading contacts on this device…"))
            val payload = collectContacts()
            val contactCount = JSONObject(payload).optJSONArray("contacts")?.length() ?: 0
            val list = request(server, "/api/v1/profiles/$profile/backups", "GET", token)
            val records = JSONArray(list)
            var nextVersion = 1
            for (i in 0 until records.length()) {
                val item = records.getJSONObject(i)
                if (item.optString("category") == "contacts") {
                    nextVersion = maxOf(nextVersion, item.optInt("version", 0) + 1)
                }
            }
            setProgress(workDataOf("stage" to "Encrypting contacts…"))
            val encrypted = BackupCrypto.encrypt(payload.toByteArray(Charsets.UTF_8), key, "contacts", nextVersion)
            setProgress(workDataOf("stage" to "Uploading encrypted contacts…"))
            requestBytes(server, "/api/v1/profiles/$profile/backups/contacts", encrypted, token, nextVersion)
            Result.success(workDataOf("contacts_count" to contactCount))
        } catch (_: java.io.IOException) {
            setProgress(workDataOf("stage" to "Connection interrupted; waiting to retry…"))
            Result.retry()
        } catch (e: Exception) {
            Result.failure(workDataOf("error" to (e.message ?: "Unexpected sync error")))
        }
    }

    private fun collectContacts(): String {
        val result = JSONArray()
        val cursor = applicationContext.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
        ) ?: return JSONObject().put("format", 1).put("contacts", result).toString()
        cursor.use {
            val idCol = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameCol = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberCol = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val contacts = linkedMapOf<String, JSONObject>()
            while (it.moveToNext()) {
                val id = it.getString(idCol) ?: continue
                val item = contacts.getOrPut(id) {
                    JSONObject().put("display_name", it.getString(nameCol) ?: "")
                        .put("phone_numbers", JSONArray())
                }
                val number = it.getString(numberCol)
                if (!number.isNullOrBlank()) item.getJSONArray("phone_numbers").put(number)
            }
            contacts.values.forEach(result::put)
        }
        return JSONObject().put("format", 1).put("contacts", result).toString()
    }

    private fun request(base: String, path: String, method: String, token: String): String {
        val connection = (URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 30000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw java.io.IOException("Server returned HTTP $code")
            return body
        } finally { connection.disconnect() }
    }

    private fun requestBytes(base: String, path: String, bytes: ByteArray, token: String, version: Int) {
        val connection = (URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 60000
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-Backup-Version", version.toString())
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            if (connection.responseCode !in 200..299) throw java.io.IOException("Backup upload failed (HTTP ${connection.responseCode})")
        } finally { connection.disconnect() }
    }
}
