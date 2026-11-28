package com.uscbrowser.app.feature.browser.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Sirve la imagen de lo que suena (miniatura de YouTube) como content:// para Android Auto.
 *
 * Android Auto dibuja en su propio proceso y no carga de forma fiable URIs https: pide el
 * ALBUM_ART_URI a quien publica la sesión. Aquí se descarga, se recorta a cuadrado (las
 * miniaturas hqdefault traen barras negras arriba y abajo) y se entrega desde caché.
 * Solo se sirven URLs https que el servicio registró antes (no es un proxy abierto).
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException()
        val source = uri.getQueryParameter("u") ?: throw FileNotFoundException()
        if (!isAllowed(source)) throw FileNotFoundException()

        val dir = File(ctx.cacheDir, "artwork").apply { mkdirs() }
        val file = File(dir, sha1(source) + ".jpg")
        if (!file.exists() || file.length() == 0L) {
            val bmp = download(source) ?: throw FileNotFoundException()
            val square = squareCrop(bmp, source, 512)
            val tmp = File(dir, file.name + ".tmp")
            tmp.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            tmp.renameTo(file)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private fun download(url: String): Bitmap? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 8_000
        c.inputStream.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    companion object {
        const val AUTHORITY = "com.uscbrowser.app.artwork"
        private val allowed = LinkedHashSet<String>()

        /** Registra la URL y devuelve el content:// que Android Auto puede leer. */
        fun uriFor(url: String): Uri {
            synchronized(allowed) {
                allowed.remove(url); allowed.add(url)
                while (allowed.size > 16) allowed.remove(allowed.first())
            }
            return Uri.Builder().scheme("content").authority(AUTHORITY).appendPath("art")
                .appendQueryParameter("u", url).build()
        }

        private fun isAllowed(url: String) = url.startsWith("https://") && synchronized(allowed) { url in allowed }

        private fun sha1(s: String) =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        /** Recorte cuadrado centrado; en miniaturas de YouTube descarta antes las barras negras 4:3. */
        fun squareCrop(src: Bitmap, url: String, maxSide: Int): Bitmap {
            val w = src.width
            val h = src.height
            val side = if (url.contains("ytimg.com/vi/") && h > w * 9 / 16) w * 9 / 16 else minOf(w, h)
            val x = (w - side) / 2
            val y = (h - side) / 2
            val cropped = Bitmap.createBitmap(src, x, y, side, side)
            return if (side > maxSide) Bitmap.createScaledBitmap(cropped, maxSide, maxSide, true) else cropped
        }
    }
}
