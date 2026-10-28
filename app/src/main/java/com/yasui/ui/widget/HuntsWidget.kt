package com.yasui.ui.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.yasui.MainActivity
import com.yasui.R
import com.yasui.data.hunts.DealNotifier
import com.yasui.data.hunts.HuntStore
import com.yasui.domain.Hunt
import com.yasui.ui.common.formatMoney
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

// Widget de inicio: las búsquedas guardadas activas con su última oferta.
// Tocarlo abre Guardados. Solo texto (las fotos en Glance son bitmaps a mano).
class HuntsWidget : GlanceAppWidget() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun hunts(): HuntStore
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hunts = EntryPointAccessors.fromApplication(context, Deps::class.java).hunts().load()
        val rows = widgetRows(hunts)
        val now = System.currentTimeMillis()
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(DealNotifier.EXTRA_OPEN_SAVED, true)
        val noDeal = context.getString(R.string.widget_no_deal)
        provideContent {
            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(GlanceTheme.colors.widgetBackground)
                        .padding(14.dp).clickable(actionStartActivity(open)),
                ) {
                    Text(
                        context.getString(R.string.widget_title),
                        style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    )
                    Spacer(GlanceModifier.height(8.dp))
                    if (rows.isEmpty()) Text(context.getString(R.string.widget_empty), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                    else LazyColumn {
                        items(rows, itemId = { it.id.hashCode().toLong() }) { h ->
                            HuntRow(h, now, noDeal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HuntRow(h: Hunt, now: Long, noDeal: String) {
    val m = h.lastMatch
    Column(GlanceModifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(h.name, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp))
        Text(
            if (m == null) noDeal
            else formatMoney(m.total) + " · " + DateUtils.getRelativeTimeSpanString(m.foundAt, now, DateUtils.MINUTE_IN_MILLIS),
            maxLines = 1,
            style = TextStyle(color = if (m == null) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.primary, fontSize = 13.sp),
        )
    }
}

// Activas, primero las que encontraron algo (la más reciente arriba).
fun widgetRows(hunts: List<Hunt>): List<Hunt> =
    hunts.filter { !it.paused }.sortedWith(compareByDescending<Hunt> { it.lastMatch?.foundAt ?: Long.MIN_VALUE }.thenBy { it.name }).take(MAX_ROWS)

private const val MAX_ROWS = 5

class HuntsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HuntsWidget()
}
