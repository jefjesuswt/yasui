package com.yasui.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yasui.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

// Mientras el agente responde, un foreground service (dataSync) evita que
// Android congele el proceso al minimizar y corte la conexión a mitad de turno.
// El trabajo sigue en el ViewModel; el servicio solo mantiene vivo el proceso.
@Singleton
class AgentKeepAlive @Inject constructor(@param:ApplicationContext private val ctx: Context) {
    private var holds = 0

    // Se llama desde la UI (al enviar), con la app en primer plano.
    @Synchronized fun hold() {
        if (holds++ > 0) return
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, AgentService::class.java))
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: el turno sigue, solo sin escudo.
            Log.w(TAG, "no se pudo iniciar el servicio: ${e.message}")
        }
    }

    @Synchronized fun release() {
        if (holds == 0 || --holds > 0) return
        ctx.stopService(Intent(ctx, AgentService::class.java))
    }

    private companion object {
        const val TAG = "YasuiKeepAlive"
    }
}

class AgentService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.agent_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.agent_working))
            .setContentIntent(packageManager.getLaunchIntentForPackage(packageName)?.let {
                PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
            })
            .setOngoing(true)
            .setSilent(true)
            // Android 12+ la retrasa 10 s por si el servicio es corto; aquí se ve al enviar.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        // Si el sistema mata el proceso, el turno ya se perdió: no revivir el servicio.
        return START_NOT_STICKY
    }

    private companion object {
        const val CHANNEL = "agent"
        const val NOTIFICATION_ID = 1
    }
}
