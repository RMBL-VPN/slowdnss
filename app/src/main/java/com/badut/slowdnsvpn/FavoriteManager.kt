package com.badut.slowdnsvpn

import android.content.Context

object FavoriteManager {

    private const val PREFS = "slowdns_favorites"
    private const val KEY_FAVORITE = "favorite_config"

    fun saveFavorite(context: Context, config: VpnConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FAVORITE, config.toJson())
            .apply()
    }

    fun loadFavorite(context: Context): VpnConfig? {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FAVORITE, null) ?: return null
        return try {
            VpnConfig.fromJson(json)
        } catch (e: Exception) {
            null
        }
    }

    fun clearFavorite(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_FAVORITE)
            .apply()
    }
}
