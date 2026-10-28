package com.yasui.ui.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.yasui.MainActivity
import com.yasui.R
import com.yasui.ui.WidgetOpen

const val EXTRA_WIDGET = "com.yasui.WIDGET"
const val EXTRA_ITEM = "com.yasui.ITEM"

// Abre la app con lo que pidió el widget (MainActivity lo lee).
fun widgetIntent(context: Context, what: WidgetOpen, id: String? = null): Intent =
    Intent(context, MainActivity::class.java)
        // Acción propia por botón: dos PendingIntent que solo difieren en extras serían el mismo.
        .setAction("com.yasui.widget.$what")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(EXTRA_WIDGET, what.name)
        .putExtra(EXTRA_ITEM, id)

// Barra "Pregúntale a Yasui": chat nuevo, o buscar por foto en el catálogo.
// Ancha (3-4 celdas) con texto y los dos botones; en 2x1 solo logo y cámara.
class AskWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(NARROW, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val chat = widgetIntent(context, WidgetOpen.CHAT)
        val camera = widgetIntent(context, WidgetOpen.CAMERA)
        val gallery = widgetIntent(context, WidgetOpen.GALLERY)
        val hint = context.getString(R.string.widget_ask_hint)
        val takePhoto = context.getString(R.string.photo_take)
        val pickPhoto = context.getString(R.string.photo_pick)
        provideContent {
            GlanceTheme {
                val wide = LocalSize.current.width >= WIDE.width
                Row(
                    GlanceModifier.fillMaxSize().cornerRadius(28.dp).background(GlanceTheme.colors.widgetBackground).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(22.dp).clickable(actionStartActivity(chat)).padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(ImageProvider(R.drawable.ic_yasui), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
                        if (wide) {
                            Spacer(GlanceModifier.width(12.dp))
                            Text(hint, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 15.sp))
                        }
                    }
                    IconTap(R.drawable.ic_widget_camera, takePhoto, camera)
                    if (wide) IconTap(R.drawable.ic_widget_gallery, pickPhoto, gallery)
                }
            }
        }
    }
}

@Composable
private fun IconTap(icon: Int, label: String, open: Intent) {
    Box(GlanceModifier.size(44.dp).cornerRadius(22.dp).clickable(actionStartActivity(open)), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), label, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant))
    }
}

private val NARROW = DpSize(110.dp, 40.dp)
private val WIDE = DpSize(200.dp, 40.dp)

class AskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AskWidget()
}
