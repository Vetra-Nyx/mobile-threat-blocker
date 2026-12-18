package com.example.safetyfirst.vpn

import com.example.safetyfirst.threat.Verdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Shared, in-memory state the VPN service publishes and the screens observe. */
object VpnState {
    enum class Status { OFF, STARTING, ON, ERROR }

    data class Lookup(val ts: Long, val host: String, val verdict: Verdict)

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** True when Android's "Private DNS" is set to a specific provider, which skips our filter. */
    private val _privateDnsBypass = MutableStateFlow(false)
    val privateDnsBypass: StateFlow<Boolean> = _privateDnsBypass.asStateFlow()

    /** The most recent lookups, newest first. Memory only; never written to disk. */
    private val _recent = MutableStateFlow<List<Lookup>>(emptyList())
    val recent: StateFlow<List<Lookup>> = _recent.asStateFlow()

    fun setStatus(status: Status, error: String? = null) {
        _status.value = status
        _error.value = error
        if (status == Status.OFF) _recent.value = emptyList()
    }

    fun setPrivateDnsBypass(value: Boolean) {
        _privateDnsBypass.value = value
    }

    fun addLookup(host: String, verdict: Verdict) {
        val entry = Lookup(System.currentTimeMillis(), host, verdict)
        _recent.update { (listOf(entry) + it).take(100) }
    }
}
