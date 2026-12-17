package app.themelab.launcher.island

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

/** Pictures for activities (album art, avatars, app icons), kept apart from the plain data model. */
object IslandPayloads {
    private val art = ConcurrentHashMap<String, ImageBitmap>()
    private val icons = ConcurrentHashMap<String, ImageBitmap>()

    fun art(id: String): ImageBitmap? = art[id]

    fun setArt(id: String, bitmap: Bitmap?) {
        if (bitmap == null) art.remove(id) else art[id] = bitmap.asImageBitmap()
    }

    /** The launcher icon of an app, loaded once. */
    fun appIcon(context: Context, pkg: String): ImageBitmap? {
        icons[pkg]?.let { return it }
        val bmp = runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
        }.getOrNull() ?: return null
        icons[pkg] = bmp
        return bmp
    }
}
