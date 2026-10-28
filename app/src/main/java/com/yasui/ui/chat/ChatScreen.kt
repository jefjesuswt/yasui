package com.yasui.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import java.util.Locale
import androidx.compose.material.icons.filled.Mic
import android.speech.RecognizerIntent
import android.content.Intent
import android.content.ActivityNotFoundException
import kotlinx.coroutines.launch
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import java.io.File
import android.os.Build
import android.Manifest
import androidx.compose.foundation.BorderStroke
import com.yasui.domain.ApiError
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.ChatBlock
import com.yasui.domain.Listing
import com.yasui.domain.AgentPart
import com.yasui.domain.AgentPhase
import com.yasui.domain.ChatMessage
import com.yasui.ui.common.ModelPickerSheet
import com.yasui.ui.common.ModelsState
import com.yasui.ui.common.ShippingLine
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.errorText
import com.yasui.ui.common.formatMoney
import com.yasui.ui.common.formatMoneyShort
import kotlinx.coroutines.delay

// Margen lateral de la conversación (los carruseles lo atraviesan).
internal val CHAT_GUTTER = 20.dp

// El agente: conversación, adjuntos del catálogo y bloques ricos.
@Composable
fun ChatScreen(
    onOpenSearch: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenBuild: (String) -> Unit,
    fresh: Boolean = false,
    onFresh: () -> Unit = {},
    vm: ChatViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    // El widget "Pregúntale a Yasui": chat nuevo con el teclado abierto.
    val focus = remember { FocusRequester() }
    LaunchedEffect(fresh) {
        if (fresh) { vm.newChat(); onFresh(); focus.requestFocus() }
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var attachSheet by rememberSaveable { mutableStateOf(false) }
    // Seguir el fondo: en el fondo, todo lo que crezca (texto, pasos, "pensando")
    // te mantiene abajo. Si arrastras hacia arriba deja de seguir hasta que
    // vuelvas al fondo o toques el botón.
    var follow by remember { mutableStateOf(true) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(list) {
        snapshotFlow { dragged to list.canScrollForward }.collect { (drag, more) ->
            if (!more) follow = true else if (drag) follow = false
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { follow && !dragged && list.canScrollForward }.collect { behind ->
            // Hasta el final aunque siga creciendo mientras baja. Un paso por
            // frame: sin frames (app minimizada) la lista no se mide y sin la
            // espera el bucle giraba en el hilo principal hasta dar ANR.
            if (behind) while (follow && !dragged && list.canScrollForward) {
                if (!list.stepToEnd()) break
                withFrameNanos { }
            }
        }
    }
    // Lo que manda el usuario siempre se ve.
    LaunchedEffect(s.messages.size) { if (s.messages.lastOrNull() is ChatMessage.Agent) follow = true }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(s.running, s.askNotifications) {
        if (s.running && s.askNotifications && Build.VERSION.SDK_INT >= 33) {
            vm.notificationsAsked()
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    YasuiScaffold(
        title = s.title ?: (s.messages.firstOrNull() as? ChatMessage.User)?.text ?: stringResource(R.string.new_chat),
        navigationIcon = {
            IconButton(onClick = onOpenHistory) { Icon(Icons.Filled.Menu, stringResource(R.string.history_title)) }
        },
        actions = {
            if (s.messages.isNotEmpty()) IconButton(onClick = vm::newChat) {
                Icon(Icons.Filled.AddComment, stringResource(R.string.new_chat))
            }
        },
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            FreshnessBanner(s.freshness, onRetry = vm::refreshPrices, onShown = vm::freshnessShown)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (s.messages.isEmpty()) Welcome(s.recentChats, onSuggest = vm::suggest, onOpenChat = vm::openChat)
                else LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(horizontal = CHAT_GUTTER, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(s.messages, key = { it.id }) { m ->
                        when (m) {
                            is ChatMessage.User -> UserMessage(m, vm::photoFile)
                            is ChatMessage.Agent -> AgentMessage(
                                m,
                                last = m === s.messages.last(),
                                onRetry = vm::retry,
                                onFollowUp = vm::suggest,
                                onOpenResults = { vm.openResults(it); onOpenResults() },
                                onPick = { itemId -> vm.togglePick(m.id, itemId) },
                                onOpenBuild = onOpenBuild,
                            )
                        }
                    }
                }
                JumpToLatest(
                    visible = !follow && s.messages.isNotEmpty(),
                    running = s.running,
                    onClick = {
                        scope.launch {
                            list.animateScrollToItem(s.messages.lastIndex)
                            follow = true
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 8.dp),
                )
            }
            Composer(s, vm, focus, onAttach = { attachSheet = true })
        }
    }
    if (s.models != ModelsState.Closed) ModelPickerSheet(
        state = s.models,
        selectedId = (s.model as? ModelChoice.Ready)?.model?.id,
        onPick = vm::pickModel,
        onRefresh = { vm.openModels(refresh = true) },
        onDismiss = vm::closeModels,
    )
    // Fotos sin permisos: el selector y la cámara del sistema.
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::addPhoto) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) vm.addCameraPhoto() }
    val photosFull = s.photos.size >= MAX_PHOTOS
    if (attachSheet) AttachSheet(
        recent = s.recent,
        attached = s.attachments.map { it.itemId }.toSet(),
        onApply = { vm.applyRecent(it); attachSheet = false },
        onSearch = { attachSheet = false; onOpenSearch() },
        onCamera = if (photosFull) null else { { attachSheet = false; camera.launch(vm.cameraUri()) } },
        onGallery = if (photosFull) null else { { attachSheet = false; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        onDismiss = { attachSheet = false },
    )
}

// Mensaje del usuario: adjuntos como miniaturas con precio y burbuja neutra.
@Composable
private fun UserMessage(m: ChatMessage.User, photo: (String) -> File) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (m.photos.isNotEmpty()) LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth(),
        ) { items(m.photos, key = { it }) { PhotoThumb(photo(it), 96.dp) } }
        if (m.attachments.isNotEmpty()) LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth(),
        ) { items(m.attachments, key = { it.itemId }) { Thumb(it, 64.dp) } }
        Surface(
            color = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
            modifier = Modifier.widthIn(max = 300.dp),
        ) { Text(m.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) }
    }
}

