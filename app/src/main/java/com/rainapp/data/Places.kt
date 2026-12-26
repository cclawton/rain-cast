package com.rainapp.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Place(val name: String, val region: String, val latitude: Double, val longitude: Double)

/** Australian place names from the free Open-Meteo geocoder (no key; postcodes unsupported). */
suspend fun searchPlaces(query: String): List<Place> = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(query.trim(), "UTF-8")
    val url = URL("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=10&countryCode=AU")
    val connection = url.openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 10_000
    try {
        val body = connection.inputStream.use { String(it.readBytes()) }
        val results = JSONObject(body).optJSONArray("results") ?: JSONArray()
        (0 until results.length()).map { i ->
            val o = results.getJSONObject(i)
            val region = listOf(o.optString("admin2"), o.optString("admin1"))
                .filter { it.isNotBlank() && it != o.optString("name") }
                .joinToString(", ")
            Place(o.getString("name"), region, o.getDouble("latitude"), o.getDouble("longitude"))
        }
    } finally {
        connection.disconnect()
    }
}

/** Remembers the chosen place and recent searches. A null selection means "current location". */
class PlaceStore(context: Context) {
    private val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    var selected: Place?
        get() = prefs.getString("selected", null)?.let { fromJson(JSONObject(it)) }
        set(value) {
            prefs.edit().putString("selected", value?.let { toJson(it).toString() }).apply()
        }

    val recent: List<Place>
        get() {
            val array = JSONArray(prefs.getString("recent", "[]"))
            return (0 until array.length()).map { fromJson(array.getJSONObject(it)) }
        }

    fun remember(place: Place) {
        val places = (listOf(place) + recent).distinct().take(8)
        prefs.edit().putString("recent", JSONArray(places.map(::toJson)).toString()).apply()
    }

    private fun toJson(p: Place) = JSONObject()
        .put("name", p.name).put("region", p.region).put("lat", p.latitude).put("lon", p.longitude)

    private fun fromJson(o: JSONObject) =
        Place(o.getString("name"), o.optString("region"), o.getDouble("lat"), o.getDouble("lon"))
}
