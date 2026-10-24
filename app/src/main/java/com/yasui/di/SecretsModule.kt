package com.yasui.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.yasui.data.secrets.Secrets
import com.yasui.data.secrets.SecretsSerializer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecretsModule {
    // Keyset AES-256-GCM de Tink, guardado cifrado con una llave del Android
    // Keystore (no exportable). Sin el Keystore del teléfono no se descifra.
    @Provides
    @Singleton
    fun aead(@ApplicationContext ctx: Context): Aead {
        AeadConfig.register()
        return AndroidKeysetManager.Builder()
            .withSharedPref(ctx, "secrets_keyset", "tink_keysets")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://yasui_secrets_master")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Provides
    @Singleton
    fun secrets(@ApplicationContext ctx: Context, aead: dagger.Lazy<Aead>): DataStore<Secrets> =
        DataStoreFactory.create(
            // El keyset (Keystore, lento) se abre en el primer read/write de
            // DataStore, que corre en IO, no al inyectar en el hilo principal.
            serializer = AeadSerializer(LazyAead(aead), SecretsSerializer, "yasui-secrets".encodeToByteArray()),
            // Si el Keystore pierde la llave (restauración, cambio de bloqueo),
            // el archivo ya no se descifra: se empieza de cero y se vuelven a pedir.
            corruptionHandler = ReplaceFileCorruptionHandler { Secrets() },
            produceFile = { ctx.dataStoreFile("secrets.pb") },
        )
}

private class LazyAead(private val aead: dagger.Lazy<Aead>) : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray?): ByteArray =
        aead.get().encrypt(plaintext, associatedData)

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray?): ByteArray =
        aead.get().decrypt(ciphertext, associatedData)
}
