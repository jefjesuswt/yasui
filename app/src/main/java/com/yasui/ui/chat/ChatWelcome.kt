package com.yasui.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yasui.R
import com.yasui.domain.ChatSummary
import com.yasui.ui.common.icon
import kotlinx.coroutines.delay

private data class Suggestion(val icon: ImageVector, val title: Int, val hint: Int)

private val SUGGESTIONS = listOf(
    Suggestion(Icons.Outlined.Computer, R.string.suggest_minipc, R.string.suggest_minipc_hint),
    Suggestion(Icons.Outlined.Memory, R.string.suggest_gpu, R.string.suggest_gpu_hint),
    Suggestion(Icons.AutoMirrored.Outlined.CompareArrows, R.string.suggest_compare, R.string.suggest_compare_hint),
    Suggestion(Icons.Outlined.Monitor, R.string.suggest_monitor, R.string.suggest_monitor_hint),
)

private val GREETINGS = listOf(R.string.greeting_1, R.string.greeting_2, R.string.greeting_3)

// Una tarjeta: retomar un chat del historial o una sugerencia fija.
private data class Topic(val icon: ImageVector, val title: String, val hint: String, val onClick: () -> Unit)

// Chat vacío, como la bienvenida de Gema (gInm): orbe, saludo con brillo y
// cuatro temas. "Para ti" = los chats recientes; el resto, sugerencias fijas.
// Mientras se lee el historial, cuatro tarjetas vacías que laten.
@Composable
internal fun Welcome(recent: List<ChatSummary>?, onSuggest: (String) -> Unit, onOpenChat: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val greeting = stringResource(remember { GREETINGS.random() })
    val resume = stringResource(R.string.welcome_resume)
    val fixed = SUGGESTIONS.map { sg ->
        val text = stringResource(sg.title)
        Topic(sg.icon, text, stringResource(sg.hint)) { onSuggest(text) }
    }
    val topics = recent?.let { chats ->
        (chats.map { c -> Topic(c.topic.icon, c.title, resume) { onOpenChat(c.id) } } + fixed).take(SUGGESTIONS.size)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CHAT_GUTTER, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Orb()
        ShimmerText(greeting, Modifier.padding(top = 16.dp))
        Text(
            stringResource(R.string.chat_empty_body), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp).widthIn(max = 420.dp),
        )
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
            Text(
                stringResource(if (recent.isNullOrEmpty()) R.string.welcome_to_start else R.string.welcome_for_you).uppercase(),
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            (0 until SUGGESTIONS.size).chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        val t = topics?.getOrNull(k)
                        if (t == null) PlaceholderTile(Modifier.weight(1f)) else TopicTile(t, k, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// El logo sobre un halo en `primary` que gira despacio; el logo flota.
@Composable
private fun Orb() {
    val cs = MaterialTheme.colorScheme
    val t = rememberInfiniteTransition("orb")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), "spin")
    val lift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), "float")
    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { rotationZ = angle }
                .blur(5.dp, BlurredEdgeTreatment.Unbounded)
                .background(
                    Brush.sweepGradient(
                        0f to Color.Transparent, 0.15f to Color.Transparent,
                        0.40f to cs.primary.copy(alpha = 0.7f), 0.65f to Color.Transparent,
                        0.85f to cs.primary.copy(alpha = 0.45f), 1f to Color.Transparent,
                    ),
                    CircleShape,
                )
        )
        Box(Modifier.fillMaxSize().padding(8.dp).background(cs.surface, CircleShape))
        Icon(
            painterResource(R.drawable.ic_launcher_monochrome), contentDescription = null, tint = cs.primary,
            modifier = Modifier.size(64.dp).graphicsLayer {
                translationY = -3.dp.toPx() * lift
                scaleX = 1f + 0.06f * lift
                scaleY = 1f + 0.06f * lift
            },
        )
    }
}

// Saludo con un brillo que lo recorre una vez.
@Composable
private fun ShimmerText(text: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) { sweep.animateTo(1f, tween(2200, easing = LinearEasing)) }
    var width by remember { mutableFloatStateOf(0f) }
    val x = width * (1.25f - 2.5f * sweep.value)
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall.copy(
            brush = Brush.linearGradient(
                0.35f to cs.primary, 0.5f to cs.primary.copy(alpha = 0.45f), 0.65f to cs.primary,
                start = Offset(x, 0f), end = Offset(x + width, 0f),
            ),
        ),
        textAlign = TextAlign.Center,
        onTextLayout = { width = it.size.width.toFloat() },
        modifier = modifier,
    )
}

// Entran una tras otra (70 ms entre cada una).
@Composable
private fun TopicTile(t: Topic, k: Int, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(k * 70L)
        appear.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
    }
    OutlinedCard(
        onClick = t.onClick,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.heightIn(min = 64.dp).graphicsLayer {
            alpha = appear.value
            translationY = (1f - appear.value) * -4.dp.toPx()
        },
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.size(34.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(t.icon, null, Modifier.size(18.dp)) }
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.hint, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PlaceholderTile(modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val pulse by rememberInfiniteTransition("placeholder")
        .animateFloat(0.4f, 1f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), "pulse")
    Surface(
        color = cs.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.heightIn(min = 64.dp).graphicsLayer { alpha = pulse },
    ) { Spacer(Modifier.fillMaxWidth()) }
}
