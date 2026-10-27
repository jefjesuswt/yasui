package com.yasui.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.yasui.R
import com.yasui.ui.common.errorText
import com.yasui.domain.ApiError
import com.yasui.data.opencode.OpenCodePlan

@Composable
fun EbaySection(
    form: EbayForm,
    onClientId: (String) -> Unit,
    onSecret: (String) -> Unit,
    onForgetSecret: () -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
) {
    FormColumn(help = stringResource(R.string.ebay_help)) {
        PlainField(form.clientId, onClientId, stringResource(R.string.ebay_client_id))
        SecretField(form.newSecret, onSecret, stringResource(R.string.ebay_client_secret), form.secretHint, form.secretStored, onForgetSecret)
        CheckLine(form.check, okText = stringResource(R.string.check_ok_ebay))
        FormButtons(
            canTest = form.complete && form.check != Check.Running,
            canSave = form.dirty,
            onTest = onTest,
            onSave = onSave,
        )
    }
}

@Composable
fun OpenCodeSection(
    form: OpenCodeForm,
    onKey: (String) -> Unit,
    onForgetKey: () -> Unit,
    onPlan: (OpenCodePlan) -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
) {
    FormColumn(help = stringResource(R.string.opencode_help)) {
        SecretField(form.newKey, onKey, stringResource(R.string.opencode_key), form.keyHint, form.keyStored, onForgetKey)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            OpenCodePlan.entries.forEachIndexed { i, plan ->
                SegmentedButton(
                    selected = form.plan == plan,
                    onClick = { onPlan(plan) },
                    shape = SegmentedButtonDefaults.itemShape(i, OpenCodePlan.entries.size),
                    label = { Text(stringResource(plan.label)) },
                )
            }
        }
        if (form.plan == OpenCodePlan.GO) Text(
            stringResource(R.string.opencode_go_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CheckLine(form.chatCheck, okText = stringResource(R.string.check_ok_chat))
        CheckLine(form.jevCheck, okText = stringResource(R.string.check_ok_jev), failPrefix = stringResource(R.string.check_jev_prefix))
        FormButtons(
            canTest = form.hasKey && !form.testing,
            canSave = form.dirty,
            onTest = onTest,
            onSave = onSave,
        )
    }
}

@Composable
fun TavilySection(form: TavilyForm, onKey: (String) -> Unit, onForgetKey: () -> Unit, onTest: () -> Unit, onSave: () -> Unit) {
    FormColumn(help = stringResource(R.string.tavily_help)) {
        SecretField(form.newKey, onKey, stringResource(R.string.tavily_key), form.keyHint, form.keyStored, onForgetKey)
        CheckLine(form.check, okText = stringResource(R.string.check_ok_tavily))
        FormButtons(
            canTest = form.hasKey && form.check != Check.Running,
            canSave = form.dirty,
            onTest = onTest,
            onSave = onSave,
        )
    }
}

// Telegram: guardar el token (lo prueba con getMe), mandar /start al bot,
// vincular y enviar una prueba. El token nunca vuelve a la UI.
@Composable
fun TelegramSection(
    form: TelegramForm,
    onToken: (String) -> Unit,
    onSave: () -> Unit,
    onLink: () -> Unit,
    onTest: () -> Unit,
    onForget: () -> Unit,
) {
    val uri = LocalUriHandler.current
    FormColumn(help = stringResource(R.string.telegram_help)) {
        SecretField(form.newToken, onToken, stringResource(R.string.telegram_token), form.tokenHint, form.tokenStored, onForget)
        CheckLine(form.check, okText = stringResource(if (form.linked) R.string.telegram_test_sent else R.string.telegram_token_ok))
        if (form.dirty && form.newToken.isNotBlank()) FilledTonalButton(onClick = onSave, enabled = form.check != Check.Running) { Text(stringResource(R.string.save)) }
        if (form.tokenStored && !form.linked) {
            Text(
                stringResource(R.string.telegram_send_start, form.botName?.let { "@$it" } ?: stringResource(R.string.telegram_your_bot)),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                form.botName?.let { name -> OutlinedButton(onClick = { uri.openUri("https://t.me/$name") }) { Text(stringResource(R.string.telegram_open_bot)) } }
                FilledTonalButton(onClick = onLink, enabled = form.link != Check.Running) { Text(stringResource(R.string.telegram_link)) }
            }
            if (form.waitingStart) Text(stringResource(R.string.telegram_no_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            CheckLine(form.link, okText = stringResource(R.string.telegram_linked))
        }
        if (form.linked) {
            Text(stringResource(R.string.telegram_linked), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            OutlinedButton(onClick = onTest, enabled = form.check != Check.Running) { Text(stringResource(R.string.telegram_test)) }
        }
    }
}

@Composable
fun CourierSection(form: CourierForm, onCountry: (String) -> Unit, onZip: (String) -> Unit, onSave: () -> Unit) {
    val showError = form.zip.isNotEmpty() && !form.valid
    FormColumn(help = stringResource(R.string.courier_help)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = form.country,
                onValueChange = onCountry,
                label = { Text(stringResource(R.string.courier_country)) },
                singleLine = true,
                modifier = Modifier.width(112.dp),
            )
            OutlinedTextField(
                value = form.zip,
                onValueChange = onZip,
                label = { Text(stringResource(R.string.courier_zip)) },
                singleLine = true,
                isError = showError,
                supportingText = if (showError) {
                    { Text(stringResource(R.string.courier_zip_invalid)) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = onSave, enabled = form.dirty && form.valid) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun FormColumn(help: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun PlainField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

// Solo edita un valor NUEVO. Lo guardado no se carga aquí: se indica con sus
// últimos 4 caracteres y se puede borrar. El ojo solo revisa lo que se está
// escribiendo ahora (nada que ver si el campo está vacío).
@Composable
private fun SecretField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    storedHint: String?,
    stored: Boolean,
    onForget: () -> Unit,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = if (stored) {
            { Text(stringResource(R.string.secret_replace_placeholder)) }
        } else null,
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        stringResource(if (visible) R.string.hide_secret else R.string.show_secret),
                    )
                }
            }
        } else null,
        supportingText = if (stored && value.isEmpty()) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (storedHint != null) stringResource(R.string.secret_stored_hint, storedHint)
                        else stringResource(R.string.secret_stored),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onForget) { Text(stringResource(R.string.secret_forget)) }
                }
            }
        } else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

// Resultado de "Probar conexión": progreso, éxito o el error concreto.
@Composable
private fun CheckLine(check: Check, okText: String, failPrefix: String? = null) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(visible = check != Check.Idle) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            when (check) {
                Check.Running -> {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.check_running), style = MaterialTheme.typography.bodyMedium)
                }
                Check.Ok -> {
                    Icon(Icons.Filled.CheckCircle, null, tint = cs.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(okText, style = MaterialTheme.typography.bodyMedium, color = cs.primary)
                }
                is Check.Failed -> {
                    Icon(Icons.Filled.ErrorOutline, null, tint = cs.error, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        listOfNotNull(failPrefix, errorText(check.error)).joinToString(": "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.error,
                    )
                }
                Check.Idle -> Unit
            }
        }
    }
}

@Composable
private fun FormButtons(canTest: Boolean, canSave: Boolean, onTest: () -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        OutlinedButton(onClick = onTest, enabled = canTest) { Text(stringResource(R.string.test_connection)) }
        Button(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.save)) }
    }
}


private val OpenCodePlan.label: Int
    get() = when (this) {
        OpenCodePlan.ZEN -> R.string.plan_zen
        OpenCodePlan.GO -> R.string.plan_go
    }
