package com.example.pundarapp.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.pundarapp.data.remote.AuthRepository
import com.example.pundarapp.data.remote.HomeRepository
import com.example.pundarapp.ui.components.*
import com.example.pundarapp.ui.data.AppState
import com.example.pundarapp.ui.data.BillStatus
import com.example.pundarapp.ui.data.HomeActivity
import com.example.pundarapp.ui.data.SampleData
import com.example.pundarapp.ui.data.parseCategorizedTitle
import com.example.pundarapp.ui.navigation.Routes
import com.example.pundarapp.ui.theme.*
import kotlinx.coroutines.launch

private val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavController) {
    val scope = rememberCoroutineScope()

    var selectedActivity by remember { mutableStateOf<HomeActivity?>(null) }
    var isLoadingActivities by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    val pullState = rememberPullToRefreshState()
    val refreshTrigger = AppState.homeRefreshTrigger.intValue

    var isRefreshingModels by remember { mutableStateOf(false) }

    suspend fun refreshData() {
        if (isRefreshingModels) return
        isRefreshingModels = true
        try {
            val uid = AuthRepository.getCurrentUserId()
            if (uid != null) {
                val fetched = HomeRepository.getRecentActivities(uid).getOrNull()
                if (fetched != null) {
                    AppState.homeActivities.clear()
                    AppState.homeActivities.addAll(fetched)
                    AppState.reconcileSettledBillsFromActivities(fetched)
                }
            }
            AppState.refreshBills()
            AppState.refreshWalletBalance()
            AppState.refreshCircles()
        } finally {
            isRefreshingModels = false
        }
    }

    LaunchedEffect(Unit, refreshTrigger) {
        refreshData()
        isLoadingActivities = false
    }

    var hasResumedOnce by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (hasResumedOnce) {
                    scope.launch { refreshData() }
                } else {
                    hasResumedOnce = true
                }
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val session by AuthRepository.currentUserState
    val fullName = session?.name ?: "Mark James"
    val initials = AuthRepository.getCurrentUserInitials().ifBlank { "MJ" }
    val walletBalance = AppState.walletBalance.value
    val exchangeRate = AppState.getPhpRate()
    val isBalanceHidden = AppState.isBalanceHidden.value
    val fiatBalanceStr = if (isBalanceHidden) "₱ •••••" else "₱ ${String.format("%,.2f", walletBalance * exchangeRate)}"
    val xlmBalanceStr = if (isBalanceHidden) "••••• XLM" else "≈ ${String.format("%,.2f", walletBalance)} XLM"

    // Dashboard Search State
    var searchQuery by remember { mutableStateOf("") }

    val filteredActivities = remember(AppState.homeActivities.toList(), searchQuery) {
        val uniqueActivities = mutableListOf<HomeActivity>()
        for (act in AppState.homeActivities) {
            if (act.subtitle.trim().startsWith("Pending", ignoreCase = true)) continue
            val normAmt = act.amount.replace(" ", "")
            val isDup = uniqueActivities.any { existing ->
                (act.referenceId.isNotBlank() && existing.referenceId == act.referenceId) ||
                    (existing.title == act.title &&
                        existing.amount.replace(" ", "") == normAmt &&
                        existing.isPositive == act.isPositive &&
                        kotlin.math.abs(existing.timestamp - act.timestamp) < 15_000L)
            }
            if (!isDup) uniqueActivities.add(act)
        }
        uniqueActivities.filter { act ->
            searchQuery.isBlank() ||
                act.title.contains(searchQuery, ignoreCase = true) ||
                act.subtitle.contains(searchQuery, ignoreCase = true) ||
                act.module.contains(searchQuery, ignoreCase = true) ||
                act.amount.contains(searchQuery, ignoreCase = true)
        }
    }

    // Automatically trigger onboarding Product Tour on first sign-in / registration
    LaunchedEffect(session?.id) {
        val uid = session?.id ?: session?.phone.orEmpty()
        if (uid.isNotBlank()) {
            AppState.checkAndTriggerProductTour(uid)
        }
    }

    if (AppState.showProductTour.value) {
        ProductTourDialog(
            userName = fullName,
            onFinish = { AppState.markProductTourCompleted() }
        )
    }

    Scaffold(
        containerColor = Color(0xFFF4F6F9),
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { isRefreshing = true; scope.launch { refreshData(); isRefreshing = false } },
            state = pullState,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ── DEEP NAVY HERO HEADER ─────────────────────────────────
                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFF1E3A8A),
                                            Color(0xFF1E2E5C),
                                            Color(0xFF0B1B3D)
                                        )
                                    )
                                )
                                .statusBarsPadding()
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)
                        ) {
                            // User Profile + Top Icon Buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable {
                                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                                    }
                                ) {
                                    PundarAvatar(
                                        initials = initials,
                                        imageUrl = session?.profileImageUrl,
                                        size = 46.dp,
                                        showRing = true,
                                        initialsFontSize = 16.sp,
                                        innerBackground = Color(0xFF1E2E5C)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            "Hello,",
                                            fontSize = 12.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                        Text(
                                            fullName,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Product Tour / Walkthrough Icon Button
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E2E5C))
                                            .clickable { AppState.replayProductTour() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.HelpOutline,
                                            contentDescription = "Product Tour",
                                            tint = Color(0xFF60A5FA),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Notification Icon Button
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E2E5C))
                                            .clickable { navController.navigate(Routes.NOTIFICATIONS) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Notifications,
                                            contentDescription = "Notifications",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF10B981))
                                                .align(Alignment.TopEnd)
                                        )
                                    }

                                    // Settings Icon Button
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E2E5C))
                                            .clickable { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Settings,
                                            contentDescription = "Settings",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(24.dp))

                            // Available Balance Section with Single Clean Eye Toggle
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Pill Badge: • Available Balance • Stellar Testnet
                                val homeContext = LocalContext.current
                                val myStellarKey = session?.stellarPublicKey
                                    ?: AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFF1E2E5C))
                                        .clickable {
                                            scope.launch {
                                                refreshData()
                                                android.widget.Toast.makeText(
                                                    homeContext,
                                                    "Synced live balance from Stellar Testnet",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 5.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF10B981))
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "Available Balance • Stellar Testnet",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFCBD5E1)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            Icons.Filled.Refresh,
                                            contentDescription = "Sync Stellar Testnet",
                                            tint = Color(0xFF93C5FD),
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                // Animated Main Amount with Single Eye Toggle
                                AnimatedContent(
                                    targetState = fiatBalanceStr,
                                    transitionSpec = {
                                        fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                    },
                                    label = "balanceFade"
                                ) { targetBalance ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { AppState.toggleBalanceVisibility() }
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            targetBalance,
                                            fontSize = 34.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color.White
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Icon(
                                            imageVector = if (isBalanceHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (isBalanceHidden) "Show Balance" else "Hide Balance",
                                            tint = Color(0xFF94A3B8),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))

                                // Subtitle: ≈ 842.15 XLM • Verified Account
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        xlmBalanceStr,
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Filled.Verified,
                                        contentDescription = null,
                                        tint = Color(0xFF60A5FA),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Verified Account",
                                        fontSize = 11.sp,
                                        color = Color(0xFFE2E8F0)
                                    )
                                }

                                if (myStellarKey.length == 56) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            onClick = {
                                                val cm = homeContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                cm.setPrimaryClip(android.content.ClipData.newPlainText("Stellar Testnet Address", myStellarKey))
                                                android.widget.Toast.makeText(
                                                    homeContext,
                                                    "Stellar Testnet wallet copied",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            shape = RoundedCornerShape(20.dp),
                                            color = Color(0xFF1E2E5C).copy(alpha = 0.85f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Filled.ContentCopy,
                                                    contentDescription = "Copy Stellar Address",
                                                    tint = Color(0xFF93C5FD),
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    "${myStellarKey.take(6)}...${myStellarKey.takeLast(6)}",
                                                    fontSize = 10.sp,
                                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFFDBEAFE)
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = {
                                                val url = "https://stellar.expert/explorer/testnet/account/$myStellarKey"
                                                homeContext.startActivity(
                                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                                )
                                            },
                                            shape = RoundedCornerShape(20.dp),
                                            color = Color(0xFF1E2E5C).copy(alpha = 0.85f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Filled.OpenInNew,
                                                    contentDescription = "View on Stellar Expert",
                                                    tint = Color(0xFF34D399),
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Explorer",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF34D399)
                                                )
                                            }
                                        }
                                    }
                                }
                                // Real PUNDAR Testnet Asset (credit_alphanum12 + SAC) Status & Balance Pill
                                val hasPundarTrustline = AppState.hasPundarTrustlineState.value
                                val pundarBal = AppState.pundarTokenBalance.doubleValue
                                val isPundarLoaded = AppState.isPundarBalanceLoaded.value
                                val pundarBalanceError = AppState.pundarBalanceError.value
                                var showEnablePundarDialog by remember { mutableStateOf(false) }
                                var pundarMpin by remember { mutableStateOf("") }
                                var isEnablingPundar by remember { mutableStateOf(false) }
                                var pundarError by remember { mutableStateOf<String?>(null) }
                                var showHowToGetPundarDialog by remember { mutableStateOf(false) }
                                val pundarScope = rememberCoroutineScope()

                                if (showEnablePundarDialog) {
                                    AlertDialog(
                                        onDismissRequest = { if (!isEnablingPundar) showEnablePundarDialog = false },
                                        title = { Text("Enable PUNDAR Testnet Asset", fontWeight = FontWeight.Bold) },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    "Submits a Stellar Testnet ChangeTrust transaction for PUNDAR (Issuer: GCAF5B...H3L57) so your wallet can hold and transfer PUNDAR tokens.",
                                                    fontSize = 12.sp
                                                )
                                                OutlinedTextField(
                                                    value = pundarMpin,
                                                    onValueChange = { pundarMpin = it.filter { c -> c.isDigit() }.take(4) },
                                                    label = { Text("Enter 4-Digit MPIN") },
                                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                pundarError?.let {
                                                    Text(it, color = Color(0xFFDC2626), fontSize = 12.sp)
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            Button(
                                                enabled = pundarMpin.length == 4 && !isEnablingPundar,
                                                onClick = {
                                                    isEnablingPundar = true
                                                    pundarError = null
                                                    pundarScope.launch {
                                                        val res = AppState.enablePundarTrustline(pundarMpin)
                                                        isEnablingPundar = false
                                                        if (res.isSuccess) {
                                                            showEnablePundarDialog = false
                                                            pundarMpin = ""
                                                            android.widget.Toast.makeText(
                                                                homeContext,
                                                                "PUNDAR trustline enabled! Tx: ${res.getOrNull()?.take(10)}...",
                                                                android.widget.Toast.LENGTH_LONG
                                                            ).show()
                                                        } else {
                                                            pundarError = res.exceptionOrNull()?.message ?: "Failed to enable PUNDAR trustline."
                                                        }
                                                    }
                                                }
                                            ) { Text(if (isEnablingPundar) "Signing..." else "Enable Trustline") }
                                        },
                                        dismissButton = {
                                            TextButton(onClick = { if (!isEnablingPundar) showEnablePundarDialog = false }) {
                                                Text("Cancel")
                                            }
                                        }
                                    )
                                }

                                if (showHowToGetPundarDialog) {
                                    AlertDialog(
                                        onDismissRequest = { showHowToGetPundarDialog = false },
                                        title = { Text("How to Get PUNDAR", fontWeight = FontWeight.Bold) },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    "PUNDAR is a Stellar Testnet asset (no real-world monetary value) distributed manually by the authorized project issuer.",
                                                    fontSize = 12.sp
                                                )
                                                Text(
                                                    "1. Enable the PUNDAR Testnet trustline on your wallet.\n" +
                                                        "2. Share your public Stellar wallet address below with the authorized PUNDAR issuer or project team.\n" +
                                                        "3. Wait for the issuer (GCAF5B...H3L57) to send PUNDAR Testnet tokens.\n" +
                                                        "4. Tap Refresh on Home after receiving the tokens to see your updated balance.\n" +
                                                        "5. Testnet tokens have no real-world monetary value.",
                                                    fontSize = 12.sp,
                                                    lineHeight = 17.sp
                                                )
                                                if (!myStellarKey.isNullOrBlank()) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color(0xFFF1F5F9),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            myStellarKey,
                                                            fontSize = 11.sp,
                                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                            color = Color(0xFF0F172A),
                                                            modifier = Modifier.padding(10.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    "Only share your public Stellar address. Never share your secret key, recovery phrase, or MPIN.",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFF64748B)
                                                )
                                            }
                                        },
                                        confirmButton = {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (!myStellarKey.isNullOrBlank()) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            val cm = homeContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Stellar Public Address", myStellarKey))
                                                            android.widget.Toast.makeText(
                                                                homeContext,
                                                                "Public Stellar address copied",
                                                                android.widget.Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    ) { Text("Copy Address") }
                                                }
                                                Button(
                                                    onClick = {
                                                        AppState.refreshWalletBalance()
                                                        showHowToGetPundarDialog = false
                                                        android.widget.Toast.makeText(
                                                            homeContext,
                                                            "Refreshing PUNDAR balance from Stellar Testnet...",
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                ) { Text("Refresh") }
                                            }
                                        },
                                        dismissButton = {
                                            TextButton(onClick = { showHowToGetPundarDialog = false }) {
                                                Text("Close")
                                            }
                                        }
                                    )
                                }

                                if (!myStellarKey.isNullOrBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(20.dp),
                                            color = Color(0xFF1E2E5C).copy(alpha = 0.72f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                                        ) {
                                            Text(
                                                text = when {
                                                    !isPundarLoaded -> "PUNDAR Asset: Checking..."
                                                    pundarBalanceError != null -> "PUNDAR Asset: Horizon Unavailable"
                                                    hasPundarTrustline -> "PUNDAR Asset: ${String.format(java.util.Locale.US, "%,.2f", pundarBal)} PUNDAR"
                                                    else -> "PUNDAR Asset: Trustline Required"
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = when {
                                                    pundarBalanceError != null -> Color(0xFFFCA5A5)
                                                    hasPundarTrustline -> Color(0xFF93C5FD)
                                                    else -> Color(0xFFFCD34D)
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                        Surface(
                                            onClick = {
                                                pundarError = null
                                                when {
                                                    pundarBalanceError != null -> AppState.refreshWalletBalance()
                                                    hasPundarTrustline -> showHowToGetPundarDialog = true
                                                    else -> showEnablePundarDialog = true
                                                }
                                            },
                                            shape = RoundedCornerShape(20.dp),
                                            color = Color(0xFF1E2E5C).copy(alpha = 0.9f),
                                            border = BorderStroke(1.dp, Color(0xFF60A5FA).copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = when {
                                                    pundarBalanceError != null -> "Retry"
                                                    hasPundarTrustline -> "How to Get PUNDAR"
                                                    else -> "Enable PUNDAR"
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF93C5FD),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (pundarBalanceError != null) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Could not load PUNDAR balance from Stellar Testnet. Tap Retry to check again.",
                                            fontSize = 10.sp,
                                            color = Color(0xFFFCA5A5),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                        )
                                    } else if (isPundarLoaded && hasPundarTrustline && pundarBal <= 0.0) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Your PUNDAR asset is enabled, but your wallet has not received any PUNDAR Testnet tokens yet. Please contact the authorized PUNDAR issuer or project team for Testnet distribution.",
                                            fontSize = 10.sp,
                                            lineHeight = 14.sp,
                                            color = Color(0xFFCBD5E1),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(24.dp))

                            // Embedded PUNDAR SCORE Card
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .align(Alignment.CenterHorizontally)
                                    .clickable { navController.navigate(Routes.SCORE) },
                                shape = RoundedCornerShape(50.dp),
                                colors = CardDefaults.cardColors(containerColor = Glass10),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "SCORE:",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF93B4EE),
                                        letterSpacing = 0.4.sp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Filled.Star,
                                        contentDescription = "Star",
                                        tint = Color(0xFFFACC15),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "${AppState.pundarScore.intValue}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50.dp))
                                            .background(Color(0xFF0B625B))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            "Excellent",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF34D399)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── FLOATING QUICK ACTION TILES (Overlapping Card) ─────
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .offset(y = (-20).dp)
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            elevation = CardDefaults.cardElevation(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                QuickActionTile(
                                    modifier = Modifier.weight(1f),
                                    label = "Cash In",
                                    icon = Icons.Filled.Add,
                                    iconBackground = Color(0xFFEAF2FF),
                                    iconTint = Color(0xFF2563EB),
                                    onClick = { navController.navigate(Routes.CASH_IN) }
                                )
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(30.dp)
                                        .background(Color(0xFFE2E8F0))
                                )
                                QuickActionTile(
                                    modifier = Modifier.weight(1f),
                                    label = "Send",
                                    icon = Icons.Filled.Send,
                                    iconBackground = Color(0xFF2563EB),
                                    iconTint = Color.White,
                                    onClick = { navController.navigate(Routes.SEND_MONEY) }
                                )
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(30.dp)
                                        .background(Color(0xFFE2E8F0))
                                )
                                QuickActionTile(
                                    modifier = Modifier.weight(1f),
                                    label = "Receive",
                                    icon = Icons.Filled.ArrowDownward,
                                    iconBackground = Color(0xFFEAF2FF),
                                    iconTint = Color(0xFF2563EB),
                                    onClick = { navController.navigate(Routes.RECEIVE_MONEY) }
                                )
                            }
                        }
                    }
                }

                // ── UPCOMING OBLIGATIONS SECTION (Dynamic Only, Deduplicated) ──
                item {
                    val pendingBills = remember(AppState.bills.toList()) {
                        AppState.bills
                            .filter { it.status != BillStatus.SETTLED }
                            .filterNot { b ->
                                b.members.any { it.name == "Payer" } ||
                                    (b.memberCount <= 1 && b.members.any { it.name.startsWith("You (") })
                            }
                            .distinctBy { it.id }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .animateContentSize()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Upcoming Obligations",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                "See all",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2563EB),
                                modifier = Modifier.clickable { navController.navigate(Routes.PAY) }
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        if (pendingBills.isEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFEFF6FF)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                "All Caught Up",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0F172A)
                                            )
                                            Text(
                                                "No pending bill splits or obligations.",
                                                fontSize = 12.sp,
                                                color = Color(0xFF64748B)
                                            )
                                        }
                                    }
                                    TextButton(onClick = { navController.navigate(Routes.PAY_NEW_BILL) }) {
                                        Text(
                                            "+ New Split",
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF2563EB),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            pendingBills.take(3).forEachIndexed { idx, bill ->
                                if (idx > 0) Spacer(Modifier.height(10.dp))
                                ObligationCard(
                                    title = bill.name,
                                    subtitle = "${bill.memberCount} members • ",
                                    highlightedText = bill.date,
                                    amountStr = if (isBalanceHidden) "₱ •••••" else "₱ ${String.format("%,.2f", bill.yourShare)}",
                                    statusStr = "Pending Pay",
                                    icon = Icons.Filled.Receipt,
                                    iconBgColor = Color(0xFFF3E8FF),
                                    iconColor = Color(0xFF8B5CF6),
                                    onClick = { navController.navigate(Routes.billDetail(bill.id)) }
                                )
                            }
                        }
                    }
                }

                // ── RECENT ACTIVITY SECTION WITH SEARCH BAR ─────────
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .animateContentSize()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Recent Activity",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                "View All",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2563EB),
                                modifier = Modifier.clickable { navController.navigate(Routes.ALL_ACTIVITY) }
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        // Always-visible Search Bar
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search activity by name, type, or amount...", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = Color(0xFF64748B))
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Color(0xFF64748B))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                                focusedBorderColor = Color(0xFF2563EB),
                                unfocusedBorderColor = Color(0xFFE2E8F0),
                                focusedTextColor = Color(0xFF0F172A),
                                unfocusedTextColor = Color(0xFF0F172A)
                            )
                        )
                    }
                }

                if (isLoadingActivities) {
                    item { ActivityShimmer() }
                } else if (filteredActivities.isEmpty()) {
                    item {
                        if (searchQuery.isNotBlank()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp, horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.SearchOff,
                                        contentDescription = null,
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "No activities match \"$searchQuery\".",
                                        fontSize = 13.sp,
                                        color = Color(0xFF64748B),
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(onClick = { searchQuery = "" }) {
                                        Text("Clear Search", fontWeight = FontWeight.Bold, color = Color(0xFF2563EB))
                                    }
                                }
                            }
                        } else {
                            EmptyActivity()
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredActivities,
                        key = { idx, item -> "${item.referenceId}_${item.timestamp}_$idx" }
                    ) { idx, activity ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem()
                        ) {
                            ActivityRow(
                                activity = activity,
                                index = idx,
                                isHidden = isBalanceHidden,
                                onClick = { selectedActivity = activity }
                            )
                        }
                    }
                }

                item {
                    Text(
                        "Spend · Save · Score · Together",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                        letterSpacing = 1.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
            }
        }
    }

    selectedActivity?.let { activity ->
        ReceiptDialog(
            activity = activity,
            onDismiss = { selectedActivity = null }
        )
    }
}

