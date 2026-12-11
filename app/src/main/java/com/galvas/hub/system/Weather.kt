package com.galvas.hub.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Previsão do tempo grátis, sem chave, pela Open-Meteo (open-meteo.com). */
data class HourTemp(val hour: String, val temp: Int, val code: Int)

data class Weather(
    val city: String,
    val temp: Int,
    val feels: Int,
    val humidity: Int,
    val code: Int,
    val max: Int,
    val min: Int,
    val rainChance: Int,
    val hours: List<HourTemp>,
)

// Se o celular não passar a localização, usa Sinop (MT)
private const val DEFAULT_LAT = -11.8642
private const val DEFAULT_LON = -55.5066
private const val DEFAULT_CITY = "Sinop"

fun weatherText(code: Int): String = when (code) {
    0 -> "Céu limpo"
    1 -> "Quase limpo"
    2 -> "Parcialmente nublado"
    3 -> "Nublado"
    45, 48 -> "Neblina"
    51, 53, 55, 56, 57 -> "Garoa"
    61, 63, 65, 66, 67 -> "Chuva"
    71, 73, 75, 77, 85, 86 -> "Neve"
    80, 81, 82 -> "Pancadas de chuva"
    95, 96, 99 -> "Tempestade"
    else -> "—"
}

private fun lastLocation(ctx: Context): Location? {
    val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    if (!ok) return null
    val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
    return try {
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    } catch (e: SecurityException) {
        null
    }
}

@Suppress("DEPRECATION")
private fun cityName(ctx: Context, lat: Double, lon: Double): String? = try {
    Geocoder(ctx, Locale("pt", "BR")).getFromLocation(lat, lon, 1)?.firstOrNull()
        ?.let { it.subAdminArea ?: it.locality ?: it.adminArea }
} catch (e: Exception) {
    null
}

suspend fun fetchWeather(ctx: Context): Weather? = withContext(Dispatchers.IO) {
    try {
        val loc = lastLocation(ctx)
        val lat = loc?.latitude ?: DEFAULT_LAT
        val lon = loc?.longitude ?: DEFAULT_LON
        val city = if (loc != null) cityName(ctx, lat, lon) ?: "Sua região" else DEFAULT_CITY

        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code" +
                "&hourly=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=2"
        )
        val con = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
        }
        val body = con.inputStream.bufferedReader().use { it.readText() }
        con.disconnect()

        val j = JSONObject(body)
        val cur = j.getJSONObject("current")
        val daily = j.getJSONObject("daily")
        val hourly = j.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val temps = hourly.getJSONArray("temperature_2m")
        val codes = hourly.getJSONArray("weather_code")

        // próximas 6 horas a partir da hora atual (horário local da API)
        val nowHour = cur.getString("time").take(13) // "2026-12-10T17"
        var start = 0
        for (i in 0 until times.length()) if (times.getString(i).take(13) == nowHour) { start = i; break }
        val hours = (start + 1..start + 6).filter { it < times.length() }.map {
            HourTemp(times.getString(it).substring(11, 13) + "h", Math.round(temps.getDouble(it)).toInt(), codes.getInt(it))
        }

        Weather(
            city = city,
            temp = Math.round(cur.getDouble("temperature_2m")).toInt(),
            feels = Math.round(cur.getDouble("apparent_temperature")).toInt(),
            humidity = cur.getInt("relative_humidity_2m"),
            code = cur.getInt("weather_code"),
            max = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
            min = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
            rainChance = daily.getJSONArray("precipitation_probability_max").optInt(0, 0),
            hours = hours,
        )
    } catch (e: Exception) {
        null
    }
}
