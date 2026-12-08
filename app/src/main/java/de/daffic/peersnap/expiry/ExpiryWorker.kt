package de.daffic.peersnap.expiry

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.daffic.peersnap.AppContainer

/** Läuft periodisch. Ist die DB nicht offen (App gesperrt), gibt es nichts zu tun; der Start der App räumt nach. */
class ExpiryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppContainer.cleaner?.run()
        return Result.success()
    }
}
