package de.daffic.peersnap.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import de.daffic.peersnap.PeerSnapApp
import de.daffic.peersnap.settings.AppSettings
import de.daffic.peersnap.settings.AutostartHint

/** Einstellungen (vorläufig im Debug-Screen, die echte UI kommt in Paket 8). */
@Composable
fun SettingsSection() {
    val context = LocalContext.current
    val settings = (context.applicationContext as PeerSnapApp).settings
    var showSender by remember { mutableStateOf(settings.showSenderInNotifications) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Einstellungen", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Absender in Benachrichtigung zeigen", Modifier.weight(1f))
            Switch(checked = showSender, onCheckedChange = { showSender = it; settings.showSenderInNotifications = it })
        }
        BatteryOptimizationRow(context)
        AutostartHintRow(context, settings)
    }
}

@Composable
private fun BatteryOptimizationRow(context: Context) {
    val power = remember { context.getSystemService(PowerManager::class.java) }
    var exempt by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    // Nach der Rückkehr aus den Systemeinstellungen neu prüfen.
    val lifecycle = (context as LifecycleOwner).lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exempt = power.isIgnoringBatteryOptimizations(context.packageName)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (exempt) {
        Text("Akku-Optimierung: ausgenommen", style = MaterialTheme.typography.bodySmall)
    } else {
        TextButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            )
        }) { Text("Von Akku-Optimierung ausnehmen") }
    }
}

@Composable
private fun AutostartHintRow(context: Context, settings: AppSettings) {
    var dismissed by remember { mutableStateOf(settings.autostartHintDismissed) }
    if (!AutostartHint.applies(Build.MANUFACTURER, dismissed)) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "Dein Gerät blockiert Autostart oft. Aktiviere „Autostart“ für PeerSnap in den App-Einstellungen, " +
                "sonst empfängt die App nach einem Neustart erst nach dem Öffnen.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row {
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }) { Text("App-Einstellungen öffnen") }
            TextButton(onClick = { settings.autostartHintDismissed = true; dismissed = true }) { Text("Erledigt") }
        }
    }
}
