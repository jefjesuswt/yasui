package com.yasui.data.hunts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yasui.MainActivity
import com.yasui.R
import kotlinx.coroutines.flow.first
import com.yasui.domain.ApiResult
import com.yasui.data.telegram.TelegramClient
import com.yasui.data.secrets.SecretStore
import android.util.Log
import com.yasui.domain.Hunt
import com.yasui.domain.HuntMatch
import com.yasui.ui.common.formatMoney
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

// El aviso de una oferta (teléfono y Telegram); los tests usan uno falso.
fun interface DealAlerts {
    suspend fun notify(h: Hunt, m: HuntMatch)
}

// Teléfono si la búsqueda avisa; Telegram si además está vinculado. El
// mensaje de Telegram no lleva datos del anuncio (licencia de eBay, ADR 0005).
@Singleton
class DealAlerter @Inject constructor(
    @param:ApplicationContext private val ctx: Context,
    private val phone: DealNotifier,
    private val telegram: TelegramClient,
    private val secrets: SecretStore,
) : DealAlerts {
    override suspend fun notify(h: Hunt, m: HuntMatch) {
        if (h.notify) phone.notify(h, m)
        val s = secrets.secrets.first()
        if (h.telegram && s.hasTelegram) {
            val r = telegram.send(s.telegramToken, s.telegramChatId!!, ctx.getString(R.string.telegram_deal, h.name))
            if (r is ApiResult.Err) Log.w("YasuiTelegram", "aviso no enviado: ${r.error}")
        }
    }
}

// Aviso de oferta: canal "Ofertas" de importancia alta; en horas de silencio
// (23:00-08:00) sale sin sonido. Al tocarlo abre Guardados.
@Singleton
class DealNotifier @Inject constructor(@param:ApplicationContext private val ctx: Context) {

    fun notify(h: Hunt, m: HuntMatch) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, ctx.getString(R.string.deals_channel), NotificationManager.IMPORTANCE_HIGH)
        )
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_SAVED, true)
        val detail = listOfNotNull(formatMoney(m.total), m.condition, m.score?.let { "Jev " + String.format(Locale.US, "%.1f", it) }).joinToString(" · ")
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(ctx.getString(R.string.deal_found_title, h.name))
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.title + "\n" + detail))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setSilent(h.quiet && quietNow())
            .setContentIntent(PendingIntent.getActivity(ctx, h.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        NotificationManagerCompat.from(ctx).notify(h.id.hashCode(), n)
    }

    private fun quietNow(): Boolean {
        val t = LocalTime.now()
        return t >= QUIET_FROM || t < QUIET_TO
    }

    companion object {
        const val EXTRA_OPEN_SAVED = "com.yasui.OPEN_SAVED"
        private const val CHANNEL = "deals"
        private val QUIET_FROM: LocalTime = LocalTime.of(23, 0)
        private val QUIET_TO: LocalTime = LocalTime.of(8, 0)
    }
}
