package com.yasui.ui.memory

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yasui.R
import com.yasui.ui.common.SectionLabel
import com.yasui.ui.common.YasuiScaffold

// Ajustes → Memoria: perfil y notas que escribe el agente, y la personalidad
// que solo edita el usuario. Un párrafo = una entrada.
@Composable
fun MemoryScreen(onBack: () -> Unit, vm: MemoryViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    MemoryContent(s, onBack, vm::onUser, vm::onNotes, vm::onSoul, vm::save, vm::clear, vm::savedShown)
}

@Composable
fun MemoryContent(
    s: MemoryUiState,
    onBack: () -> Unit,
    onUser: (String) -> Unit,
    onNotes: (String) -> Unit,
    onSoul: (String) -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
    onSavedShown: () -> Unit,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val savedText = stringResource(R.string.memory_saved)
    LaunchedEffect(s.saved) {
        if (s.saved) {
            snack.showSnackbar(savedText)
            onSavedShown()
        }
    }
    YasuiScaffold(
        title = stringResource(R.string.settings_memory),
        snack = snack,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        },
        actions = {
            IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, stringResource(R.string.memory_clear)) }
            IconButton(onClick = onSave, enabled = s.canSave) { Icon(Icons.Filled.Check, stringResource(R.string.save)) }
        },
    ) {
        if (s.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Editor(R.string.memory_user, R.string.memory_user_help, s.user, onUser) }
            item { Editor(R.string.memory_notes, R.string.memory_notes_help, s.notes, onNotes) }
            item { Editor(R.string.memory_soul, R.string.memory_soul_help, s.soul, onSoul) }
            item {
                Text(
                    stringResource(R.string.memory_next_chat),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.memory_clear)) },
        text = { Text(stringResource(R.string.memory_clear_body)) },
        confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Editor(title: Int, help: Int, f: MemoryField, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    SectionLabel(stringResource(title))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        OutlinedTextField(
            value = f.text,
            onValueChange = onChange,
            minLines = 4,
            isError = f.over,
            supportingText = {
                Text(
                    if (f.over) stringResource(R.string.memory_over) + " · " + stringResource(R.string.memory_usage, f.used, f.limit)
                    else stringResource(R.string.memory_usage, f.used, f.limit)
                )
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        LinearProgressIndicator(
            progress = { (f.used.toFloat() / f.limit).coerceIn(0f, 1f) },
            color = if (f.over) cs.error else cs.primary,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        )
    }
}
