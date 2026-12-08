package de.daffic.peersnap

import android.Manifest
import android.app.NotificationManager
import de.daffic.peersnap.notification.NotificationContent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import de.daffic.peersnap.service.MessagingService
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import de.daffic.peersnap.session.AppSession
import de.daffic.peersnap.session.SessionState
import de.daffic.peersnap.ui.DebugScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import kotlinx.coroutines.launch

// Platzhalter-UI für Paket 2: zeigt nur den Entsperr-Ablauf. Echte Screens kommen in Paket 8.
class MainActivity : FragmentActivity() {
    private val session: AppSession get() = (application as PeerSnapApp).session
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Dienst läuft auch ohne; nur die Anzeige fehlt */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keine Screenshots, Bildschirmaufnahmen oder Vorschau in der Übersicht, im ganzen Fenster.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            PeerSnapTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    val state by session.state.collectAsState()
                    when (val current = state) {
                        is SessionState.Unlocked -> DebugScreen(current, Modifier.padding(padding))
                        else -> GateScreen(
                            state = current,
                            onUnlock = ::showAuthPrompt,
                            onReset = { lifecycleScope.launch { session.reset() } },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
            }
        }
        // Dienst nur im Vordergrund starten (Android erlaubt Foreground-Services nicht aus dem Hintergrund).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.state.collect { if (it is SessionState.Unlocked) onUnlocked() }
            }
        }
        lifecycleScope.launch {
            session.unlock()
            if (session.state.value == SessionState.AuthRequired) showAuthPrompt()
        }
    }

    private fun onUnlocked() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        getSystemService(NotificationManager::class.java).cancel(NotificationContent.UNLOCK_NOTIFICATION_ID)
        MessagingService.start(this)
    }

    private fun showAuthPrompt() {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("PeerSnap entsperren")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                lifecycleScope.launch { session.unlock() }
            }
        }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
    }
}

@Composable
private fun GateScreen(
    state: SessionState,
    onUnlock: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            SessionState.Locked -> Text("Wird entsperrt …")
            SessionState.AuthRequired -> {
                Text("PeerSnap ist gesperrt.")
                Button(onClick = onUnlock) { Text("Entsperren") }
            }
            SessionState.DeviceNotSecure ->
                Text("Bitte richte zuerst eine Displaysperre (PIN, Muster oder Passwort) ein.")
            SessionState.KeyInvalidated, SessionState.Corrupted -> {
                var confirm by remember { mutableStateOf(false) }
                Text("Die lokalen Daten sind nicht mehr lesbar (z. B. weil die Displaysperre entfernt wurde).")
                Button(onClick = { confirm = true }) { Text("Zurücksetzen") }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("Alles löschen?") },
                        text = { Text("Kontakte und Nachrichten gehen unwiederbringlich verloren.") },
                        confirmButton = { TextButton(onClick = { confirm = false; onReset() }) { Text("Löschen") } },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
                    )
                }
            }
            is SessionState.StartFailed -> Text("Start fehlgeschlagen: ${state.reason}")
            is SessionState.Unlocked -> Text("Entsperrt.")
        }
    }
}
