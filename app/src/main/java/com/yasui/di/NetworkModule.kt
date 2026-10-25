package com.yasui.di

import com.yasui.BuildConfig
import com.yasui.data.ebay.Clock
import com.yasui.data.net.Endpoints
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    // Un cliente para todo: comparte pool de conexiones y caché TLS.
    @Provides
    @Singleton
    fun http(): OkHttpClient = OkHttpClient.Builder()
        // User-Agent propio (OpenCode Go lo pide; a eBay le sirve para soporte).
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        // Los modelos de chat pueden tardar en responder.
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val USER_AGENT = "Yasui/${BuildConfig.VERSION_NAME} (Android)"

    @Provides
    fun clock(): Clock = Clock { System.currentTimeMillis() }

    @Provides
    @Singleton
    fun endpoints(): Endpoints = Endpoints()
}
