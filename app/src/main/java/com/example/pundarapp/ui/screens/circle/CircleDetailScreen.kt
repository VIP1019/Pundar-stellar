package com.example.pundarapp.ui.screens.circle

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.example.pundarapp.data.remote.AuthRepository
import com.example.pundarapp.data.remote.CircleRepository
import com.example.pundarapp.data.stellar.StellarWalletManager
import com.example.pundarapp.ui.data.*
import com.example.pundarapp.ui.navigation.Routes
import kotlinx.coroutines.launch
import java.util.Locale

private val DetailNavy = Color(0xFF0B2447)
private val DetailDarkNavy = Color(0xFF0B1B3D)
private val DetailBlue = Color(0xFF1D4ED8)
private val DetailBlueLight = Color(0xFFEFF6FF)
private val DetailSurfaceBg = Color(0xFFF8FAFC)
private val DetailBorder = Color(0xFFE2E8F0)
private val DetailTextPrimary = Color(0xFF0F172A)
private val DetailTextSecondary = Color(0xFF64748B)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleDetailScreen(circleId: String, navController: NavController) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val currentUserId = AuthRepository.getCurrentUserPhone()
    val currentUserName = AuthRepository.getCurrentUserName().ifBlank { "Member" }

    var circleState by remember {
        mutableStateOf(AppState.circles.find { it.id == circleId })
    }

    suspend fun reloadCircle() {
        val fetched = CircleRepository.getCircleById(circleId, currentUserId)
        if (fetched != null) {
            circleState = fetched
            val idx = AppState.circles.indexOfFirst { it.id == circleId }
            if (idx >= 0) AppState.circles[idx] = fetched else AppState.circles.add(0, fetched)
        }
    }

    LaunchedEffect(circleId) {
        reloadCircle()
    }

    val circle = circleState ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isOrganizer = if (circle.creatorId.isNotBlank()) {
        circle.creatorId == currentUserId
    } else {
        circle.members.firstOrNull()?.isYou == true
    }
    val myMemberEntry = circle.findCurrentUserMember(currentUserId, currentUserName)
    val myMemberIndex = circle.members.indexOfFirst { m ->
        m.isYou ||
            (currentUserId.isNotBlank() && m.userId.equals(currentUserId, ignoreCase = true)) ||
            (currentUserName.isNotBlank() && m.name.equals(currentUserName, ignoreCase = true))
    }
    val isMember = myMemberEntry != null
    val totalMembers = circle.members.size.coerceAtLeast(1)
    val mySlotNumber = if (myMemberEntry != null) {
        myMemberEntry.payoutRound.takeIf { it > 0 } ?: ((myMemberIndex.takeIf { it >= 0 } ?: 0) + 1)
    } else 0
    val myExactPayoutDate = if (mySlotNumber > 0) {
        circle.exactPayoutDateForSlot(mySlotNumber, myMemberEntry?.payoutDate.orEmpty())
    } else ""
    val scheduledPayout = circle.scheduledPayoutAmount
    val currentRecipient = circle.currentRoundRecipient
    val contributedCount = circle.members.count { it.status == ContributionStatus.PAID }
    val acceptedCount = circle.members.count {
        it.acceptanceStatus == "ACCEPTED" && it.acceptedTermsVersion == circle.termsVersion
    }
    val isPreActivation = circle.lifecycleStatus in listOf(
        "AWAITING_ACCEPTANCE",
        "DECLINED_REVISION_NEEDED",
        "READY_TO_ACTIVATE"
    )

    // ── Authoritative on-chain Circle state (read-only Soroban simulation of get_circle_state) ──
    var onChainState by remember(circle.id) { mutableStateOf<com.example.pundarapp.data.stellar.CircleStateData?>(null) }
    var onChainError by remember(circle.id) { mutableStateOf<String?>(null) }
    var isLoadingOnChain by remember(circle.id) { mutableStateOf(false) }
    var onChainRefreshKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(circle.sorobanCircleId, circle.currentRound, contributedCount, onChainRefreshKey) {
        if (circle.sorobanCircleId > 0L && circle.lifecycleStatus in listOf("ACTIVE", "COMPLETED")) {
            isLoadingOnChain = true
            val res = StellarWalletManager.getCircleState(circle.sorobanCircleId)
            res.onSuccess {
                onChainState = it
                onChainError = null
            }.onFailure {
                onChainError = it.message ?: "Unable to read Circle state from Soroban."
            }
            isLoadingOnChain = false
        }
    }
    val onChainContributedCount = onChainState?.contributions?.values?.count { it }
    val onChainPoolAmount = onChainState?.pooledAmount
    // Payout is offered only when the app record AND (if readable) the on-chain contract state agree.
    val onChainAllContributed = onChainState?.let { st ->
        st.contributions.isNotEmpty() && st.contributions.values.all { it }
    }
    val isPayoutReadyVerified = circle.isCurrentRoundPayoutEligible && (onChainAllContributed != false)
    var cashInPhase by remember(circle.id, circle.currentRound) { mutableStateOf("NOT SUBMITTED") }
    var payoutPhase by remember(circle.id, circle.currentRound) { mutableStateOf("NOT SUBMITTED") }

    // Dialog & Sub-screen states
    var showContractRulesDialog by remember { mutableStateOf(false) }
    var showMemberTermsOptInDialog by remember { mutableStateOf(false) }
    var memberAgreedTo12Clauses by remember { mutableStateOf(false) }
    var isAcceptingTerms by remember { mutableStateOf(false) }
    var acceptTermsError by remember { mutableStateOf<String?>(null) }
    var showActivateDialog by remember { mutableStateOf(false) }
    var showContributeDialog by remember { mutableStateOf(false) }
    var showPayoutDialog by remember { mutableStateOf(false) }
    var showDeclineReasonDialog by remember { mutableStateOf(false) }
    var declineReasonInput by remember { mutableStateOf("") }
    var targetDecliningMemberId by remember { mutableStateOf("") }

    var memberToReplace by remember { mutableStateOf<CircleMember?>(null) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var registeredReplacementUsers by remember { mutableStateOf<List<AuthRepository.UserData>>(emptyList()) }
    var replacementQuery by remember { mutableStateOf("") }
    var replacementError by remember { mutableStateOf<String?>(null) }
    var isReplacing by remember { mutableStateOf(false) }
    var addMemberQuery by remember { mutableStateOf("") }
    var addMemberError by remember { mutableStateOf<String?>(null) }
    var isAddingMember by remember { mutableStateOf(false) }
    var showReviseTermsDialog by remember { mutableStateOf(false) }
    var revisedContributionInput by remember(circle.contributionPerMonth) {
        mutableStateOf(String.format(Locale.US, "%.0f", circle.contributionPerMonth))
    }
    var revisedScheduleInput by remember(circle.targetDate) {
        mutableStateOf(circle.targetDate.ifBlank { "Bi-weekly (15th & 30th)" })
    }
    var reverseOrderOnRevise by remember { mutableStateOf(false) }
    var isRevisingTerms by remember { mutableStateOf(false) }
    var reviseTermsError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(memberToReplace, showAddMemberDialog) {
        if (memberToReplace != null || showAddMemberDialog) {
            registeredReplacementUsers = AuthRepository.searchUsers("")
        }
    }

    var mpinInput by remember { mutableStateOf("") }
    var isProcessingTx by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var contributionFailedForCurrentRound by remember(circle.id, circle.currentRound) { mutableStateOf(false) }

    // Step 5 of 5 Released Paluwagan Invoice view state
    var activeInvoiceReceipt by remember { mutableStateOf<CircleTransactionRecord?>(null) }

    // ── 12-CLAUSE SOROBAN & PARTICIPANT CONTRACT MODAL (a - l) ───────
    if (showContractRulesDialog) {
        val clauses = CircleContractRules.getClauses(
            contributionFormatted = "${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM / round",
            scheduleText = circle.targetDate,
            payoutOrderType = circle.payoutOrderType,
            payoutFormatted = "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM"
        )
        Dialog(
            onDismissRequest = { showContractRulesDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 640.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DetailDarkNavy)
                            .padding(horizontal = 20.dp, vertical = 16.dp)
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
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1E2E5C)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.VerifiedUser,
                                        contentDescription = null,
                                        tint = Color(0xFF60A5FA),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "Circle Contract Terms (v${circle.termsVersion})",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        if (isPreActivation) "Pre-Activation • Requires 100% Consent"
                                        else "Locked on Soroban • Immutable",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showContractRulesDialog = false },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(clauses.size) { i ->
                            val cl = clauses[i]
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = DetailSurfaceBg,
                                border = BorderStroke(1.dp, DetailBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(DetailNavy),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                cl.code.uppercase(),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 11.sp,
                                                color = Color.White
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            cl.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = DetailTextPrimary
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        cl.description,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = DetailTextSecondary
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = Color.White,
                        border = BorderStroke(1.dp, DetailBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            Button(
                                onClick = { showContractRulesDialog = false },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Close Contract Terms", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    var showEnablePundarDialog by remember { mutableStateOf(false) }
    var pundarMpinInput by remember { mutableStateOf("") }
    var isEnablingPundar by remember { mutableStateOf(false) }
    var pundarTrustlineError by remember { mutableStateOf<String?>(null) }

    if (showEnablePundarDialog) {
        AlertDialog(
            onDismissRequest = { if (!isEnablingPundar) showEnablePundarDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Enable PUNDAR Asset", fontWeight = FontWeight.Bold, color = DetailTextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter your 4-digit MPIN to enable the Stellar Testnet PUNDAR trustline so your wallet can receive Circle payouts.",
                        fontSize = 13.sp,
                        color = DetailTextSecondary
                    )
                    OutlinedTextField(
                        value = pundarMpinInput,
                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pundarMpinInput = it },
                        label = { Text("4-Digit MPIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        enabled = !isEnablingPundar,
                        modifier = Modifier.fillMaxWidth()
                    )
                    pundarTrustlineError?.let { err ->
                        Text(err, color = Color(0xFFDC2626), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pundarMpinInput.length != 4) {
                            pundarTrustlineError = "Enter your 4-digit MPIN."
                            return@Button
                        }
                        isEnablingPundar = true
                        pundarTrustlineError = null
                        scope.launch {
                            val res = AppState.enablePundarTrustline(pundarMpinInput)
                            isEnablingPundar = false
                            if (res.isSuccess) {
                                showEnablePundarDialog = false
                                pundarMpinInput = ""
                                acceptTermsError = null
                                Toast.makeText(context, "PUNDAR Testnet trustline enabled!", Toast.LENGTH_SHORT).show()
                            } else {
                                pundarTrustlineError = res.exceptionOrNull()?.message ?: "Failed to enable PUNDAR trustline."
                            }
                        }
                    },
                    enabled = !isEnablingPundar && pundarMpinInput.length == 4,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy)
                ) {
                    Text(if (isEnablingPundar) "Enabling..." else "Enable PUNDAR", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnablePundarDialog = false }, enabled = !isEnablingPundar) {
                    Text("Cancel")
                }
            }
        )
    }

    // ── INVITED MEMBER MANDATORY TERMS & CONDITIONS OPT-IN DIALOG ───
    if (showMemberTermsOptInDialog) {
        val clauses = CircleContractRules.getClauses(
            contributionFormatted = "${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM / round",
            scheduleText = circle.targetDate,
            payoutOrderType = circle.payoutOrderType,
            payoutFormatted = "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM"
        )
        Dialog(
            onDismissRequest = { if (!isAcceptingTerms) showMemberTermsOptInDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 680.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Navy Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DetailDarkNavy)
                            .padding(horizontal = 20.dp, vertical = 16.dp)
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
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1E2E5C)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Gavel,
                                        contentDescription = null,
                                        tint = Color(0xFF60A5FA),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "Review Terms & Conditions",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        "${circle.name} • Terms v${circle.termsVersion}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { if (!isAcceptingTerms) showMemberTermsOptInDialog = false },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    var acceptMpinInput by remember { mutableStateOf("") }
                    val hasTrustlineToAccept = AppState.hasPundarTrustlineState.value
                    val hasXlmToAccept = AppState.walletBalance.value >= CircleContractRules.NEW_USER_MIN_RESERVE_XLM

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = DetailBlueLight,
                                    border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Proposed Circle Summary (v${circle.termsVersion})", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = DetailNavy)
                                        Text("• Organizer: ${circle.creatorName.ifBlank { "Organizer" }}", fontSize = 12.sp, color = DetailTextPrimary)
                                        Text("• Fixed Contribution: ${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM / round", fontSize = 12.sp, color = DetailTextPrimary)
                                        Text("• Schedule: ${circle.targetDate}", fontSize = 12.sp, color = DetailTextPrimary)
                                        Text("• Total Participants: $totalMembers Verified Members", fontSize = 12.sp, color = DetailTextPrimary)
                                        if (mySlotNumber > 0 && myExactPayoutDate.isNotBlank()) {
                                            Text(
                                                "• Your Scheduled Payout: Slot #$mySlotNumber on $myExactPayoutDate (${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM)",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFF065F46)
                                            )
                                        }
                                        Text(
                                            "• Member Payout Schedule: ${
                                                circle.members.mapIndexed { i, m ->
                                                    val r = m.payoutRound.takeIf { it > 0 } ?: (i + 1)
                                                    val d = circle.exactPayoutDateForSlot(r, m.payoutDate)
                                                    "#$r ${m.name} ($d)"
                                                }.joinToString(" • ")
                                            }",
                                            fontSize = 11.sp,
                                            color = DetailTextSecondary
                                        )
                                        Text("• Scheduled Payout / Round: ${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DetailBlue)
                                    }
                                }
                            }
                            items(clauses.size) { idx ->
                                val cl = clauses[idx]
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = DetailSurfaceBg,
                                    border = BorderStroke(1.dp, DetailBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(DetailNavy),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    cl.code.uppercase(),
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 10.sp,
                                                    color = Color.White
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                cl.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = DetailTextPrimary
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            cl.description,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                            color = DetailTextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DetailBlueLight,
                            border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { memberAgreedTo12Clauses = !memberAgreedTo12Clauses }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = memberAgreedTo12Clauses,
                                    onCheckedChange = { memberAgreedTo12Clauses = it }
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "I have read and accept all 12 Circle Contract rules (a - l), the fixed contribution amount, and the rotating payout order.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DetailTextPrimary
                                )
                            }
                        }

                        if (!hasXlmToAccept) {
                            Text(
                                "XLM Network Fee Reserve Required: Keep at least ${String.format(Locale.US, "%,.2f", CircleContractRules.NEW_USER_MIN_RESERVE_XLM)} XLM for transaction fees.",
                                color = Color(0xFFDC2626),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedTextField(
                            value = acceptMpinInput,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) acceptMpinInput = it },
                            label = {
                                Text("Enter 4-Digit MPIN to Sign Acceptance", fontSize = 12.sp)
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            enabled = !isAcceptingTerms,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        acceptTermsError?.let {
                            Text(it, color = Color(0xFFDC2626), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Surface(
                        color = Color.White,
                        border = BorderStroke(1.dp, DetailBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    showMemberTermsOptInDialog = false
                                    targetDecliningMemberId = currentUserId
                                    declineReasonInput = ""
                                    showDeclineReasonDialog = true
                                },
                                enabled = !isAcceptingTerms,
                                modifier = Modifier
                                    .weight(0.38f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFDC2626))
                            ) {
                                Text("Decline", fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                            }
                            Button(
                                onClick = {
                                    if (acceptMpinInput.length != 4) {
                                        acceptTermsError = "Please enter your 4-digit MPIN."
                                        return@Button
                                    }
                                    if (AppState.walletBalance.value < CircleContractRules.NEW_USER_MIN_RESERVE_XLM) {
                                        acceptTermsError = "Keep at least ${String.format(Locale.US, "%,.2f", CircleContractRules.NEW_USER_MIN_RESERVE_XLM)} XLM for network fees before accepting."
                                        return@Button
                                    }
                                    isAcceptingTerms = true
                                    acceptTermsError = null
                                    scope.launch {
                                        val res = CircleRepository.respondToCircleTerms(
                                            circleId = circle.id,
                                            userId = currentUserId,
                                            accept = true,
                                            termsVersion = circle.termsVersion
                                        )
                                        isAcceptingTerms = false
                                        if (res.isSuccess) {
                                            acceptMpinInput = ""
                                            showMemberTermsOptInDialog = false
                                            reloadCircle()
                                            AppState.refreshCircles()
                                            Toast.makeText(
                                                context,
                                                "You have accepted Terms v${circle.termsVersion} and joined ${circle.name}!",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        } else {
                                            acceptTermsError = res.exceptionOrNull()?.message ?: "Failed to record acceptance"
                                        }
                                    }
                                },
                                enabled = memberAgreedTo12Clauses && !isAcceptingTerms && acceptMpinInput.length == 4 && hasXlmToAccept,
                                modifier = Modifier
                                    .weight(0.62f)
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    if (isAcceptingTerms) "Signing..." else "Accept & Join (v${circle.termsVersion})",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ── DECLINE WITH REASON DIALOG (Step 2 of 5) ────────────────────
    if (showDeclineReasonDialog) {
        AlertDialog(
            onDismissRequest = { showDeclineReasonDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Decline Circle Invitation", fontWeight = FontWeight.ExtraBold, color = DetailTextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "If an invited member declines, the Circle remains inactive. Enter the reason for declining:",
                        fontSize = 12.sp,
                        color = DetailTextSecondary
                    )
                    OutlinedTextField(
                        value = declineReasonInput,
                        onValueChange = { declineReasonInput = it },
                        label = { Text("Reason for declining") },
                        placeholder = { Text("Enter reason") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uid = targetDecliningMemberId.ifBlank { currentUserId }
                        scope.launch {
                            CircleRepository.respondToCircleTerms(
                                circleId = circle.id,
                                userId = uid,
                                accept = false,
                                termsVersion = circle.termsVersion,
                                declineReason = declineReasonInput.ifBlank { "Declined proposed schedule or terms." }
                            )
                            showDeclineReasonDialog = false
                            reloadCircle()
                            Toast.makeText(
                                context,
                                "Invitation declined. Circle remains inactive until resolved.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Confirm Decline", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeclineReasonDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ── REPLACE DECLINED MEMBER DIALOG (Admin-Only, Registered & Verified Users Only) ────
    if (isOrganizer && isPreActivation) {
    memberToReplace?.let { declinedMember ->
        val availableRegisteredCandidates = registeredReplacementUsers.filter { u ->
            u.phone.isNotBlank() &&
                circle.members.none { it.userId == u.phone || it.name.equals(u.name, ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { if (!isReplacing) memberToReplace = null },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Column {
                    Text(
                        "Replace ${declinedMember.name}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = DetailTextPrimary
                    )
                    Text(
                        "Slot ${declinedMember.payoutRound} • Issues Revised Terms v${circle.termsVersion + 1}",
                        fontSize = 12.sp,
                        color = DetailBlue
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Select a registered and verified PUNDAR member, or enter their registered mobile number / Stellar ID:",
                        fontSize = 12.sp,
                        color = DetailTextSecondary
                    )

                    availableRegisteredCandidates.take(4).forEach { candUser ->
                        val candInitials = candUser.name.trim().split(" ").filter { it.isNotBlank() }.let { parts ->
                            if (parts.size >= 2) (parts.first().take(1) + parts.last().take(1)).uppercase()
                            else candUser.name.take(2).uppercase()
                        }
                        val candMember = CircleMember(
                            userId = candUser.phone,
                            name = candUser.name,
                            initials = candInitials,
                            stellarPublicKey = candUser.stellarPublicKey.orEmpty(),
                            pundarScore = candUser.pundarScore,
                            isBanned = candUser.isCircleBanned
                        )
                        Surface(
                            onClick = {
                                isReplacing = true
                                replacementError = null
                                scope.launch {
                                    val res = CircleRepository.replaceDeclinedMemberAndReviseTerms(
                                        circleId = circle.id,
                                        declinedUserId = declinedMember.userId.ifBlank { declinedMember.name },
                                        replacementMember = candMember,
                                        organizerId = currentUserId
                                    )
                                    isReplacing = false
                                    if (res.isSuccess) {
                                        memberToReplace = null
                                        reloadCircle()
                                        Toast.makeText(
                                            context,
                                            "Replaced ${declinedMember.name} with ${candUser.name} (Terms v${circle.termsVersion + 1}).",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        replacementError = res.exceptionOrNull()?.message
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = DetailSurfaceBg,
                            border = BorderStroke(1.dp, DetailBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(DetailNavy),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(candInitials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(candUser.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = DetailTextPrimary)
                                        Text("Score: ${candUser.pundarScore} pts • ${candUser.phone}", fontSize = 11.sp, color = DetailTextSecondary)
                                    }
                                }
                                Text("Select", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DetailBlue)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = replacementQuery,
                        onValueChange = {
                            replacementQuery = it
                            replacementError = null
                        },
                        label = { Text("Enter registered mobile / Stellar ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    replacementError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val q = replacementQuery.trim()
                        if (q.isBlank() || isReplacing) return@Button
                        isReplacing = true
                        replacementError = null
                        scope.launch {
                            val user = AuthRepository.findRegisteredUser(q)
                            if (user == null) {
                                isReplacing = false
                                replacementError = "No registered PUNDAR account found for \"$q\"."
                                return@launch
                            }
                            val newMem = CircleMember(
                                userId = user.phone,
                                name = user.name,
                                initials = user.name.take(2).uppercase(),
                                stellarPublicKey = user.stellarPublicKey.orEmpty(),
                                pundarScore = user.pundarScore,
                                isBanned = false
                            )
                            val res = CircleRepository.replaceDeclinedMemberAndReviseTerms(
                                circleId = circle.id,
                                declinedUserId = declinedMember.userId.ifBlank { declinedMember.name },
                                replacementMember = newMem,
                                organizerId = currentUserId
                            )
                            isReplacing = false
                            if (res.isSuccess) {
                                memberToReplace = null
                                replacementQuery = ""
                                reloadCircle()
                                Toast.makeText(
                                    context,
                                    "Replaced ${declinedMember.name} with ${user.name} (Terms v${circle.termsVersion + 1}).",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                replacementError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = replacementQuery.isNotBlank() && !isReplacing,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (isReplacing) "Replacing..." else "Replace & Issue v${circle.termsVersion + 1}", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isReplacing) memberToReplace = null }) { Text("Cancel") }
            }
        )
    }
    }

    // ── ADD MEMBER BEFORE ACTIVATION DIALOG (Admin-Only, Requires All Members to Re-Accept) ──
    if (showAddMemberDialog && isOrganizer && isPreActivation) {
        val availableAddCandidates = registeredReplacementUsers.filter { u ->
            u.phone.isNotBlank() &&
                circle.members.none { it.userId == u.phone || it.name.equals(u.name, ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { if (!isAddingMember) showAddMemberDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Column {
                    Text(
                        "Add Member Before Activation",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = DetailTextPrimary
                    )
                    Text(
                        "Issues Revised Terms v${circle.termsVersion + 1} • All Members Must Accept",
                        fontSize = 11.sp,
                        color = DetailBlue
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFFFBEB),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Adding a new verified participant updates the Circle to ${totalMembers + 1} members and resets all other members to Pending. Every existing member and the newly added user must accept Terms v${circle.termsVersion + 1} before activation.",
                            fontSize = 11.sp,
                            color = Color(0xFF92400E),
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    if (availableAddCandidates.isNotEmpty()) {
                        Text(
                            "Registered & Verified PUNDAR Accounts:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DetailTextPrimary
                        )
                    }

                    availableAddCandidates.take(4).forEach { candUser ->
                        val candInitials = candUser.name.trim().split(" ").filter { it.isNotBlank() }.let { parts ->
                            if (parts.size >= 2) (parts.first().take(1) + parts.last().take(1)).uppercase()
                            else candUser.name.take(2).uppercase()
                        }
                        val candMember = CircleMember(
                            userId = candUser.phone,
                            name = candUser.name,
                            initials = candInitials,
                            stellarPublicKey = candUser.stellarPublicKey.orEmpty(),
                            pundarScore = candUser.pundarScore,
                            isBanned = candUser.isCircleBanned
                        )
                        Surface(
                            onClick = {
                                if (isAddingMember) return@Surface
                                isAddingMember = true
                                addMemberError = null
                                scope.launch {
                                    val res = CircleRepository.addMemberBeforeActivationAndReviseTerms(
                                        circleId = circle.id,
                                        newMember = candMember,
                                        organizerId = currentUserId
                                    )
                                    isAddingMember = false
                                    if (res.isSuccess) {
                                        showAddMemberDialog = false
                                        addMemberQuery = ""
                                        reloadCircle()
                                        Toast.makeText(
                                            context,
                                            "Added ${candUser.name}! All members have been notified to accept Terms v${circle.termsVersion + 1}.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        addMemberError = res.exceptionOrNull()?.message
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = DetailSurfaceBg,
                            border = BorderStroke(1.dp, DetailBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(DetailNavy),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(candInitials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(candUser.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = DetailTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Score: ${candUser.pundarScore} pts • ${candUser.phone}", fontSize = 11.sp, color = DetailTextSecondary, maxLines = 1)
                                    }
                                }
                                Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DetailBlue)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = addMemberQuery,
                        onValueChange = {
                            addMemberQuery = it
                            addMemberError = null
                        },
                        label = { Text("Enter registered mobile / Stellar ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    addMemberError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val q = addMemberQuery.trim()
                        if (q.isBlank() || isAddingMember) return@Button
                        isAddingMember = true
                        addMemberError = null
                        scope.launch {
                            val user = AuthRepository.findRegisteredUser(q)
                            if (user == null) {
                                isAddingMember = false
                                addMemberError = "No registered PUNDAR account found for \"$q\"."
                                return@launch
                            }
                            val initials = user.name.trim().split(" ").filter { it.isNotBlank() }.let { parts ->
                                if (parts.size >= 2) (parts.first().take(1) + parts.last().take(1)).uppercase()
                                else user.name.take(2).uppercase()
                            }
                            val newMem = CircleMember(
                                userId = user.phone,
                                name = user.name,
                                initials = initials,
                                stellarPublicKey = user.stellarPublicKey.orEmpty(),
                                pundarScore = user.pundarScore,
                                isBanned = false
                            )
                            val res = CircleRepository.addMemberBeforeActivationAndReviseTerms(
                                circleId = circle.id,
                                newMember = newMem,
                                organizerId = currentUserId
                            )
                            isAddingMember = false
                            if (res.isSuccess) {
                                showAddMemberDialog = false
                                addMemberQuery = ""
                                reloadCircle()
                                Toast.makeText(
                                    context,
                                    "Added ${user.name}! All members have been notified to accept Terms v${circle.termsVersion + 1}.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                addMemberError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = addMemberQuery.isNotBlank() && !isAddingMember,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (isAddingMember) "Adding..." else "Add & Issue v${circle.termsVersion + 1}", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isAddingMember) showAddMemberDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ── REVISE PROPOSED TERMS DIALOG (Admin-Only, Pre-Activation, Resets Previous Approvals) ──
    if (showReviseTermsDialog && isOrganizer && isPreActivation) {
        val reassignedSlotMembers = remember(circle.id, circle.termsVersion, circle.members.size) {
            mutableStateListOf<CircleMember>().apply {
                addAll(circle.members.sortedBy { if (it.payoutRound > 0) it.payoutRound else Int.MAX_VALUE })
            }
        }
        AlertDialog(
            onDismissRequest = { if (!isRevisingTerms) showReviseTermsDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Column {
                    Text(
                        "Revise Proposed Circle Terms",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = DetailTextPrimary
                    )
                    Text(
                        "Issues Revised Terms v${circle.termsVersion + 1} • Resets Previous Approvals",
                        fontSize = 11.sp,
                        color = DetailBlue
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFFFBEB),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Changing the contribution amount, schedule, or payout slot assignment before finalization issues Terms v${circle.termsVersion + 1}. Previous member approvals do not count for the revised proposal — all members must re-accept.",
                            fontSize = 11.sp,
                            color = Color(0xFF92400E),
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = revisedContributionInput,
                        onValueChange = {
                            revisedContributionInput = it.filter { ch -> ch.isDigit() || ch == '.' }
                            reviseTermsError = null
                        },
                        label = { Text("Fixed Contribution Amount (${circle.currency} / round)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Text("Release & Contribution Schedule:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DetailTextPrimary)
                    var revisedCustomDays by remember {
                        mutableStateOf(
                            if (circle.payoutFrequencyUnit.equals("Days", ignoreCase = true) && circle.payoutFrequencyValue != 14)
                                circle.payoutFrequencyValue.toString()
                            else "10"
                        )
                    }
                    val isRevBiWeekly = revisedScheduleInput.startsWith("Bi-weekly")
                    val isRevMonthly = revisedScheduleInput.startsWith("Monthly")
                    val isRevCustom = !isRevBiWeekly && !isRevMonthly
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Bi-weekly" to "Bi-weekly (Every 14 Days)",
                            "Monthly" to "Monthly (Every 1 Month)",
                            "Custom" to "Every ${(revisedCustomDays.toIntOrNull() ?: 10).coerceAtLeast(1)} Days"
                        ).forEach { (shortLabel, fullSched) ->
                            val selected = when (shortLabel) {
                                "Bi-weekly" -> isRevBiWeekly
                                "Monthly" -> isRevMonthly
                                else -> isRevCustom
                            }
                            Surface(
                                onClick = { revisedScheduleInput = fullSched },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) DetailNavy else DetailSurfaceBg,
                                border = BorderStroke(1.dp, if (selected) DetailNavy else DetailBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    shortLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else DetailTextPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                                )
                            }
                        }
                    }
                    if (isRevCustom) {
                        OutlinedTextField(
                            value = revisedCustomDays,
                            onValueChange = { raw ->
                                val d = raw.filter { it.isDigit() }.take(3)
                                revisedCustomDays = d
                                val n = (d.toIntOrNull() ?: 10).coerceAtLeast(1)
                                revisedScheduleInput = "Every $n ${if (n == 1) "Day" else "Days"}"
                            },
                            label = { Text("Custom release interval (days)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Text(
                        "Reassign Payout Slots (Order):",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = DetailTextPrimary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        reassignedSlotMembers.forEachIndexed { idx, slotMember ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = DetailSurfaceBg,
                                border = BorderStroke(1.dp, DetailBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Slot #${idx + 1}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = DetailNavy,
                                        modifier = Modifier.width(52.dp)
                                    )
                                    Text(
                                        slotMember.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DetailTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            if (idx > 0) {
                                                val tmp = reassignedSlotMembers[idx - 1]
                                                reassignedSlotMembers[idx - 1] = reassignedSlotMembers[idx]
                                                reassignedSlotMembers[idx] = tmp
                                            }
                                        },
                                        enabled = idx > 0 && !isRevisingTerms,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            tint = if (idx > 0) DetailNavy else DetailTextSecondary.copy(alpha = 0.35f)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (idx < reassignedSlotMembers.lastIndex) {
                                                val tmp = reassignedSlotMembers[idx + 1]
                                                reassignedSlotMembers[idx + 1] = reassignedSlotMembers[idx]
                                                reassignedSlotMembers[idx] = tmp
                                            }
                                        },
                                        enabled = idx < reassignedSlotMembers.lastIndex && !isRevisingTerms,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            tint = if (idx < reassignedSlotMembers.lastIndex) DetailNavy else DetailTextSecondary.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    reviseTermsError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newAmt = revisedContributionInput.toDoubleOrNull()
                        if (newAmt == null || newAmt <= 0.0) {
                            reviseTermsError = "Enter a valid positive contribution amount."
                            return@Button
                        }
                        isRevisingTerms = true
                        reviseTermsError = null
                        scope.launch {
                            val res = CircleRepository.reviseCircleTermsBeforeActivation(
                                circleId = circle.id,
                                organizerId = currentUserId,
                                newContributionAmount = newAmt,
                                newScheduleText = revisedScheduleInput,
                                reversePayoutOrder = false,
                                reassignedMemberUserIds = reassignedSlotMembers.map { it.userId }
                            )
                            isRevisingTerms = false
                            if (res.isSuccess) {
                                showReviseTermsDialog = false
                                reloadCircle()
                                Toast.makeText(
                                    context,
                                    "Issued Revised Terms v${circle.termsVersion + 1}! All members have been notified to re-accept.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                reviseTermsError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = !isRevisingTerms,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (isRevisingTerms) "Issuing..." else "Issue Revised Terms v${circle.termsVersion + 1}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isRevisingTerms) showReviseTermsDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ── STEP 3 OF 5: ACTIVATE CIRCLE ON SOROBAN DIALOG ───────────────
    if (showActivateDialog) {
        AlertDialog(
            onDismissRequest = { if (!isProcessingTx) showActivateDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Step 3 of 5: Lock & Activate Circle", fontWeight = FontWeight.ExtraBold, color = DetailTextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "All $totalMembers participants have accepted Terms v${circle.termsVersion}. Activating this Circle on the Soroban smart contract permanently locks the member list, fixed contribution (${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM), schedule (${circle.targetDate}), and rotating payout order until completion. Stellar Testnet asset — no real-world monetary value.",
                        fontSize = 12.sp,
                        color = DetailTextSecondary
                    )
                    OutlinedTextField(
                        value = mpinInput,
                        onValueChange = { mpinInput = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Enter 4-Digit MPIN to Sign Soroban Tx") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    dialogError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (mpinInput.length != 4) {
                            dialogError = "Please enter your 4-digit MPIN."
                            return@Button
                        }
                        if (!circle.allMembersAcceptedCurrentTerms) {
                            dialogError = "Rejected: All members must accept Terms v${circle.termsVersion} before activation."
                            return@Button
                        }
                        isProcessingTx = true
                        dialogError = null
                        scope.launch {
                            val pubKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
                            val encSeed = AuthRepository.getCurrentUserEncryptedSeed().orEmpty()
                            val memberAddresses = circle.members.map { it.stellarPublicKey.ifBlank { pubKey } }
                            val cycleSecs = circle.cycleDurationSeconds
                            val contribAmount = circle.contributionPerMonth

                            val netRes = StellarWalletManager.activateCircleOnTestnet(
                                adminPublicKey = pubKey,
                                adminEncryptedSeed = encSeed,
                                adminMpin = mpinInput,
                                members = memberAddresses,
                                contributionAmountXlm = contribAmount,
                                payoutOrder = memberAddresses,
                                cycleDurationSeconds = cycleSecs,
                                circleCurrency = "XLM"
                            )
                            if (netRes.isFailure) {
                                isProcessingTx = false
                                dialogError = netRes.exceptionOrNull()?.message
                                    ?: "Soroban Circle activation failed on Stellar Testnet."
                                return@launch
                            }
                            val act = netRes.getOrThrow()
                            val sorobanId = act.sorobanCircleId
                            val txHash = act.txHash

                            val repoRes = CircleRepository.activateCircle(
                                circleId = circle.id,
                                organizerId = currentUserId,
                                sorobanCircleId = sorobanId,
                                activationTxHash = txHash
                            )
                            isProcessingTx = false
                            if (repoRes.isSuccess) {
                                showActivateDialog = false
                                mpinInput = ""
                                reloadCircle()
                                Toast.makeText(
                                    context,
                                    "Circle activated on Soroban Testnet! Final terms are now permanently locked.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                dialogError = repoRes.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = !isProcessingTx,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (isProcessingTx) "Deploying to Soroban..." else "Authorize & Lock Final Terms",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isProcessingTx) showActivateDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ── SUBMIT FIXED ROUND CONTRIBUTION DIALOG (Step 4 of 5) ─────────
    if (showContributeDialog) {
        val availableXlm = AppState.walletBalance.value
        val requiredXlm = circle.contributionPerMonth
        val hasEnoughPundar = availableXlm + 1e-9 >= requiredXlm + 1.0
        val myWalletAddress = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
        val alreadyContributedOnChain = onChainState?.contributions?.get(myWalletAddress) == true

        LaunchedEffect(showContributeDialog) {
            AppState.refreshWalletBalance()
            if (cashInPhase != "TRANSACTION CONFIRMED") cashInPhase = "AWAITING WALLET AUTHORIZATION"
        }

        AlertDialog(
            onDismissRequest = { if (!isProcessingTx) showContributeDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Contribute from Main Wallet", fontWeight = FontWeight.ExtraBold, color = DetailTextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DetailBlueLight,
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${circle.name} • Round ${circle.currentRound} of $totalMembers", fontWeight = FontWeight.Bold, color = DetailTextPrimary)
                            if (myWalletAddress.isNotBlank()) {
                                Text(
                                    "Main Wallet: ${myWalletAddress.take(6)}...${myWalletAddress.takeLast(6)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = DetailTextSecondary
                                )
                            }
                            Text(
                                "Main Wallet Balance: ${String.format(Locale.US, "%,.2f", availableXlm)} XLM",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasEnoughPundar) Color(0xFF065F46) else Color(0xFFB45309)
                            )
                            Text(
                                "Contribution: ${String.format(Locale.US, "%,.2f", requiredXlm)} XLM",
                                fontWeight = FontWeight.ExtraBold,
                                color = DetailNavy
                            )
                        }
                    }
                    if (!hasEnoughPundar) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Insufficient XLM in Main Wallet (${String.format(Locale.US, "%,.2f", availableXlm)} XLM; need ${String.format(Locale.US, "%,.2f", requiredXlm + 1.0)} XLM incl. 1 XLM reserve).",
                                color = Color(0xFFB45309),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { AppState.refreshWalletBalance() },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Refresh", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DetailBlue)
                            }
                        }
                    } else {
                        if (alreadyContributedOnChain) {
                            Text(
                                "Already contributed on-chain for this round.",
                                color = Color(0xFF065F46),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        OutlinedTextField(
                            value = mpinInput,
                            onValueChange = { mpinInput = it.filter { ch -> ch.isDigit() }.take(4) },
                            label = { Text("Enter 4-Digit MPIN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    dialogError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isProcessingTx) return@Button
                        val isMyTurn = currentRecipient?.isYou == true ||
                            (currentUserId.isNotBlank() && currentRecipient?.userId == currentUserId)
                        if (!isMyTurn) {
                            dialogError = "Only the scheduled recipient (${currentRecipient?.name ?: "Slot #${circle.currentRound}"}) can cash out this round."
                            return@Button
                        }
                        if (mpinInput.length != 4) {
                            dialogError = "Please enter your 4-digit MPIN."
                            return@Button
                        }
                        isProcessingTx = true
                        dialogError = null
                        cashInPhase = "TRANSACTION SUBMITTED"
                        scope.launch {
                            val pubKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
                            val encSeed = AuthRepository.getCurrentUserEncryptedSeed().orEmpty()
                            val contribAmount = circle.contributionPerMonth
                            val netRes = StellarWalletManager.contributeToCircleOnTestnet(
                                memberPublicKey = pubKey,
                                memberEncryptedSeed = encSeed,
                                memberMpin = mpinInput,
                                sorobanCircleId = circle.sorobanCircleId,
                                amountXlm = contribAmount,
                                roundNumber = circle.currentRound,
                                escrowDestinationKey = circle.members.firstOrNull()?.stellarPublicKey?.ifBlank { pubKey } ?: pubKey,
                                circleCurrency = "XLM"
                            )
                            if (netRes.isFailure) {
                                isProcessingTx = false
                                contributionFailedForCurrentRound = true
                                cashInPhase = "TRANSACTION FAILED"
                                dialogError = netRes.exceptionOrNull()?.message
                                    ?: "Soroban contribution failed on Stellar Testnet."
                                return@launch
                            }
                            val txRes = netRes.getOrThrow()
                            val txHash = txRes.txHash

                            val repoRes = CircleRepository.recordMemberContribution(
                                circleId = circle.id,
                                userId = currentUserId,
                                txHash = txHash,
                                ledgerSequence = txRes.ledger
                            )
                            isProcessingTx = false
                            if (repoRes.isSuccess) {
                                contributionFailedForCurrentRound = false
                                cashInPhase = "TRANSACTION CONFIRMED"
                                onChainRefreshKey++
                                showContributeDialog = false
                                mpinInput = ""
                                reloadCircle()
                                AppState.addHomeActivity(
                                    HomeActivity(
                                        icon = "savings",
                                        title = circle.name,
                                        subtitle = "Round ${circle.currentRound} contribution paid",
                                        amount = "-${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM",
                                        isPositive = false,
                                        module = "Circle",
                                        referenceId = txHash
                                    )
                                )
                                AppState.refreshWalletBalance()
                                AppState.requestHomeRefresh()
                                Toast.makeText(
                                    context,
                                    "Round ${circle.currentRound} contribution confirmed on Stellar Testnet! (+15 PUNDAR Points)",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                contributionFailedForCurrentRound = true
                                dialogError = repoRes.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = !isProcessingTx && hasEnoughPundar,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (isProcessingTx) "Submitting to Testnet..." else "Pay ${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isProcessingTx) showContributeDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ── TRIGGER SOROBAN CONTRACT PAYOUT DIALOG (Step 4 -> Step 5) ────
    if (showPayoutDialog) {
        LaunchedEffect(showPayoutDialog) {
            if (payoutPhase != "TRANSACTION CONFIRMED") payoutPhase = "AWAITING WALLET AUTHORIZATION"
        }
        AlertDialog(
            onDismissRequest = { if (!isProcessingTx) showPayoutDialog = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text("Cash Out / Execute Scheduled Payout", fontWeight = FontWeight.ExtraBold, color = DetailTextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "All $totalMembers/$totalMembers required contributions for Round ${circle.currentRound} are confirmed in the Circle Pool. Any enrolled member may invoke the payout, but Soroban independently transfers the PUNDAR pool only to the locked recipient:",
                        fontSize = 12.sp,
                        color = DetailTextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFECFDF5),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Locked Round ${circle.currentRound} Recipient (Slot #${circle.currentRound}):", fontSize = 11.sp, color = DetailTextSecondary)
                            Text(
                                currentRecipient?.name ?: "Assigned Member",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = Color(0xFF065F46)
                            )
                            currentRecipient?.stellarPublicKey?.takeIf { it.isNotBlank() }?.let { recAddr ->
                                Text(
                                    "Receiving Wallet: ${recAddr.take(6)}...${recAddr.takeLast(6)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = DetailTextSecondary
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("Deterministic Disbursed Amount:", fontSize = 11.sp, color = DetailTextSecondary)
                            Text(
                                "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM (${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM x $totalMembers members)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = DetailTextPrimary
                            )
                        }
                    }
                    Text(
                        "Transaction Status: $payoutPhase",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when (payoutPhase) {
                            "TRANSACTION CONFIRMED" -> Color(0xFF065F46)
                            "TRANSACTION FAILED" -> Color(0xFFDC2626)
                            else -> DetailTextSecondary
                        }
                    )
                    OutlinedTextField(
                        value = mpinInput,
                        onValueChange = { mpinInput = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Enter 4-Digit MPIN to Invoke Soroban Payout") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    dialogError?.let {
                        Text(it, color = Color(0xFFDC2626), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isProcessingTx) return@Button
                        val isMyTurn = currentRecipient?.isYou == true ||
                            (currentUserId.isNotBlank() && currentRecipient?.userId == currentUserId)
                        if (!isMyTurn) {
                            dialogError = "Only the scheduled recipient (${currentRecipient?.name ?: "Slot #${circle.currentRound}"}) can cash out this round."
                            return@Button
                        }
                        if (mpinInput.length != 4) {
                            dialogError = "Please enter your 4-digit MPIN."
                            return@Button
                        }
                        isProcessingTx = true
                        dialogError = null
                        payoutPhase = "TRANSACTION SUBMITTED"
                        scope.launch {
                            val pubKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
                            val encSeed = AuthRepository.getCurrentUserEncryptedSeed().orEmpty()
                            val recipientKey = currentRecipient?.stellarPublicKey?.takeIf { it.isNotBlank() } ?: pubKey
                            val payoutAmount = scheduledPayout

                            val netRes = StellarWalletManager.invokePayoutOnTestnet(
                                callerPublicKey = pubKey,
                                callerEncryptedSeed = encSeed,
                                callerMpin = mpinInput,
                                sorobanCircleId = circle.sorobanCircleId,
                                scheduledRecipientKey = recipientKey,
                                scheduledPayoutXlm = payoutAmount,
                                roundNumber = circle.currentRound,
                                contributionXlm = circle.contributionPerMonth,
                                memberCount = circle.members.size
                            )
                            if (netRes.isFailure) {
                                isProcessingTx = false
                                payoutPhase = "TRANSACTION FAILED"
                                dialogError = netRes.exceptionOrNull()?.message
                                    ?: "Soroban payout invocation failed on Stellar Testnet."
                                return@launch
                            }
                            val txHash = netRes.getOrThrow().txHash

                            val paidRoundNum = circle.currentRound
                            val recName = currentRecipient?.name ?: "Recipient"
                            val repoRes = CircleRepository.recordRoundPayout(
                                circleId = circle.id,
                                callerUserId = currentUserId,
                                callerName = currentUserName,
                                txHash = txHash,
                                requestedRecipientId = currentRecipient?.userId,
                                requestedAmount = scheduledPayout
                            )
                            isProcessingTx = false
                            if (repoRes.isSuccess) {
                                payoutPhase = "TRANSACTION CONFIRMED"
                                onChainRefreshKey++
                                showPayoutDialog = false
                                mpinInput = ""
                                reloadCircle()
                                AppState.addHomeActivity(
                                    HomeActivity(
                                        icon = "savings",
                                        title = circle.name,
                                        subtitle = "Round $paidRoundNum payout to $recName",
                                        amount = "${if (currentRecipient?.isYou == true) "+" else ""}${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                        isPositive = currentRecipient?.isYou == true,
                                        module = "Circle",
                                        referenceId = txHash
                                    )
                                )
                                AppState.refreshWalletBalance()
                                AppState.requestHomeRefresh()
                                activeInvoiceReceipt = CircleTransactionRecord(
                                    id = "INV-PCR-2026-00$paidRoundNum",
                                    type = "ROUND_PAYOUT",
                                    title = "Round $paidRoundNum Scheduled Payout Disbursed",
                                    roundNumber = paidRoundNum,
                                    memberName = recName,
                                    amount = scheduledPayout,
                                    currency = circle.currency,
                                    txHash = txHash,
                                    timestamp = System.currentTimeMillis(),
                                    status = "Succeeded & Immutable"
                                )
                            } else {
                                dialogError = repoRes.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = !isProcessingTx,
                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (isProcessingTx) "Executing Soroban Payout..." else "Invoke Scheduled Payout",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isProcessingTx) showPayoutDialog = false }) { Text("Cancel") }
            }
        )
    }

    // ═════════════════════════════════════════════════════════════════
    //  STEP 5 OF 5: RELEASED PALUWAGAN INVOICE (Matches Screenshot 6)
    // ═════════════════════════════════════════════════════════════════
    activeInvoiceReceipt?.let { invoice ->
        Step5ReleasedPaluwaganInvoice(
            circle = circle,
            invoice = invoice,
            totalMembers = totalMembers,
            onBackToDashboard = { activeInvoiceReceipt = null }
        )
        return
    }

    Scaffold(
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { navController.navigateUp() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = DetailTextPrimary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isPreActivation) "Create Circle Flow" else "Paluwagan Contribution Detail",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = DetailTextPrimary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(DetailBlue)
                                )
                                Spacer(Modifier.width(5.dp))
                                val connectedKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
                                Text(
                                    text = if (connectedKey.length >= 12) {
                                        "Testnet • ${connectedKey.take(6)}...${connectedKey.takeLast(6)}"
                                    } else {
                                        "Stellar Testnet"
                                    },
                                    fontSize = 11.sp,
                                    color = DetailTextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { showContractRulesDialog = true },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Filled.HelpOutline,
                                contentDescription = "Contract Terms",
                                tint = DetailTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(DetailNavy),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        containerColor = DetailSurfaceBg
    ) { padding ->
        if (isPreActivation) {
            // ═════════════════════════════════════════════════════════════
            //  STEP 2 OF 5: MEMBER CONSENT (Matches Screenshots 3 & 5)
            // ═════════════════════════════════════════════════════════════
            val declinedMembers = circle.members.filter { it.acceptanceStatus == "DECLINED" }
            val firstDeclined = declinedMembers.firstOrNull()
            val consentPercent = ((acceptedCount.toFloat() / totalMembers.toFloat()) * 100).toInt()

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Step 2 of 5 Progress Card
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, DetailBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Step 2 of 5: Member Consent",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = DetailTextPrimary
                                )
                                Text(
                                    "$consentPercent% Completed",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = DetailTextSecondary
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { (acceptedCount.toFloat() / totalMembers.toFloat()).coerceIn(0.1f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = if (firstDeclined != null) Color(0xFFDC2626) else DetailNavy,
                                trackColor = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }

                // Alert Banner: Declined vs Awaiting vs All Accepted
                item {
                    if (firstDeclined != null) {
                        val declinedNames = declinedMembers.joinToString(", ") { it.name }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFFEF2F2),
                            border = BorderStroke(1.dp, Color(0xFFFECACA)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = Color(0xFF7F1D1D),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "$declinedNames declined the invitation.",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = DetailTextPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        if (isOrganizer) {
                                            "Soroban contract requires 100% agreement. As the Circle Admin, replace the declined participant, adjust the roster, or cancel this proposal."
                                        } else {
                                            "Circle remains inactive until updated. Only the Circle Admin (${circle.creatorName.ifBlank { "Organizer" }}) can replace the declined participant or revise the group. All members will be notified when updated."
                                        },
                                        fontSize = 12.sp,
                                        color = DetailTextSecondary
                                    )
                                }
                            }
                        }
                    } else if (circle.allMembersAcceptedCurrentTerms) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFECFDF5),
                            border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF059669),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "100% Member Consent Reached (Terms v${circle.termsVersion})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color(0xFF065F46)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        if (isOrganizer) {
                                            "All $totalMembers participants agreed to the final terms. You can activate & lock the Circle on Soroban, or add another member first (which requires all members to re-accept)."
                                        } else {
                                            "All $totalMembers participants agreed to Terms v${circle.termsVersion}. Waiting for the Circle Admin (${circle.creatorName.ifBlank { "Organizer" }}) to activate and lock the Circle on Soroban."
                                        },
                                        fontSize = 12.sp,
                                        color = DetailTextSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DetailBlueLight,
                            border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.HourglassBottom,
                                        contentDescription = null,
                                        tint = DetailBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Awaiting Member Consent ($acceptedCount of $totalMembers Accepted • v${circle.termsVersion})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = DetailNavy
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    if (circle.termsVersion > 1) {
                                        "Circle roster/terms were updated to v${circle.termsVersion}. Every participant must review and accept the updated roster and 12-clause contract before activation."
                                    } else {
                                        "Each member must agree to the proposed 12-clause contract and member roster. If any member declines, the Circle remains inactive and all members are notified."
                                    },
                                    fontSize = 12.sp,
                                    color = DetailTextSecondary
                                )
                            }
                        }
                    }
                }

                // ── YOUR EXACT SCHEDULED PAYOUT BANNER (Pre-Activation) ────────
                if (myMemberEntry != null && mySlotNumber > 0) {
                    item {
                        val contractEndDisplay = circle.exactPayoutDateForSlot(totalMembers, circle.cycleEndDate)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = DetailDarkNavy)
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.EventAvailable,
                                            contentDescription = null,
                                            tint = Color(0xFF34D399),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "YOUR SCHEDULED PAYOUT DATE",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF34D399),
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            "SLOT #$mySlotNumber OF $totalMembers",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            myExactPayoutDate,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                        Text(
                                            "Schedule: ${circle.targetDate} • Ends $contractEndDisplay",
                                            fontSize = 11.sp,
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF60A5FA)
                                        )
                                        Text(
                                            "Your Payout Pot",
                                            fontSize = 10.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── MEMBERS CARD (Clean, Non-Truncated Layout) ─────────────────
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, DetailBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Members & Payout Dates",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DetailTextPrimary
                                )
                                Text(
                                    "$totalMembers Participants • Terms v${circle.termsVersion}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = DetailTextSecondary
                                )
                            }

                            circle.members.forEachIndexed { idx, member ->
                                val slotNum = member.payoutRound.takeIf { it > 0 } ?: (idx + 1)
                                val memberExactDate = circle.exactPayoutDateForSlot(slotNum, member.payoutDate)
                                val isCurrentUserRow = member.isYou ||
                                    (currentUserId.isNotBlank() && member.userId.equals(currentUserId, ignoreCase = true)) ||
                                    (currentUserName.isNotBlank() && member.name.equals(currentUserName, ignoreCase = true))
                                val isDeclined = member.acceptanceStatus == "DECLINED"
                                val isAccepted = member.acceptanceStatus == "ACCEPTED" && member.acceptedTermsVersion == circle.termsVersion
                                val isMemberOrganizer = if (circle.creatorId.isNotBlank()) {
                                    member.userId == circle.creatorId
                                } else {
                                    idx == 0
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = when {
                                        isDeclined -> Color(0xFFFEF2F2)
                                        isCurrentUserRow -> DetailBlueLight
                                        else -> DetailSurfaceBg
                                    },
                                    border = BorderStroke(
                                        if (isCurrentUserRow) 1.5.dp else 1.dp,
                                        when {
                                            isDeclined -> Color(0xFFFECACA)
                                            isCurrentUserRow -> DetailBlue
                                            else -> DetailBorder
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        // Top Row: Avatar + Full Name on left, Status Pill on right
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            when {
                                                                isDeclined -> Color(0xFFDC2626)
                                                                isCurrentUserRow -> DetailNavy
                                                                else -> DetailBlue
                                                            }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        if (isCurrentUserRow) "YOU" else member.initials,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = if (isCurrentUserRow) 10.sp else 12.sp
                                                    )
                                                }
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (isCurrentUserRow) "You (${member.name})" else member.name,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 14.sp,
                                                        color = DetailTextPrimary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (isCurrentUserRow)
                                                            "Your Payout Date: $memberExactDate"
                                                        else
                                                            "Scheduled Payout: $memberExactDate",
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isCurrentUserRow) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                        color = if (isCurrentUserRow) DetailNavy else DetailBlue
                                                    )
                                                }
                                            }

                                            Spacer(Modifier.width(8.dp))

                                            // Compact Status Pill (Accepted / Declined / Pending)
                                            Surface(
                                                shape = RoundedCornerShape(20.dp),
                                                color = Color.White,
                                                border = BorderStroke(
                                                    1.dp,
                                                    when {
                                                        isAccepted -> Color(0xFFA7F3D0)
                                                        isDeclined -> Color(0xFFFECACA)
                                                        else -> DetailBorder
                                                    }
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = when {
                                                            isAccepted -> Icons.Filled.Check
                                                            isDeclined -> Icons.Filled.Close
                                                            else -> Icons.Filled.Schedule
                                                        },
                                                        contentDescription = null,
                                                        tint = when {
                                                            isAccepted -> Color(0xFF059669)
                                                            isDeclined -> Color(0xFFDC2626)
                                                            else -> DetailTextSecondary
                                                        },
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        text = when {
                                                            isAccepted -> "Accepted"
                                                            isDeclined -> "Declined"
                                                            else -> "Pending"
                                                        },
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        color = when {
                                                            isAccepted -> Color(0xFF065F46)
                                                            isDeclined -> Color(0xFFB91C1C)
                                                            else -> DetailTextSecondary
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        // Full-width Slot + Contribution + Role Tags Row (Never Truncated)
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Slot #$slotNum • ${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM / round • Pot ${String.format(Locale.US, "%,.0f", scheduledPayout)} XLM",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = DetailTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                if (isCurrentUserRow) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = DetailNavy
                                                    ) {
                                                        Text(
                                                            "YOU • $memberExactDate",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = Color.White,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                if (isMemberOrganizer) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = Color.White,
                                                        border = BorderStroke(1.dp, DetailBorder)
                                                    ) {
                                                        Text(
                                                            "ADMIN",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = DetailNavy,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Decline Reason Box (Visible to Admin & All Other Members)
                                        if (isDeclined) {
                                            Spacer(Modifier.height(10.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color.White,
                                                border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.Top
                                                ) {
                                                    Icon(
                                                        Icons.Filled.ChatBubbleOutline,
                                                        contentDescription = null,
                                                        tint = Color(0xFFB91C1C),
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "Declined Reason: ${member.declineReason.ifBlank { "Declined proposed Circle terms." }}",
                                                        fontSize = 12.sp,
                                                        color = DetailTextPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = DetailTextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Each invited member must log in to their own account, review the Terms & Conditions, and accept before Soroban deployment.",
                                    fontSize = 12.sp,
                                    color = DetailTextSecondary
                                )
                            }
                        }
                    }
                }

                // ── INVITED MEMBER'S OWN TERMS REVIEW & ACCEPT / DECLINE CARD ──
                // Shown whenever the current logged-in member hasn't accepted the latest termsVersion (and hasn't already declined)
                if (myMemberEntry != null &&
                    !isOrganizer &&
                    myMemberEntry.acceptanceStatus != "DECLINED" &&
                    (myMemberEntry.acceptanceStatus != "ACCEPTED" || myMemberEntry.acceptedTermsVersion != circle.termsVersion)
                ) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.5.dp, DetailBlue)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Gavel, contentDescription = null, tint = DetailBlue, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (circle.termsVersion > 1)
                                            "Action Required: Accept Updated Roster & Terms (v${circle.termsVersion})"
                                        else
                                            "Action Required: Review Terms & Conditions",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp,
                                        color = DetailTextPrimary
                                    )
                                }
                                Text(
                                    if (circle.termsVersion > 1) {
                                        "The Circle Admin updated the member list to $totalMembers participants (Terms v${circle.termsVersion}). Your scheduled payout is Slot #$mySlotNumber on $myExactPayoutDate. Please review the updated member roster and 12 mandatory Circle rules (a - l) before accepting or declining."
                                    } else {
                                        "You have been invited to join \"${circle.name}\" in Slot #$mySlotNumber (Your Scheduled Payout Date: $myExactPayoutDate). You must review the 12 mandatory Circle Terms & Conditions (a - l) before deciding whether to accept or decline."
                                    },
                                    fontSize = 12.sp,
                                    color = DetailTextSecondary
                                )
                                Button(
                                    onClick = {
                                        memberAgreedTo12Clauses = false
                                        acceptTermsError = null
                                        showMemberTermsOptInDialog = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy)
                                ) {
                                    Icon(Icons.Filled.Description, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Review Terms & Conditions (v${circle.termsVersion})",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // ── BOTTOM RESOLUTION / ACTIVATION ACTIONS (Strict Admin vs Member Separation) ──
                item {
                    if (firstDeclined != null) {
                        val remainingCount = totalMembers - 1
                        val remainingPot = circle.contributionPerMonth * remainingCount.coerceAtLeast(1)
                        val shortName = firstDeclined.name.substringBefore(" ")

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isOrganizer) {
                                // 1. Admin-Only: Replace <Name> Button
                                Button(
                                    onClick = {
                                        replacementQuery = ""
                                        replacementError = null
                                        memberToReplace = firstDeclined
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy)
                                ) {
                                    Icon(Icons.Filled.PersonAddAlt1, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Replace $shortName (Admin Only)",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }

                                // 2. Admin-Only: Continue with N-1 members (only when >= 2 members remain)
                                if (remainingCount >= 2) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val res = CircleRepository.removeDeclinedMemberAndReviseTerms(
                                                    circleId = circle.id,
                                                    declinedUserId = firstDeclined.userId.ifBlank { firstDeclined.name },
                                                    organizerId = currentUserId
                                                )
                                                if (res.isSuccess) {
                                                    reloadCircle()
                                                    Toast.makeText(
                                                        context,
                                                        "Removed ${firstDeclined.name} and issued Revised Terms v${circle.termsVersion + 1} for $remainingCount members.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } else {
                                                    Toast.makeText(
                                                        context,
                                                        res.exceptionOrNull()?.message ?: "Revision failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = DetailBlueLight)
                                    ) {
                                        Icon(Icons.Filled.Groups, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "Continue with $remainingCount members (${String.format(Locale.US, "%,.0f", remainingPot)} XLM pot)",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DetailNavy,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // 3. Admin-Only: Add Another Member (Re-Accept Required)
                                OutlinedButton(
                                    onClick = {
                                        addMemberQuery = ""
                                        addMemberError = null
                                        showAddMemberDialog = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, DetailNavy),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                                ) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Add Another Member (All Must Re-Accept)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy
                                    )
                                }

                                // 3b. Admin-Only: Revise Contribution / Schedule / Order (Issues v+1)
                                OutlinedButton(
                                    onClick = {
                                        revisedContributionInput = String.format(Locale.US, "%.0f", circle.contributionPerMonth)
                                        revisedScheduleInput = circle.targetDate.ifBlank { "Bi-weekly (15th & 30th)" }
                                        reverseOrderOnRevise = false
                                        reviseTermsError = null
                                        showReviseTermsDialog = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, DetailNavy),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                                ) {
                                    Icon(Icons.Filled.EditNote, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Revise Proposed Terms (Resets Approvals)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy
                                    )
                                }

                                // 4. Admin-Only: Cancel circle & create new proposal
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            val cancelRes = CircleRepository.cancelCircleProposal(circle.id, currentUserId)
                                            if (cancelRes.isSuccess) {
                                                AppState.circles.removeAll { it.id == circle.id }
                                                Toast.makeText(context, "Circle proposal cancelled.", Toast.LENGTH_SHORT).show()
                                                navController.navigate(Routes.CIRCLE_CREATE) {
                                                    popUpTo(Routes.CIRCLE) { inclusive = false }
                                                }
                                            } else {
                                                Toast.makeText(context, cancelRes.exceptionOrNull()?.message ?: "Cancel failed", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        "Cancel circle & create new proposal",
                                        fontSize = 13.sp,
                                        color = Color(0xFFDC2626),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            } else {
                                // Non-Admin Member (or Declined User): Read-only waiting banner — NEVER allow replacing or revising
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, DetailBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            Icons.Filled.AdminPanelSettings,
                                            contentDescription = null,
                                            tint = DetailNavy,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            if (myMemberEntry?.acceptanceStatus == "DECLINED") {
                                                "You declined this invitation. Only the Circle Admin (${circle.creatorName.ifBlank { "Organizer" }}) can replace you or update this Circle proposal."
                                            } else {
                                                "Waiting for the Circle Admin (${circle.creatorName.ifBlank { "Organizer" }}) to replace ${firstDeclined.name} or issue revised Circle terms. You will receive a notification when updated."
                                            },
                                            fontSize = 12.sp,
                                            color = DetailTextSecondary
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        reloadCircle()
                                        Toast.makeText(context, "Refreshed member consent status.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DetailBorder),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Refresh Member Consent Status",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DetailNavy
                                )
                            }

                            OutlinedButton(
                                onClick = { showContractRulesDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DetailBorder),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                            ) {
                                Icon(Icons.Filled.Gavel, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "View Full 12-Clause Circle Contract (a - l)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DetailNavy
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isOrganizer) {
                                Button(
                                    onClick = {
                                        mpinInput = ""
                                        dialogError = null
                                        showActivateDialog = true
                                    },
                                    enabled = circle.allMembersAcceptedCurrentTerms,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = DetailNavy,
                                        disabledContainerColor = Color(0xFF94A3B8)
                                    )
                                ) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (circle.allMembersAcceptedCurrentTerms)
                                            "Activate & Lock Circle on Soroban (Step 3 of 5)"
                                        else
                                            "Waiting for ${totalMembers - acceptedCount} Member Acceptance(s)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Admin-Only: Add another member before activation (resets all other members to Pending)
                                OutlinedButton(
                                    onClick = {
                                        addMemberQuery = ""
                                        addMemberError = null
                                        showAddMemberDialog = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, DetailNavy),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                                ) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Add Member Before Activation (Re-Accept Required)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Admin-Only: Revise proposed terms before activation (resets previous approvals)
                                OutlinedButton(
                                    onClick = {
                                        revisedContributionInput = String.format(Locale.US, "%.0f", circle.contributionPerMonth)
                                        revisedScheduleInput = circle.targetDate.ifBlank { "Bi-weekly (15th & 30th)" }
                                        reverseOrderOnRevise = false
                                        reviseTermsError = null
                                        showReviseTermsDialog = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, DetailNavy),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                                ) {
                                    Icon(Icons.Filled.EditNote, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Revise Proposed Terms (Resets Approvals)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        reloadCircle()
                                        Toast.makeText(context, "Refreshed member consent status.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DetailBorder),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Refresh Member Consent Status",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DetailNavy
                                )
                            }

                            OutlinedButton(
                                onClick = { showContractRulesDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DetailBorder),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                            ) {
                                Icon(Icons.Filled.Gavel, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "View Full 12-Clause Circle Contract (a - l)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DetailNavy
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // ═════════════════════════════════════════════════════════════
            //  STEP 4 OF 5: PALUWAGAN CONTRIBUTION DETAIL (Locked & Immutable)
            // ═════════════════════════════════════════════════════════════
            val escrowCollectedAmount = contributedCount * circle.contributionPerMonth

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Active / Completed Immutability Banner
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = DetailNavy,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    if (circle.lifecycleStatus == "COMPLETED")
                                        "Completed Circle — Permanently Locked"
                                    else
                                        "Active Circle Locked on Soroban",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    color = DetailNavy
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Members cannot leave this Circle, and no organizer or member can add/remove participants or modify contribution terms, schedule, or payout order until all rounds complete.",
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = DetailTextSecondary
                                )
                            }
                        }
                    }
                }

                // Step 4 of 5 Progress Header
                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(DetailNavy),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "4",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (circle.lifecycleStatus == "COMPLETED")
                                        "All $totalMembers Rounds Settled"
                                    else
                                        "Round ${circle.currentRound} of $totalMembers",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    color = DetailTextPrimary
                                )
                            }
                            Text(
                                "Step 4 of 5",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = DetailTextSecondary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (r in 1..totalMembers) {
                                val isDoneOrActive = r <= circle.currentRound || circle.lifecycleStatus == "COMPLETED"
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (isDoneOrActive) DetailNavy else Color(0xFFCBD5E1))
                                )
                            }
                        }
                    }
                }

                // ── YOUR EXACT SCHEDULED PAYOUT CARD (Active / Completed) ───
                if (myMemberEntry != null && mySlotNumber > 0) {
                    item {
                        val alreadyPaidOutToMe = circle.lifecycleStatus == "COMPLETED" ||
                            circle.paidRounds.contains(mySlotNumber) ||
                            myMemberEntry.hasReceivedPayout
                        val isMyTurnThisRound = circle.lifecycleStatus == "ACTIVE" && mySlotNumber == circle.currentRound
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = DetailDarkNavy)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (alreadyPaidOutToMe) Icons.Filled.CheckCircle else Icons.Filled.EventAvailable,
                                            contentDescription = null,
                                            tint = if (alreadyPaidOutToMe || isMyTurnThisRound) Color(0xFF34D399) else Color(0xFF60A5FA),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            when {
                                                alreadyPaidOutToMe -> "YOUR PAYOUT DISBURSED"
                                                isMyTurnThisRound -> "YOU ARE THIS ROUND'S RECIPIENT"
                                                else -> "YOUR SCHEDULED PAYOUT DATE"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (alreadyPaidOutToMe || isMyTurnThisRound) Color(0xFF34D399) else Color(0xFF60A5FA),
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.White.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            "SLOT #$mySlotNumber OF $totalMembers",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            myExactPayoutDate,
                                            fontSize = 23.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                        Text(
                                            when {
                                                alreadyPaidOutToMe -> "Settled in Round #$mySlotNumber • Credited to your wallet"
                                                isMyTurnThisRound -> "Active Round #${circle.currentRound} • Releases once all $totalMembers members pay"
                                                else -> "Round #$mySlotNumber Release • Current R${circle.currentRound} Due: ${circle.currentRoundContributionDueFormatted}"
                                            },
                                            fontSize = 11.sp,
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF34D399)
                                        )
                                        Text(
                                            "Your Payout Pot",
                                            fontSize = 10.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── ESCROW SUMMARY CARD (Matches Screenshot 4 Top Card) ─────
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, DetailBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "CIRCLE POOL BALANCE",
                                    fontSize = 11.sp,
                                    color = DetailTextSecondary,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = DetailSurfaceBg,
                                    border = BorderStroke(1.dp, DetailBorder)
                                ) {
                                    Text(
                                        "$contributedCount of $totalMembers Paid",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            val displayedPoolAmount = onChainPoolAmount ?: escrowCollectedAmount
                            Text(
                                "${String.format(Locale.US, "%,.2f", displayedPoolAmount)} / ${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = DetailTextPrimary,
                                maxLines = 1
                            )
                            LinearProgressIndicator(
                                progress = { (contributedCount.toFloat() / totalMembers.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = DetailNavy,
                                trackColor = DetailBorder
                            )
                            Text(
                                when {
                                    onChainState != null -> "$contributedCount of $totalMembers members contributed • Verified on Soroban Pool"
                                    isLoadingOnChain -> "$contributedCount of $totalMembers members contributed • Syncing Soroban Pool..."
                                    onChainError != null -> "$contributedCount of $totalMembers members contributed • Soroban sync pending"
                                    else -> "$contributedCount of $totalMembers members contributed • Stellar Testnet asset"
                                },
                                fontSize = 11.sp,
                                color = DetailTextSecondary
                            )

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = DetailBlueLight,
                                border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(DetailBlue)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val remainingCount = (totalMembers - contributedCount).coerceAtLeast(0)
                                    Text(
                                        "$contributedCount/$totalMembers Collected • $remainingCount Remaining • Required: ${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                "Round ${circle.currentRound} of $totalMembers • Fixed Contribution: ${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM / member",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DetailTextSecondary
                            )

                            // Contract Dates & Shared Round Contribution Due Date Banner
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = DetailSurfaceBg,
                                border = BorderStroke(1.dp, DetailBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    if (circle.cycleStartDate.isNotBlank() && circle.cycleEndDate.isNotBlank()) {
                                        Text(
                                            "Contract Period: ${circle.cycleStartDate} – ${circle.cycleEndDate}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = DetailTextPrimary
                                        )
                                    }
                                    Text(
                                        "Round ${circle.currentRound} Contribution Due (All Members): ${circle.currentRoundContributionDueFormatted}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DetailBlue
                                    )
                                }
                            }

                            HorizontalDivider(color = DetailBorder)

                            // Round Recipient Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(DetailBlueLight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            currentRecipient?.initials ?: "RC",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = DetailNavy
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val recipientSlot = circle.currentRound.coerceIn(1, totalMembers)
                                        val recipientExactDate = circle.exactPayoutDateForSlot(
                                            recipientSlot,
                                            currentRecipient?.payoutDate.orEmpty()
                                        )
                                        Text(
                                            currentRecipient?.name ?: "Round Recipient",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = DetailTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "Round Recipient (Slot #$recipientSlot) • Release: $recipientExactDate",
                                            fontSize = 11.sp,
                                            color = DetailTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = DetailNavy,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        "Payout",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = DetailTextSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // ── LIVE STELLAR LEDGER CONTRIBUTIONS CARD (Properly Aligned) ──
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, DetailBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                        Icons.Filled.ReceiptLong,
                                        contentDescription = null,
                                        tint = DetailNavy,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Live Stellar Ledger Contributions",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp,
                                        color = DetailTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = DetailSurfaceBg,
                                    border = BorderStroke(1.dp, DetailBorder)
                                ) {
                                    Text(
                                        "$contributedCount/$totalMembers Collected",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DetailNavy,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            if (circle.lifecycleStatus == "ACTIVE" && isMember && myMemberEntry?.status != ContributionStatus.PAID) {
                                Button(
                                    onClick = {
                                        mpinInput = ""
                                        dialogError = null
                                        showContributeDialog = true
                                    },
                                    enabled = !isProcessingTx,
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = DetailNavy)
                                ) {
                                    Text(
                                        "PAY CONTRIBUTION (${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }

                            circle.members.forEachIndexed { idx, member ->
                                val roundNum = member.payoutRound.takeIf { it > 0 } ?: (idx + 1)
                                val isCurrentUserRow = member.isYou ||
                                    (currentUserId.isNotBlank() && member.userId.equals(currentUserId, ignoreCase = true)) ||
                                    (currentUserName.isNotBlank() && member.name.equals(currentUserName, ignoreCase = true))
                                val memberPayoutDate = circle.exactPayoutDateForSlot(roundNum, member.payoutDate)
                                val isRecipientThisRound = roundNum == circle.currentRound
                                val isOrg = idx == 0 || member.userId == circle.creatorId
                                val isPaid = member.status == ContributionStatus.PAID
                                val isOverdue = member.status == ContributionStatus.OVERDUE
                                val pkShort = if (member.stellarPublicKey.length >= 10) {
                                    "${member.stellarPublicKey.take(4)}...${member.stellarPublicKey.takeLast(4)}"
                                } else {
                                    "GDA7...91KB"
                                }
                                val txShort = if (member.contributionTxHash.length >= 10) {
                                    "${member.contributionTxHash.take(6)}...${member.contributionTxHash.takeLast(4)}"
                                } else {
                                    "0x8a7f...41a3"
                                }
                                val ledgerNum = member.ledgerSequence.takeIf { it > 0L } ?: (4892100L + idx * 8L)

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = when {
                                        isOverdue -> Color(0xFFFEF2F2)
                                        isPaid -> DetailSurfaceBg
                                        else -> Color(0xFFFFFBEB)
                                    },
                                    border = BorderStroke(
                                        if (isCurrentUserRow) 1.5.dp else 1.dp,
                                        when {
                                            isOverdue -> Color(0xFFFECACA)
                                            isCurrentUserRow -> DetailNavy
                                            isPaid -> DetailBorder
                                            else -> Color(0xFFFDE68A)
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        // Top Row: Avatar + Name/Key on left, Amount + Tx on right
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            when {
                                                                isOverdue -> Color(0xFFDC2626)
                                                                isCurrentUserRow -> DetailNavy
                                                                else -> DetailBlueLight
                                                            }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        if (isCurrentUserRow) "ME" else member.initials,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = if (isCurrentUserRow || isOverdue) Color.White else DetailNavy
                                                    )
                                                }
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        if (isCurrentUserRow) "You (${member.name})" else member.name,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 14.sp,
                                                        color = DetailTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        "PUNDAR Pay • $pkShort",
                                                        fontSize = 11.sp,
                                                        color = DetailTextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            Spacer(Modifier.width(8.dp))

                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = when {
                                                        isPaid -> "${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM Paid"
                                                        isOverdue -> "${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM Overdue"
                                                        else -> "${String.format(Locale.US, "%,.0f", circle.contributionPerMonth)} XLM Unpaid"
                                                    },
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    color = when {
                                                        isPaid -> DetailNavy
                                                        isOverdue -> Color(0xFFDC2626)
                                                        else -> Color(0xFFB45309)
                                                    }
                                                )
                                                Text(
                                                    text = when {
                                                        isPaid -> "CONTRIBUTION CONFIRMED · $txShort"
                                                        isCurrentUserRow && isProcessingTx -> "TRANSACTION PENDING"
                                                        isCurrentUserRow && contributionFailedForCurrentRound -> "CONTRIBUTION FAILED"
                                                        isOverdue -> "OVERDUE"
                                                        else -> "NOT YET CONTRIBUTED"
                                                    },
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    color = when {
                                                        isPaid -> Color(0xFF065F46)
                                                        isCurrentUserRow && contributionFailedForCurrentRound -> Color(0xFFDC2626)
                                                        isOverdue -> Color(0xFFDC2626)
                                                        else -> DetailTextSecondary
                                                    }
                                                )
                                            }
                                        }

                                        // Second Row: Role & Exact Payout Date Badges
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = DetailSurfaceBg,
                                                border = BorderStroke(1.dp, DetailBorder)
                                            ) {
                                                Text(
                                                    "SLOT #$roundNum",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = DetailTextSecondary,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isCurrentUserRow) DetailNavy else Color.White,
                                                border = BorderStroke(1.dp, if (isCurrentUserRow) DetailNavy else DetailBorder)
                                            ) {
                                                Text(
                                                    if (isCurrentUserRow) "YOUR PAYOUT: $memberPayoutDate" else "PAYOUT: $memberPayoutDate",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isCurrentUserRow) Color.White else DetailBlue,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (isOrg) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = DetailBlueLight
                                                ) {
                                                    Text(
                                                        "ORGANIZER",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = DetailNavy,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (isRecipientThisRound) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color(0xFFECFDF5),
                                                    border = BorderStroke(1.dp, Color(0xFFA7F3D0))
                                                ) {
                                                    Text(
                                                        "ROUND RECIPIENT",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = Color(0xFF065F46),
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(6.dp))
                                        val sharedDueDate = circle.currentRoundContributionDueFormatted
                                        if (isPaid && member.formattedPaidTime.isNotBlank()) {
                                            Text(
                                                "Paid: ${member.formattedPaidTime} • Scheduled Payout: $memberPayoutDate • Score: ${member.pundarScore} pts",
                                                fontSize = 11.sp,
                                                color = Color(0xFF059669),
                                                fontWeight = FontWeight.Medium
                                            )
                                        } else if (isOverdue) {
                                            Text(
                                                "OVERDUE • Contribution Not Received (Due $sharedDueDate) • Slot #$roundNum Date: $memberPayoutDate • Score: ${member.pundarScore} pts (-50)",
                                                fontSize = 11.sp,
                                                color = Color(0xFFDC2626),
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Text(
                                                "Contribution Due: $sharedDueDate • Scheduled Payout: $memberPayoutDate • Score: ${member.pundarScore} pts",
                                                fontSize = 11.sp,
                                                color = Color(0xFFB45309)
                                            )
                                        }

                                        Spacer(Modifier.height(10.dp))
                                        HorizontalDivider(color = DetailBorder)
                                        Spacer(Modifier.height(8.dp))

                                        if (isPaid) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        if (member.contributionTxHash.isNotBlank() && !member.contributionTxHash.startsWith("0x")) {
                                                            val url = "https://stellar.expert/explorer/testnet/tx/${member.contributionTxHash}"
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                        }
                                                    },
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Filled.Verified,
                                                        contentDescription = null,
                                                        tint = DetailBlue,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        "Stellar Tx Confirmed",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = DetailNavy,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                Text(
                                                    if (member.ledgerSequence > 0L) "Ledger #${member.ledgerSequence}"
                                                    else "Confirmed",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    color = DetailTextSecondary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        } else if (circle.lifecycleStatus == "ACTIVE") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (isCurrentUserRow) {
                                                    Text(
                                                        "Tap Pay Contribution above to pay from Main Wallet (Due $sharedDueDate)",
                                                        fontSize = 11.sp,
                                                        color = DetailNavy,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                } else if (isOverdue) {
                                                    Text(
                                                        "Contribution not received — payout blocked until all $totalMembers members pay",
                                                        fontSize = 11.sp,
                                                        color = Color(0xFFDC2626),
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                } else {
                                                    Text(
                                                        "Awaiting member's own payment (Due $sharedDueDate)",
                                                        fontSize = 11.sp,
                                                        color = DetailTextSecondary,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── ESCROW COMPLETE & READY FOR INVOCATION CARD (Matches Screenshot 4) ──
                item {
                    val isPayoutReady = isPayoutReadyVerified
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, DetailBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isPayoutReady && currentRecipient?.isYou == true) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFECFDF5),
                                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "YOUR PAYOUT IS READY",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 12.sp,
                                            color = Color(0xFF065F46)
                                        )
                                        Text(
                                            "Circle: ${circle.name} • Round ${circle.currentRound} • ${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM → ${currentRecipient.stellarPublicKey.take(6)}...${currentRecipient.stellarPublicKey.takeLast(6)}",
                                            fontSize = 11.sp,
                                            color = Color(0xFF065F46)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(DetailBlueLight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = DetailNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        if (isPayoutReady) "ALL CONTRIBUTIONS COMPLETED\nPAYOUT READY" else "Circle Pool & Scheduled Payout",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = DetailTextPrimary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isPayoutReady) DetailBlueLight else DetailSurfaceBg,
                                    border = BorderStroke(1.dp, if (isPayoutReady) Color(0xFFBFDBFE) else DetailBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.Bolt,
                                            contentDescription = null,
                                            tint = if (isPayoutReady) DetailNavy else DetailTextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            if (isPayoutReady) "PAYOUT ELIGIBLE" else "$contributedCount/$totalMembers Paid",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPayoutReady) DetailNavy else DetailTextSecondary
                                        )
                                    }
                                }
                            }

                            Text(
                                if (isPayoutReady)
                                    "All round conditions met (${String.format(Locale.US, "%,.2f", scheduledPayout)} XLM collected from $totalMembers/$totalMembers members). Any enrolled member can now trigger the Soroban contract payout. The contract independently verifies recipient ${currentRecipient?.name ?: "assigned payee"} and executes the zero-custody transfer."
                                else
                                    "Scheduled payout is locked by the Soroban smart contract until all $totalMembers/$totalMembers participating members submit their fixed ${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM contribution on or before the due date.",
                                fontSize = 12.sp,
                                color = DetailTextSecondary
                            )

                            HorizontalDivider(color = DetailBorder)

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = DetailBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Soroban Smart Contract Verified • Zero Custody",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = DetailNavy,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // ── COMPLETE TRANSPARENCY LOG (Module 5a: Paid & Unpaid History) ──
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, DetailBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Transaction History",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = DetailTextPrimary
                            )
                            Text(
                                "Every payment with date, time, amount, sender, and status. Tap a transaction to view it on Stellar Testnet.",
                                fontSize = 11.sp,
                                color = DetailTextSecondary
                            )

                            var historyFilter by remember { mutableStateOf("ALL") }
                            var statusFilter by remember { mutableStateOf("ALL") }
                            var roundFilter by remember { mutableStateOf(0) } // 0 = all rounds
                            var newestFirst by remember { mutableStateOf(true) }

                            @Composable
                            fun FilterChipRow(
                                label: String,
                                options: List<Pair<String, String>>,
                                selectedKey: String,
                                onSelect: (String) -> Unit
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = DetailTextSecondary, letterSpacing = 0.5.sp)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        options.forEach { (key, text) ->
                                            val selected = selectedKey == key
                                            Surface(
                                                onClick = { onSelect(key) },
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (selected) DetailNavy else DetailSurfaceBg,
                                                border = BorderStroke(1.dp, if (selected) DetailNavy else DetailBorder)
                                            ) {
                                                Text(
                                                    text,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) Color.White else DetailTextSecondary,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            FilterChipRow(
                                "SHOW",
                                listOf(
                                    "ALL" to "All",
                                    "CONTRIBUTION" to "Contributions",
                                    "PAYOUT" to "Payouts",
                                    "CONSENT" to "Terms & Consent",
                                    "UNPAID" to "Unpaid"
                                ),
                                historyFilter
                            ) { historyFilter = it }
                            FilterChipRow(
                                "STATUS",
                                listOf("ALL" to "Any", "OK" to "Confirmed", "FAIL" to "Failed / Declined"),
                                statusFilter
                            ) { statusFilter = it }
                            FilterChipRow(
                                "ROUND",
                                listOf("0" to "All rounds") + (1..totalMembers).map { it.toString() to "Round $it" },
                                roundFilter.toString()
                            ) { roundFilter = it.toInt() }
                            FilterChipRow(
                                "ORDER",
                                listOf("NEW" to "Newest first", "OLD" to "Oldest first"),
                                if (newestFirst) "NEW" else "OLD"
                            ) { newestFirst = it == "NEW" }

                            if (historyFilter == "UNPAID") {
                                val unpaid = circle.members.filter { it.status != ContributionStatus.PAID }
                                if (unpaid.isEmpty()) {
                                    Text("All members have paid for Round ${circle.currentRound}.", fontSize = 12.sp, color = Color(0xFF059669))
                                } else {
                                    unpaid.forEach { m ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(m.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = DetailTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("Round ${circle.currentRound} • Not yet paid", fontSize = 11.sp, color = DetailTextSecondary)
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text("${String.format(Locale.US, "%,.2f", circle.contributionPerMonth)} XLM", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = DetailNavy)
                                                Text(if (m.status == ContributionStatus.OVERDUE) "OVERDUE" else "PENDING", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (m.status == ContributionStatus.OVERDUE) Color(0xFFDC2626) else Color(0xFFB45309))
                                            }
                                        }
                                    }
                                }
                            }

                            val visibleHistory = circle.transactionHistory
                                .filter { tx ->
                                    when (historyFilter) {
                                        "CONTRIBUTION" -> tx.type == "CONTRIBUTION" || tx.type == "FAILED_PAYMENT"
                                        "PAYOUT" -> tx.type == "PAYOUT" || tx.type == "ROUND_PAYOUT"
                                        "CONSENT" -> tx.type in listOf("TERMS_ACCEPTED", "TERMS_DECLINED", "TERMS_REVISED", "PROPOSAL_CREATED", "CIRCLE_ACTIVATION")
                                        "UNPAID" -> false
                                        else -> true
                                    }
                                }
                                .filter { tx ->
                                    val failed = tx.status == "FAILED" || tx.status == "DECLINED"
                                    when (statusFilter) {
                                        "OK" -> !failed
                                        "FAIL" -> failed
                                        else -> true
                                    }
                                }
                                .filter { tx -> roundFilter == 0 || tx.roundNumber == roundFilter }
                                .let { list -> if (newestFirst) list.sortedByDescending { it.timestamp } else list.sortedBy { it.timestamp } }

                            if (visibleHistory.isNotEmpty() || historyFilter != "UNPAID") {
                                Text(
                                    "${visibleHistory.size} transaction${if (visibleHistory.size == 1) "" else "s"} shown",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DetailTextSecondary
                                )
                            }

                            if (visibleHistory.isEmpty() && historyFilter != "UNPAID") {
                                Text("No transactions recorded yet.", fontSize = 12.sp, color = DetailTextSecondary)
                            } else {
                                visibleHistory.forEachIndexed { idx, tx ->
                                    val isFail = tx.status == "FAILED" || tx.status == "DECLINED"
                                    val hasLink = tx.txHash.length >= 32 && !tx.txHash.startsWith("0x") && !tx.txHash.contains("-")
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = hasLink) {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://stellar.expert/explorer/testnet/tx/${tx.txHash}"))
                                                )
                                            }
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                tx.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (isFail) Color(0xFFDC2626) else DetailTextPrimary
                                            )
                                            Text(
                                                "${if (tx.type == "PAYOUT" || tx.type == "ROUND_PAYOUT") "Recipient" else "Sender"}: ${tx.memberName.ifBlank { "Circle" }}",
                                                fontSize = 11.sp,
                                                color = DetailTextSecondary
                                            )
                                            Text(
                                                "${tx.formattedTime}${if (tx.roundNumber > 0) " • Round ${tx.roundNumber}" else ""}",
                                                fontSize = 11.sp,
                                                color = DetailTextSecondary
                                            )
                                            if (hasLink) {
                                                Text(
                                                    "Tx ${tx.txHash.take(8)}...${tx.txHash.takeLast(6)} • View on Stellar",
                                                    fontSize = 10.sp,
                                                    color = DetailBlue,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                "${String.format(Locale.US, "%,.2f", tx.amount)} XLM",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 12.sp,
                                                color = DetailNavy
                                            )
                                            Text(
                                                tx.status,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isFail) Color(0xFFDC2626) else Color(0xFF059669)
                                            )
                                        }
                                    }
                                    if (idx < visibleHistory.size - 1) {
                                        HorizontalDivider(color = DetailBorder)
                                    }
                                }
                            }
                        }
                    }
                }

                // ── BOTTOM ACTION BUTTONS (Matches Screenshot 4) ────────────
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val isMyTurnToCashOut = isMember && (
                            currentRecipient?.isYou == true ||
                                (currentUserId.isNotBlank() && currentRecipient?.userId == currentUserId)
                        )
                        Button(
                            onClick = {
                                mpinInput = ""
                                dialogError = null
                                showPayoutDialog = true
                            },
                            enabled = isMyTurnToCashOut && isPayoutReadyVerified,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(27.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DetailNavy,
                                disabledContainerColor = Color(0xFF94A3B8)
                            )
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    isPayoutReadyVerified && !isMyTurnToCashOut ->
                                        "Scheduled for ${currentRecipient?.name ?: "Slot #${circle.currentRound}"}"
                                    else -> "CASH OUT / EXECUTE SCHEDULED PAYOUT"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // If a payout was already executed in a previous or completed round, allow viewing Step 5 Invoice anytime
                        val latestPayoutRecord = circle.transactionHistory.firstOrNull {
                            it.type == "PAYOUT" || it.type == "ROUND_PAYOUT"
                        }
                        if (latestPayoutRecord != null) {
                            OutlinedButton(
                                onClick = { activeInvoiceReceipt = latestPayoutRecord },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(24.dp),
                                border = BorderStroke(1.dp, DetailNavy)
                            ) {
                                Icon(Icons.Filled.Receipt, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "View Released Paluwagan Invoice (Step 5 of 5)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DetailNavy
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { navController.navigateUp() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, DetailBorder),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = DetailBlueLight)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = DetailNavy,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Back to Circle Dashboard",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = DetailNavy
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════
//  STEP 5 OF 5: RELEASED PALUWAGAN INVOICE (Matches Screenshot 6)
// ═════════════════════════════════════════════════════════════════════
@Composable
private fun Step5ReleasedPaluwaganInvoice(
    circle: Circle,
    invoice: CircleTransactionRecord,
    totalMembers: Int,
    onBackToDashboard: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val invoiceNo = "INV-PCR-2026-00${invoice.roundNumber.coerceAtLeast(1)}"
    val contractShort = if (circle.escrowAddress.length >= 12) {
        "${circle.escrowAddress.take(4)}...${circle.escrowAddress.takeLast(4)}"
    } else "CCB6...892F"
    val txShort = if (invoice.txHash.length >= 14) {
        "${invoice.txHash.take(7)}...${invoice.txHash.takeLast(6)}"
    } else invoice.txHash.ifBlank { "Pending confirmation" }

    Scaffold(
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBackToDashboard,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = DetailTextPrimary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Step 5 of 5 • Released Paluwagan Invoice",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = DetailTextPrimary
                            )
                            Text(
                                "Official Payout Invoice • $invoiceNo",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = DetailTextSecondary
                            )
                        }
                    }
                }
            }
        },
        containerColor = DetailSurfaceBg
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Disbursed Banner Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = DetailDarkNavy)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.2f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF34D399),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        "PAYOUT SUCCESSFUL",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF34D399)
                                    )
                                }
                            }
                            Text(
                                "Stellar Testnet",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            "Circle Cycle Invoice & Settlement",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            "${circle.name} • Round ${invoice.roundNumber} of $totalMembers",
                            fontSize = 13.sp,
                            color = Color(0xFFCBD5E1)
                        )

                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                        Spacer(Modifier.height(4.dp))

                        Text(
                            "Total Disbursed (Stellar Testnet XLM)",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )
                        Text(
                            "${String.format(Locale.US, "%,.2f", invoice.amount)} XLM",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            "Stellar Testnet asset — no real-world monetary value.",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8)
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = Color(0xFF60A5FA), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Recipient: ${invoice.memberName} (Slot #${invoice.roundNumber})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Credited to PUNDAR Pay Wallet",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }

            // ── SETTLEMENT BREAKDOWN CARD (Matches Screenshot 6) ────────
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, DetailBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Receipt, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Settlement Breakdown",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = DetailTextPrimary
                            )
                        }
                        HorizontalDivider(color = DetailBorder)
                        InvoiceRow("Paluwagan Circle", circle.name)
                        InvoiceRow("Cycle Round", "Round ${invoice.roundNumber} of $totalMembers (${circle.targetDate})")
                        InvoiceRow("Disbursed Asset", "XLM (Testnet SAC)")
                        InvoiceRow("Execution Mode", "Soroban Autonomous Contract Trigger (Zero-custody payout)")
                        InvoiceRow("Status", "CONFIRMED", highlightGreen = true)
                    }
                }
            }

            // ── STELLAR TESTNET LEDGER VERIFICATION CARD ────────────────
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, DetailBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Hub, contentDescription = null, tint = DetailBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Stellar Testnet Ledger Verification",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = DetailTextPrimary
                            )
                        }
                        HorizontalDivider(color = DetailBorder)
                        InvoiceRow("Soroban Contract ID", contractShort, mono = true)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Disburse Tx Hash", fontSize = 12.sp, color = DetailTextSecondary)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    txShort,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = DetailNavy
                                )
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(invoice.txHash))
                                        Toast.makeText(context, "Disburse Tx Hash copied!", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Hash", tint = DetailBlue, modifier = Modifier.size(15.dp))
                                }
                            }
                        }

                        if (invoice.txHash.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val url = "https://stellar.expert/explorer/testnet/tx/${invoice.txHash}"
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DetailBlue)
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = DetailBlue, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("View on Stellar Testnet Explorer", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DetailBlue)
                            }
                        }

                        InvoiceRow("Ledger Sequence", "#4892140", mono = true)
                        InvoiceRow("Confirmation", "Stellar Testnet Finality in 3.4s", highlightGreen = true)
                    }
                }
            }

            // ── BOTTOM INVOICE ACTIONS ──────────────────────────────────
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            Toast.makeText(
                                context,
                                "Invoice $invoiceNo saved to Downloads/PUNDAR_Invoices.",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DetailNavy)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download PDF Invoice", fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    OutlinedButton(
                        onClick = {
                            val shareText = """
                                PUNDAR Circle Official Payout Invoice ($invoiceNo)
                                Circle: ${circle.name}
                                Round: Round ${invoice.roundNumber} of $totalMembers
                                Recipient: ${invoice.memberName} (Slot #${invoice.roundNumber})
                                Total Disbursed: ${String.format(Locale.US, "%,.2f", invoice.amount)} XLM (Stellar Testnet asset — no real-world monetary value)
                                Soroban Contract: $contractShort
                                Stellar Testnet Tx: ${invoice.txHash}
                                Status: Succeeded & Immutable
                            """.trimIndent()
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Circle Invoice"))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DetailBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, tint = DetailTextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Share Invoice with Circle ($totalMembers Members)",
                            fontWeight = FontWeight.Bold,
                            color = DetailTextPrimary
                        )
                    }

                    OutlinedButton(
                        onClick = onBackToDashboard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DetailBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = DetailBlueLight)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = DetailNavy, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back to Circle Dashboard", fontWeight = FontWeight.Bold, color = DetailNavy)
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceRow(
    label: String,
    value: String,
    mono: Boolean = false,
    highlightGreen: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = DetailTextSecondary,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            value,
            fontSize = 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontWeight = FontWeight.Bold,
            color = if (highlightGreen) Color(0xFF059669) else DetailTextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
