package com.lydphonesync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LydPhoneSyncApp() }
    }
}

@Composable
private fun LydPhoneSyncApp() {
    val serverUrl = remember { mutableStateOf("https://") }
    val profileName = remember { mutableStateOf("Pixel 10") }
    val status = remember { mutableStateOf("Not configured") }
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Lyd Phone Sync", style = MaterialTheme.typography.headlineMedium)
                Text("Private backups for your Android devices")
                OutlinedTextField(value = serverUrl.value, onValueChange = { serverUrl.value = it }, label = { Text("Server URL") })
                OutlinedTextField(value = profileName.value, onValueChange = { profileName.value = it }, label = { Text("Profile name") })
                Button(onClick = { status.value = "Configuration saved locally in this session only" }) {
                    Text("Save configuration")
                }
                Text("Status: ${status.value}")
                Text("Planned first collectors: Contacts and installed-app inventory")
                Text("Photos are excluded. SMS, call history and Seedvault are not enabled in this build.")
            }
        }
    }
}
