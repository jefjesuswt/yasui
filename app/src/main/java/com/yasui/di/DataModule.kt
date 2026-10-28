package com.yasui.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.yasui.data.AppearanceRepository
import com.yasui.data.DataStoreAppearanceRepository
import com.yasui.data.builds.BuildStore
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.history.ChatStore
import com.yasui.data.hunts.DealAlerts
import com.yasui.data.hunts.DealAlerter
import com.yasui.data.hunts.HuntStore
import com.yasui.data.memory.MemoryStore
import com.yasui.data.opencode.JevScorer
import com.yasui.data.opencode.LlmClient
import com.yasui.data.opencode.OpenCodeChatClient
import com.yasui.data.research.TavilyClient
import com.yasui.domain.Scorer
import com.yasui.domain.WebResearch
import dagger.Binds
import com.yasui.data.chat.PhotoInput
import com.yasui.data.chat.PhotoReader
import com.yasui.data.chat.ChatPhotos
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.serialization.json.Json

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    // Preferencias normales (sin secretos). Un DataStore por archivo y proceso.
    @Provides
    @Singleton
    fun prefs(@ApplicationContext ctx: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { ctx.preferencesDataStoreFile("prefs") }

    // Historial de chats: archivos en el almacenamiento interno de la app.
    @Provides
    @Singleton
    fun chats(@ApplicationContext ctx: Context, json: Json): ChatStore = ChatStore(File(ctx.filesDir, "chats"), json)

    // Búsquedas en marcha (ADR 0005).
    @Provides
    @Singleton
    fun hunts(@ApplicationContext ctx: Context, json: Json, clock: Clock): HuntStore =
        HuntStore(File(ctx.filesDir, "hunts"), json, clock)

    // Presupuestos (ADR 0004): un archivo, solo en el teléfono.
    @Provides
    @Singleton
    fun builds(@ApplicationContext ctx: Context, json: Json, clock: Clock, ebay: EbayBrowse): BuildStore =
        BuildStore(File(ctx.filesDir, "builds"), json, clock, ebay)

    // Memoria del agente (perfil, notas, personalidad): solo en el teléfono.
    @Provides
    @Singleton
    fun memory(@ApplicationContext ctx: Context, json: Json, clock: Clock): MemoryStore =
        MemoryStore(File(ctx.filesDir, "memory"), json, clock)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun appearance(impl: DataStoreAppearanceRepository): AppearanceRepository

    // Jev hoy; Laya (ONNX en el teléfono) se enchufa aquí cuando exista.
    @Binds
    abstract fun scorer(impl: JevScorer): Scorer

    @Binds
    abstract fun dealAlerts(impl: DealAlerter): DealAlerts

    @Binds
    abstract fun llm(impl: OpenCodeChatClient): LlmClient

    @Binds
    abstract fun research(impl: TavilyClient): WebResearch

    @Binds
    abstract fun photos(impl: ChatPhotos): PhotoReader

    @Binds
    abstract fun photoInput(impl: ChatPhotos): PhotoInput
}
