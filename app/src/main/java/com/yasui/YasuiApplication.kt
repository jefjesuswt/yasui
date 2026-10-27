package com.yasui

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.yasui.data.hunts.HuntWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

@HiltAndroidApp
class YasuiApplication : Application(), SingletonImageLoader.Factory {
    // Hilt lo inyecta en onCreate; Coil pide el loader después, en la primera imagen.
    @Inject lateinit var http: dagger.Lazy<OkHttpClient>

    override fun onCreate() {
        super.onCreate()
        HuntWorker.schedule(this)
    }

    // Imágenes con el mismo OkHttp de la app (pool de conexiones, User-Agent).
    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http.get() })) }
            .crossfade(true)
            .build()
}
