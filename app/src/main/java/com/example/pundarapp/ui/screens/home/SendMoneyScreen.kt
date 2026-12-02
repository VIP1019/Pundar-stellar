package com.example.pundarapp.ui.screens.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.pundarapp.data.remote.AuthRepository
import com.example.pundarapp.data.remote.HomeRepository
import com.example.pundarapp.data.remote.NotificationRepository
import com.example.pundarapp.data.stellar.PayStellarClient
import com.example.pundarapp.data.stellar.PaymentResult
import com.example.pundarapp.data.stellar.StellarWalletManager
import com.example.pundarapp.data.stellar.Stroops
import com.example.pundarapp.ui.components.*
import com.example.pundarapp.ui.data.AppState
import com.example.pundarapp.ui.data.HomeActivity
import com.example.pundarapp.ui.navigation.Routes
import com.example.pundarapp.ui.theme.*
import com.example.pundarapp.ui.theme.PundarTheme
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendMoneyScreen(navController: NavController) {
    var recipientPhone by remember { mutableStateOf("") }
    var amount         by remember { mutableStateOf("") }
    var selectedAsset  by remember { mutableStateOf("XLM") } // "XLM" (default) or "PUNDAR"
    var isPhpMode      by remember { mutableStateOf(true) }
    var message        by remember { mutableStateOf("") }
    var isSending      by remember { mutableStateOf(false) }
    var showPinDialog  by remember { mutableStateOf(false) }
    var mpinInput      by remember { mutableStateOf("") }
    var errorMsg       by remember { mutableStateOf<String?>(null) }
    var showErrorDialog by remember { mutableStateOf(false) }
    var successReceipt by remember { mutableStateOf<StellarTransferReceipt?>(null) }
    var testnetContacts by remember { mutableStateOf<List<AuthRepository.UserData>>(emptyList()) }

    val context = LocalContext.current
    val scope   = rememberCoroutineScope()
    val myPublicKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()

    LaunchedEffect(errorMsg) {
        if (!errorMsg.isNullOrBlank()) {
            showErrorDialog = true
        }
    }

    if (showErrorDialog && !errorMsg.isNullOrBlank()) {
        PundarStatusDialog(
            title = "Transfer Error",
            message = errorMsg!!,
            isError = true,
            onDismiss = { showErrorDialog = false }
        )
    }

    successReceipt?.let { receipt ->
        OfficialTransferReceiptView(
            receipt = receipt,
            onDone = {
                successReceipt = null
                navController.navigateUp()
            }
        )
        return
    }

    LaunchedEffect(Unit) {
        AppState.fetchExchangeRate()
        AppState.refreshWalletBalance()
        testnetContacts = AuthRepository.searchUsers("")
            .filter { !it.stellarPublicKey.isNullOrBlank() }
    }

    val phpRate = AppState.getPhpRate()
    val rawAmount = amount.toDoubleOrNull() ?: 0.0
    val isPundarAsset = selectedAsset == "PUNDAR"
    val sendAmountPhp = if (isPundarAsset) rawAmount else if (isPhpMode) rawAmount else rawAmount * phpRate
    val sendAmountXlm = if (isPundarAsset) rawAmount else if (isPhpMode) AppState.phpToXlm(rawAmount) else rawAmount

    // PIN confirmation dialog
    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false; isSending = false; mpinInput = "" },
            containerColor   = PundarTheme.colors.surfacePrimary,
            shape            = RoundedCornerShape(20.dp),
            title = {
                Text("Confirm Transfer", fontWeight = FontWeight.Bold, color = PundarTheme.colors.textPrimary)
            },
            text = {
                Column {
                    Text(
                        if (isPundarAsset) {
                            "Sending ${String.format("%,.4f", rawAmount)} PUNDAR (Testnet Asset) to $recipientPhone"
                        } else {
                            "Sending ₱${String.format("%,.2f", sendAmountPhp)} (≈ ${String.format("%,.4f", sendAmountXlm)} XLM) to $recipientPhone"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = PundarTheme.colors.textSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value                = mpinInput,
                        onValueChange        = { if (it.length <= 4) mpinInput = it },
                        label                = { Text("Enter MPIN") },
                        keyboardOptions      = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier             = Modifier.fillMaxWidth(),
                        colors               = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor      = Blue400,
                            unfocusedBorderColor    = PundarTheme.colors.borderPrimary,
                            focusedContainerColor   = PundarTheme.colors.surfaceSecondary,
                            unfocusedContainerColor = PundarTheme.colors.surfaceSecondary,
                            focusedTextColor        = PundarTheme.colors.textPrimary,
                            unfocusedTextColor      = PundarTheme.colors.textPrimary,
                            cursorColor             = Blue400
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = mpinInput.length == 4,
                    onClick = {
                        showPinDialog = false
                        isSending     = true
                        scope.launch {
                            try {
                                val target = recipientPhone.trim()
                                val recipientPk: String
                                val recipientDisplayName: String
                                var recipientUserId: String? = null

                                // 1. Check registered PUNDAR accounts (by mobile number, username, or Stellar key)
                                val registeredRecipient = AuthRepository.findRegisteredUser(target)
                                if (registeredRecipient != null && !registeredRecipient.stellarPublicKey.isNullOrBlank()) {
                                    recipientPk = registeredRecipient.stellarPublicKey
                                    recipientDisplayName = registeredRecipient.name
                                    recipientUserId = registeredRecipient.phone.ifBlank { registeredRecipient.id }
                                } else if (PayStellarClient.isValidStellarPublicKey(target)) {
                                    // 2. Direct valid Stellar Testnet Ed25519 address (G..., 56 chars)
                                    recipientPk = target
                                    recipientDisplayName = "${target.take(6)}...${target.takeLast(4)}"
                                } else if (registeredRecipient != null) {
                                    errorMsg = "Registered user ${registeredRecipient.name} does not have a Stellar Testnet wallet configured yet."
                                    isSending = false
                                    return@launch
                                } else {
                                    errorMsg = "Enter a registered PUNDAR mobile number or a valid 56-character Stellar Testnet address (starting with G)."
                                    isSending = false
                                    return@launch
                                }

                                val senderPk   = AuthRepository.getCurrentUserStellarPublicKey() ?: ""
                                val senderSeed = AuthRepository.getCurrentUserEncryptedSeed() ?: ""
                                if (senderSeed.isBlank()) {
                                    errorMsg = "No non-custodial Stellar Testnet signer found for this session. Please log in again."
                                    isSending = false
                                    return@launch
                                }
                                if (senderPk.isNotBlank() && recipientPk.equals(senderPk, ignoreCase = true)) {
                                    errorMsg = "Cannot send funds to your own Stellar Testnet wallet address."
                                    isSending = false
                                    return@launch
                                }
                                val xlmFormatted = String.format(Locale.US, "%.7f", sendAmountXlm)
                                val stroops    = Stroops.fromXlmString(xlmFormatted)
                                if (stroops == null || stroops <= 0) {
                                    errorMsg  = "Enter a valid amount."
                                    isSending = false
                                    return@launch
                                }
                                val secret = try {
                                    StellarWalletManager.decryptSecretSeed(senderSeed, mpinInput)
                                } catch (e: Exception) {
                                    errorMsg  = "Incorrect PIN."
                                    isSending = false
                                    return@launch
                                }
                                val memoForChain = PayStellarClient.truncateMemoUtf8(
                                    message.ifBlank { "PUNDAR Send" },
                                    28
                                )
                                val result = if (isPundarAsset) {
                                    PayStellarClient.sendPundarAssetPayment(
                                        secret = secret,
                                        destination = recipientPk,
                                        amountStroops = stroops,
                                        memo = memoForChain
                                    )
                                } else {
                                    PayStellarClient.sendPayment(
                                        secret      = secret,
                                        destination = recipientPk,
                                        amountStroops = stroops,
                                        memo        = memoForChain
                                    )
                                }
                                if (result is PaymentResult.Success) {
                                    AppState.refreshWalletBalance()
                                    if (!isPundarAsset) {
                                        AppState.processPayRoundUp(
                                            sourceReference = result.hash,
                                            sourceAmount = sendAmountPhp,
                                            sourceLabel = "Send Money",
                                            mpin = mpinInput
                                        )
                                    }
                                    val assetLabel = if (isPundarAsset) "PUNDAR" else "XLM"
                                    val displayAmount = if (isPundarAsset) {
                                        "-${String.format(Locale.US, "%,.2f", rawAmount)} PUNDAR"
                                    } else {
                                        "-₱${String.format(Locale.US, "%,.2f", sendAmountPhp)}"
                                    }
                                    val activity = HomeActivity(
                                        icon       = "send",
                                        title      = "Sent $assetLabel to $recipientDisplayName",
                                        subtitle   = "${message.ifBlank { "Stellar Testnet Transfer" }} (${String.format(Locale.US, "%,.4f", sendAmountXlm)} $assetLabel)",
                                        amount     = displayAmount,
                                        isPositive = false,
                                        module     = "Wallet",
                                        referenceId = result.hash
                                    )
                                    AppState.addHomeActivity(activity)
                                    val uid = AuthRepository.getCurrentUserId()
                                    if (uid != null) HomeRepository.createActivity(uid, activity)

                                    // Also record incoming Stellar Testnet activity & notification for registered PUNDAR recipient
                                    val senderName = AuthRepository.getCurrentUserName().ifBlank { "PUNDAR User" }
                                    if (!recipientUserId.isNullOrBlank()) {
                                        val incomingActivity = HomeActivity(
                                            icon = "arrow_downward",
                                            title = "Received from $senderName",
                                            subtitle = "${message.ifBlank { "Stellar Testnet Transfer" }} (${String.format(Locale.US, "%,.4f", sendAmountXlm)} XLM)",
                                            amount = "+₱${String.format(Locale.US, "%,.2f", sendAmountPhp)}",
                                            isPositive = true,
                                            module = "Wallet",
                                            referenceId = result.hash
                                        )
                                        runCatching { HomeRepository.createActivity(recipientUserId, incomingActivity) }
                                        runCatching {
                                            NotificationRepository.sendNotification(
                                                userId = recipientUserId,
                                                title = "Received ₱${String.format(Locale.US, "%,.2f", sendAmountPhp)} on Stellar Testnet",
                                                message = "$senderName sent you ${String.format(Locale.US, "%,.4f", sendAmountXlm)} XLM (Tx: ${result.hash.take(10)}...).",
                                                kind = "INFO"
                                            )
                                        }
                                    }

                                    AppState.incrementPundarScore(2) // +2 points for sending money
                                    AppState.requestHomeRefresh()
                                    isSending = false
                                    successReceipt = StellarTransferReceipt(
                                        txHash = result.hash,
                                        recipientName = recipientDisplayName,
                                        destinationKey = recipientPk,
                                        amountPhp = sendAmountPhp,
                                        amountXlm = sendAmountXlm,
                                        assetCode = if (isPundarAsset) "PUNDAR" else "XLM",
                                        note = message.ifBlank { "Money Transfer" },
                                        timestamp = System.currentTimeMillis()
                                    )
                                } else {
                                    errorMsg = when (result) {
                                        is PaymentResult.Failure -> result.message
                                        is PaymentResult.Unknown -> "Network timed out. Check your balance before retrying."
                                        else -> "Transfer failed."
                                    }
                                    isSending = false
                                }
                            } catch (e: Exception) {
                                errorMsg  = e.message ?: "An error occurred."
                                isSending = false
                            } finally {
                                mpinInput = ""
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PundarTheme.colors.brandPrimary)
                ) { Text("Confirm", color = PundarTheme.colors.surfacePrimary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false; isSending = false; mpinInput = "" }) {
                    Text("Cancel", color = PundarTheme.colors.textMuted)
                }
            }
        )
    }

    Scaffold(
        topBar = {
            PundarDetailTopBar(title = "Send Money", onBack = { navController.navigateUp() })
        },
        containerColor = PundarTheme.colors.bgPrimary,
        bottomBar = {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                PundarPrimaryButton(
                    text    = if (isSending) "Sending…" else "Send Money",
                    enabled = !isSending && recipientPhone.isNotBlank()
                              && rawAmount > 0,
                    onClick = {
                        if (rawAmount <= 0 || sendAmountXlm <= 0) {
                            errorMsg = "Enter a valid amount."
                            return@PundarPrimaryButton
                        }
                        if (isPundarAsset) {
                            if (!AppState.hasPundarTrustlineState.value) {
                                errorMsg = "Your wallet has not enabled the PUNDAR Testnet trustline yet. Enable it on Home first."
                                return@PundarPrimaryButton
                            }
                            if (rawAmount > AppState.pundarTokenBalance.doubleValue) {
                                errorMsg = "Insufficient PUNDAR balance (${String.format(Locale.US, "%,.2f", AppState.pundarTokenBalance.doubleValue)} PUNDAR available)."
                                return@PundarPrimaryButton
                            }
                            showPinDialog = true
                            return@PundarPrimaryButton
                        }
                        val roundUpPhp = AppState.calculateRoundUpAmount(sendAmountPhp)
                        val roundUpXlm = AppState.phpToXlm(roundUpPhp)
                        if (sendAmountXlm + roundUpXlm > AppState.walletBalance.value) {
                            errorMsg = "Insufficient balance (${String.format("%,.2f", AppState.walletBalance.value)} XLM ≈ ₱${String.format("%,.2f", AppState.xlmToPhp(AppState.walletBalance.value))} available)."
                            return@PundarPrimaryButton
                        }
                        errorMsg = null
                        showPinDialog = true
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Balance card with Stellar Testnet status & live Horizon refresh
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0E2260), Color(0xFF1A3680))))
                    .border(1.dp, Blue400.copy(0.28f), RoundedCornerShape(18.dp))
                    .padding(18.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF34D399))
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Available Balance • Stellar Testnet",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(0.88f)
                            )
                        }
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Refresh Horizon Testnet Balance",
                            tint = Color.White.copy(0.8f),
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    AppState.refreshWalletBalance()
                                    Toast.makeText(context, "Syncing balance from Stellar Testnet...", Toast.LENGTH_SHORT).show()
                                }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (AppState.isBalanceHidden.value) "₱ •••••" else "₱ ${String.format(Locale.US, "%,.2f", AppState.xlmToPhp(AppState.walletBalance.value))}",
                        style      = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color      = Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (AppState.isBalanceHidden.value) "••••• XLM" else "≈ ${String.format(Locale.US, "%,.2f", AppState.walletBalance.value)} XLM  •  1 XLM = ₱${String.format(Locale.US, "%,.2f", phpRate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(0.75f)
                    )
                    if (myPublicKey.length == 56) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Stellar Testnet Address", myPublicKey))
                                Toast.makeText(context, "Your Stellar Testnet address copied", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(Icons.Filled.AccountBalanceWallet, null, tint = Color(0xFF60A5FA), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "Wallet: ${myPublicKey.take(6)}...${myPublicKey.takeLast(6)} (Tap to copy)",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }

            // Recipient field with QR scan shortcut
            Text("Recipient", style = MaterialTheme.typography.labelMedium,
                color = PundarTheme.colors.textSecondary, fontWeight = FontWeight.Medium)
            OutlinedTextField(
                value         = recipientPhone,
                onValueChange = {
                    recipientPhone = it
                    errorMsg = null
                },
                placeholder   = { Text("Mobile number or Stellar address (G...)", color = PundarTheme.colors.textDim) },
                leadingIcon   = { Icon(Icons.Filled.Person, null, tint = PundarTheme.colors.textMuted) },
                trailingIcon  = {
                    // QR scan shortcut
                    IconButton(onClick = { navController.navigate(Routes.SCAN) }) {
                        Icon(Icons.Filled.QrCodeScanner, "Scan QR", tint = Blue400)
                    }
                },
                supportingText = {
                    val trimmedTarget = recipientPhone.trim()
                    val matchedContact = testnetContacts.find {
                        it.phone.equals(trimmedTarget, ignoreCase = true) ||
                            it.stellarPublicKey.equals(trimmedTarget, ignoreCase = true)
                    }
                    if (matchedContact != null && !matchedContact.stellarPublicKey.isNullOrBlank()) {
                        Text(
                            "Verified Testnet Recipient: ${matchedContact.name} (${matchedContact.stellarPublicKey.take(6)}...${matchedContact.stellarPublicKey.takeLast(4)})",
                            color = Color(0xFF059669),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (PayStellarClient.isValidStellarPublicKey(trimmedTarget)) {
                        Text(
                            "Valid Stellar Testnet Public Key (${trimmedTarget.take(6)}...${trimmedTarget.takeLast(6)})",
                            color = Color(0xFF059669),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                modifier        = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                colors          = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor      = Blue400,
                    unfocusedBorderColor    = PundarTheme.colors.borderPrimary,
                    focusedContainerColor   = PundarTheme.colors.surfaceSecondary,
                    unfocusedContainerColor = PundarTheme.colors.surfaceSecondary,
                    focusedTextColor        = PundarTheme.colors.textPrimary,
                    unfocusedTextColor      = PundarTheme.colors.textPrimary,
                    cursorColor             = Blue400
                ),
                shape      = RoundedCornerShape(14.dp),
                singleLine = true
            )

            // Quick-select Verified Stellar Testnet Contacts
            if (testnetContacts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Verified Stellar Testnet Accounts",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PundarTheme.colors.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        testnetContacts.take(8).forEach { contact ->
                            val isChosen = recipientPhone.trim() == contact.phone ||
                                recipientPhone.trim() == contact.stellarPublicKey
                            Surface(
                                onClick = {
                                    recipientPhone = contact.phone
                                    errorMsg = null
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isChosen) PundarTheme.colors.brandPrimary.copy(alpha = 0.14f) else PundarTheme.colors.surfaceSecondary,
                                border = BorderStroke(
                                    1.dp,
                                    if (isChosen) PundarTheme.colors.brandPrimary else PundarTheme.colors.borderPrimary
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(PundarTheme.colors.brandPrimary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            contact.name.take(2).uppercase(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            contact.name,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PundarTheme.colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${contact.stellarPublicKey?.take(4)}...${contact.stellarPublicKey?.takeLast(4)}",
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = PundarTheme.colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Asset selector (XLM default vs PUNDAR Testnet Token)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !isPundarAsset,
                    onClick  = { selectedAsset = "XLM"; amount = ""; errorMsg = null },
                    label    = { Text("XLM (PHP)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                )
                FilterChip(
                    selected = isPundarAsset,
                    onClick  = { selectedAsset = "PUNDAR"; isPhpMode = false; amount = ""; errorMsg = null },
                    label    = {
                        Text(
                            "PUNDAR (${String.format(Locale.US, "%,.2f", AppState.pundarTokenBalance.doubleValue)})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                )
            }

            // Amount field
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isPundarAsset) "Amount (PUNDAR)" else if (isPhpMode) "Amount (PHP)" else "Amount (XLM)",
                    style = MaterialTheme.typography.labelMedium,
                    color = PundarTheme.colors.textSecondary,
                    fontWeight = FontWeight.Medium
                )
                if (!isPundarAsset) {
                    Text(
                        text = if (isPhpMode) "Switch to XLM" else "Switch to PHP (₱)",
                        style = MaterialTheme.typography.labelSmall,
                        color = Blue400,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            isPhpMode = !isPhpMode
                            amount = ""
                        }
                    )
                }
            }
            OutlinedTextField(
                value         = amount,
                onValueChange = {
                    val regex = if (!isPundarAsset && isPhpMode) Regex("^\\d*\\.?\\d{0,2}$") else Regex("^\\d*\\.?\\d{0,7}$")
                    if (it.isEmpty() || it.matches(regex)) amount = it
                },
                placeholder   = {
                    Text(
                        if (isPundarAsset) "0.00 PUNDAR" else if (isPhpMode) "₱ 0.00" else "0.00 XLM",
                        color = PundarTheme.colors.textDim
                    )
                },
                leadingIcon   = {
                    Text(
                        if (isPundarAsset) "PUNDAR" else if (isPhpMode) "₱" else "XLM",
                        color = PundarTheme.colors.textSecondary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                },
                supportingText = {
                    if (isPundarAsset) {
                        val balMsg = if (AppState.hasPundarTrustlineState.value) {
                            "Available: ${String.format("%,.4f", AppState.pundarTokenBalance.doubleValue)} PUNDAR (Testnet Issued Asset)"
                        } else {
                            "PUNDAR trustline not enabled yet. Enable it on Home first."
                        }
                        Text(balMsg, color = PundarTheme.colors.brandPrimary, fontWeight = FontWeight.Medium)
                    } else if (rawAmount > 0.0) {
                        Text(
                            text = if (isPhpMode)
                                "≈ ${String.format("%,.4f", sendAmountXlm)} XLM will be sent on Stellar"
                            else
                                "≈ ₱${String.format("%,.2f", sendAmountPhp)} (at ₱${String.format("%,.2f", phpRate)} / XLM)",
                            color = PundarTheme.colors.brandPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                },
                modifier        = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors          = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor      = Blue400,
                    unfocusedBorderColor    = PundarTheme.colors.borderPrimary,
                    focusedContainerColor   = PundarTheme.colors.surfaceSecondary,
                    unfocusedContainerColor = PundarTheme.colors.surfaceSecondary,
                    focusedTextColor        = PundarTheme.colors.textPrimary,
                    unfocusedTextColor      = PundarTheme.colors.textPrimary,
                    cursorColor             = Blue400
                ),
                shape      = RoundedCornerShape(14.dp),
                singleLine = true
            )

            // Quick amount chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val presets = if (isPhpMode) listOf("100", "200", "500", "1000") else listOf("10", "25", "50", "100")
                presets.forEach { preset ->
                    FilterChip(
                        selected = amount == preset,
                        onClick  = { amount = preset },
                        label    = { Text(if (isPhpMode) "₱$preset" else "$preset XLM", fontSize = 11.sp) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PundarTheme.colors.brandPrimary.copy(0.20f),
                            selectedLabelColor     = PundarTheme.colors.brandLight,
                            containerColor         = PundarTheme.colors.surfaceSecondary,
                            labelColor             = PundarTheme.colors.textMuted
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled         = true,
                            selected        = amount == preset,
                            borderColor     = PundarTheme.colors.borderPrimary,
                            selectedBorderColor = Blue400.copy(0.5f)
                        )
                    )
                }
            }

            // Message field
            Text("Note (Optional)", style = MaterialTheme.typography.labelMedium,
                color = PundarTheme.colors.textSecondary, fontWeight = FontWeight.Medium)
            OutlinedTextField(
                value         = message,
                onValueChange = { if (it.length <= 50) message = it },
                placeholder   = { Text("What's this for?", color = PundarTheme.colors.textDim) },
                modifier      = Modifier.fillMaxWidth(),
                colors        = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor      = Blue400,
                    unfocusedBorderColor    = PundarTheme.colors.borderPrimary,
                    focusedContainerColor   = PundarTheme.colors.surfaceSecondary,
                    unfocusedContainerColor = PundarTheme.colors.surfaceSecondary,
                    focusedTextColor        = PundarTheme.colors.textPrimary,
                    unfocusedTextColor      = PundarTheme.colors.textPrimary,
                    cursorColor             = Blue400
                ),
                shape     = RoundedCornerShape(14.dp),
                maxLines  = 2
            )

            // Error
            if (errorMsg != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(RedBg)
                        .border(1.dp, PundarTheme.colors.accentRed.copy(0.30f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon3DWarning(size = 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(errorMsg!!, color = Red400, style = MaterialTheme.typography.bodySmall)
                }
            }

            // QR scan tip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PundarTheme.colors.brandPrimary.copy(0.08f))
                    .border(1.dp, Blue400.copy(0.20f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.QrCodeScanner, null, tint = Blue400, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Transfers execute live on Stellar Testnet via Horizon. Tap the QR icon to scan a PUNDAR or SEP-0007 Stellar QR code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PundarTheme.colors.brandLight
                )
            }
        }
    }
}

private data class StellarTransferReceipt(
    val txHash: String,
    val recipientName: String,
    val destinationKey: String,
    val amountPhp: Double,
    val amountXlm: Double,
    val assetCode: String = "XLM",
    val note: String = "Money Transfer",
    val timestamp: Long = System.currentTimeMillis()
)

@Composable
private fun OfficialTransferReceiptView(
    receipt: StellarTransferReceipt,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val senderName = AuthRepository.getCurrentUserName().ifBlank { "PUNDAR User" }
    val sdfTime = remember { java.text.SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val sdfFull = remember { java.text.SimpleDateFormat("MMMM dd, yyyy '|' h:mm a", Locale.getDefault()) }
    val timeStr = sdfTime.format(java.util.Date(receipt.timestamp))
    val fullDateStr = sdfFull.format(java.util.Date(receipt.timestamp))
    val refNo = receipt.txHash.take(12).uppercase()
    val destShort = if (receipt.destinationKey.length >= 16) {
        "${receipt.destinationKey.take(8)}…${receipt.destinationKey.takeLast(8)}"
    } else receipt.destinationKey
    val hashShort = if (receipt.txHash.length >= 16) {
        "${receipt.txHash.take(8)}…${receipt.txHash.takeLast(8)}"
    } else receipt.txHash
    val recipientInitials = remember(receipt.recipientName) {
        val parts = receipt.recipientName.trim().split(" ").filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> (parts.first().take(1) + parts.last().take(1)).uppercase()
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "PU"
        }
    }

    Scaffold(
        containerColor = Color(0xFFF4F6F9),
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDone, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF0F172A))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Official Transfer Receipt",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = Color(0xFF0F172A)
                            )
                            Text(
                                "PUNDAR PAY · STELLAR TESTNET",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFFDCFCE7)
                    ) {
                        Text(
                            "CONFIRMED",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF15803D),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = onDone,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B192C))
                    ) {
                        Text("Done", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Double-Ring Dark Navy Checkmark Emblem (Matches Step 5 Official Invoice)
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE2E8F0)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0B192C)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Success",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Status Pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFE2E8F0))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0B192C))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Payment Successful",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0B192C)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                "Payment Sent Successfully!",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0F172A),
                textAlign = TextAlign.Center
            )
            Text(
                "Today, $timeStr • Horizon Testnet Finality",
                fontSize = 12.sp,
                color = Color(0xFF64748B),
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(Modifier.height(16.dp))

            Text(
                if (receipt.assetCode == "PUNDAR") {
                    "${String.format(Locale.US, "%,.2f", receipt.amountXlm)} PUNDAR"
                } else {
                    "₱${String.format(Locale.US, "%,.2f", receipt.amountPhp)}"
                },
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF0F172A)
            )
            Text(
                if (receipt.assetCode == "PUNDAR") {
                    "Issued Asset (GCAF5B…H3L57) · Stellar Testnet"
                } else {
                    "${String.format(Locale.US, "%,.4f", receipt.amountXlm)} XLM · Stellar Testnet"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF059669),
                modifier = Modifier.padding(top = 2.dp)
            )

            Spacer(Modifier.height(24.dp))

            // Card 1: Verified Recipient Summary
            Card(
                modifier = Modifier.fillMaxWidth(),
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
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0B192C)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            recipientInitials,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            receipt.recipientName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Wallet: $destShort",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF64748B),
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFFDCFCE7))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "✓ Verified",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF15803D),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Card 2: Formal Transaction Breakdown
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "TRANSACTION BREAKDOWN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        color = Color(0xFF64748B)
                    )
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = Color(0xFFF1F5F9))
                    Spacer(Modifier.height(6.dp))

                    FormalReceiptRow("Sender", senderName)
                    FormalReceiptRow("Recipient", receipt.recipientName)
                    FormalReceiptRow("Destination Key", destShort, mono = true)
                    FormalReceiptRow("Amount Sent (PHP)", "₱${String.format(Locale.US, "%,.2f", receipt.amountPhp)}")
                    FormalReceiptRow("On-Chain Settlement", "${String.format(Locale.US, "%,.7f", receipt.amountXlm)} XLM")
                    FormalReceiptRow("Network Fee", "0.00001 XLM")
                    FormalReceiptRow("Network", "Stellar Testnet")
                    FormalReceiptRow("Purpose / Note", receipt.note)
                    FormalReceiptRow("Reference No.", refNo, mono = true)
                    FormalReceiptRow("Date & Time", fullDateStr)
                    FormalReceiptRow("Transaction Hash", hashShort, mono = true)
                }
            }

            Spacer(Modifier.height(14.dp))

            // Primary Explorer Button (Full Width, Single Line, Never Wraps)
            OutlinedButton(
                onClick = {
                    val explorerUrl = "https://stellar.expert/explorer/testnet/tx/${receipt.txHash}"
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(explorerUrl)))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(23.dp),
                border = BorderStroke(1.dp, Color(0xFF0B192C)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, tint = Color(0xFF0B192C), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "View on Stellar Expert (Testnet)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0B192C),
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(Modifier.height(10.dp))

            // Secondary Actions Row: Copy Hash + Print Official Receipt
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Stellar Testnet Tx Hash", receipt.txHash))
                        Toast.makeText(context, "Transaction hash copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = Color(0xFF334155), modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Copy Tx Hash",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF334155),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = {
                        printReceipt(
                            context = context,
                            activity = HomeActivity(
                                icon = "send",
                                title = "Sent to ${receipt.recipientName}",
                                subtitle = "${receipt.note} (${String.format(Locale.US, "%,.4f", receipt.amountXlm)} XLM · Stellar Testnet)",
                                amount = "-₱${String.format(Locale.US, "%,.2f", receipt.amountPhp)}",
                                isPositive = false,
                                module = "Wallet",
                                timestamp = receipt.timestamp,
                                referenceId = receipt.txHash
                            ),
                            dateStr = fullDateStr,
                            userName = senderName
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
                ) {
                    Icon(Icons.Filled.Print, contentDescription = null, tint = Color(0xFF334155), modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Print Receipt",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF334155),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun FormalReceiptRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = Color(0xFF64748B),
            modifier = Modifier.weight(0.42f)
        )
        Text(
            value,
            fontSize = 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF0F172A),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