// Foto del anuncio con su total encima.
@Composable
private fun Thumb(l: Listing, size: Dp) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(MaterialTheme.shapes.medium)) {
        AsyncImage(l.imageUrl, l.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Surface(
            color = cs.surface.copy(alpha = 0.8f), shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp),
        ) {
            Text(
                formatMoneyShort(l.total ?: l.price), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun PhotoThumb(file: File, size: Dp) {
    AsyncImage(
        file, stringResource(R.string.photo_attached), contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

// Respuesta del agente: sin burbuja, a todo el ancho.
@Composable
private fun AgentMessage(
    m: ChatMessage.Agent,
    last: Boolean,
    onRetry: () -> Unit,
    onFollowUp: (String) -> Unit,
    onOpenResults: (ChatBlock.Results) -> Unit,
    onPick: (String) -> Unit,
    onOpenBuild: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        groupParts(m.parts).forEach { g ->
            when (g) {
                is PartGroup.Steps -> StepsLine(g.items)
                is PartGroup.Single -> when (val p = g.part) {
                    is AgentPart.Text -> Text(simpleMarkdown(p.text.trim()), style = body.copy(lineHeight = body.fontSize * 1.5f))
                    is AgentPart.Block -> when (val b = p.block) {
                        is ChatBlock.Products -> PicksBlock(b, onPick)
                        is ChatBlock.Comparison -> ComparisonBlock(b)
                        is ChatBlock.Table -> TableBlock(b)
                        is ChatBlock.Chart -> ChartBlock(b)
                        is ChatBlock.Sources -> SourcesBlock(b)
                        is ChatBlock.Results -> ResultsEntry(b, onOpen = { onOpenResults(b) })
                        is ChatBlock.BuildCard -> BuildBlock(b, onOpenBuild)
                    }
                    is AgentPart.Activity, is AgentPart.Thinking -> StepsLine(listOf(p))
                }
            }
        }
        // Esperando al modelo (inicio o entre pasos): nada llega aún, pero se ve que piensa.
        if (m.running && m.phase == AgentPhase.WAITING) ThinkingIndicator()
        m.error?.let { e -> AgentError(e, onRetry) }
        if (last && !m.running && m.followUps.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            m.followUps.forEach { q -> SuggestionChip(onClick = { onFollowUp(q) }, label = { Text(q) }) }
        }
    }
}

// Un paso hacia el final del último mensaje con la distancia exacta que
// falta. Un delta gigante (scrollBy(Float.MAX_VALUE / 4)) descuadraba la lista
// cuando el mensaje cambiaba de alto al medir, y saltaba al primer mensaje.
// false = ya está al final.
private suspend fun LazyListState.stepToEnd(): Boolean {
    val info = layoutInfo
    val lastIndex = info.totalItemsCount - 1
    if (lastIndex < 0) return false
    val last = info.visibleItemsInfo.lastOrNull()
    if (last == null || last.index != lastIndex) {
        scrollToItem(lastIndex)
        return true
    }
    val gap = last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)
    return gap > 0 && scrollBy(gap.toFloat()) > 0f
}

// Volver a lo último: aparece al dejar de seguir el fondo; el anillo gira
// mientras el agente sigue escribiendo.
@Composable
private fun JumpToLatest(visible: Boolean, running: Boolean, onClick: () -> Unit, modifier: Modifier) {
    AnimatedVisibility(visible, modifier, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
        Box(contentAlignment = Alignment.Center) {
            SmallFloatingActionButton(
                onClick = onClick,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) { Icon(Icons.Filled.ArrowDownward, stringResource(R.string.jump_latest), Modifier.size(20.dp)) }
            if (running) CircularProgressIndicator(Modifier.size(46.dp), strokeWidth = 2.dp)
        }
    }
}

// Fallo del turno: tarjeta como los demás bloques, con reintentar a mano.
@Composable
private fun AgentError(e: ApiError, onRetry: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(cs.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (e is ApiError.Network) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline,
                        contentDescription = null, tint = cs.onErrorContainer,
                    )
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        stringResource(if (e is ApiError.Network) R.string.agent_cut_title else R.string.agent_failed_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(errorText(e), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            }
            FilledTonalButton(onClick = onRetry, modifier = Modifier.align(Alignment.End).padding(top = 12.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.retry))
            }
        }
    }
}

// Barra de escritura: pastilla con adjuntos y texto arriba; +, modelo y enviar abajo.
@Composable
private fun Composer(s: ChatUiState, vm: ChatViewModel, focus: FocusRequester, onAttach: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    Surface(
        color = cs.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            if (s.attachments.isNotEmpty() || s.photos.isNotEmpty()) LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            ) {
                items(s.photos, key = { it }) { p ->
                    Box {
                        PhotoThumb(vm.photoFile(p), 56.dp)
                        FilledTonalIconButton(
                            onClick = { vm.removePhoto(p) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp),
                        ) { Icon(Icons.Filled.Close, stringResource(R.string.remove_attachment), Modifier.size(14.dp)) }
                    }
                }
                items(s.attachments, key = { it.itemId }) { l ->
                    Box {
                        Thumb(l, 56.dp)
                        FilledTonalIconButton(
                            onClick = { vm.removeAttachment(l.itemId) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp),
                        ) { Icon(Icons.Filled.Close, stringResource(R.string.remove_attachment), Modifier.size(14.dp)) }
                    }
                }
            }
            TextField(
                state = vm.input,
                placeholder = {
                    Text(stringResource(if (s.attachments.isEmpty() && s.photos.isEmpty()) R.string.chat_hint else R.string.chat_hint_attached))
                },
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onAttach) { Icon(Icons.Filled.Add, stringResource(R.string.attach)) }
                ModelChip(s.model, onClick = { vm.openModels() }, modifier = Modifier.padding(start = 6.dp).widthIn(max = 220.dp))
                Spacer(Modifier.weight(1f))
                if (s.running) FilledIconButton(onClick = vm::stop, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(Icons.Filled.Stop, stringResource(R.string.stop))
                } else if (vm.input.text.isBlank()) VoiceButton(
                    onText = { vm.input.setTextAndPlaceCursorAtEnd(it) },
                    modifier = Modifier.padding(start = 8.dp),
                ) else FilledIconButton(
                    onClick = { keyboard?.hide(); vm.send() },
                    enabled = vm.input.text.isNotBlank(),
                    colors = IconButtonDefaults.filledIconButtonColors(disabledContainerColor = cs.surfaceContainerHighest),
                    modifier = Modifier.padding(start = 8.dp),
                ) { Icon(Icons.Filled.ArrowUpward, stringResource(R.string.send)) }
            }
        }
    }
}

