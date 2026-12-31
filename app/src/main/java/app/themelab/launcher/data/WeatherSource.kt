package app.themelab.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.logic.WeatherData
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream

/**
 * Weather read from Breezy Weather's content provider on this phone, so ThemeLab needs no internet access.
 * The contract is breezy-weather-data-sharing-lib's.
 */
object WeatherSource {
    const val PACKAGE = "org.breezyweather"
    const val PERMISSION = "$PACKAGE.READ_PROVIDER"
    private val LOCATIONS: Uri = Uri.parse("content://$PACKAGE.provider.weather/locations")
    private val WEATHER: Uri = Uri.parse("content://$PACKAGE.provider.weather/weather")

    sealed interface State {
        data object NotInstalled : State
        data object NotAllowed : State
        /** Breezy is there but has nothing to hand over, or its data sharing is off. */
        data object Empty : State
        data class Ready(val city: String, val place: SkyMath.Place?, val report: WeatherData.Report) : State
    }

    fun installed(context: Context): Boolean = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /** Blocking; not for the main thread. */
    fun read(context: Context): State {
        if (!installed(context)) return State.NotInstalled
        if (context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) return State.NotAllowed
        return runCatching { query(context) }.getOrNull() ?: State.Empty
    }

    private fun query(context: Context): State? {
        var id = ""
        var city = ""
        var place: SkyMath.Place? = null
        context.contentResolver.query(LOCATIONS, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return null
            fun text(column: String) = c.getColumnIndex(column).takeIf { it >= 0 }?.let { c.getString(it) }.orEmpty()
            id = text("id")
            city = text("custom_name").ifBlank { text("city") }
            place = SkyMath.place("${text("latitude")},${text("longitude")}")
        }
        if (id.isEmpty()) return null
        context.contentResolver.query(WEATHER, null, "id=$id", null, null)?.use { c ->
            val column = c.getColumnIndex("weather")
            if (column < 0 || !c.moveToFirst()) return null
            val json = GZIPInputStream(c.getBlob(column).inputStream()).bufferedReader().use { it.readText() }
            val report = WeatherData.parse(json, LocalDate.now(), ZoneId.systemDefault()) ?: return null
            return State.Ready(city, place, report)
        }
        return null
    }
}
