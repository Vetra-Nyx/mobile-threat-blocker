package com.example.safetyfirst.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.safetyfirst.data.EventStore
import com.example.safetyfirst.data.Stats
import com.example.safetyfirst.data.ThreatEvent
import com.example.safetyfirst.threat.ThreatEngine
import com.example.safetyfirst.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/**
 * Everything the Dashboard and Threats screens show. All of it comes from the phone
 * itself: live state from the VPN service, history from the on-device database.
 */
class VpnViewModel(application: Application) : AndroidViewModel(application) {
    private val store = EventStore.get(application)

    val status = VpnState.status
    val error = VpnState.error
    val recentLookups = VpnState.recent
    val privateDnsBypass = VpnState.privateDnsBypass

    private val _events = MutableStateFlow<List<ThreatEvent>>(emptyList())
    val events: StateFlow<List<ThreatEvent>> = _events.asStateFlow()

    private val _today = MutableStateFlow(Stats(0, 0, 0))
    val today: StateFlow<Stats> = _today.asStateFlow()

    private val _week = MutableStateFlow(Stats(0, 0, 0))
    val week: StateFlow<Stats> = _week.asStateFlow()

    private val _topThreats = MutableStateFlow<List<Pair<String, Int>>>(emptyList())
    val topThreats: StateFlow<List<Pair<String, Int>>> = _topThreats.asStateFlow()

    @OptIn(FlowPreview::class)
    private fun observe() {
        // Re-query whenever the service records something (at most twice a second).
        viewModelScope.launch(Dispatchers.IO) {
            store.changes.debounce(500).collect { reload() }
        }
    }

    init {
        observe()
    }

    private fun reload() {
        _events.value = store.recent()
        _today.value = store.stats(1)
        _week.value = store.stats(7)
        _topThreats.value = store.topThreats(7)
    }

    fun refresh() = viewModelScope.launch(Dispatchers.IO) {
        store.flushAllowed()
        reload()
    }

    fun allowDomain(domain: String) {
        val app = getApplication<Application>()
        AppPrefs.addToAllowlist(app, domain)
        ThreatEngine.reloadSettings(app)
    }

    fun clearHistory() = viewModelScope.launch(Dispatchers.IO) { store.clear() }

    fun explain(domain: String): List<String> = ThreatEngine.explain(domain)
}
