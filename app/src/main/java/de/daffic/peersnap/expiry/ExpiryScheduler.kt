package de.daffic.peersnap.expiry

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object ExpiryScheduler {
    const val UNIQUE_NAME = "expiry-cleanup"

    /** Idempotent: mehrfaches Aufrufen erzeugt keinen zweiten Job. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ExpiryWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