// Dictado con el reconocedor del sistema: sin permiso de micrófono (lo pide
// la propia ventana de dictado), en el idioma de la app. El texto queda en el
// campo para revisarlo antes de enviar.
@Composable
private fun VoiceButton(onText: (String) -> Unit, modifier: Modifier = Modifier) {
    var unavailable by remember { mutableStateOf(false) }
    val prompt = stringResource(R.string.voice_prompt)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    FilledIconButton(
        onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            try {
                launcher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                unavailable = true
            }
        },
        enabled = !unavailable,
        modifier = modifier,
    ) { Icon(Icons.Filled.Mic, stringResource(if (unavailable) R.string.voice_unavailable else R.string.voice_dictate)) }
}

@Composable
private fun ModelChip(choice: ModelChoice, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, color = cs.surfaceContainerHighest, shape = CircleShape, modifier = modifier) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp), tint = cs.primary)
            Text(
                when (choice) {
                    ModelChoice.Loading -> stringResource(R.string.model_loading)
                    ModelChoice.Missing -> stringResource(R.string.model_pick)
                    is ModelChoice.Ready -> choice.model.name
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false),
            )
            Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
        }
    }
}

// Hoja de adjuntar: cámara y fotos (null = ya hay MAX_PHOTOS), ir a Buscar y los vistos hace poco.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttachSheet(
    recent: List<Listing>,
    attached: Set<String>,
    onApply: (Set<String>) -> Unit,
    onSearch: () -> Unit,
    onCamera: (() -> Unit)?,
    onGallery: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var selected by remember { mutableStateOf(recent.map { it.itemId }.filter { it in attached }.toSet()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                stringResource(R.string.attach_title), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
            )
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AttachOption(Icons.Outlined.PhotoCamera, stringResource(R.string.attach_camera), null, onCamera)
                AttachOption(Icons.Outlined.PhotoLibrary, stringResource(R.string.attach_photos), null, onGallery)
                AttachOption(Icons.Outlined.Search, stringResource(R.string.attach_search), null, onSearch)
            }
            if (recent.isNotEmpty()) {
                Text(
                    stringResource(R.string.attach_recent), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                )
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    recent.forEach { l ->
                        val on = l.itemId in selected
                        val toggle = { selected = if (on) selected - l.itemId else selected + l.itemId }
                        Surface(onClick = toggle, shape = MaterialTheme.shapes.medium, color = Color.Transparent) {
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    l.imageUrl, null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.medium),
                                )
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(l.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.labelMedium)
                                        Text(" · ", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                        ShippingLine(l)
                                    }
                                }
                                Checkbox(checked = on, onCheckedChange = { toggle() })
                            }
                        }
                    }
                }
                Button(onClick = { onApply(selected) }, enabled = selected.isNotEmpty() || attached.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
                    Text(
                        when {
                            selected.isNotEmpty() -> pluralStringResource(R.plurals.attach_n, selected.size, selected.size)
                            attached.isNotEmpty() -> stringResource(R.string.attach_none)
                            else -> stringResource(R.string.attach)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.AttachOption(icon: ImageVector, label: String, note: String?, onClick: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.weight(1f).fillMaxHeight(),
    ) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, null, tint = if (onClick != null) cs.primary else cs.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
        }
    }
}

