package com.example.safetyfirst.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.safetyfirst.data.WeeklyReportWorker
import com.example.safetyfirst.feeds.FeedRepository
import com.example.safetyfirst.feeds.FeedUpdateWorker
import com.example.safetyfirst.threat.AiMode
import com.example.safetyfirst.threat.ThreatEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<Application>()

    var vpnAutoStart by mutableStateOf(AppPrefs.getAutoStart(application))
        private set
    var threatAlerts by mutableStateOf(AppPrefs.getThreatAlerts(application))
        private set
    var connectionsUpdates by mutableStateOf(AppPrefs.getConnectionsUpdates(application))
        private set
    var weeklyReports by mutableStateOf(AppPrefs.getWeeklyReports(application))
        private set
    var aiMode by mutableStateOf(AppPrefs.getAiMode(application))
        private set
    var refreshHours by mutableStateOf(AppPrefs.getRefreshHours(application))
        private set
    var allowlist by mutableStateOf(AppPrefs.getAllowlist(application).sorted())
        private set

    val feedStatus = FeedRepository.status
    val updating = FeedRepository.updating

    init {
        FeedRepository.publishStatus(application)
    }

    fun toggleVpnAutoStart() {
        vpnAutoStart = !vpnAutoStart
        AppPrefs.setAutoStart(app, vpnAutoStart)
    }

    fun toggleThreatAlerts() {
        threatAlerts = !threatAlerts
        AppPrefs.setThreatAlerts(app, threatAlerts)
    }

    fun toggleConnectionsUpdates() {
        connectionsUpdates = !connectionsUpdates
        AppPrefs.setConnectionsUpdates(app, connectionsUpdates)
    }

    fun toggleWeeklyReports() {
        weeklyReports = !weeklyReports
        AppPrefs.setWeeklyReports(app, weeklyReports)
        if (weeklyReports) WeeklyReportWorker.schedule(app) else WeeklyReportWorker.cancel(app)
    }

    fun updateAiMode(mode: AiMode) {
        aiMode = mode
        AppPrefs.setAiMode(app, mode)
        ThreatEngine.reloadSettings(app)
    }

    fun updateRefreshHours(hours: Int) {
        refreshHours = hours
        AppPrefs.setRefreshHours(app, hours)
        FeedUpdateWorker.schedule(app, replace = true)
    }

    fun setFeedEnabled(id: String, enabled: Boolean) {
        AppPrefs.setFeedEnabled(app, id, enabled)
        viewModelScope.launch(Dispatchers.IO) {
            if (enabled) FeedRepository.refresh(app) else FeedRepository.loadCached(app)
        }
    }

    fun updateFeedsNow() {
        viewModelScope.launch(Dispatchers.IO) { FeedRepository.refresh(app) }
    }

    fun removeFromAllowlist(domain: String) {
        AppPrefs.removeFromAllowlist(app, domain)
        allowlist = AppPrefs.getAllowlist(app).sorted()
        ThreatEngine.reloadSettings(app)
    }

    fun reloadAllowlist() {
        allowlist = AppPrefs.getAllowlist(app).sorted()
    }
}
