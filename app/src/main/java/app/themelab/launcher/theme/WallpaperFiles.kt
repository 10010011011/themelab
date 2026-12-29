package app.themelab.launcher.theme

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Everything in this object runs on IO. The document picker is the only source of external files. */
object WallpaperFiles {
    const val MAX_BYTES = 12 * 1024 * 1024
    private val local = Regex("wall-[a-zA-Z0-9_-]+\\.img")

    fun read(context: Context, uri: Uri, limit: Int = MAX_BYTES): ByteArray {
        require(uri.scheme == "content")
        val out = ByteArrayOutputStream()
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(16384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= limit)
                out.write(buffer, 0, n)
            }
        }
        return out.toByteArray()
    }

    fun embedded(context: Context, data: String): String {
        require(data.startsWith("data:image/") && data.contains(";base64,"))
        return save(context, Base64.decode(data.substringAfter(";base64,"), Base64.DEFAULT))
    }

    fun dataUrl(context: Context, id: String): String? {
        if (!id.matches(local)) return null
        val file = File(File(context.filesDir, "wallpapers"), id)
        require(file.length() in 1L..MAX_BYTES.toLong())
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, info)
        require(info.outMimeType in listOf("image/jpeg", "image/png", "image/gif", "image/webp"))
        return "data:${info.outMimeType};base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    }

    fun save(context: Context, bytes: ByteArray): String {
        require(bytes.size in 1..MAX_BYTES)
        // Verify with the same decoder that will present the wallpaper before changing any preference.
        decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), 160)
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        val target = File.createTempFile("wall-", ".img", dir)
        try {
            target.writeBytes(bytes)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return target.name
    }

    fun load(context: Context, themes: ThemeRepository, id: String): Drawable? {
        val source = when {
            id.matches(local) -> ImageDecoder.createSource(File(File(context.filesDir, "wallpapers"), id))
            id in StudioPreset.extraWalls -> ImageDecoder.createSource(context.assets, "walls/$id.jpg")
            else -> {
                val pack = themes.themes.value.find { it.id == id && it.wallpaper != null } ?: return null
                ImageDecoder.createSource(context.assets, "${pack.dir}/${pack.wallpaper}")
            }
        }
        return decode(source, 2880)
    }

    private fun decode(source: ImageDecoder.Source, maxSide: Int) = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        require(w > 0 && h > 0 && w.toLong() * h <= 48_000_000)
        val scale = minOf(1.0, maxSide.toDouble() / maxOf(w, h), sqrt(2_400_000.0 / w / h))
        if (scale < 1) decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
    }
}