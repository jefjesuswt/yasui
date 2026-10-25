package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.yasui.data.AgentPrefs
import com.yasui.data.AgentSettings
import com.yasui.data.isValidZip
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.Secrets
import com.yasui.data.secrets.SecretsSerializer
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class StorageTest {
    @Test fun zipRules() {
        assertTrue(isValidZip("US", "33126"))
        assertTrue(isValidZip("us", "33126-1234"))
        assertFalse(isValidZip("US", "3312"))
        assertFalse(isValidZip("US", "33126a"))
        assertTrue(isValidZip("MX", "06600"))
        assertFalse(isValidZip("MX", " "))
    }

    // En el teléfono el keyset sale del Android Keystore; aquí uno en memoria
    // basta para comprobar que en disco no queda nada legible.
    @Test fun secretsAreEncryptedOnDisk() = runTest {
        AeadConfig.register()
        val aead = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        val dir = createTempDirectory().toFile()
        val file = File(dir, "secrets.pb")
        val store = DataStoreFactory.create(
            serializer = AeadSerializer(aead, SecretsSerializer, "yasui-secrets".encodeToByteArray()),
            scope = backgroundScope,
            produceFile = { file },
        )
        val secrets = SecretStore(store)

        secrets.saveEbay(" my-client-id ", "PRD-very-secret")
        secrets.saveOpenCode("sk-zen-123")

        val read = secrets.secrets.first()
        assertEquals(Secrets("my-client-id", "PRD-very-secret", "sk-zen-123"), read)
        assertTrue(read.hasEbay && read.hasOpenCode)
        val raw = file.readBytes().decodeToString(throwOnInvalidSequence = false)
        assertFalse("PRD-very-secret" in raw)
        assertFalse("sk-zen-123" in raw)
        assertFalse("ebayClientSecret" in raw)
        dir.deleteRecursively()
    }

    @Test fun agentPrefsRoundTrip() = runTest {
        val dir = createTempDirectory().toFile()
        val prefs = AgentPrefs(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(dir, "p.preferences_pb") })
        assertEquals(AgentSettings(), prefs.settings.first())

        prefs.setModel("chat-a")
        prefs.setCourier(" us ", " 33126 ")
        assertEquals(AgentSettings(modelId = "chat-a", courierCountry = "US", courierZip = "33126"), prefs.settings.first())

        // Cambiar de plan borra el modelo (otro catálogo); repetir el mismo no.
        prefs.setPlan(OpenCodePlan.ZEN)
        assertEquals("chat-a", prefs.settings.first().modelId)
        prefs.setPlan(OpenCodePlan.GO)
        assertEquals(OpenCodePlan.GO, prefs.settings.first().plan)
        assertEquals(null, prefs.settings.first().modelId)
        dir.deleteRecursively()
    }
}
