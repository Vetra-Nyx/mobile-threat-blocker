package com.example.safetyfirst.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.safetyfirst.data.ThreatEvent
import com.example.safetyfirst.threat.Action
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val logTime = SimpleDateFormat("MMM d, HH:mm", Locale.US)

@Composable
fun ThreatLogScreen(
    vpnViewModel: VpnViewModel,
    navbar: @Composable () -> Unit,
) {
    LaunchedEffect(Unit) { vpnViewModel.refresh() }
    val events by vpnViewModel.events.collectAsState()
    var selected by remember { mutableStateOf<ThreatEvent?>(null) }

    selected?.let { event ->
        val reasons = remember(event) { vpnViewModel.explain(event.domain) }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(event.domain) },
            text = {
                Column {
                    Text("${actionLabel(event.action)} · ${event.category}")
                    Text("Detected by: ${event.source}")
                    event.score?.let { Text("AI risk score: ${(it * 100).toInt()}%") }
                    Text("When: ${logTime.format(Date(event.ts))}")
                    if (reasons.isNotEmpty()) {
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("Warning signs:")
                        reasons.forEach { Text("• $it", fontSize = 13.sp) }
                    }
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text(
                        "If you trust this site, allowing it stops it from being blocked or flagged again.",
                        fontSize = 12.sp,
                        color = Color.DarkGray
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vpnViewModel.allowDomain(event.domain)
                    selected = null
                }) { Text("Allow this site") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Close") } },
        )
    }

    Column(
        modifier = Modifier
            .background(Color(0xFFC0C0C0))
            .fillMaxSize()
    ) {
        Spacer(modifier = Modifier.padding(30.dp))
        Text("Threat Log", fontSize = 20.sp, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            "Tap an entry for details. Kept on this device for 30 days.",
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        if (events.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.padding(40.dp))
                Text("No threats detected yet.")
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(events, key = { it.id }) { event ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .background(Color(0xFFEAEAEA), RoundedCornerShape(10.dp))
                            .clickable { selected = event }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(event.domain)
                            Text(
                                "${event.category} · ${event.source} · ${logTime.format(Date(event.ts))}",
                                fontSize = 12.sp,
                                color = Color.DarkGray
                            )
                        }
                        Text(
                            actionLabel(event.action).uppercase(),
                            fontSize = 12.sp,
                            color = if (event.action == Action.BLOCK) Danger else Caution
                        )
                    }
                }
            }
        }

        navbar()
    }
}
