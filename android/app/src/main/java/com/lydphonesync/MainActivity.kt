package com.lydphonesync

import android.os.Build
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.ContentProviderOperation
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL


private fun collectLocalContacts(context: Context): String {
    val result = JSONArray()
    val cursor = context.contentResolver.query(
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

private fun restoreLocalContacts(context: Context, contacts: JSONArray): Int {
    var restored = 0
    for (i in 0 until contacts.length()) {
        val contact = contacts.optJSONObject(i) ?: continue
        val name = contact.optString("display_name").trim()
        val numbers = contact.optJSONArray("phone_numbers") ?: JSONArray()
        if (name.isBlank() && numbers.length() == 0) continue
        val operations = ArrayList<ContentProviderOperation>()
        val rawIndex = operations.size
        operations.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build())
        if (name.isNotBlank()) {
            operations.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                .build())
        }
        for (j in 0 until numbers.length()) {
            val number = numbers.optString(j).trim()
            if (number.isBlank()) continue
            operations.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_OTHER)
                .build())
        }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, operations)
        restored++
    }
    return restored
}

private data class SyncProfile(val id: String, val name: String)
private class ApiException(message: String) : Exception(message)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LydPhoneSyncApp() }
    }
}

private fun apiRequest(baseUrl: String, path: String, method: String = "GET", body: JSONObject? = null, token: String? = null): String {
    val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 8000
        readTimeout = 12000
        setRequestProperty("Accept", "application/json")
        if (body != null) {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        if (token != null) setRequestProperty("Authorization", "Bearer $token")
    }
    try {
        if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val detail = try { JSONObject(response).optString("detail", "HTTP $code") } catch (_: Exception) { "HTTP $code" }
            throw ApiException(detail)
        }
        return response
    } finally {
        connection.disconnect()
    }
}

private suspend fun request(base: String, path: String, method: String = "GET", body: JSONObject? = null, token: String? = null): String =
    withContext(Dispatchers.IO) { apiRequest(base, path, method, body, token) }

