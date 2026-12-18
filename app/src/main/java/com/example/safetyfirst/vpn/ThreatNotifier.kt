package com.example.safetyfirst.vpn

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.safetyfirst.MainActivity
import com.example.safetyfirst.threat.Action
import com.example.safetyfirst.threat.ThreatEngine
import com.example.safetyfirst.threat.Verdict
import com.example.safetyfirst.ui.AppPrefs
import java.util.concurrent.ConcurrentHashMap

/** Posts threat alerts and connection updates, if the user turned them on in Settings. */
object ThreatNotifier {
    private const val THREAT_CHANNEL = "safetyfirst_threats"
    private const val UPDATE_CHANNEL = "safetyfirst_vpn_updates"
    private const val UPDATE_ID = 2
    private const val QUIET_MS = 10 * 60_000L

    // Apps retry blocked lookups many times; alert about each domain at most every 10 minutes.
    private val lastAlert = ConcurrentHashMap<String, Long>()

    fun threat(context: Context, host: String, verdict: Verdict) {
        if (!AppPrefs.getThreatAlerts(context) || !canPost(context)) return
        val now = System.currentTimeMillis()
        val prev = lastAlert[verdict.matched]
        if (prev != null && now - prev < QUIET_MS) return
        lastAlert[verdict.matched] = now

        ensureChannels(context)
        val blocked = verdict.action == Action.BLOCK
        val title = if (blocked) "Blocked a dangerous site" else "Possible threat"
        val text = buildString {
            append(host)
            append(" — ")
            append(verdict.category)
            if (verdict.source == ThreatEngine.AI_SOURCE && verdict.score != null) {
                append(" (AI risk ${(verdict.score * 100).toInt()}%)")
            } else {
                append(" (${verdict.source})")
            }
        }
        val allow = PendingIntent.getBroadcast(
            context,
            verdict.matched.hashCode(),
            Intent(context, AllowDomainReceiver::class.java)
                .putExtra(AllowDomainReceiver.EXTRA_DOMAIN, verdict.matched),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, THREAT_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .addAction(0, if (blocked) "Unblock this site" else "Trust this site", allow)
            .build()
        NotificationManagerCompat.from(context).notify(verdict.matched.hashCode(), n)
    }

    fun connectionUpdate(context: Context, text: String) {
        if (!AppPrefs.getConnectionsUpdates(context) || !canPost(context)) return
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, UPDATE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Safety First")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        NotificationManagerCompat.from(context).notify(UPDATE_ID, n)
    }

    private fun canPost(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(THREAT_CHANNEL, "Threat alerts", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(UPDATE_CHANNEL, "Connection updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }
}

/** Handles the "Unblock / Trust this site" button on a threat notification. */
class AllowDomainReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val domain = intent.getStringExtra(EXTRA_DOMAIN) ?: return
        AppPrefs.addToAllowlist(context, domain)
        ThreatEngine.reloadSettings(context)
        NotificationManagerCompat.from(context).cancel(domain.hashCode())
    }

    companion object {
        const val EXTRA_DOMAIN = "domain"
    }
}
