package com.yasui.data

import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// Un archivo JSON en el almacenamiento interno: escritura atómica (temporal +
// Files.move, que también reemplaza en Windows) y, si no se puede leer, se
// aparta como .bad para no pisarlo y se empieza de cero.
class JsonFile<T>(private val file: File, private val serializer: KSerializer<T>, private val json: Json) {

    // null = no existe o se apartó por ilegible.
    suspend fun read(): T? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        try {
            json.decodeFromString(serializer, file.readText())
        } catch (e: SerializationException) {
            Log.w(TAG, "${file.name} ilegible, apartado: ${e.message}")
            file.copyTo(File(file.parentFile, "${file.name}.bad"), overwrite = true)
            null
        }
    }

    suspend fun write(value: T) = withContext(Dispatchers.IO) {
        val dir = file.parentFile!!
        if (!dir.exists() && !dir.mkdirs()) throw IOException("no se pudo crear ${dir.name}")
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(serializer, value))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val TAG = "YasuiJsonFile"
    }
}
