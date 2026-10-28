package com.yasui.data.hunts

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.glance.appwidget.updateAll
import com.yasui.ui.widget.HuntsWidget
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import com.yasui.ui.widget.DealWidget
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

// Cada hora, con red, corre las búsquedas que tocan. Las dependencias salen
// de Hilt por un EntryPoint (sin hilt-work ni WorkerFactory propio).
class HuntWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun runner(): HuntRunner
    }

    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).runner().runDue()
        HuntsWidget().updateAll(applicationContext)
        DealWidget().updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "hunts"

        // KEEP: si ya está programado no se reinicia el reloj.
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<HuntWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
