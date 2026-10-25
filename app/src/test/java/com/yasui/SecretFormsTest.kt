package com.yasui

import com.yasui.data.AgentSettings
import com.yasui.data.secrets.Secrets
import com.yasui.data.secrets.secretHint
import com.yasui.ui.settings.initialForms
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

// Lo guardado no vuelve a la pantalla: reabrir Ajustes y pulsar el ojo no
// puede mostrar una key, porque el estado de la UI nunca la tiene.
class SecretFormsTest {
    private val secret = "PRD-0123456789abcdef-SECRET-9f3a"
    private val key = "sk-zen-ABCDEFGHIJKLMNOP-7d21"

    @Test fun storedSecretsNeverReachUiState() {
        val f = initialForms(Secrets("my-app-id", secret, key), AgentSettings())
        val dump = f.toString()
        assertFalse(secret in dump)
        assertFalse(key in dump)
        assertFalse("SECRET" in dump)

        assertEquals("", f.ebay.newSecret)
        assertTrue(f.ebay.secretStored)
        assertEquals("9f3a", f.ebay.secretHint)
        assertTrue(f.ebay.complete, "se puede probar/guardar con lo guardado")

        assertEquals("", f.openCode.newKey)
        assertTrue(f.openCode.keyStored && f.openCode.hasKey)
        assertEquals("7d21", f.openCode.keyHint)
        // El Client ID no es secreto: se sigue viendo.
        assertEquals("my-app-id", f.ebay.clientId)
    }

    @Test fun nothingStored() {
        val f = initialForms(Secrets(), AgentSettings())
        assertFalse(f.ebay.secretStored)
        assertFalse(f.openCode.hasKey)
        assertNull(f.ebay.secretHint)
    }

    @Test fun shortSecretsGetNoHint() {
        assertNull(secretHint("abc1234"), "con menos de 8 caracteres, 4 serían media clave")
        assertEquals("5678", secretHint("  12345678  "))
    }
}
