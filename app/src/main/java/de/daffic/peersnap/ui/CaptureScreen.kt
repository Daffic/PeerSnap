package de.daffic.peersnap.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.io.File

/** Ergebnis einer Aufnahme: temporäre Datei im Cache (muss vom Empfänger des Callbacks gelöscht werden). */
class Capture(val uri: Uri, val isVideo: Boolean)

/**
 * Eigene Kamera (Foto, Video bis [MAX_VIDEO_MILLIS]). Fragt Kamera- und Mikrofonberechtigung selbst an; ohne
 * Mikrofon wird stumm aufgenommen. Aufnahmen landen in [outputDir] (Cache) und gehören danach dem Aufrufer.
 */
@Composable
fun CaptureScreen(outputDir: File, onCaptured: (Capture) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var cameraGranted by remember { mutableStateOf(granted(context, Manifest.permission.CAMERA)) }
    var audioGranted by remember { mutableStateOf(granted(context, Manifest.permission.RECORD_AUDIO)) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        cameraGranted = r[Manifest.permission.CAMERA] == true || granted(context, Manifest.permission.CAMERA)
        audioGranted = r[Manifest.permission.RECORD_AUDIO] == true || granted(context, Manifest.permission.RECORD_AUDIO)
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!cameraGranted) launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        else if (!audioGranted) launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
    }

    if (!cameraGranted) {
        Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (asked) "Ohne Kamerazugriff kann nichts aufgenommen werden. Bitte in den App-Einstellungen erlauben." else "Kamerazugriff wird angefragt…")
            TextButton(onClick = onClose) { Text("Schließen") }
        }
        return
    }
    CameraContent(outputDir, audioGranted, onCaptured, onClose, modifier)
}

@Composable
private fun CameraContent(outputDir: File, withAudio: Boolean, onCaptured: (Capture) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { ContextCompat.getMainExecutor(context) }
    val previewView = remember { PreviewView(context) }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val recorder = remember { Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.HD, androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build() }
    val videoCapture = remember { VideoCapture.withOutput(recorder) }
    var back by remember { mutableStateOf(true) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(back) {
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val selector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture, videoCapture)
            } catch (e: Exception) {
                error = "Kamera nicht verfügbar: ${e.message}"
            }
        }
        future.addListener(listener, executor)
        onDispose { recording?.stop(); runCatching { future.get().unbindAll() } }
    }

    fun newFile(ext: String): File { outputDir.mkdirs(); return File.createTempFile("capture", ext, outputDir) }

    Box(modifier.fillMaxSize()) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomCenter).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            error?.let { Text(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("Abbrechen") }
                TextButton(onClick = { back = !back }, enabled = recording == null) { Text("Kamera wechseln") }
                Button(onClick = {
                    val file = newFile(".jpg")
                    imageCapture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor, object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) = onCaptured(Capture(Uri.fromFile(file), false))
                        override fun onError(e: ImageCaptureException) { file.delete(); error = "Foto fehlgeschlagen: ${e.message}" }
                    })
                }, enabled = recording == null) { Text("Foto") }
                Button(onClick = {
                    val active = recording
                    if (active != null) {
                        active.stop()
                    } else {
                        val file = newFile(".mp4")
                        val options = FileOutputOptions.Builder(file).setDurationLimitMillis(MAX_VIDEO_MILLIS).build()
                        var pending = videoCapture.output.prepareRecording(context, options)
                        if (withAudio) pending = pending.withAudioEnabled()
                        recording = pending.start(executor) { event ->
                            if (event is VideoRecordEvent.Finalize) {
                                recording = null
                                if (event.hasError() && event.error != VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED) {
                                    file.delete(); error = "Video fehlgeschlagen (Code ${event.error})"
                                } else {
                                    onCaptured(Capture(Uri.fromFile(file), true))
                                }
                            }
                        }
                    }
                }) { Text(if (recording == null) "Video" else "Stopp") }
            }
        }
    }
}

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

const val MAX_VIDEO_MILLIS = 60_000L
