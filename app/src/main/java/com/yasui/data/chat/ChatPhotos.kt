package com.yasui.data.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Lo que el agente necesita de las fotos; los tests usan uno falso.
fun interface PhotoReader {
    suspend fun read(name: String): ByteArray?
}

// Lo que el catálogo necesita para buscar por foto; los tests usan uno falso.
interface PhotoInput {
    suspend fun jpeg(uri: Uri): ByteArray?
    fun cameraUri(): Uri
}

// Fotos que el usuario adjunta en el chat: reducidas a JPEG de MAX_SIDE px y
// guardadas junto a sus chats (`chats/photos/<chat>/`), que las borra con el
// chat. Son del usuario, no de eBay: no caducan.
@Singleton
class ChatPhotos @Inject constructor(@param:ApplicationContext private val ctx: Context) : PhotoReader, PhotoInput {
    private val root = File(ctx.filesDir, "chats/photos")

    // Nombre relativo ("<chat>/<uuid>.jpg") o null si no se pudo leer la imagen.
    suspend fun save(chatId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        val out = jpeg(uri) ?: return@withContext null
        val name = "${chatId.filter { it.isLetterOrDigit() || it == '-' }}/${UUID.randomUUID()}.jpg"
        file(name).apply { parentFile?.mkdirs() }.writeBytes(out)
        name
    }

    // La foto reducida, sin guardarla (búsqueda por foto del catálogo).
    override suspend fun jpeg(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        val bitmap = runCatching { decode(uri) }.onFailure { Log.w(TAG, "foto ilegible", it) }.getOrNull() ?: return@withContext null
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
    }

    override suspend fun read(name: String): ByteArray? = withContext(Dispatchers.IO) { file(name).takeIf { it.exists() }?.readBytes() }

    fun file(name: String): File = File(root, name)

    // Destino para la cámara del sistema (TakePicture): uno solo, se pisa cada vez.
    override fun cameraUri(): Uri {
        val f = File(ctx.cacheDir, "camera/shot.jpg").apply { parentFile?.mkdirs() }
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    }

    private fun decode(uri: Uri): Bitmap? =
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder aplica la rotación EXIF de la cámara.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                val s = MAX_SIDE.toFloat() / max(info.size.width, info.size.height)
                if (s < 1) d.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt())
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            // ponytail: Android 8 sin rotación EXIF; ExifInterface si alguien lo usa.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }

    private companion object {
        const val TAG = "YasuiPhotos"
        const val MAX_SIDE = 1024
        const val QUALITY = 85
    }
}