// ── Quick Action Tile Helper ──────────────────────────────────────
@Composable
private fun QuickActionTile(
    modifier: Modifier = Modifier,
    label: String,
    icon: ImageVector,
    iconBackground: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF1E293B),
            maxLines = 1
        )
    }
}

// ── Obligation Card Helper ────────────────────────────────────────
@Composable
private fun ObligationCard(
    title: String,
    subtitle: String,
    highlightedText: String,
    amountStr: String,
    statusStr: String,
    icon: ImageVector,
    iconBgColor: Color,
    iconColor: Color,
    onClick: () -> Unit
) {
    val (cleanTitle, category) = remember(title) {
        parseCategorizedTitle(title)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconBgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(22.dp))
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    cleanTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                if (!category.isNullOrBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        category,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF475569)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(subtitle, fontSize = 11.sp, color = Color(0xFF64748B))
                    if (highlightedText.isNotEmpty()) {
                        Text(highlightedText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF97316))
                    }
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    amountStr,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    statusStr,
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }
        }
    }
}

// ── Activity Row ──────────────────────────────────────────────────
@Composable
private fun ActivityRow(
    activity: HomeActivity,
    index: Int,
    isHidden: Boolean = false,
    onClick: () -> Unit = {}
) {
    val accent = when (activity.module) {
        "Pay" -> Color(0xFF2563EB)
        "Circle" -> Color(0xFFF59E0B)
        "Wallet" -> Color(0xFF10B981)
        else -> Color(0xFF64748B)
    }
    val icon = when (activity.module) {
        "Pay" -> Icons.Filled.Receipt
        "Circle" -> Icons.Filled.Groups
        "Wallet" -> Icons.Filled.AccountBalanceWallet
        else -> Icons.Filled.Info
    }
    val (cleanTitle, category) = remember(activity.title) {
        parseCategorizedTitle(activity.title)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    cleanTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                if (!category.isNullOrBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        category,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF475569)
                    )
                }
                Spacer(Modifier.height(1.dp))
                Text(
                    activity.subtitle.replace("[", "").replace("]", ""),
                    fontSize = if (category != null) 11.sp else 12.sp,
                    color = Color(0xFF64748B)
                )
                val isStellarHash = activity.referenceId.length == 64 &&
                    activity.referenceId.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                if (isStellarHash) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Stellar Testnet Tx • ${activity.referenceId.take(8)}...${activity.referenceId.takeLast(6)}",
                        fontSize = 10.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF2563EB)
                    )
                }
            }
            Text(
                if (isHidden) "₱ •••••" else activity.amount,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (activity.isPositive) Color(0xFF10B981) else Color(0xFF0F172A)
            )
        }
    }
}

// ── Activity Shimmer ──────────────────────────────────────────────
@Composable
private fun ActivityShimmer() {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(3) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFE2E8F0))
            )
        }
    }
}

// ── Empty Activity State ──────────────────────────────────────────
@Composable
private fun EmptyActivity() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                "No recent activity yet.",
                fontSize = 14.sp,
                color = Color(0xFF64748B),
                textAlign = TextAlign.Center
            )
        }
    }
}
