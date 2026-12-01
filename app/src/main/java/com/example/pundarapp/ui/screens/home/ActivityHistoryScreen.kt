package com.example.pundarapp.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.pundarapp.ui.components.PundarDetailTopBar
import com.example.pundarapp.ui.data.AppState
import com.example.pundarapp.ui.data.HomeActivity
import com.example.pundarapp.ui.data.parseCategorizedTitle
import com.example.pundarapp.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityHistoryScreen(navController: NavController) {
    var selectedActivity by remember { mutableStateOf<HomeActivity?>(null) }

    Scaffold(
        topBar = {
            PundarDetailTopBar(title = "All Activity", onBack = { navController.navigateUp() })
        },
        containerColor = PundarTheme.colors.bgPrimary
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val uniqueActivities = remember(AppState.homeActivities.toList()) {
                val list = mutableListOf<HomeActivity>()
                for (act in AppState.homeActivities) {
                    if (act.subtitle.trim().startsWith("Pending", ignoreCase = true)) continue
                    val normAmt = act.amount.replace(" ", "")
                    val isDup = list.any { existing ->
                        (act.referenceId.isNotBlank() && existing.referenceId == act.referenceId) ||
                            (existing.title == act.title &&
                                existing.amount.replace(" ", "") == normAmt &&
                                existing.isPositive == act.isPositive &&
                                kotlin.math.abs(existing.timestamp - act.timestamp) < 15_000L)
                    }
                    if (!isDup) list.add(act)
                }
                list
            }
            if (uniqueActivities.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No recent activities.", color = PundarTheme.colors.textMuted)
                }
            } else {
                var moduleFilter by remember { mutableStateOf("All") }
                var directionFilter by remember { mutableStateOf("All") }
                var newestFirst by remember { mutableStateOf(true) }

                val filtered = uniqueActivities
                    .filter { moduleFilter == "All" || it.module.equals(moduleFilter, ignoreCase = true) }
                    .filter {
                        when (directionFilter) {
                            "Received" -> it.isPositive
                            "Sent" -> !it.isPositive
                            else -> true
                        }
                    }
                    .let { list -> if (newestFirst) list.sortedByDescending { it.timestamp } else list.sortedBy { it.timestamp } }

                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HistoryChipRow(listOf("All", "Pay", "Circle", "Wallet", "Grow"), moduleFilter) { moduleFilter = it }
                    HistoryChipRow(listOf("All", "Sent", "Received"), directionFilter) { directionFilter = it }
                    HistoryChipRow(listOf("Newest first", "Oldest first"), if (newestFirst) "Newest first" else "Oldest first") {
                        newestFirst = it == "Newest first"
                    }
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No transactions match these filters.", color = PundarTheme.colors.textMuted)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                    ) {
                        itemsIndexed(filtered) { _, activity ->
                            ActivityRowClickable(
                                activity = activity,
                                onClick = { selectedActivity = activity }
                            )
                        }
                    }
                }
            }
        }

        // Receipt Dialog
        selectedActivity?.let { activity ->
            ReceiptDialog(
                activity = activity,
                onDismiss = { selectedActivity = null }
            )
        }
    }
}

@Composable
private fun HistoryChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSelected) PundarTheme.colors.brandPrimary else PundarTheme.colors.surfaceTertiary)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    option,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    color = if (isSelected) androidx.compose.ui.graphics.Color.White else PundarTheme.colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ActivityRowClickable(activity: HomeActivity, onClick: () -> Unit) {
    val accent = when (activity.module) {
        "Pay"    -> Blue400
        "Circle" -> PundarTheme.colors.accentGold
        "Grow"   -> PundarTheme.colors.accentGreen
        "Wallet" -> PundarTheme.colors.brandLight
        else     -> PundarTheme.colors.textMuted
    }
    val icon = when (activity.module) {
        "Pay"    -> Icons.Filled.Receipt
        "Circle" -> Icons.Filled.Groups
        "Grow"   -> Icons.AutoMirrored.Filled.TrendingUp
        "Wallet" -> Icons.Filled.AccountBalanceWallet
        else     -> Icons.Filled.Info
    }
    val (cleanTitle, category) = remember(activity.title) {
        parseCategorizedTitle(activity.title)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(0.1f))
                .border(1.dp, accent.copy(0.25f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cleanTitle,
                color = PundarTheme.colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1
            )
            if (!category.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = category,
                    color = PundarTheme.colors.textSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = activity.subtitle.replace("[", "").replace("]", ""),
                color = PundarTheme.colors.textMuted,
                fontSize = if (category != null) 11.sp else 12.sp,
                maxLines = 1
            )
        }
        Text(
            text = activity.amount,
            color = if (activity.isPositive) PundarTheme.colors.accentGreen else PundarTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

