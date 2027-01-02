package app.themelab.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import app.themelab.launcher.logic.isPanelName
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's own manga pages, copied from a zip or from pictures into the app's private storage. Nothing ships with
 * ThemeLab: published panels are not ours to hand out.
 */
object PanelStore {
    private const val MOST = 300
    private const val LARGEST = 25L shl 20
    private const val ALL = 400L shl 20

    private val changed = MutableStateFlow(0)
    /** Moves on whenever pages are added or removed. */
    val version: StateFlow<Int> = changed.asStateFlow()

    private const val BUNDLED_DIR = "themes/manga/panels"
    private const val SEEDED_FILE = ".seeded"

    private fun folder(context: Context) = File(context.filesDir, "panels")

    fun list(context: Context): List<File> =
        folder(context).listFiles()?.filter { it.isFile && !it.name.startsWith('.') }?.sortedBy { it.name }.orEmpty()

    /** Blocking; copies the bundled manga panels into private storage once so they turn automatically out of the box. */
    @Synchronized
    fun seedBundled(context: Context): Int {
        val dir = folder(context).apply { mkdirs() }
        val marker = File(dir, SEEDED_FILE)
        if (marker.exists()) return 0
        if (list(context).isNotEmpty()) {
            runCatching { marker.writeText("1") }
            return 0
        }
        val names = runCatching { context.assets.list(BUNDLED_DIR).orEmpty() }.getOrDefault(emptyArray())
            .filter { isPanelName(it) }
            .sorted()
        var added = 0
        for ((i, name) in names.withIndex()) {
            val outFile = File(dir, "bundled-${"%03d".format(i)}-$name")
            val ok = runCatching {
                context.assets.open("$BUNDLED_DIR/$name").use { input ->
                    outFile.outputStream().use { out -> input.copyTo(out) }
                }
                true
            }.getOrDefault(false)
            if (ok) added++ else outFile.delete()
        }
        runCatching { marker.writeText("1") }
        if (added > 0) changed.value++
        return added
    }

    /** Blocking; returns how many pages were added. Each of [uris] is a picture or a zip of pictures. */
    fun add(context: Context, uris: List<Uri>): Int {
        val folder = folder(context).apply { mkdirs() }
        runCatching { File(folder, SEEDED_FILE).writeText("1") }
        var count = list(context).size
        var bytes = list(context).sumOf { it.length() }
        var added = 0
        // Files are named by us, never by the archive, so an entry cannot write outside the folder.
        var serial = System.currentTimeMillis()
        fun keep(input: InputStream) {
            if (count >= MOST || bytes >= ALL) return
            val file = File(folder, "page-${serial++}")
            var size = 0L
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (size <= LARGEST) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    size += n
                }
            }
            if (size > LARGEST || !isPicture(file)) {
                file.delete()
                return
            }
            count++
            bytes += size
            added++
        }
        for (uri in uris) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.let { BufferedInputStream(it) }?.use { input ->
                    input.mark(4)
                    val zip = input.read() == 'P'.code && input.read() == 'K'.code
                    input.reset()
                    if (zip) {
                        ZipInputStream(input).use { archive ->
                            generateSequence { archive.nextEntry }
                                .filter { !it.isDirectory && isPanelName(it.name) }
                                .forEach { _ -> keep(archive) }
                        }
                    } else keep(input)
                }
            }
        }
        changed.value++
        return added
    }

    fun clear(context: Context) {
        val dir = folder(context).apply { mkdirs() }
        runCatching { File(dir, SEEDED_FILE).writeText("1") }
        list(context).forEach { it.delete() }
        changed.value++
    }

    private fun isPicture(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /** Blocking; a page no larger than it needs to be to fill [width] by [height] pixels. */
    fun decode(file: File, width: Int, height: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val scale = maxOf(width / info.size.width.toFloat(), height / info.size.height.toFloat())
            if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    }.getOrNull()
}
