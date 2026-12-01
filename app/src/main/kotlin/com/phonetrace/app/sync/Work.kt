package com.phonetrace.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.phonetrace.app.PhoneTraceApp
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as PhoneTraceApp).container
        return runCatching { c.syncEngine.sync() }.fold({ Result.success() }, { Result.retry() })
    }
}

/**
 * WorkManager kesin zamanlama garanti etmez; bu yüzden periyodik iş yalnızca geçmişi
 * içe aktarmak içindir. Sistem geçmişi gecikmeli sorgulansa da olay zamanları korunur.
 */
class WorkScheduler(private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)

    fun setPeriodic(enabled: Boolean) {
        if (enabled) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        } else {
            wm.cancelUniqueWork(PERIODIC)
        }
    }

    fun syncSoon() {
        wm.enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SyncWorker>().build())
    }

    companion object {
        const val PERIODIC = "phonetrace-periodic-sync"
        const val ONE_SHOT = "phonetrace-sync-now"
    }
}
