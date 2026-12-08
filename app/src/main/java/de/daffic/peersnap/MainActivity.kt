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
import androidx.compose.runtime.LaunchedEffect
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
import de.daffic.peersnap.applock.AppLock
import de.daffic.peersnap.session.AppSession
import de.daffic.peersnap.session.SessionState
import de.daffic.peersnap.ui.gate.GateScreen
import de.daffic.peersnap.ui.shell.AppShell
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import kotlinx.coroutines.launch

// Platzhalter-UI für Paket 2: zeigt nur den Entsperr-Ablauf. Echte Screens kommen in Paket 8.
class MainActivity : FragmentActivity() {
    private val session: AppSession get() = (application as PeerSnapApp).session
    private val appLock: AppLock get() = (application as PeerSnapApp).appLock
    private var promptShowing = false
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Dienst läuft auch ohne; nur die Anzeige fehlt */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keine Screenshots, Bildschirmaufnahmen oder Vorschau in der Übersicht, im ganzen Fenster.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            PeerSnapTheme {
                val state by session.state.collectAsState()
                val locked by appLock.locked.collectAsState()
                // Ausweisen, sobald die Oberfläche gesperrt ist; die Session (Empfang) läuft unabhängig davon weiter.
                LaunchedEffect(locked, state is SessionState.Unlocked) {
                    if (locked && state is SessionState.Unlocked) showAuthPrompt()
                }
                when (val current = state) {
                    is SessionState.Unlocked -> if (locked) {
                        Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                            GateScreen(SessionState.AuthRequired, onUnlock = ::showAuthPrompt, onReset = {}, modifier = Modifier.padding(padding))
                        }
                    } else {
                        AppShell(current)
                    }
                    else -> Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                        GateScreen(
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
        if (promptShowing) return
        promptShowing = true
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("PeerSnap entsperren")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptShowing = false
                lifecycleScope.launch {
                    session.unlock()
                    if (session.state.value is SessionState.Unlocked) appLock.authenticated()
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { promptShowing = false }
        }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
    }
}
