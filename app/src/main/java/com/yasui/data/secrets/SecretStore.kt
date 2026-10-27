package com.yasui.data.secrets

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// Todo lo que da acceso a una cuenta. Solo vive en el DataStore cifrado
// (ver di/SecretsModule): nunca en código, repo, logs ni backups.
@Serializable
data class Secrets(
    val ebayClientId: String = "",
    val ebayClientSecret: String = "",
    val openCodeKey: String = "",
    // Búsqueda web del agente (Tavily).
    val tavilyKey: String = "",
    // Avisos por Telegram (ADR 0005): token del bot y el chat que mandó /start.
    val telegramToken: String = "",
    val telegramChatId: Long? = null,
) {
    val hasEbay: Boolean get() = ebayClientId.isNotBlank() && ebayClientSecret.isNotBlank()
    val hasOpenCode: Boolean get() = openCodeKey.isNotBlank()
    val hasTavily: Boolean get() = tavilyKey.isNotBlank()
    val hasTelegram: Boolean get() = telegramToken.isNotBlank() && telegramChatId != null
}

// Lo único que la UI ve de un secreto guardado: sus últimos 4 caracteres.
fun secretHint(secret: String): String? =
    secret.trim().takeIf { it.length >= 8 }?.takeLast(4)

// JSON en claro; AeadSerializer lo cifra antes de tocar disco.
object SecretsSerializer : Serializer<Secrets> {
    private val json = Json { ignoreUnknownKeys = true }
    override val defaultValue = Secrets()

    override suspend fun readFrom(input: InputStream): Secrets = try {
        json.decodeFromString(Secrets.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("secrets", e)
    }

    override suspend fun writeTo(t: Secrets, output: OutputStream) {
        output.write(json.encodeToString(Secrets.serializer(), t).encodeToByteArray())
    }
}

@Singleton
class SecretStore @Inject constructor(private val store: DataStore<Secrets>) {
    val secrets: Flow<Secrets> = store.data

    suspend fun saveEbay(clientId: String, clientSecret: String) {
        store.updateData { it.copy(ebayClientId = clientId.trim(), ebayClientSecret = clientSecret.trim()) }
    }

    suspend fun saveOpenCode(key: String) {
        store.updateData { it.copy(openCodeKey = key.trim()) }
    }

    suspend fun clearEbaySecret() {
        store.updateData { it.copy(ebayClientSecret = "") }
    }

    suspend fun clearOpenCode() {
        store.updateData { it.copy(openCodeKey = "") }
    }

    suspend fun saveTavily(key: String) {
        store.updateData { it.copy(tavilyKey = key.trim()) }
    }

    suspend fun clearTavily() {
        store.updateData { it.copy(tavilyKey = "") }
    }

    // Un token nuevo olvida el chat vinculado: hay que volver a mandar /start.
    suspend fun saveTelegramToken(token: String) {
        store.updateData { it.copy(telegramToken = token.trim(), telegramChatId = null) }
    }

    suspend fun saveTelegramChat(chatId: Long) {
        store.updateData { it.copy(telegramChatId = chatId) }
    }

    suspend fun clearTelegram() {
        store.updateData { it.copy(telegramToken = "", telegramChatId = null) }
    }
}
