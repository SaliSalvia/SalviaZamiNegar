package com.example.data.remote

import android.content.Context

enum class MapProvider(val labelFa: String) {
    FREE_MAPLIBRE("نقشه رایگان (MapLibre 3D)"),
    GOOGLE_MAPS("Google Maps (کلید شخصی)")
}

data class MapApiConfig(
    val provider: MapProvider = MapProvider.FREE_MAPLIBRE,
    val googleMapsApiKey: String = ""
) {
    val hasGoogleKey: Boolean get() = googleMapsApiKey.isNotBlank()
    val useGoogleMaps: Boolean get() = provider == MapProvider.GOOGLE_MAPS && hasGoogleKey
}

/**
 * Device-local storage for the user's optional runtime Google Maps JavaScript API key.
 * Keys are entered inside the app by the user and never hardcoded in source or committed.
 */
class MapApiConfigStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "zemin_map_api_cfg",
        Context.MODE_PRIVATE
    )

    fun load(): MapApiConfig {
        val key = prefs.getString(KEY_GOOGLE_MAPS_API, "")?.trim().orEmpty()
        val providerName = prefs.getString(KEY_MAP_PROVIDER, MapProvider.FREE_MAPLIBRE.name)
        val provider = runCatching { MapProvider.valueOf(providerName ?: MapProvider.FREE_MAPLIBRE.name) }
            .getOrDefault(MapProvider.FREE_MAPLIBRE)
        return MapApiConfig(
            provider = if (provider == MapProvider.GOOGLE_MAPS && key.isBlank()) {
                MapProvider.FREE_MAPLIBRE
            } else {
                provider
            },
            googleMapsApiKey = key
        )
    }

    fun save(provider: MapProvider, googleMapsApiKey: String): MapApiConfig {
        val cleanKey = googleMapsApiKey.trim()
        val effectiveProvider = if (provider == MapProvider.GOOGLE_MAPS && cleanKey.isBlank()) {
            MapProvider.FREE_MAPLIBRE
        } else {
            provider
        }
        prefs.edit()
            .putString(KEY_GOOGLE_MAPS_API, cleanKey)
            .putString(KEY_MAP_PROVIDER, effectiveProvider.name)
            .apply()
        return MapApiConfig(provider = effectiveProvider, googleMapsApiKey = cleanKey)
    }

    fun clearGoogleKey(): MapApiConfig {
        prefs.edit()
            .remove(KEY_GOOGLE_MAPS_API)
            .putString(KEY_MAP_PROVIDER, MapProvider.FREE_MAPLIBRE.name)
            .apply()
        return MapApiConfig(provider = MapProvider.FREE_MAPLIBRE, googleMapsApiKey = "")
    }

    companion object {
        private const val KEY_GOOGLE_MAPS_API = "google_maps_api_key"
        private const val KEY_MAP_PROVIDER = "map_provider"
    }
}
