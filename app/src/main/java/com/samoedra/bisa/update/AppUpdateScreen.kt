package com.samoedra.bisa.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.samoedra.bisa.BuildConfig
import kotlinx.coroutines.launch

@Composable
fun AppUpdateScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val manager = remember(context) { AppUpdateManager(context) }
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<AvailableUpdate?>(null) }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Memeriksa versi terbaru…") }

    fun check() {
        scope.launch {
            checking = true
            message = "Memeriksa versi terbaru…"
            update = null
            try {
                when (val result = manager.checkForUpdate()) {
                    is UpdateCheckResult.Available -> {
                        update = result.update
                        message = "Versi baru tersedia: ${result.update.versionName}"
                    }
                    UpdateCheckResult.UpToDate -> message = "Aplikasi sudah menggunakan versi terbaru."
                }
            } catch (error: Exception) {
                message = error.message ?: "Tidak dapat memeriksa pembaruan."
            } finally {
                checking = false
            }
        }
    }

    LaunchedEffect(Unit) { check() }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Pembaruan Aplikasi", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Versi terpasang: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                Text(message, style = MaterialTheme.typography.bodyLarge)
                if (checking || downloading) CircularProgressIndicator()
                update?.let { available ->
                    if (available.notes.isNotBlank()) {
                        Text("Catatan pembaruan", style = MaterialTheme.typography.titleSmall)
                        Text(available.notes, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        enabled = !downloading,
                        onClick = {
                            scope.launch {
                                downloading = true
                                message = "Mengunduh APK…"
                                try {
                                    manager.downloadAndInstall(available)
                                } catch (error: Exception) {
                                    message = error.message ?: "Unduhan atau pemasangan gagal."
                                } finally {
                                    downloading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (downloading) "Mengunduh…" else "Unduh dan Pasang") }
                }
                OutlinedButton(
                    onClick = { check() },
                    enabled = !checking && !downloading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Periksa Pembaruan") }
            }
        }
        Text(
            "Pemasangan versi baru tetap memerlukan persetujuan Android. Gunakan APK resmi dari GitHub Releases.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
