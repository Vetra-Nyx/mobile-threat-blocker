package com.example.safetyfirst.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.safetyfirst.feeds.FeedStatus
import com.example.safetyfirst.threat.AiMode

@Composable
fun SettingScreen(
    settingsViewModel: SettingsViewModel,
    vpnViewModel: VpnViewModel,
    navbar: @Composable () -> Unit,
    aboutNavigate: () -> Unit,
) {
    LaunchedEffect(Unit) {
        settingsViewModel.reloadAllowlist()
        vpnViewModel.refresh()
    }
    val feeds by settingsViewModel.feedStatus.collectAsState()
    val updating by settingsViewModel.updating.collectAsState()
    val week by vpnViewModel.week.collectAsState()
    var showWeeklyReport by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    if (showWeeklyReport) {
        AlertDialog(
            onDismissRequest = { showWeeklyReport = false },
            title = { Text("Weekly Security Report") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Threats blocked: ${week.blocked}")
                    Text("Sites flagged: ${week.warned}")
                    Text("Safe lookups: ${week.allowed}")
                    Text("History is kept on this device for 30 days.", fontSize = 12.sp, color = Color.DarkGray)
                }
            },
            confirmButton = { Button(onClick = { showWeeklyReport = false }) { Text("Close") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("Deletes the threat log and all statistics on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vpnViewModel.clearHistory()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }

    Column(
        modifier = Modifier
            .background(Color(0xFFC0C0C0))
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(40.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Settings", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Navy)
                    Text("Customize your security preferences", fontSize = 16.sp, color = Navy)
                }
                NavyButton("About", onClick = aboutNavigate)
            }

            SectionTitle("Protection")
            SettingToggleButton(
                title = "VPN Auto-Start",
                description = "Turn protection on when the app opens",
                isSelected = settingsViewModel.vpnAutoStart,
                onToggle = { settingsViewModel.toggleVpnAutoStart() }
            )
            SettingToggleButton(
                title = "Threat Alerts",
                description = "Notify me when a site is blocked or flagged",
                isSelected = settingsViewModel.threatAlerts,
                onToggle = { settingsViewModel.toggleThreatAlerts() }
            )
            SettingToggleButton(
                title = "Connection Updates",
                description = "Notify me when protection turns on or off",
                isSelected = settingsViewModel.connectionsUpdates,
                onToggle = { settingsViewModel.toggleConnectionsUpdates() }
            )

            SectionTitle("On-device AI")
            SettingCard {
                Text("Catches new threats that aren't on any list yet", fontSize = 14.sp, color = Navy)
                Text(
                    "Runs entirely on your phone. Popular sites are never flagged.",
                    fontSize = 12.sp,
                    color = Color.DarkGray
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiChoice("Off", AiMode.OFF, settingsViewModel)
                    AiChoice("Alert only", AiMode.ALERT, settingsViewModel)
                    AiChoice("Alert + block high risk", AiMode.BLOCK_HIGH, settingsViewModel)
                }
            }

            SectionTitle("Threat lists")
            SettingCard {
                Text("Check for new lists every", fontSize = 14.sp, color = Navy)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPrefs.REFRESH_CHOICES.forEach { h ->
                        FilterChip(
                            selected = settingsViewModel.refreshHours == h,
                            onClick = { settingsViewModel.updateRefreshHours(h) },
                            label = { Text(if (h == 1) "1 hour" else "$h hours") }
                        )
                    }
                }
                Text(
                    "Lists are only downloaded when the publisher has released a new version.",
                    fontSize = 12.sp,
                    color = Color.DarkGray
                )
                Spacer(modifier = Modifier.height(8.dp))
                NavyButton(if (updating) "Checking…" else "Check now", enabled = !updating) {
                    settingsViewModel.updateFeedsNow()
                }
            }
            feeds.forEach { FeedRow(it) { on -> settingsViewModel.setFeedEnabled(it.source.id, on) } }

            SectionTitle("Allowed sites")
            SettingCard {
                if (settingsViewModel.allowlist.isEmpty()) {
                    Text(
                        "Sites you choose to trust appear here. Allow a site from the threat log or a notification.",
                        fontSize = 13.sp,
                        color = Color.DarkGray
                    )
                }
                settingsViewModel.allowlist.forEach { domain ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(domain, modifier = Modifier.weight(1f))
                        TextButton(onClick = { settingsViewModel.removeFromAllowlist(domain) }) { Text("Remove") }
                    }
                }
            }

            SectionTitle("Reports & data")
            SettingToggleButton(
                title = "Weekly Reports",
                description = "A notification each week summarizing threats",
                isSelected = settingsViewModel.weeklyReports,
                onToggle = { settingsViewModel.toggleWeeklyReports() }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                NavyButton("View report") { showWeeklyReport = true }
                NavyButton("Clear history") { confirmClear = true }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        navbar()
    }
}

@Composable
private fun AiChoice(label: String, mode: AiMode, vm: SettingsViewModel) {
    FilterChip(
        selected = vm.aiMode == mode,
        onClick = { vm.updateAiMode(mode) },
        label = { Text(label) }
    )
}

@Composable
private fun FeedRow(status: FeedStatus, onToggle: (Boolean) -> Unit) {
    val detail = when {
        !status.enabled -> "Off"
        status.error != null && status.domainCount == 0 -> "Couldn't download: ${status.error}"
        status.domainCount == 0 -> "Not downloaded yet"
        else -> buildString {
            append("%,d domains".format(status.domainCount))
            if (status.lastChanged > 0) append(" · new list ${ago(status.lastChanged)}")
            if (status.lastChecked > 0) append(" · checked ${ago(status.lastChecked)}")
            if (status.error != null) append(" · last check failed")
        }
    }
    SettingToggleButton(
        title = status.source.name,
        description = "${status.source.description}\n$detail",
        isSelected = status.enabled,
        onToggle = onToggle,
    )
}

private fun ago(ts: Long): String =
    DateUtils.getRelativeTimeSpanString(ts, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = Navy,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp)
    )
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 12.dp)
            .background(Color.LightGray, shape = RoundedCornerShape(10.dp))
            .border(1.dp, Color.Gray, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) { content() }
}

@Composable
private fun NavyButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Color.White)
    ) { Text(text) }
}

@Composable
fun SettingToggleButton(
    title: String,
    description: String,
    isSelected: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 12.dp)
            .background(Color.LightGray, shape = RoundedCornerShape(10.dp))
            .border(1.dp, Color.Gray, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = description, fontSize = 14.sp, color = Navy)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = isSelected,
            onCheckedChange = { onToggle(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFFC0C0C0),
                checkedTrackColor = Navy,
                uncheckedThumbColor = Color.Gray
            )
        )
    }
}
