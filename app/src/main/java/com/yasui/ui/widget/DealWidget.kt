package com.yasui.ui.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.yasui.MainActivity
import com.yasui.R
import com.yasui.data.hunts.DealNotifier
import com.yasui.domain.Hunt
import com.yasui.domain.HuntMatch
import com.yasui.ui.WidgetOpen
import com.yasui.ui.builds.scoreText
import com.yasui.ui.common.formatMoney
import dagger.hilt.android.EntryPointAccessors

// La oferta más reciente de las búsquedas guardadas, con foto. 2x2: foto
// grande; 2x1: miniatura al lado. Tocarla abre el detalle del anuncio.
class DealWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, SQUARE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hunts = EntryPointAccessors.fromApplication(context, HuntsWidget.Deps::class.java).hunts().load()
        val deal = featuredDeal(hunts)
        val photo = deal?.imageUrl?.let { photoOf(context, it) }
        val open = if (deal != null) widgetIntent(context, WidgetOpen.LISTING, deal.itemId)
        else Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(DealNotifier.EXTRA_OPEN_SAVED, true)
        val lines = deal?.let {
            val age = DateUtils.getRelativeTimeSpanString(it.foundAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            listOfNotNull(it.score?.let { s -> context.getString(R.string.widget_score, scoreText(s)) }, age).joinToString(" · ")
        }
        val empty = context.getString(R.string.widget_deal_empty)
        provideContent {
            GlanceTheme {
                Box(
                    GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(GlanceTheme.colors.widgetBackground)
                        .padding(10.dp).clickable(actionStartActivity(open)),
                ) {
                    when {
                        deal == null -> Text(empty, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                        LocalSize.current.height >= SQUARE.height -> Square(deal, photo, lines.orEmpty())
                        else -> Small(deal, photo)
                    }
                }
            }
        }
    }
}

@Composable
private fun Square(m: HuntMatch, photo: Bitmap?, lines: String) {
    Column(GlanceModifier.fillMaxSize()) {
        Photo(photo, m.title, GlanceModifier.fillMaxWidth().defaultWeight())
        Spacer(GlanceModifier.height(8.dp))
        Text(formatMoney(m.total), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 17.sp))
        Text(m.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp))
        Text(lines, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
    }
}

@Composable
private fun Small(m: HuntMatch, photo: Bitmap?) {
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Photo(photo, m.title, GlanceModifier.size(44.dp))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(formatMoney(m.total), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontWeight = FontWeight.Bold, fontSize = 15.sp))
            Text(m.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp))
        }
    }
}

// Sin foto (no hay o no bajó): el hueco con el color de superficie.
@Composable
private fun Photo(photo: Bitmap?, title: String, modifier: GlanceModifier) {
    val m = modifier.cornerRadius(16.dp).background(GlanceTheme.colors.surfaceVariant)
    if (photo == null) Box(m) {} else Image(ImageProvider(photo), title, m, contentScale = ContentScale.Crop)
}

// Coil la baja (y la cachea como en el resto de la app); null si falla.
private suspend fun photoOf(context: Context, url: String): Bitmap? {
    val r = SingletonImageLoader.get(context).execute(
        ImageRequest.Builder(context).data(url).size(PHOTO_PX).allowHardware(false).build()
    )
    return (r as? SuccessResult)?.image?.toBitmap()
}

// La misma que encabeza el widget de búsquedas: activa y la más reciente.
fun featuredDeal(hunts: List<Hunt>): HuntMatch? = widgetRows(hunts).firstNotNullOfOrNull { it.lastMatch }

private const val PHOTO_PX = 360
private val SMALL = DpSize(110.dp, 40.dp)
private val SQUARE = DpSize(110.dp, 110.dp)

class DealWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DealWidget()
}
