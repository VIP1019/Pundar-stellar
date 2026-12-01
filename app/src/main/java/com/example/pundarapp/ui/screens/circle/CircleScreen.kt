package com.example.pundarapp.ui.screens.circle

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.pundarapp.ui.components.*
import com.example.pundarapp.ui.data.AppState
import com.example.pundarapp.ui.data.Circle
import com.example.pundarapp.ui.data.CircleInvitation
import com.example.pundarapp.ui.data.ContributionStatus
import com.example.pundarapp.ui.navigation.Routes
import com.example.pundarapp.ui.theme.*
import com.example.pundarapp.ui.theme.PundarTheme
import kotlinx.coroutines.launch

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleScreen(navController: NavController) {
    val context     = androidx.compose.ui.platform.LocalContext.current
    val scope       = rememberCoroutineScope()
    val userScore   = AppState.pundarScore.intValue
    val isBanned    = AppState.isCircleBanned.value
    val banReason   = AppState.circleBanReason.value
    val invitations = AppState.pendingInvitations
    val singleInvite = AppState.pendingInvitation.value
    val allInvites  = remember(invitations.size, singleInvite) {
        if (invitations.isNotEmpty()) invitations.toList()
        else if (singleInvite != null) listOf(singleInvite)
        else emptyList()
    }
    val totalSaved  = AppState.circles.sumOf { it.savedAmount }
    val activeCount = AppState.circles.count { it.lifecycleStatus == "ACTIVE" }
    val pendingCount = AppState.circles.count {
        it.lifecycleStatus in listOf("AWAITING_ACCEPTANCE", "DECLINED_REVISION_NEEDED", "READY_TO_ACTIVATE")
    }
    var circleStatusFilter by remember { mutableStateOf("ALL") }
    var circleSortOrder by remember { mutableStateOf("HIGH_PAYOUT") }
    val filteredCircles = AppState.circles.toList()
        .filter { c ->
            when (circleStatusFilter) {
                "ACTIVE" -> c.lifecycleStatus == "ACTIVE"
                "CONSENT" -> c.lifecycleStatus in listOf("AWAITING_ACCEPTANCE", "READY_TO_ACTIVATE")
                "DECLINED" -> c.lifecycleStatus == "DECLINED_REVISION_NEEDED"
                "COMPLETED" -> c.lifecycleStatus == "COMPLETED"
                else -> true
            }
        }
        .let { list ->
            when (circleSortOrder) {
                "LOW_PAYOUT" -> list.sortedBy { it.scheduledPayoutAmount }
                "MEMBERS" -> list.sortedByDescending { it.members.size }
                else -> list.sortedByDescending { it.scheduledPayoutAmount }
            }
        }

    LaunchedEffect(Unit) {
        AppState.refreshCircles()
        AppState.refreshDiscoverableCircles()
    }

    Scaffold(
        containerColor = Color(0xFFF4F6F9),
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier            = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding()),
            contentPadding      = PaddingValues(bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── CIRCLE DASHBOARD HEADER ───────────────────────────────
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF4F6F9))
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(0xFF10284B)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Groups,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "PUNDAR Circle",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Surface(
                                            shape = RoundedCornerShape(50.dp),
                                            color = Color(0xFFEAF2FF)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF2563EB))
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Soroban Rail",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF2563EB)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        "Deterministic Savings & Settlements",
                                        fontSize = 9.sp,
                                        color = Color(0xFF64748B),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFF1F5F9))
                                    .clickable { navController.navigate(Routes.ALL_ACTIVITY) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.History,
                                    contentDescription = "Circle activity history",
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF142E5D), Color(0xFF0B1426))
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF34D399))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "TOTAL ROUND POOL VOLUME",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "≈ ${AppState.formatFiat(totalSaved)}",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "$activeCount Active  ·  $pendingCount Pending Consent  ·  Soroban Enforced",
                            fontSize = 10.sp,
                            color = Color(0xFFCBD5E1),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircleHeroStat(AppState.circles.size.toString(), "My Circles", Color(0xFF22D3EE))
                            Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = 0.10f)))
                            CircleHeroStat(activeCount.toString(), "Active", Color(0xFF34D399))
                            Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = 0.10f)))
                            CircleHeroStat(allInvites.size.toString(), "Invitations", Color(0xFFFBBF24))
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircleFloatingAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.Add,
                            label = "New Circle",
                            tint = Color(0xFF10B981),
                            onClick = { navController.navigate(Routes.CIRCLE_CREATE) }
                        )
                        CircleFloatingAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.MailOutline,
                            label = "Invites (${allInvites.size})",
                            tint = Color(0xFF2563EB),
                            onClick = {
                                val first = allInvites.firstOrNull()
                                if (first != null) {
                                    AppState.pendingInvitation.value = first
                                    navController.navigate(Routes.circleInvite(first.id))
                                } else {
                                    navController.navigate(Routes.REQUESTS)
                                }
                            }
                        )
                        CircleFloatingAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.Star,
                            label = "Score",
                            tint = Color(0xFFF59E0B),
                            onClick = { navController.navigate(Routes.SCORE) }
                        )
                    }
                }
            }

            // ── PUNDAR POINTS, MINIMUM BALANCE & BAN STANDING CARD ──
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isBanned) Color(0xFFFEF2F2) else PundarTheme.colors.surfacePrimary,
                        border = BorderStroke(
                            1.dp,
                            if (isBanned) Color(0xFFFECACA) else PundarTheme.colors.borderPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isBanned) Icons.Filled.GppBad else Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = if (isBanned) Color(0xFFDC2626) else Color(0xFF059669),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (isBanned) "Circle Access Restricted (Banned)"
                                        else "Circle Eligibility & PUNDAR Standing",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        color = if (isBanned) Color(0xFF991B1B) else PundarTheme.colors.textPrimary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isBanned) Color(0xFFFEE2E2) else Color(0xFFFEF3C7)
                                ) {
                                    Text(
                                        text = "$userScore Pts",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
                                        color = if (isBanned) Color(0xFF991B1B) else Color(0xFFB45309),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = if (isBanned) {
                                    "Your off-chain participation standing is restricted due to: ${banReason.ifBlank { "Missed scheduled Circle payment" }}. PUNDAR Points are informational reliability indicators only (not cash, XLM, or collateral; no funds are slashed)."
                                } else {
                                    "Off-chain reliability standing (informational only; not cash, XLM, or financial collateral): On-time contribution: +15 pts • Full Circle completion: +25 pts • Missed payment: -50 pts."
                                },
                                fontSize = 11.sp,
                                color = PundarTheme.colors.textSecondary
                            )

                            if (isBanned) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val res = AppState.rehabilitateCircleBan()
                                            if (res.isSuccess) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Circle participation ban lifted! (+25 PUNDAR Points restored)",
                                                    android.widget.Toast.LENGTH_LONG
                                                ).show()
                                            } else {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    res.exceptionOrNull()?.message ?: "Criteria not met",
                                                    android.widget.Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B1B3D))
                                ) {
                                    Text(
                                        "Verify Rehabilitation Criteria & Restore Circle Access",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── PENDING CIRCLE INVITATIONS ──────────────────────────
            if (allInvites.isNotEmpty()) {
                item {
                    Text(
                        "Pending Circle Invitations (${allInvites.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = PundarTheme.colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
                itemsIndexed(allInvites) { _, inv ->
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        InvitationBanner(invitation = inv) {
                            AppState.pendingInvitation.value = inv
                            navController.navigate(Routes.circleInvite(inv.id))
                        }
                    }
                }
            }

            // ── MY CIRCLES DASHBOARD LIST (With Filter, Sort & Pay/History Integration) ──
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { navController.navigate(Routes.ALL_ACTIVITY) },
                            modifier = Modifier.weight(1f).height(38.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.ReceiptLong, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("All Transactions", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { navController.navigate(Routes.PAY) { launchSingleTop = true } },
                            modifier = Modifier.weight(1f).height(38.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.Payments, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("PUNDAR Pay", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "My Savings Circles",
                            fontWeight    = FontWeight.Bold,
                            fontSize      = 17.sp,
                            color         = PundarTheme.colors.textPrimary
                        )
                        TextButton(onClick = { navController.navigate(Routes.CIRCLE_CREATE) }) {
                            Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Create Circle", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (AppState.circles.isEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        CircleEmptyState(onCreateClick = { navController.navigate(Routes.CIRCLE_CREATE) })
                    }
                }
            } else {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "ALL" to "All (${AppState.circles.size})",
                                "ACTIVE" to "Active ($activeCount)",
                                "CONSENT" to "Consent",
                                "DECLINED" to "Declined",
                                "COMPLETED" to "Completed"
                            ).forEach { (key, label) ->
                                val selected = circleStatusFilter == key
                                Surface(
                                    onClick = { circleStatusFilter = key },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (selected) Color(0xFF0B1B3D) else Color.White,
                                    border = BorderStroke(1.dp, if (selected) Color(0xFF0B1B3D) else Color(0xFFE2E8F0))
                                ) {
                                    Text(
                                        label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color.White else Color(0xFF475569),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "HIGH_PAYOUT" to "Highest Payout",
                                "LOW_PAYOUT" to "Lowest Payout",
                                "MEMBERS" to "Most Members"
                            ).forEach { (key, label) ->
                                val selected = circleSortOrder == key
                                Surface(
                                    onClick = { circleSortOrder = key },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (selected) Color(0xFFEFF6FF) else Color.White,
                                    border = BorderStroke(1.dp, if (selected) Color(0xFF2563EB) else Color(0xFFE2E8F0))
                                ) {
                                    Text(
                                        label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color(0xFF1D4ED8) else Color(0xFF64748B),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                itemsIndexed(filteredCircles) { idx, circle ->
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        CircleCard(circle = circle, index = idx) {
                            navController.navigate(Routes.circleDetail(circle.id))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleHeroStat(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(4.dp))
            Text(label, fontSize = 9.sp, color = Color(0xFFCBD5E1))
        }
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
    }
}

@Composable
private fun CircleFloatingAction(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0F172A),
                maxLines = 2,
                softWrap = true
            )
        }
    }
}

// ── Clean Navy FAB ────────────────────────────────────────────────
@Composable
private fun CircleFab(onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick        = onClick,
        containerColor = Color(0xFF0B1B3D),
        contentColor   = Color.White,
        shape          = RoundedCornerShape(18.dp)
    ) {
        Icon(Icons.Filled.AddCircleOutline, contentDescription = "Create Circle", tint = Color.White)
        Spacer(Modifier.width(8.dp))
        Text(
            "Create Circle",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White
        )
    }
}

// ── Invitation Banner ─────────────────────────────────────────────
@Composable
private fun InvitationBanner(invitation: CircleInvitation, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = PundarTheme.colors.surfacePrimary,
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(0.55f))
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF59E0B).copy(0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon3DBell(size = 32.dp, pulse = true) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Circle Invitation · Terms v${invitation.termsVersion}",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD97706),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    invitation.circleName,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = PundarTheme.colors.textPrimary
                )
                Text(
                    "Organizer: ${invitation.inviterName} · ${String.format("%,.0f", invitation.monthlyContribution)} ${invitation.currency}/round · ${invitation.scheduleText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = PundarTheme.colors.textSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.16f)
            ) {
                Text(
                    "Review Terms",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFB45309),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

// ── Clean White Circle Card ───────────────────────────────────────
@Composable
private fun CircleCard(circle: Circle, index: Int, onClick: () -> Unit) {
    val totalMembers = circle.members.size.coerceAtLeast(1)
    val paidCount = circle.members.count { it.status == ContributionStatus.PAID }
    val acceptedCount = circle.members.count {
        it.acceptanceStatus == "ACCEPTED" && it.acceptedTermsVersion == circle.termsVersion
    }

    val (statusLabel, accentColor) = when (circle.lifecycleStatus) {
        "AWAITING_ACCEPTANCE" -> "AWAITING ACCEPTANCE · v${circle.termsVersion}" to Color(0xFFD97706)
        "DECLINED_REVISION_NEEDED" -> "DECLINED · REVISION NEEDED" to Color(0xFFDC2626)
        "READY_TO_ACTIVATE" -> "READY TO ACTIVATE · v${circle.termsVersion}" to Color(0xFF059669)
        "ACTIVE" -> "ACTIVE · ROUND ${circle.currentRound}/$totalMembers" to Color(0xFF2563EB)
        "COMPLETED" -> "COMPLETED · ALL ROUNDS PAID" to Color(0xFF10B981)
        else -> (if (circle.isActive) "ACTIVE" else "COMPLETED") to Color(0xFF2563EB)
    }

    val progress = when (circle.lifecycleStatus) {
        "AWAITING_ACCEPTANCE", "DECLINED_REVISION_NEEDED", "READY_TO_ACTIVATE" ->
            (acceptedCount.toFloat() / totalMembers.toFloat()).coerceIn(0f, 1f)
        "ACTIVE" ->
            (paidCount.toFloat() / totalMembers.toFloat()).coerceIn(0f, 1f)
        "COMPLETED" -> 1f
        else -> (circle.savedAmount / circle.targetAmount.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    }

    val animProg by animateFloatAsState(
        targetValue   = progress,
        animationSpec = tween(900, delayMillis = index * 80 + 200, easing = EaseOutExpo),
        label         = "circleProgress_$index"
    )

    val currentUserId = com.example.pundarapp.data.remote.AuthRepository.getCurrentUserPhone()
    val currentUserName = com.example.pundarapp.data.remote.AuthRepository.getCurrentUserName()
    val myMember = circle.findCurrentUserMember(currentUserId, currentUserName)
    val myMemberIdx = circle.members.indexOfFirst { m ->
        m.isYou ||
            (currentUserId.isNotBlank() && m.userId.equals(currentUserId, ignoreCase = true)) ||
            (currentUserName.isNotBlank() && m.name.equals(currentUserName, ignoreCase = true))
    }
    val mySlot = if (myMember != null) {
        myMember.payoutRound.takeIf { it > 0 } ?: ((myMemberIdx.takeIf { it >= 0 } ?: 0) + 1)
    } else 0
    val myExactPayoutDate = if (mySlot > 0) {
        circle.exactPayoutDateForSlot(mySlot, myMember?.payoutDate.orEmpty())
    } else ""
    val currentRecipient = circle.currentRoundRecipient
    val declinedMembers = circle.members.filter { it.acceptanceStatus == "DECLINED" }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = PundarTheme.colors.surfacePrimary,
        border = BorderStroke(1.dp, PundarTheme.colors.borderPrimary)
    ) {
        Column(Modifier.padding(18.dp)) {
            // Top Row: Status Pill on the left, Scheduled Payout on the right (never crowded by member count)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(0.12f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            statusLabel,
                            fontSize      = 10.sp,
                            fontWeight    = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp,
                            color         = accentColor,
                            maxLines      = 1,
                            overflow      = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Group,
                            contentDescription = null,
                            tint = PundarTheme.colors.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "$totalMembers Members",
                            style      = MaterialTheme.typography.labelSmall,
                            color      = PundarTheme.colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                            maxLines   = 1,
                            softWrap   = false
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${String.format("%,.0f", circle.scheduledPayoutAmount)} ${circle.currency}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize   = 16.sp,
                        color      = accentColor,
                        maxLines   = 1,
                        softWrap   = false
                    )
                    Text(
                        "Scheduled Payout / Round",
                        fontWeight = FontWeight.Medium,
                        fontSize   = 10.sp,
                        color      = PundarTheme.colors.textMuted,
                        maxLines   = 1,
                        softWrap   = false
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                circle.name,
                fontWeight = FontWeight.Bold,
                fontSize   = 18.sp,
                color      = PundarTheme.colors.textPrimary,
                maxLines   = 2,
                overflow   = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Fixed Contribution: ${String.format("%,.0f", circle.contributionPerMonth)} ${circle.currency} · Schedule: ${circle.targetDate}",
                style = MaterialTheme.typography.bodySmall,
                color = PundarTheme.colors.textSecondary
            )

            Spacer(Modifier.height(14.dp))

            Box(
                Modifier.fillMaxWidth().height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(PundarTheme.colors.surfaceTertiary)
            ) {
                Box(
                    Modifier.fillMaxHeight()
                        .fillMaxWidth(animProg)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(listOf(accentColor, accentColor.copy(0.65f)))
                        )
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val leftProgressText = when (circle.lifecycleStatus) {
                    "AWAITING_ACCEPTANCE", "DECLINED_REVISION_NEEDED", "READY_TO_ACTIVATE" ->
                        "$acceptedCount of $totalMembers Accepted Terms (v${circle.termsVersion})"
                    "ACTIVE" ->
                        "$paidCount of $totalMembers Contributed (Round ${circle.currentRound})"
                    "COMPLETED" ->
                        "All $totalMembers Rounds Paid"
                    else -> "${(animProg * 100).toInt()}% Completed"
                }
                val rightProgressText = when (circle.lifecycleStatus) {
                    "AWAITING_ACCEPTANCE" -> "Inactive Proposal"
                    "DECLINED_REVISION_NEEDED" -> "Action Required"
                    "READY_TO_ACTIVATE" -> "Ready to Activate"
                    "ACTIVE" -> if (circle.isCurrentRoundPayoutEligible) "Payout Eligible" else "${totalMembers - paidCount} pending"
                    "COMPLETED" -> "Completed"
                    else -> ""
                }
                Text(
                    leftProgressText,
                    style      = MaterialTheme.typography.labelSmall,
                    color      = PundarTheme.colors.textMuted,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis,
                    modifier   = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    rightProgressText,
                    style      = MaterialTheme.typography.labelSmall,
                    color      = accentColor,
                    fontWeight = FontWeight.Bold,
                    maxLines   = 1,
                    softWrap   = false
                )
            }

            Spacer(Modifier.height(12.dp))

            // Your Exact Scheduled Payout Date Callout (for logged-in participant)
            if (myMember != null && mySlot > 0 && myExactPayoutDate.isNotBlank()) {
                val myPayoutDone = circle.lifecycleStatus == "COMPLETED" ||
                    circle.paidRounds.contains(mySlot) ||
                    myMember.hasReceivedPayout
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0B1B3D),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (myPayoutDone) Icons.Filled.CheckCircle else Icons.Filled.EventAvailable,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    if (myPayoutDone) "YOUR PAYOUT (DISBURSED)" else "YOUR EXACT PAYOUT DATE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF34D399),
                                    letterSpacing = 0.5.sp
                                )
                                Text(
                                    "Slot #$mySlot • $myExactPayoutDate",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${String.format("%,.0f", circle.scheduledPayoutAmount)} ${circle.currency}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF60A5FA),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // Participating Members & Exact Payout Dates Strip
            if (circle.members.isNotEmpty()) {
                Text(
                    "Participating Members & Payout Dates ($totalMembers):",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = PundarTheme.colors.textSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    circle.members.forEachIndexed { mIdx, m ->
                        val rNum = m.payoutRound.takeIf { it > 0 } ?: (mIdx + 1)
                        val mDate = circle.exactPayoutDateForSlot(rNum, m.payoutDate)
                        val isMeChip = m.isYou ||
                            (currentUserId.isNotBlank() && m.userId.equals(currentUserId, ignoreCase = true)) ||
                            (currentUserName.isNotBlank() && m.name.equals(currentUserName, ignoreCase = true))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isMeChip) Color(0xFFEFF6FF) else Color(0xFFF8FAFC),
                            border = BorderStroke(
                                1.dp,
                                if (isMeChip) Color(0xFF2563EB) else Color(0xFFE2E8F0)
                            )
                        ) {
                            Text(
                                text = if (isMeChip) "#$rNum You • $mDate" else "#$rNum ${m.name} • $mDate",
                                fontSize = 10.sp,
                                fontWeight = if (isMeChip) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (isMeChip) Color(0xFF1D4ED8) else Color(0xFF334155),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(0.08f))
                    .border(1.dp, accentColor.copy(0.20f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (circle.lifecycleStatus == "DECLINED_REVISION_NEEDED" && declinedMembers.isNotEmpty()) {
                    val declinedNames = declinedMembers.joinToString(", ") { it.name }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Invitation Declined (Awaiting Organizer Update)",
                            style    = MaterialTheme.typography.labelSmall,
                            color    = PundarTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Declined by: $declinedNames",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize   = 13.sp,
                            color      = accentColor,
                            maxLines   = 2,
                            overflow   = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (circle.lifecycleStatus == "COMPLETED") "Final Status"
                                else "Round ${circle.currentRound} Scheduled Recipient",
                                style    = MaterialTheme.typography.labelSmall,
                                color    = PundarTheme.colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (circle.lifecycleStatus == "ACTIVE") {
                                Text(
                                    "Locked on Soroban",
                                    fontSize   = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color      = accentColor,
                                    maxLines   = 1,
                                    softWrap   = false
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (circle.lifecycleStatus == "COMPLETED") "All Payouts Settled"
                            else (currentRecipient?.name ?: "Round #${circle.currentRound}"),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize   = 14.sp,
                            color      = accentColor,
                            maxLines   = 1,
                            overflow   = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// ── Empty state card ──────────────────────────────────────────────
@Composable
private fun CircleEmptyState(onCreateClick: () -> Unit = {}) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = PundarTheme.colors.surfacePrimary,
        border = BorderStroke(1.dp, PundarTheme.colors.borderPrimary)
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Filled.Groups,
                contentDescription = null,
                tint = PundarTheme.colors.brandPrimary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text("No PUNDAR Circles yet.", fontWeight = FontWeight.SemiBold, color = PundarTheme.colors.textSecondary)
            Spacer(Modifier.height(4.dp))
            Text(
                "Create a deterministic rotating savings Circle where members review and accept fixed contribution terms and payout order before Soroban activation.",
                style     = MaterialTheme.typography.bodySmall,
                color     = PundarTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onCreateClick,
                colors = ButtonDefaults.buttonColors(containerColor = PundarTheme.colors.brandPrimary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Create Circle", fontWeight = FontWeight.Bold)
            }
        }
    }
}