@Composable
private fun LydPhoneSyncApp() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val secureStore = remember { SecureStore(context.applicationContext) }
    val serverUrl = remember { mutableStateOf(secureStore.get("server_url") ?: "http://") }
    val email = remember { mutableStateOf(secureStore.get("account_email") ?: "") }
    val password = remember { mutableStateOf("") }
    val profileName = remember { mutableStateOf("") }
    val profileMenuExpanded = remember { mutableStateOf(false) }
    val profileDeleteTarget = remember { mutableStateOf<SyncProfile?>(null) }
    val status = remember { mutableStateOf("Not connected") }
    val syncStatus = remember { mutableStateOf("Not synced yet") }
    val syncRunning = remember { mutableStateOf(false) }
    val busy = remember { mutableStateOf(false) }
    val connected = remember { mutableStateOf(false) }
    val signedIn = remember { mutableStateOf(false) }
    val authMode = remember { mutableStateOf("login") }
    val authFeedback = remember { mutableStateOf<String?>(null) }
    val profiles = remember { mutableStateListOf<SyncProfile>() }
    val selectedProfile = remember { mutableStateOf<String?>(null) }
    val deviceToken = remember { mutableStateOf(secureStore.get("device_token")) }
    val contactsGranted = remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    val calendarGranted = remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val batteryExempt = remember { mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName)) }
    val contactCount = remember { mutableStateOf<Int?>(null) }
    val settingsScreen = remember { mutableStateOf(false) }
    val recoveryDialog = remember { mutableStateOf<Pair<String, String>?>(null) }
    val restorePreview = remember { mutableStateOf<JSONArray?>(null) }
    val restoreNeedsPermission = remember { mutableStateOf(false) }
    val recoveryConfirmed = remember { mutableStateOf(secureStore.get("recovery_confirmed") == "yes") }
    val contactsSyncEnabled = remember { mutableStateOf(secureStore.get("sync_contacts") == "yes") }
    val appInventorySyncEnabled = remember { mutableStateOf(secureStore.get("sync_app_inventory") == "yes") }
    val calendarSyncEnabled = remember { mutableStateOf(secureStore.get("sync_calendars") == "yes") }
    val autoSyncEnabled = remember { mutableStateOf(secureStore.get("auto_sync") == "yes") }
    val wifiOnly = remember { mutableStateOf(secureStore.get("sync_wifi_only") == "yes") }
    val chargingOnly = remember { mutableStateOf(secureStore.get("sync_charging_only") == "yes") }
    val autoIntervalHours = remember { mutableStateOf(secureStore.get("sync_interval_hours")?.toLongOrNull() ?: 24L) }
    val workManager = remember { WorkManager.getInstance(context.applicationContext) }

    DisposableEffect(workManager, context) {
        val syncObserver = Observer<List<WorkInfo>> { infos ->
            val info = infos.firstOrNull() ?: return@Observer
            syncRunning.value = info.state == WorkInfo.State.RUNNING
            syncStatus.value = when (info.state) {
                WorkInfo.State.BLOCKED -> "Sync is waiting for another task to finish."
                WorkInfo.State.ENQUEUED -> if (info.tags.contains("lyd-periodic-sync")) {
                    "Automatic contacts sync is scheduled and waiting for its conditions."
                } else {
                    "Contacts sync queued; waiting for network and battery conditions."
                }
                WorkInfo.State.RUNNING -> info.progress.getString("stage") ?: "Syncing contacts securely…"
                WorkInfo.State.SUCCEEDED -> {
                    val count = info.outputData.getInt("contacts_count", -1)
                    val apps = info.outputData.getInt("apps_count", -1)
                    val calendars = info.outputData.getInt("calendar_count", -1)
                    val parts = buildList {
                        if (count >= 0) add("$count contacts")
                        if (apps >= 0) add("$apps installed apps")
                        if (calendars >= 0) add("$calendars calendar events")
                    }
                    "Sync completed successfully" + if (parts.isNotEmpty()) " (" + parts.joinToString(", ") + ")." else "."
                }
                WorkInfo.State.FAILED -> "Contacts sync failed: " +
                    (info.outputData.getString("error") ?: "Please check your connection and try again.")
                WorkInfo.State.CANCELLED -> "Contacts sync was cancelled."
            }
        }
        val manualWork = workManager.getWorkInfosForUniqueWorkLiveData("lyd-manual-contacts-sync")
        val periodicWork = workManager.getWorkInfosForUniqueWorkLiveData("lyd-contacts-periodic-sync")
        manualWork.observeForever(syncObserver)
        periodicWork.observeForever(syncObserver)
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                contactsGranted.value = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                calendarGranted.value = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                batteryExempt.value = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        val activity = context as? ComponentActivity
        activity?.lifecycle?.addObserver(lifecycleObserver)
        onDispose {
            manualWork.removeObserver(syncObserver)
            periodicWork.removeObserver(syncObserver)
            activity?.lifecycle?.removeObserver(lifecycleObserver)
        }
    }

    fun runTask(task: suspend () -> Unit) {
        if (busy.value) return
        scope.launch {
            busy.value = true
            try { task() } catch (e: Exception) {
                status.value = "Error: " + (e.message ?: "Request failed")
                if (e is IOException) connected.value = false
            } finally { busy.value = false }
        }
    }

    fun syncConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly.value) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresCharging(chargingOnly.value)
        .build()

    fun queueManualSync() {
        require(signedIn.value) { "Log in before syncing" }
        require(selectedProfile.value != null) { "Select a sync profile first" }
        require(contactsSyncEnabled.value || appInventorySyncEnabled.value || calendarSyncEnabled.value) { "Enable at least one data category in Settings" }
        require(!contactsSyncEnabled.value || contactsGranted.value) { "Allow Contacts access first" }
        require(!calendarSyncEnabled.value || calendarGranted.value) { "Allow Calendar access first" }
        require(recoveryConfirmed.value && secureStore.get("backup_data_key") != null) {
            "Create and save your recovery kit before the first backup"
        }
        val work = OneTimeWorkRequestBuilder<ContactsSyncWorker>()
            .setConstraints(syncConstraints())
            .build()
        workManager.enqueueUniqueWork("lyd-manual-contacts-sync", androidx.work.ExistingWorkPolicy.KEEP, work)
        status.value = "Encrypted backup queued. It will upload enabled categories when network constraints are met."
    }

    fun updatePeriodicSync() {
        secureStore.put("auto_sync", if (autoSyncEnabled.value) "yes" else "no")
        workManager.cancelUniqueWork("lyd-contacts-periodic-sync")
        if (autoSyncEnabled.value && signedIn.value && selectedProfile.value != null &&
            (contactsSyncEnabled.value || appInventorySyncEnabled.value || calendarSyncEnabled.value) && recoveryConfirmed.value &&
            (!contactsSyncEnabled.value || contactsGranted.value) &&
            (!calendarSyncEnabled.value || calendarGranted.value)) {
            val work = PeriodicWorkRequestBuilder<ContactsSyncWorker>(autoIntervalHours.value, TimeUnit.HOURS)
                .setConstraints(syncConstraints())
                .addTag("lyd-periodic-sync")
                .build()
            workManager.enqueueUniquePeriodicWork(
                "lyd-contacts-periodic-sync", ExistingPeriodicWorkPolicy.UPDATE, work
            )
        }
    }

    fun createRecoveryKit() {
        recoveryConfirmed.value = false
        secureStore.put("recovery_confirmed", "no")
        updatePeriodicSync()
        val encoded = secureStore.get("backup_data_key") ?: Base64.getEncoder().encodeToString(
            BackupCrypto.generateDataKey().encoded
        ).also { secureStore.put("backup_data_key", it) }
        val key = SecretKeySpec(Base64.getDecoder().decode(encoded), "AES")
        val code = BackupCrypto.generateRecoveryCode()
        val bundle = BackupCrypto.createRecoveryBundle(key, code)
        recoveryDialog.value = code to bundle
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        contactsGranted.value = granted
        updatePeriodicSync()
        status.value = if (granted) "Contacts access allowed." else "Contacts access not granted. You can allow it later in Android settings."
    }
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        calendarGranted.value = granted
        updatePeriodicSync()
        status.value = if (granted) "Calendar access allowed." else "Calendar access not granted. Calendar sync remains paused."
    }
    val localExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) runTask {
            val encoded = secureStore.get("backup_data_key")
                ?: throw IllegalStateException("Create a recovery kit before exporting an encrypted backup")
            val key = SecretKeySpec(Base64.getDecoder().decode(encoded), "AES")
            val json = withContext(Dispatchers.IO) { collectLocalContacts(context) }
            val encrypted = BackupCrypto.encrypt(json.toByteArray(Charsets.UTF_8), key, "contacts")
            val fileBytes = "LYDLOCAL1".toByteArray(Charsets.US_ASCII) + encrypted
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "w")?.use { it.write(fileBytes) }
                    ?: throw IOException("Could not open the selected backup destination")
            }
            status.value = "Encrypted contacts backup exported successfully."
        }
    }
    val localRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) runTask {
            val encoded = secureStore.get("backup_data_key")
                ?: throw IllegalStateException("This device has no backup key. Restore the recovery kit first.")
            val key = SecretKeySpec(Base64.getDecoder().decode(encoded), "AES")
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException("Could not read the selected backup file")
            }
            val header = "LYDLOCAL1".toByteArray(Charsets.US_ASCII)
            require(bytes.size > header.size && bytes.copyOfRange(0, header.size).contentEquals(header)) {
                "This is not a supported Lyd local backup file"
            }
            val plaintext = BackupCrypto.decrypt(bytes.copyOfRange(header.size, bytes.size), key, "contacts")
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            require(json.optInt("format") == 1) { "Unsupported contacts backup version" }
            val contacts = json.optJSONArray("contacts") ?: throw IllegalArgumentException("Backup has no contacts")
            restorePreview.value = contacts
            status.value = "Backup validated. Review the number of contacts before restoring."
        }
    }
    val writeContactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && restorePreview.value != null) restoreNeedsPermission.value = false
        else if (!granted) status.value = "Contacts write permission was not granted. Nothing was restored."
    }

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        batteryExempt.value = powerManager.isIgnoringBatteryOptimizations(context.packageName)
        status.value = if (batteryExempt.value) "Unrestricted battery use enabled." else "Battery optimization remains enabled. Background sync may be delayed."
    }

    LaunchedEffect(Unit) {
        val savedToken = deviceToken.value
        val savedServer = secureStore.get("server_url")
        if (savedToken != null && !savedServer.isNullOrBlank()) {
            try {
                status.value = "Restoring saved session…"
                request(savedServer, "/health")
                connected.value = true
                val list = JSONArray(request(savedServer, "/api/v1/profiles", token = savedToken))
                profiles.clear()
                for (i in 0 until list.length()) {
                    val item = list.getJSONObject(i)
                    profiles.add(SyncProfile(item.getString("id"), item.getString("name")))
                }
                selectedProfile.value = secureStore.get("selected_profile")
                    ?.takeIf { id -> profiles.any { it.id == id } }
                signedIn.value = true
                updatePeriodicSync()
                status.value = "Connected. Saved session restored."
            } catch (e: Exception) {
                secureStore.clearSession()
                deviceToken.value = null
                connected.value = false
                signedIn.value = false
                status.value = "Saved session expired or server unavailable. Please connect and log in again."
            }
        }
    }

    fun normalizedUrl(): String {
        val value = serverUrl.value.trim().trimEnd('/')
        require(value.startsWith("http://") || value.startsWith("https://")) { "Enter a full server URL, including http:// or https://" }
        val uri = URI(value)
        val host = uri.host?.lowercase() ?: throw IllegalArgumentException("Enter a valid server host or LAN IP")
        if (uri.scheme.equals("http", ignoreCase = true)) {
            val octets = host.split(".").mapNotNull { it.toIntOrNull() }
            val privateIpv4 = octets.size == 4 && octets.all { it in 0..255 } &&
                (octets[0] == 10 || octets[0] == 127 ||
                    (octets[0] == 192 && octets[1] == 168) ||
                    (octets[0] == 172 && octets[1] in 16..31) ||
                    (octets[0] == 169 && octets[1] == 254))
            require(privateIpv4 || host == "localhost" || host.endsWith(".local")) {
                "For HTTP, use a private LAN IP (10.x, 172.16–31.x, 192.168.x) or .local host. Use HTTPS for other servers."
            }
        }
        return value
    }

    val darkTheme = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Lyd Phone Sync", style = MaterialTheme.typography.headlineMedium)
                Text("Connect this phone to your private backup server.")

                if (!contactsGranted.value || !calendarGranted.value || (signedIn.value && settingsScreen.value)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Permissions and background access", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Grant only the access you want Lyd Phone Sync to use. You can change these choices later in Android settings.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Contacts")
                                Text(
                                    if (contactsGranted.value) "Allowed" else "Not allowed",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (!contactsGranted.value) {
                                OutlinedButton(onClick = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }) { Text("Allow") }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Calendar access")
                                Text(if (calendarGranted.value) "Allowed" else "Not allowed", style = MaterialTheme.typography.bodySmall)
                            }
                            if (!calendarGranted.value) {
                                OutlinedButton(onClick = { calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR) }) { Text("Allow") }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Unrestricted battery use")
                                Text(
                                    if (batteryExempt.value) "Allowed" else "Battery optimization is active",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (!batteryExempt.value) {
                                OutlinedButton(onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:" + context.packageName)
                                    )
                                    try {
                                        batterySettingsLauncher.launch(intent)
                                    } catch (_: Exception) {
                                        batterySettingsLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }
                                }) { Text("Allow") }
                            }
                        }
                        Text(
                            "Battery access is optional. Allowing it asks Android not to apply its usual battery limits to this app; it can improve reliability of future background sync but may increase battery use. You can decline.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                }

                if (!signedIn.value) {
                OutlinedTextField(
                    value = serverUrl.value,
                    onValueChange = {
                        serverUrl.value = it
                        secureStore.put("server_url", it)
                        secureStore.clearSession()
                        deviceToken.value = null
                        selectedProfile.value = null
                        profiles.clear()
                        connected.value = false
                        signedIn.value = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Server URL") },
                    supportingText = { Text("LAN testing: http://192.168.1.20:8080") },
                    singleLine = true
                )
                Button(
                    enabled = !busy.value,
                    onClick = {
                        runTask {
                            status.value = "Checking server…"
                            connected.value = false
                            signedIn.value = false
                            val base = normalizedUrl()
                            request(base, "/health")
                            connected.value = true
                            status.value = "Connected to server"
                        }
                    }
                ) { Text(if (busy.value) "Please wait…" else "Test connection") }

                Text(
                    text = "Connection: " + if (connected.value) "Connected" else "Not connected",
                    color = if (connected.value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleSmall
                )
                if (serverUrl.value.trim().startsWith("http://")) {
                    Text("HTTP is unencrypted. Use it only on a trusted LAN for testing; use HTTPS for remote connections.", style = MaterialTheme.typography.bodySmall)
                }

                if (connected.value && !signedIn.value) {
                    Text(if (authMode.value == "login") "Log in" else "Create your account", style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (authMode.value == "login") {
                            Button(onClick = { authFeedback.value = null }) { Text("Log in") }
                        } else {
                            OutlinedButton(onClick = { authMode.value = "login"; authFeedback.value = null }) { Text("Log in") }
                        }
                        if (authMode.value == "register") {
                            Button(onClick = { authFeedback.value = null }) { Text("Register") }
                        } else {
                            OutlinedButton(onClick = { authMode.value = "register"; authFeedback.value = null }) { Text("Register") }
                        }
                    }
                    Text(
                        if (authMode.value == "login") "Sign in with your existing account to connect this phone."
                        else "Create an account with your email address and a password of at least 12 characters.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(value = email.value, onValueChange = { email.value = it; authFeedback.value = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(value = password.value, onValueChange = { password.value = it; authFeedback.value = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Password (12+ characters)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    authFeedback.value?.let { message ->
                        Text(
                            message,
                            color = if (message.endsWith("…")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Button(
                        enabled = !busy.value && email.value.isNotBlank() && password.value.length >= 12,
                        onClick = {
                            runTask {
                                val base = normalizedUrl()
                                authFeedback.value = if (authMode.value == "register") "Creating your account…" else "Signing in…"
                                status.value = if (authMode.value == "register") "Creating account…" else "Signing in…"
                                val endpoint = if (authMode.value == "register") "/api/v1/account/register" else "/api/v1/account/login"
                                val auth = JSONObject().put("email", email.value.trim()).put("password", password.value)
                                val account = JSONObject(request(base, endpoint, "POST", auth))
                                val accountToken = account.getString("account_token")
                                status.value = "Enrolling this phone…"
                                val enroll = JSONObject()
                                    .put("device_name", Build.MODEL.ifBlank { "Android phone" })
                                    .put("model", Build.MODEL)
                                    .put("android_version", Build.VERSION.RELEASE ?: "Unknown")
                                val enrolled = JSONObject(request(base, "/api/v1/devices/enroll-account", "POST", enroll, accountToken))
                                val token = enrolled.getString("device_token")
                                deviceToken.value = token
                                secureStore.put("server_url", base)
                                secureStore.put("account_email", email.value.trim())
                                secureStore.put("device_token", token)
                                password.value = ""
                                val list = JSONArray(request(base, "/api/v1/profiles", token = token))
                                profiles.clear()
                                for (i in 0 until list.length()) {
                                    val item = list.getJSONObject(i)
                                    profiles.add(SyncProfile(item.getString("id"), item.getString("name")))
                                }
                                signedIn.value = true
                                updatePeriodicSync()
                                status.value = if (authMode.value == "register") "Account created successfully. This phone is connected." else "Signed in successfully. This phone is connected."
                            }
                        }
                    ) { Text(if (authMode.value == "register") "Create account" else "Log in and connect phone") }
                }

                }

                if (signedIn.value) {
                    if (settingsScreen.value) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(onClick = { settingsScreen.value = false }) { Text("← Back") }
                            Text("Settings", style = MaterialTheme.typography.titleLarge)
                        }
                    Text("Sync settings", style = MaterialTheme.typography.titleMedium)
                    Text("Data categories", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Contacts")
                            Text("Encrypted names and phone numbers.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = contactsSyncEnabled.value, onCheckedChange = {
                            contactsSyncEnabled.value = it
                            secureStore.put("sync_contacts", if (it) "yes" else "no")
                            updatePeriodicSync()
                        })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Installed apps")
                            Text("Sync app names, Android package IDs and installation sources. Only launcher-visible apps are included; app data is not accessed.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = appInventorySyncEnabled.value, onCheckedChange = {
                            appInventorySyncEnabled.value = it
                            secureStore.put("sync_app_inventory", if (it) "yes" else "no")
                            updatePeriodicSync()
                        })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Calendars")
                            Text("Back up event titles, times, locations and recurrence rules. Read-only; events are not changed on this phone.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = calendarSyncEnabled.value, onCheckedChange = {
                            calendarSyncEnabled.value = it
                            secureStore.put("sync_calendars", if (it) "yes" else "no")
                            if (it && !calendarGranted.value) calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                            updatePeriodicSync()
                        })
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic background sync")
                            Text("Back up enabled categories on a schedule.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = autoSyncEnabled.value, onCheckedChange = {
                            autoSyncEnabled.value = it
                            updatePeriodicSync()
                            status.value = if (it) "Automatic sync enabled." else "Automatic sync paused."
                        })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wi-Fi only")
                            Text("Avoid metered mobile data.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = wifiOnly.value, onCheckedChange = {
                            wifiOnly.value = it
                            secureStore.put("sync_wifi_only", if (it) "yes" else "no")
                            updatePeriodicSync()
                        })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Only while charging")
                            Text("Wait until the phone is plugged in.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = chargingOnly.value, onCheckedChange = {
                            chargingOnly.value = it
                            secureStore.put("sync_charging_only", if (it) "yes" else "no")
                            updatePeriodicSync()
                        })
                    }
                    Text("Background interval")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6L, 12L, 24L).forEach { hours ->
                            OutlinedButton(onClick = {
                                autoIntervalHours.value = hours
                                secureStore.put("sync_interval_hours", hours.toString())
                                updatePeriodicSync()
                            }) { Text((if (autoIntervalHours.value == hours) "✓ " else "") + "${hours}h") }
                        }
                    }
                    OutlinedButton(onClick = { createRecoveryKit() }) { Text(if (recoveryConfirmed.value) "Replace / show recovery kit" else "Create recovery kit") }
                    if (recoveryConfirmed.value) Text("Recovery kit marked as saved. Create a replacement if you need a new code.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        workManager.cancelUniqueWork("lyd-contacts-periodic-sync")
                        workManager.cancelUniqueWork("lyd-manual-contacts-sync")
                        secureStore.clearSession()
                        deviceToken.value = null
                        selectedProfile.value = null
                        profiles.clear()
                        signedIn.value = false
                        settingsScreen.value = false
                        connected.value = true
                        status.value = "Signed out. Log in or register to connect this phone again."
                    }) { Text("Log out") }
                    } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Your backups", style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(onClick = { settingsScreen.value = true }) { Text("Settings ⚙") }
                    }
                    Text("Sync profile for this phone", style = MaterialTheme.typography.titleLarge)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Enabled sync categories: " + listOfNotNull(if (contactsSyncEnabled.value) "Contacts" else null, if (appInventorySyncEnabled.value) "Installed apps" else null, if (calendarSyncEnabled.value) "Calendars" else null).ifEmpty { listOf("None") }.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { settingsScreen.value = true }) { Text("Manage sync categories in Settings") }
                            Text("SMS and call history are not available in this build. Photos are intentionally handled by Immich. Calendar sync currently backs up encrypted event snapshots; CalDAV interoperability is a separate opt-in mode planned next.", style = MaterialTheme.typography.bodySmall)
                            if (contactCount.value != null) Text("Contacts found in last scan: " + contactCount.value.toString())
                            Button(enabled = !busy.value && contactsGranted.value, onClick = {
                                runTask {
                                    val count = withContext(Dispatchers.IO) {
                                        context.contentResolver.query(
                                            ContactsContract.Contacts.CONTENT_URI,
                                            arrayOf(ContactsContract.Contacts._ID), null, null, null
                                        )?.use { cursor -> cursor.count } ?: 0
                                    }
                                    contactCount.value = count
                                    status.value = "Local contacts scan complete."
                                }
                            }) { Text("Scan contacts") }
                            Text("Local encrypted backup")
                            Text("Export saves a .lydbackup file to a folder you choose. Restore validates and decrypts a backup created with this app's current encryption key.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = !busy.value && contactsGranted.value, onClick = {
                                    if (secureStore.get("backup_data_key") == null) {
                                        status.value = "Create your recovery kit before exporting a backup."
                                    } else localExportLauncher.launch("lyd-contacts-backup.lydbackup")
                                }) { Text("Export to file") }
                                OutlinedButton(enabled = !busy.value, onClick = {
                                    localRestoreLauncher.launch(arrayOf("application/octet-stream", "*/*"))
                                }) { Text("Restore from file") }
                            }
                            Button(enabled = !busy.value && (contactsSyncEnabled.value || appInventorySyncEnabled.value), onClick = {
                                try { queueManualSync() } catch (e: Exception) { status.value = e.message ?: "Unable to queue sync" }
                            }) { Text("Sync now") }
                            if (syncRunning.value) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Sync: " + syncStatus.value, style = MaterialTheme.typography.bodyMedium)
                            Text("The first backup requires a recovery kit. Keep the recovery code and bundle separately; neither is sent to the server.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Sync profile for this phone", style = MaterialTheme.typography.titleMedium)
                    Box {
                        OutlinedButton(onClick = { profileMenuExpanded.value = true }) {
                            Text((profiles.firstOrNull { it.id == selectedProfile.value }?.name ?: "Choose profile") + " ▾")
                        }
                        DropdownMenu(expanded = profileMenuExpanded.value, onDismissRequest = { profileMenuExpanded.value = false }) {
                            OutlinedTextField(
                                value = profileName.value,
                                onValueChange = { profileName.value = it },
                                label = { Text("New profile name") },
                                singleLine = true,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            DropdownMenuItem(
                                text = { Text("＋ Create profile") },
                                enabled = !busy.value && profileName.value.isNotBlank(),
                                onClick = {
                                    profileMenuExpanded.value = false
                                    runTask {
                                        val created = JSONObject(request(
                                            normalizedUrl(), "/api/v1/profiles", "POST",
                                            JSONObject().put("name", profileName.value.trim()), deviceToken.value
                                        ))
                                        val profile = SyncProfile(created.getString("id"), created.getString("name"))
                                        profiles.add(0, profile)
                                        selectedProfile.value = profile.id
                                        secureStore.put("selected_profile", profile.id)
                                        profileName.value = ""
                                        updatePeriodicSync()
                                        status.value = "Created and selected profile: " + profile.name
                                    }
                                }
                            )
                            profiles.forEach { profile ->
                                DropdownMenuItem(
                                    text = { Text((if (selectedProfile.value == profile.id) "✓ " else "") + profile.name) },
                                    trailingIcon = {
                                        TextButton(onClick = {
                                            profileMenuExpanded.value = false
                                            profileDeleteTarget.value = profile
                                        }) { Text("🗑") }
                                    },
                                    onClick = {
                                        selectedProfile.value = profile.id
                                        secureStore.put("selected_profile", profile.id)
                                        profileMenuExpanded.value = false
                                        updatePeriodicSync()
                                        status.value = "Selected profile: " + profile.name
                                    }
                                )
                            }
                            if (profiles.isEmpty()) Text("No existing profiles", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (selectedProfile.value != null) {
                        Text("Selected profile: " + (profiles.firstOrNull { it.id == selectedProfile.value }?.name ?: "Unknown"))
                    }
                    Text("Your session token, email and server address are encrypted in app-private storage. Your password is not saved.", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text("Status: " + status.value, style = MaterialTheme.typography.bodyMedium)
                restorePreview.value?.let { contacts ->
                    AlertDialog(
                        onDismissRequest = { restorePreview.value = null },
                        title = { Text("Restore contacts?") },
                        text = {
                            Text("The encrypted backup is valid and contains ${contacts.length()} contacts. Restoring adds these entries to the phone's address book. Existing contacts are not deleted or overwritten; duplicates may be created.")
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                if (context.checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                                    restoreNeedsPermission.value = true
                                    writeContactsPermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                                } else {
                                    val snapshot = contacts
                                    restorePreview.value = null
                                    runTask {
                                        val added = withContext(Dispatchers.IO) { restoreLocalContacts(context, snapshot) }
                                        status.value = "Restore complete. Added $added contacts. Review your address book for duplicates."
                                    }
                                }
                            }) { Text("Restore contacts") }
                        },
                        dismissButton = {
                            TextButton(onClick = { restorePreview.value = null }) { Text("Cancel") }
                        }
                    )
                }
                profileDeleteTarget.value?.let { profile ->
                    AlertDialog(
                        onDismissRequest = { profileDeleteTarget.value = null },
                        title = { Text("Delete profile?") },
                        text = { Text("Delete “${profile.name}” and permanently remove all of its server backups? This cannot be undone.") },
                        confirmButton = {
                            TextButton(enabled = !busy.value, onClick = {
                                profileDeleteTarget.value = null
                                runTask {
                                    request(normalizedUrl(), "/api/v1/profiles/${profile.id}", "DELETE", token = deviceToken.value)
                                    profiles.removeAll { it.id == profile.id }
                                    if (selectedProfile.value == profile.id) {
                                        selectedProfile.value = null
                                        secureStore.put("selected_profile", "")
                                        workManager.cancelUniqueWork("lyd-contacts-periodic-sync")
                                        workManager.cancelUniqueWork("lyd-manual-contacts-sync")
                                    }
                                    updatePeriodicSync()
                                    status.value = "Deleted profile and its stored backups: " + profile.name
                                }
                            }) { Text("Delete permanently") }
                        },
                        dismissButton = {
                            TextButton(onClick = { profileDeleteTarget.value = null }) { Text("Cancel") }
                        }
                    )
                }
                recoveryDialog.value?.let { (code, bundle) ->
                    AlertDialog(
                        onDismissRequest = { recoveryDialog.value = null },
                        title = { Text("Save your recovery kit") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Save these separately. The code and bundle are required to recover your encrypted backups after reinstalling or changing phones.")
                                Text("Recovery code", style = MaterialTheme.typography.titleSmall)
                                Text(code, style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text("Copy recovery code") }
                                Text("Recovery bundle", style = MaterialTheme.typography.titleSmall)
                                Text(bundle, style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { clipboard.setText(AnnotatedString(bundle)) }) { Text("Copy recovery bundle") }
                                Text("Keep both private. Do not send either to the server.", style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                recoveryConfirmed.value = true
                                secureStore.put("recovery_confirmed", "yes")
                                recoveryDialog.value = null
                                updatePeriodicSync()
                                status.value = "Recovery kit confirmed. Encrypted contacts backup is ready."
                            }) { Text("I've saved both") }
                        },
                        dismissButton = {
                            TextButton(onClick = { recoveryDialog.value = null }) { Text("Not yet") }
                        }
                    )
                }
            }
        }
    }
}
