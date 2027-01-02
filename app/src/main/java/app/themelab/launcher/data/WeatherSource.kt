package app.themelab.launcher.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import app.themelab.launcher.logic.SkyMath
import app.themelab.launcher.logic.WeatherData
import app.themelab.launcher.logic.WeatherProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.coroutines.resume

/** Stores the optional Google Weather API key separately from exported backups/presets. */
class WeatherPrefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("weather-prefs", Context.MODE_PRIVATE)

    var googleApiKey: String
        get() = sp.getString("google_api_key", "").orEmpty()
        set(value) = sp.edit().putString("google_api_key", value.trim()).apply()

    var lastCity: String
        get() = sp.getString("last_city", "").orEmpty()
        set(value) = sp.edit().putString("last_city", value.trim()).apply()
}

/**
 * Unified weather reader with a 30-minute disk cache for low battery and network usage:
 * - Auto: Google Weather API (if user entered a key) -> Open-Meteo (free, no key) -> Breezy Weather fallback.
 * - Explicit mode: honors user selection in Widget & App Links settings.
 */
object WeatherSource {
    const val PACKAGE = "org.breezyweather"
    const val PERMISSION = "$PACKAGE.READ_PROVIDER"
    private const val CACHE_TTL_MS = 30 * 60_000L
    private const val HTTP_TIMEOUT_MS = 8_000
    private val LOCATIONS: Uri = Uri.parse("content://$PACKAGE.provider.weather/locations")
    private val WEATHER: Uri = Uri.parse("content://$PACKAGE.provider.weather/weather")

    @Volatile
    private var cached: CachedWeather? = null
    private var cacheFile: SafeFile? = null
    private var prefs: WeatherPrefs? = null

    private data class CachedWeather(
        val key: String,
        val manualPlace: String,
        val fetchedAtMs: Long,
        val city: String,
        val place: SkyMath.Place?,
        val report: WeatherData.Report,
    )

    sealed interface State {
        data object NotInstalled : State
        data object NotAllowed : State
        /** No cached or live data yet (e.g. needs location, offline, or provider sharing disabled). */
        data object Empty : State
        data class Ready(
            val city: String,
            val place: SkyMath.Place?,
            val report: WeatherData.Report,
            val stale: Boolean = false,
        ) : State
    }

    fun init(context: Context) {
        if (prefs == null) prefs = WeatherPrefs(context)
        if (cacheFile == null) cacheFile = SafeFile(context, "weather-cache.json")
        if (cached == null) loadCache()
    }

    fun googleApiKey(): String = prefs?.googleApiKey.orEmpty()
    fun setGoogleApiKey(key: String) {
        prefs?.googleApiKey = key
        markStale()
    }

    /** Forces the next fetch to hit the provider while keeping the last reading as fallback if offline. */
    fun markStale() {
        cached = cached?.copy(fetchedAtMs = 0L)
    }

    fun invalidate() {
        cached = null
        cacheFile?.write("")
    }