// Chat reabierto con precios de más de 6 h (licencia de eBay): se actualizan
// solos; si eBay no responde, se dice su antigüedad.
@Composable
private fun FreshnessBanner(f: Freshness, onRetry: () -> Unit, onShown: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (f is Freshness.Updated) LaunchedEffect(f) {
        delay(UPDATED_BANNER_MS)
        onShown()
    }
    AnimatedVisibility(visible = f != Freshness.Fresh) {
        Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                when (f) {
                    is Freshness.Refreshing -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = cs.onTertiaryContainer)
                    else -> Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                }
                Text(
                    when (f) {
                        is Freshness.Refreshing -> pluralStringResource(R.plurals.prices_refreshing, f.hours.toInt(), f.hours.toInt())
                        is Freshness.Stale -> pluralStringResource(R.plurals.prices_stale, f.hours.toInt(), f.hours.toInt())
                        is Freshness.Updated ->
                            if (f.removed == 0) stringResource(R.string.prices_updated)
                            else pluralStringResource(R.plurals.prices_updated_removed, f.removed, f.removed)
                        Freshness.Fresh -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
                if (f is Freshness.Stale) TextButton(onClick = onRetry) { Text(stringResource(R.string.prices_refresh)) }
            }
        }
    }
}

private const val UPDATED_BANNER_MS = 4_000L
