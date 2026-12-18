package com.example.safetyfirst.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.safetyfirst.threat.Action
import com.example.safetyfirst.threat.ThreatEngine

@Composable
fun ThreatsScreen(
    vpnViewModel: VpnViewModel,
    navbar: @Composable () -> Unit,
    threatsLogNavigate: () -> Unit,
) {
    LaunchedEffect(Unit) { vpnViewModel.refresh() }

    val week by vpnViewModel.week.collectAsState()
    val events by vpnViewModel.events.collectAsState()
    val top by vpnViewModel.topThreats.collectAsState()
    var showSummary by remember { mutableStateOf(false) }

    val aiCount = events.count { it.source == ThreatEngine.AI_SOURCE }
    val latest = events.firstOrNull()

    if (showSummary) {
        AlertDialog(
            onDismissRequest = { showSummary = false },
            confirmButton = { TextButton(onClick = { showSummary = false }) { Text("Close") } },
            title = { Text("Threat Summary (7 days)") },
            text = {
                Column {
                    Text("Blocked: ${week.blocked}")
                    Text("Flagged: ${week.warned}")
                    Text("Safe lookups: ${week.allowed}")
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Caught by threat feeds: ${events.size - aiCount}")
                    Text("Caught by on-device AI: $aiCount")
                    Spacer(modifier = Modifier.height(12.dp))
                    if (top.isNotEmpty()) {
                        Text("Most frequent:")
                        top.forEach { (d, n) -> Text("• $d ($n)", fontSize = 13.sp) }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        if (latest != null) "Most recent: ${latest.domain} (${latest.category})"
                        else "No threats detected yet"
                    )
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .background(Color(0xFFC0C0C0))
            .fillMaxSize()
    ) {
        Spacer(modifier = Modifier.padding(30.dp))
        Text("Detected Threats", fontSize = 20.sp, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            "Last 7 days on this device",
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        RiskCard("${week.blocked} Threats Blocked", "HIGH RISK", Color(0xBFFF0000))
        RiskCard("${week.warned} Sites Flagged", "MEDIUM RISK", Color(0xBFFF9800))
        RiskCard("${week.allowed} Safe Lookups", "LOW RISK", Color(0xBF2196F3))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Button(onClick = threatsLogNavigate) { Text("View Log") }
            Button(onClick = { showSummary = true }) { Text("Log summary") }
        }

        Spacer(modifier = Modifier.weight(1f))
        navbar()
    }
}

@Composable
private fun RiskCard(title: String, level: String, color: Color) {
    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(100.dp)
            .background(color, shape = RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(title)
        Spacer(modifier = Modifier.weight(1f))
        Text(level)
    }
}

fun actionLabel(action: Action) = when (action) {
    Action.BLOCK -> "Blocked"
    Action.WARN -> "Flagged"
    Action.ALLOW -> "Allowed"
}