    fun installed(context: Context): Boolean = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun hasLocation(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Reads weather using [providerId] and optional [manualPlace] ("lat, lon"). Blocking; call on IO. */
    suspend fun fetch(
        context: Context,
        providerId: String = WeatherProvider.AUTO.id,
        manualPlace: String = "",
        forceRefresh: Boolean = false,
    ): State {
        init(context)
        val provider = WeatherProvider.of(providerId)
        val cleanPlace = manualPlace.trim()
        val apiKey = prefs?.googleApiKey.orEmpty()
        val cacheKey = "${provider.id}|$cleanPlace|${apiKey.isNotEmpty()}"
        val now = System.currentTimeMillis()
        val prev = cached
        if (prev != null && !forceRefresh && prev.key == cacheKey && prev.fetchedAtMs > 0L && now - prev.fetchedAtMs < CACHE_TTL_MS) {
            return State.Ready(prev.city, prev.place, prev.report, stale = false)
        }
        val state = when (provider) {
            WeatherProvider.BREEZY -> readBreezy(context)
            WeatherProvider.GOOGLE -> readGoogle(context, cleanPlace, apiKey)
            WeatherProvider.OPEN_METEO -> readOpenMeteo(context, cleanPlace)
            WeatherProvider.AUTO -> {
                val google = if (apiKey.isNotEmpty()) readGoogle(context, cleanPlace, apiKey) else null
                if (google is State.Ready) google
                else {
                    val meteo = readOpenMeteo(context, cleanPlace)
                    if (meteo is State.Ready) meteo
                    else {
                        val breezy = readBreezy(context)
                        if (breezy is State.Ready) breezy else meteo
                    }
                }
            }
        }
        if (state is State.Ready) {
            val saved = CachedWeather(cacheKey, cleanPlace, now, state.city, state.place, state.report)
            cached = saved
            saveCache(saved)
            return state
        }
        // Keep the last known reading for the same location rather than blanking the widget on failure.
        if (prev != null && prev.manualPlace == cleanPlace) {
            return State.Ready(prev.city, prev.place, prev.report, stale = true)
        }
        return state
    }

    /** Backwards-compatible blocking Breezy-only reader. */
    fun read(context: Context): State = readBreezy(context)

    private fun readBreezy(context: Context): State {
        if (!installed(context)) return State.NotInstalled
        if (context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) return State.NotAllowed
        return runCatching { queryBreezy(context) }.getOrNull() ?: State.Empty
    }

    private fun queryBreezy(context: Context): State? {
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

    private suspend fun readOpenMeteo(context: Context, manualPlace: String): State {
        val place = resolvePlace(context, manualPlace) ?: return if (hasLocation(context)) State.Empty else State.NotAllowed
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,surface_pressure,wind_speed_10m,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset&timezone=auto&forecast_days=4"
        val body = httpGet(url) ?: return State.Empty
        val report = WeatherData.parseOpenMeteo(body, LocalDate.now()) ?: return State.Empty
        val city = resolveCity(context, place)
        return State.Ready(city, place, report)
    }

    private suspend fun readGoogle(context: Context, manualPlace: String, apiKey: String): State {
        if (apiKey.isBlank()) return State.Empty
        val place = resolvePlace(context, manualPlace) ?: return if (hasLocation(context)) State.Empty else State.NotAllowed
        val curUrl = "https://weather.googleapis.com/v1/currentConditions:lookup" +
            "?key=${Uri.encode(apiKey)}&location.latitude=${place.latitude}&location.longitude=${place.longitude}&unitsSystem=METRIC"
        val curBody = httpGet(curUrl) ?: return State.Empty
        val dayUrl = "https://weather.googleapis.com/v1/forecast/days:lookup" +
            "?key=${Uri.encode(apiKey)}&location.latitude=${place.latitude}&location.longitude=${place.longitude}&days=3&unitsSystem=METRIC"
        val dayBody = httpGet(dayUrl)
        val report = WeatherData.parseGoogleWeather(curBody, dayBody, LocalDate.now()) ?: return State.Empty
        val city = resolveCity(context, place)
        return State.Ready(city, place, report)
    }

    private fun httpGet(rawUrl: String): String? = runCatching {
        val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = HTTP_TIMEOUT_MS
            readTimeout = HTTP_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private suspend fun resolvePlace(context: Context, manualPlace: String): SkyMath.Place? {
        SkyMath.place(manualPlace)?.let { return it }
        val loc = lastLocation(context) ?: freshNetworkLocation(context)
        if (loc != null) return SkyMath.Place(loc.latitude, loc.longitude)
        return cached?.place
    }

    @SuppressLint("MissingPermission")
    private fun lastLocation(context: Context): Location? {
        if (!hasLocation(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private suspend fun freshNetworkLocation(context: Context): Location? {
        if (!hasLocation(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val enabled = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
        if (!enabled) return null
        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cs = CancellationSignal()
                cont.invokeOnCancellation { cs.cancel() }
                runCatching {
                    lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cs, context.mainExecutor) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveCity(context: Context, place: SkyMath.Place): String {
        val fallback = "%.2f, %.2f".format(Locale.ROOT, place.latitude, place.longitude)
        return runCatching {
            if (!Geocoder.isPresent()) return fallback
            val addr = Geocoder(context, Locale.getDefault()).getFromLocation(place.latitude, place.longitude, 1)?.firstOrNull()
            addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea ?: fallback
        }.getOrDefault(fallback).also { prefs?.lastCity = it }
    }

    private fun saveCache(c: CachedWeather) {
        val obj = JSONObject().apply {
            put("key", c.key)
            put("place", c.manualPlace)
            put("at", c.fetchedAtMs)
            put("city", c.city)
            c.place?.let { put("lat", it.latitude); put("lon", it.longitude) }
            put("temp", c.report.temp ?: JSONObject.NULL)
            put("feels", c.report.feels ?: JSONObject.NULL)
            put("code", c.report.code)
            put("text", c.report.text)
            put("wind", c.report.wind)
            put("humidity", c.report.humidity ?: JSONObject.NULL)
            put("pressure", c.report.pressure ?: JSONObject.NULL)
            put("sunrise", c.report.sunrise)
            put("sunset", c.report.sunset)
            put("source", c.report.source)
            c.report.today?.let { d ->
                put("today", JSONObject().put("date", d.date.toString()).put("hi", d.high ?: JSONObject.NULL).put("lo", d.low ?: JSONObject.NULL).put("code", d.code))
            }
            val arr = org.json.JSONArray()
            c.report.next.forEach { d ->
                arr.put(JSONObject().put("date", d.date.toString()).put("hi", d.high ?: JSONObject.NULL).put("lo", d.low ?: JSONObject.NULL).put("code", d.code))
            }
            put("next", arr)
        }
        cacheFile?.write(obj.toString())
    }

    private fun loadCache() {
        val raw = cacheFile?.read()?.takeIf { it.isNotBlank() } ?: return
        cached = runCatching {
            val o = JSONObject(raw)
            fun intOrNull(obj: JSONObject, k: String) = if (obj.isNull(k)) null else obj.optInt(k)
            fun day(obj: JSONObject?): WeatherData.Day? {
                obj ?: return null
                return WeatherData.Day(LocalDate.parse(obj.getString("date")), intOrNull(obj, "hi"), intOrNull(obj, "lo"), obj.optString("code"))
            }
            val arr = o.optJSONArray("next")
            val next = (0 until (arr?.length() ?: 0)).mapNotNull { day(arr?.optJSONObject(it)) }
            val place = if (o.has("lat") && o.has("lon")) SkyMath.Place(o.getDouble("lat"), o.getDouble("lon")) else null
            val key = o.optString("key")
            val manualPlace = if (o.has("place")) o.optString("place") else key.split('|').getOrNull(1).orEmpty()
            CachedWeather(
                key = key,
                manualPlace = manualPlace,
                fetchedAtMs = o.optLong("at"),
                city = o.optString("city"),
                place = place,
                report = WeatherData.Report(
                    temp = intOrNull(o, "temp"),
                    feels = intOrNull(o, "feels"),
                    code = o.optString("code"),
                    text = o.optString("text"),
                    today = day(o.optJSONObject("today")),
                    next = next,
                    wind = o.optString("wind"),
                    humidity = intOrNull(o, "humidity"),
                    pressure = intOrNull(o, "pressure"),
                    sunrise = o.optString("sunrise"),
                    sunset = o.optString("sunset"),
                    source = o.optString("source"),
                ),
            )
        }.getOrNull()
    }
}
