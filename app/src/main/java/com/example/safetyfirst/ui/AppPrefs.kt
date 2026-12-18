package com.example.safetyfirst.ui

import android.content.Context
import android.content.SharedPreferences
import com.example.safetyfirst.threat.AiMode

/** All user settings, in one place so every part of the app reads the same keys. */
object AppPrefs {
    private const val FILE = "safetyfirst_prefs"
    private const val KEY_AUTO_START = "vpn_auto_start"
    private const val KEY_VPN_WANTED = "vpn_wanted"
    private const val KEY_CONNECTIONS_UPDATES = "connections_updates"
    private const val KEY_WEEKLY_REPORTS = "weekly_reports"
    private const val KEY_THREAT_ALERTS = "threat_alerts"
    private const val KEY_AI_MODE = "ai_mode"
    private const val KEY_REFRESH_HOURS = "refresh_hours"
    private const val KEY_ALLOWLIST = "allowlist"

    val REFRESH_CHOICES = listOf(1, 3, 6, 12, 24)

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getAutoStart(context: Context) = prefs(context).getBoolean(KEY_AUTO_START, false)
    fun setAutoStart(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_START, value).apply()

    /** Whether the user last turned protection on (used to show the right state on launch). */
    fun getVpnWanted(context: Context) = prefs(context).getBoolean(KEY_VPN_WANTED, false)
    fun setVpnWanted(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_VPN_WANTED, value).apply()

    fun getWeeklyReports(context: Context) = prefs(context).getBoolean(KEY_WEEKLY_REPORTS, false)
    fun setWeeklyReports(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_WEEKLY_REPORTS, value).apply()

    fun getThreatAlerts(context: Context) = prefs(context).getBoolean(KEY_THREAT_ALERTS, true)
    fun setThreatAlerts(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_THREAT_ALERTS, value).apply()

    fun getConnectionsUpdates(context: Context) = prefs(context).getBoolean(KEY_CONNECTIONS_UPDATES, false)
    fun setConnectionsUpdates(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_CONNECTIONS_UPDATES, value).apply()

    fun getAiMode(context: Context): AiMode =
        prefs(context).getString(KEY_AI_MODE, null)
            ?.let { runCatching { AiMode.valueOf(it) }.getOrNull() } ?: AiMode.BLOCK_HIGH
    fun setAiMode(context: Context, value: AiMode) =
        prefs(context).edit().putString(KEY_AI_MODE, value.name).apply()

    fun getRefreshHours(context: Context) = prefs(context).getInt(KEY_REFRESH_HOURS, 6)
    fun setRefreshHours(context: Context, value: Int) =
        prefs(context).edit().putInt(KEY_REFRESH_HOURS, value).apply()

    fun isFeedEnabled(context: Context, id: String) = prefs(context).getBoolean("feed.$id", true)
    fun setFeedEnabled(context: Context, id: String, value: Boolean) =
        prefs(context).edit().putBoolean("feed.$id", value).apply()

    fun getAllowlist(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ALLOWLIST, emptySet())!!.toSet()

    fun addToAllowlist(context: Context, domain: String) {
        // Never mutate the set SharedPreferences hands back; write a copy.
        prefs(context).edit().putStringSet(KEY_ALLOWLIST, getAllowlist(context) + domain.lowercase()).apply()
    }

    fun removeFromAllowlist(context: Context, domain: String) {
        prefs(context).edit().putStringSet(KEY_ALLOWLIST, getAllowlist(context) - domain).apply()
    }
}
