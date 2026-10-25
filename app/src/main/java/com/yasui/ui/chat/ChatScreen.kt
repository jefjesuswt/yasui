package com.yasui.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yasui.R
import com.yasui.domain.ChatBlock
import com.yasui.domain.Listing
import com.yasui.ui.common.EmptyState
import com.yasui.ui.common.ModelPickerSheet
import com.yasui.ui.common.ModelsState
import com.yasui.ui.common.YasuiScaffold
import com.yasui.ui.common.errorText
import com.yasui.ui.common.formatMoney

// El agente: conversación, adjuntos del catálogo y bloques ricos.
@Composable
fun ChatScreen(vm: ChatViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    // Sigue al último mensaje mientras el agente escribe.
    val tail = s.messages.lastOrNull()
    LaunchedEffect(s.messages.size, (tail as? ChatMessage.Agent)?.parts?.size, (tail as? ChatMessage.Agent)?.parts?.lastOrNull()) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(s.messages.lastIndex)
    }

    YasuiScaffold(
        title = stringResource(R.string.tab_chat),
        titleContent = { ModelChip(s.model) { vm.openModels() } },
        actions = {
            if (s.messages.isNotEmpty()) IconButton(onClick = vm::newChat) {
                Icon(Icons.Filled.AddComment, stringResource(R.string.new_chat))
            }
        },
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (s.messages.isEmpty()) Welcome(vm::suggest, Modifier.align(Alignment.Center))
                else LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(s.messages, key = { it.id }) { m ->
                        when (m) {
                            is ChatMessage.User -> UserBubble(m)
                            is ChatMessage.Agent -> AgentMessage(m, vm::retry)
                        }
                    }
                }
            }
            Composer(s, vm)
        }
    }
    if (s.models != ModelsState.Closed) ModelPickerSheet(
        state = s.models,
        selectedId = (s.model as? ModelChoice.Ready)?.model?.id,
        onPick = vm::pickModel,
        onRefresh = { vm.openModels(refresh = true) },
        onDismiss = vm::closeModels,
    )
}

@Composable
private fun ModelChip(choice: ModelChoice, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                when (choice) {
                    ModelChoice.Loading -> stringResource(R.string.model_loading)
                    ModelChoice.Missing -> stringResource(R.string.model_pick)
                    is ModelChoice.Ready -> choice.model.name
                },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { Icon(Icons.Filled.SmartToy, null, Modifier.size(18.dp)) },
        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) },
    )
}

@Composable
private fun Welcome(onSuggest: (String) -> Unit, modifier: Modifier) {
    Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(
            icon = Icons.Outlined.ChatBubbleOutline,
            title = stringResource(R.string.chat_empty_title),
            body = stringResource(R.string.chat_empty_body),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            listOf(R.string.suggest_minipc, R.string.suggest_gpu, R.string.suggest_compare).forEach { id ->
                val text = stringResource(id)
                SuggestionChip(onClick = { onSuggest(text) }, label = { Text(text) })
            }
        }
    }
}

@Composable
private fun UserBubble(m: ChatMessage.User) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (m.attachments.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            items(m.attachments, key = { it.itemId }) { AttachmentCard(it) }
        }
        Surface(
            color = cs.primaryContainer, contentColor = cs.onPrimaryContainer,
            shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) { Text(m.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
    }
}

@Composable
private fun AttachmentCard(l: Listing) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.widthIn(max = 220.dp)) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(l.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small))
            Column(Modifier.padding(start = 8.dp)) {
                Text(l.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatMoney(l.total ?: l.price), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AgentMessage(m: ChatMessage.Agent, onRetry: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groupParts(m.parts).forEach { g ->
            when (g) {
                is PartGroup.Activities -> ActivityPanel(g.items)
                is PartGroup.Single -> when (val p = g.part) {
                    is AgentPart.Text -> Text(simpleMarkdown(p.text.trim()), style = MaterialTheme.typography.bodyLarge)
                    is AgentPart.Block -> when (val b = p.block) {
                        is ChatBlock.Products -> ProductsBlock(b)
                        is ChatBlock.Comparison -> ComparisonBlock(b)
                    }
                    is AgentPart.Activity -> ActivityPanel(listOf(p))
                }
            }
        }
        if (m.running && m.parts.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.agent_thinking), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
        }
        m.error?.let { e ->
            Surface(color = cs.errorContainer, contentColor = cs.onErrorContainer, shape = MaterialTheme.shapes.medium) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(errorText(e), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
            }
        }
    }
}

@Composable
private fun Composer(s: ChatUiState, vm: ChatViewModel) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (s.attachments.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                items(s.attachments, key = { it.itemId }) { l ->
                    InputChip(
                        selected = false,
                        onClick = {},
                        label = { Text(l.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                        avatar = { AsyncImage(l.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape)) },
                        trailingIcon = {
                            IconButton(onClick = { vm.removeAttachment(l.itemId) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Filled.Close, stringResource(R.string.remove_attachment), Modifier.size(16.dp))
                            }
                        },
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    state = vm.input,
                    placeholder = {
                        Text(stringResource(if (s.attachments.isEmpty()) R.string.chat_hint else R.string.chat_hint_attached))
                    },
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                )
                if (s.running) FilledIconButton(onClick = vm::stop, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)) {
                    Icon(Icons.Filled.Stop, stringResource(R.string.stop))
                } else FilledIconButton(
                    onClick = { vm.send() },
                    enabled = vm.input.text.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                ) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.send)) }
            }
        }
    }
}
