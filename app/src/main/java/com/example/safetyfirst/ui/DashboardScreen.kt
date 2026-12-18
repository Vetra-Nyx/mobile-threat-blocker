package com.example.safetyfirst.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.safetyfirst.R
import com.example.safetyfirst.threat.Action
import com.example.safetyfirst.vpn.VpnState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Navy = Color(0xFF2F3E63)
val Danger = Color(0xFFB00020)
val Caution = Color(0xFFB26A00)
val SafeGreen = Color(0xFF1B5E20)

@Composable
fun DashboardScreen(
    vpnViewModel: VpnViewModel,
    onToggleProtection: () -> Unit,
    navbar: @Composable () -> Unit,
) {
    val status by vpnViewModel.status.collectAsState()
    val error by vpnViewModel.error.collectAsState()
    val lookups by vpnViewModel.recentLookups.collectAsState()
    val today by vpnViewModel.today.collectAsState()
    val privateDnsBypass by vpnViewModel.privateDnsBypass.collectAsState()
    val on = status == VpnState.Status.ON

    Column(
        modifier = Modifier
            .background(Color(0xFFC0C0C0))
            .fillMaxSize()
    ) {
        Spacer(modifier = Modifier.padding(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.safetyicon),
                contentDescription = "Safety First logo",
                modifier = Modifier.size(100.dp)
            )
            Text(
                text = "Welcome to Safety First",
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = Navy
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(Navy, shape = RoundedCornerShape(24.dp))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when (status) {
                        VpnState.Status.ON -> "PROTECTED"
                        VpnState.Status.STARTING -> "STARTING…"
                        else -> "NOT PROTECTED"
                    },
                    fontSize = 26.sp,
                    color = if (on) Color.Green else Color.Red
                )
                if (on) {
                    Text(
                        text = "Today: ${today.blocked} blocked · ${today.warned} flagged · ${today.allowed} safe",
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                error?.let {
                    Text(it, fontSize = 13.sp, color = Color(0xFFFFB4AB), modifier = Modifier.padding(top = 6.dp))
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onToggleProtection,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF6C8ED9),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(40.dp),
                    modifier = Modifier
                        .height(70.dp)
                        .fillMaxWidth(0.7f)
                ) {
                    Icon(
                        imageVector = if (on) Icons.Default.Close else Icons.Default.Lock,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = if (on) "DISCONNECT" else "CONNECT", fontSize = 18.sp)
                }
            }
        }

        if (on && privateDnsBypass) {
            Text(
                text = "Android's Private DNS is set to a specific provider, so lookups skip this filter. " +
                    "Set Settings › Network › Private DNS to \"Automatic\" or \"Off\".",
                fontSize = 13.sp,
                color = Danger,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .background(Color(0xFFEAEAEA), shape = RoundedCornerShape(20.dp))
                .padding(vertical = 16.dp, horizontal = 8.dp)
        ) {
            Text(
                "Live activity (not saved)",
                fontSize = 12.sp,
                color = Color.DarkGray,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
            )
            if (lookups.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (on) "Waiting for traffic..." else "Turn on protection to see activity.")
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(lookups) { LookupRow(it) }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        navbar()
    }
}

private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.US)

@Composable
private fun LookupRow(lookup: VpnState.Lookup) {
    val (label, color) = when (lookup.verdict.action) {
        Action.BLOCK -> "BLOCKED" to Danger
        Action.WARN -> "FLAGGED" to Caution
        Action.ALLOW -> "SAFE" to SafeGreen
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(timeFormatter.format(Date(lookup.ts)), fontSize = 12.sp, color = Color.DarkGray)
        Text(
            lookup.host,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(label, fontSize = 12.sp, color = color)
    }
}
