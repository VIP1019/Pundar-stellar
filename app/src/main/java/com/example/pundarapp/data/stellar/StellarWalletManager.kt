package com.example.pundarapp.data.stellar

import android.util.Base64
import android.util.Log
import com.example.pundarapp.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.stellar.sdk.*
import org.stellar.sdk.operations.*
import org.stellar.sdk.responses.*
import org.stellar.sdk.responses.sorobanrpc.*
import org.stellar.sdk.scval.Scv
import org.stellar.sdk.xdr.SCVal
import org.stellar.sdk.exception.BadRequestException
import java.math.BigDecimal
import java.math.BigInteger
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object StellarWalletManager {
    private const val TAG = "StellarWalletManager"
    private const val HORIZON_URL = "https://horizon-testnet.stellar.org"
    private const val SOROBAN_URL = "https://soroban-testnet.stellar.org:443"
    private const val FRIEND_BOT_URL = "https://friendbot.stellar.org/?addr="
    private const val ITERATIONS = 10000
    private const val KEY_LENGTH = 256
    private const val IV_SIZE = 12
    private const val TAG_SIZE = 128

    // Week 3 contract (adds request_payout). Previous: CBGZJWLQHJSRWFS2HMBD5SRWY5BAIB76PS7S5MGFJXNN34NF4QDSE3Y3
    const val CIRCLE_CONTRACT_ID = "CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS"

    // Project-issued Stellar Testnet asset for PUNDAR Circle (no real-world monetary value)
    // Deployed SAC Tx: 3bf568c05037307000a19a94e69c6ffd287a88a3613c9e2f10625e51f31d586a
    const val CIRCLE_ASSET_CODE = "PUNDAR"
    const val CIRCLE_ASSET_ISSUER = "GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57"
    const val CIRCLE_ASSET_SAC_ID = "CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD"

    const val USDC_ASSET_CODE = "USDC"
    const val USDC_ISSUER = "GBBD47IF6LWK7P7MDEVSCWR7DPUWV3NY3DTQEVFL4NAT4AQH3ZLLFLA5"

    // Native Testnet XLM SAC (used for network fees, reserves, and native XLM Testnet circles)
    const val NATIVE_SAC_ID = "CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC"

    private val sorobanServer = SorobanServer(SOROBAN_URL)

    fun generateKeyPair(): KeyPair {
        return KeyPair.random()
    }

    suspend fun fundTestnetAccount(publicKey: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Funding account: $publicKey")
            val response = URL("$FRIEND_BOT_URL$publicKey").readText()
            Log.d(TAG, "Friendbot response: $response")
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "Friendbot funding failed", e)
            Result.failure(e)
        }
    }

    fun encryptSecretSeed(seed: CharArray, mpin: String): String {
        val salt = SecureRandom().generateSeed(16)
        val iv = ByteArray(IV_SIZE)
        SecureRandom().nextBytes(iv)

        val secretKey = deriveKey(mpin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_SIZE, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)

        val seedBytes = seed.map { it.code.toByte() }.toByteArray()
        val encrypted = cipher.doFinal(seedBytes)
        
        // Zero out seedBytes immediately
        seedBytes.fill(0)

        val combined = ByteArray(salt.size + iv.size + encrypted.size)
        System.arraycopy(salt, 0, combined, 0, salt.size)
        System.arraycopy(iv, 0, combined, salt.size, iv.size)
        System.arraycopy(encrypted, 0, combined, salt.size + iv.size, encrypted.size)

        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptSecretSeed(encryptedBase64: String, mpin: String): CharArray {
        val combined = Base64.decode(encryptedBase64, Base64.NO_WRAP)
        val salt = combined.sliceArray(0 until 16)
        val iv = combined.sliceArray(16 until 16 + IV_SIZE)
        val encrypted = combined.sliceArray(16 + IV_SIZE until combined.size)

        val secretKey = deriveKey(mpin, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_SIZE, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

        val decryptedBytes = cipher.doFinal(encrypted)
        val result = CharArray(decryptedBytes.size) { decryptedBytes[it].toInt().toChar() }
        
        // Zero out decryptedBytes
        decryptedBytes.fill(0)

        return result
    }

    private fun deriveKey(mpin: String, salt: ByteArray): SecretKeySpec {
        val pepper = BuildConfig.STELLAR_PEPPER
        val password = (mpin + pepper).toCharArray()
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH)
        val tmp = factory.generateSecret(spec)
        
        // Zero out password
        password.fill('0')
        
        return SecretKeySpec(tmp.encoded, "AES")
    }

    suspend fun getXlmBalance(publicKey: String): Double = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            val balance = account.balances.find { it.assetType == "native" }?.balance ?: "0.0"
            balance.toDouble()
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching balance", e)
            0.0
        }
    }

    suspend fun getUsdcBalance(publicKey: String): Double = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            val balance = account.balances.find { 
                it.assetCode == USDC_ASSET_CODE && it.assetIssuer == USDC_ISSUER 
            }?.balance ?: "0.0"
            balance.toDouble()
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching USDC balance", e)
            0.0
        }
    }

    suspend fun hasUsdcTrustline(publicKey: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            account.balances.any { 
                it.assetCode == USDC_ASSET_CODE && it.assetIssuer == USDC_ISSUER 
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking trustline", e)
            false
        }
    }

    suspend fun hasPundarTrustline(publicKey: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            account.balances.any {
                it.assetCode == CIRCLE_ASSET_CODE && it.assetIssuer == CIRCLE_ASSET_ISSUER
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking PUNDAR trustline", e)
            false
        }
    }

    suspend fun getPundarBalance(publicKey: String): Double = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            val balance = account.balances.find {
                it.assetCode == CIRCLE_ASSET_CODE && it.assetIssuer == CIRCLE_ASSET_ISSUER
            }?.balance ?: "0.0"
            balance.toDouble()
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching PUNDAR balance", e)
            0.0
        }
    }

    suspend fun establishPundarTrustline(
        publicKey: String,
        encryptedSeed: String,
        mpin: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(encryptedSeed, mpin)
            val keyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)

            val pundarAsset = AssetTypeCreditAlphaNum12(CIRCLE_ASSET_CODE, CIRCLE_ASSET_ISSUER)
            val transaction = TransactionBuilder(account, Network.TESTNET)
                .addOperation(
                    ChangeTrustOperation.builder()
                        .asset(ChangeTrustAsset(pundarAsset))
                        .limit(BigDecimal("922337203685.4775807"))
                        .build()
                )
                .setTimeout(180L)
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .build()

            transaction.sign(keyPair)
            val response = server.submitTransaction(transaction)

            if (response.successful == true) {
                Result.success(response.hash)
            } else {
                Result.failure(Exception("Failed to establish PUNDAR trustline"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error establishing PUNDAR trustline", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun requestPundarTestnetDistribution(
        recipientPublicKey: String,
        amountPundar: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanDest = recipientPublicKey.trim()
        if (!PayStellarClient.isValidStellarPublicKey(cleanDest)) {
            return@withContext Result.failure(Exception("Invalid recipient Stellar Testnet public address."))
        }
        if (amountPundar <= 0.0) {
            return@withContext Result.failure(Exception("Distribution amount must be greater than zero."))
        }
        if (!hasPundarTrustline(cleanDest)) {
            return@withContext Result.failure(
                Exception("Enable the PUNDAR Testnet trustline on your wallet before requesting PUNDAR tokens.")
            )
        }

        // Verify the issuer account exists on Stellar Testnet
        try {
            Server(HORIZON_URL).accounts().account(CIRCLE_ASSET_ISSUER)
        } catch (e: Exception) {
            return@withContext Result.failure(
                Exception("PUNDAR issuer account ($CIRCLE_ASSET_ISSUER) could not be reached on Stellar Testnet: ${e.message}")
            )
        }

        val faucetUrl = BuildConfig.PUNDAR_FAUCET_URL.trim()
        if (faucetUrl.isBlank()) {
            return@withContext Result.failure(
                Exception(
                    "Issuer-side Testnet distributor is not configured (pundar.faucet.url is empty). " +
                        "The PUNDAR issuer ($CIRCLE_ASSET_ISSUER) secret key is kept off-device; configure an authorized issuer-side Testnet distribution endpoint or fund this wallet from the issuer account."
                )
            )
        }

        try {
            val conn = (URL(faucetUrl).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = org.json.JSONObject().apply {
                put("destination", cleanDest)
                put("amount", String.format(java.util.Locale.US, "%.7f", amountPundar))
                put("asset_code", CIRCLE_ASSET_CODE)
                put("asset_issuer", CIRCLE_ASSET_ISSUER)
            }.toString()
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                return@withContext Result.failure(Exception("PUNDAR Testnet distributor returned HTTP $code: $body"))
            }
            val txHash = org.json.JSONObject(body).optString("hash", "").trim()
            if (txHash.isBlank()) {
                return@withContext Result.failure(Exception("Distributor did not return a Stellar Testnet transaction hash."))
            }
            when (val verified = PayStellarClient.verifyTransaction(txHash)) {
                is PaymentResult.Success -> Result.success(verified.hash)
                is PaymentResult.Failure -> Result.failure(Exception(verified.message))
                is PaymentResult.Unknown -> Result.failure(Exception("Distribution submitted ($txHash) but not yet confirmed on Horizon."))
            }
        } catch (e: Exception) {
            Log.e(TAG, "requestPundarTestnetDistribution failed", e)
            Result.failure(Exception("PUNDAR distribution error: ${e.message}"))
        }
    }

    suspend fun establishUsdcTrustline(
        publicKey: String, 
        encryptedSeed: String, 
        mpin: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(encryptedSeed, mpin)
            val keyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)

            val usdcAsset = AssetTypeCreditAlphaNum4(USDC_ASSET_CODE, USDC_ISSUER)
            val transaction = TransactionBuilder(account, Network.TESTNET)
                .addOperation(
                    ChangeTrustOperation.builder()
                        .asset(ChangeTrustAsset(usdcAsset))
                        .limit(BigDecimal("922337203685.4775807"))
                        .build()
                )
                .setTimeout(180L)
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .build()

            transaction.sign(keyPair)
            val response = server.submitTransaction(transaction)

            if (response.successful == true) {
                Result.success(response.hash)
            } else {
                Result.failure(Exception("Failed to establish USDC trustline"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error establishing trustline", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun sendPayment(
        senderPublicKey: String,
        senderEncryptedSeed: String,
        senderMpin: String,
        recipientPublicKey: String,
        amountXlm: String,
        memo: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(senderEncryptedSeed, senderMpin)
            val sourceKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)

            val sourceAccount = server.accounts().account(senderPublicKey)
            
            val truncatedMemo = if (memo.length > 28) memo.substring(0, 28) else memo

            val transaction = TransactionBuilder(sourceAccount, Network.TESTNET)
                .addOperation(
                    PaymentOperation.builder()
                        .destination(recipientPublicKey)
                        .asset(AssetTypeNative())
                        .amount(BigDecimal(amountXlm))
                        .build()
                )
                .addMemo(Memo.text(truncatedMemo))
                .setTimeout(180L)
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .build()

            transaction.sign(sourceKeyPair)

            val response: TransactionResponse = server.submitTransaction(transaction)

            if (response.successful == true) {
                Result.success(response.hash)
            } else {
                Result.failure(Exception("Transaction failed. Check account balance and recipient."))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Payment failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun sendPathPayment(
        senderPublicKey: String,
        senderEncryptedSeed: String,
        senderMpin: String,
        recipientPublicKey: String,
        sendAssetCode: String, // "XLM" or "USDC"
        destAssetCode: String, // "XLM" or "USDC"
        sendAmount: String,
        memo: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (sendAssetCode == destAssetCode) {
            return@withContext sendPayment(
                senderPublicKey, senderEncryptedSeed, senderMpin, 
                recipientPublicKey, sendAmount, memo
            )
        }

        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(senderEncryptedSeed, senderMpin)
            val sourceKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)
            val sourceAccount = server.accounts().account(senderPublicKey)

            val sAsset = if (sendAssetCode == "XLM") AssetTypeNative() 
                         else AssetTypeCreditAlphaNum4(USDC_ASSET_CODE, USDC_ISSUER)
            val dAsset = if (destAssetCode == "XLM") AssetTypeNative() 
                         else AssetTypeCreditAlphaNum4(USDC_ASSET_CODE, USDC_ISSUER)

            val truncatedMemo = if (memo.length > 28) memo.substring(0, 28) else memo

            // We use Strict Send: send exact amount of sendAsset, receive whatever destAsset the path gives (min 0)
            val op = PathPaymentStrictSendOperation.builder()
                .sendAsset(sAsset)
                .sendAmount(BigDecimal(sendAmount))
                .destination(recipientPublicKey)
                .destAsset(dAsset)
                .destMin(BigDecimal("0"))
                .build()

            val transaction = TransactionBuilder(sourceAccount, Network.TESTNET)
                .addOperation(op)
                .addMemo(Memo.text(truncatedMemo))
                .setTimeout(180L)
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .build()

            transaction.sign(sourceKeyPair)
            val response = server.submitTransaction(transaction)

            if (response.successful == true) {
                Result.success(response.hash)
            } else {
                Result.failure(Exception("Path payment failed. Possibly no liquidity path found."))
            }
        } catch (e: BadRequestException) {
            val problem = e.problem
            val detail = problem?.detail ?: "Bad Request"
            val resultCodes = problem?.extras?.resultCodes
            val txCode = resultCodes?.transactionResultCode ?: ""
            val opCodes = resultCodes?.operationsResultCodes?.joinToString(",") ?: ""
            val fullError = "Horizon Error: $detail (TX: $txCode, Ops: $opCodes)"
            Log.e(TAG, "Path payment failed: $fullError")
            Result.failure(Exception(fullError))
        } catch (e: Exception) {
            Log.e(TAG, "Path payment failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    // --- SOROBAN CIRCLE METHODS ---

    @Volatile
    var lastContractTxHash: String = ""
        private set

    @Volatile
    var lastContractLedger: Long = 0L
        private set

    data class ContractCallResult(
        val txHash: String,
        val returnValue: SCVal?,
        val ledger: Long = 0L
    )

    data class CircleActivationResult(
        val sorobanCircleId: Long,
        val txHash: String,
        val ledger: Long = 0L
    )

    data class CircleContractTxResult(
        val txHash: String,
        val ledger: Long = 0L
    )

    /**
     * Activates a deterministic Circle on Stellar Testnet via Soroban `create_circle`
     * (locking members, fixed contribution, payout order, and schedule), returning the
     * Soroban Circle ID and the verifiable Stellar Testnet transaction hash.
     * Fails cleanly if the Soroban contract call fails (never falls back to plain XLM payments).
     */
    suspend fun activateCircleOnTestnet(
        adminPublicKey: String,
        adminEncryptedSeed: String,
        adminMpin: String,
        members: List<String>,
        contributionAmountXlm: Double,
        payoutOrder: List<String>,
        cycleDurationSeconds: Long,
        circleCurrency: String = "PHP"
    ): Result<CircleActivationResult> = withContext(Dispatchers.IO) {
        try {
            if (!PayStellarClient.isValidStellarPublicKey(adminPublicKey)) {
                return@withContext Result.failure(Exception("Disconnected or invalid organizer Stellar wallet."))
            }
            if (adminEncryptedSeed.isBlank()) {
                return@withContext Result.failure(Exception("Organizer wallet credentials are not available."))
            }
            val invalidMember = (members + payoutOrder).firstOrNull { !PayStellarClient.isValidStellarPublicKey(it) }
            if (invalidMember != null) {
                return@withContext Result.failure(Exception("All Circle members must have valid Stellar Testnet addresses."))
            }

            // Ensure all member Stellar accounts are funded on Testnet first
            val allAddresses = (members + payoutOrder + listOf(adminPublicKey)).distinct()
            for (addr in allAddresses) {
                try {
                    Server(HORIZON_URL).accounts().account(addr)
                } catch (_: Exception) {
                    fundTestnetAccount(addr)
                    delay(1500)
                }
            }

            val isPundarCircle = circleCurrency.equals(CIRCLE_ASSET_CODE, ignoreCase = true)
            if (isPundarCircle) {
                val missingTrustline = allAddresses.firstOrNull { !hasPundarTrustline(it) }
                if (missingTrustline != null) {
                    return@withContext Result.failure(
                        Exception(
                            "Member ${missingTrustline.take(6)}...${missingTrustline.takeLast(4)} has not enabled the PUNDAR Testnet trustline yet. All participants must enable PUNDAR before activating a PUNDAR Circle."
                        )
                    )
                }
                val insufficientMember = allAddresses.firstOrNull { getPundarBalance(it) < contributionAmountXlm }
                if (insufficientMember != null) {
                    val actualBal = getPundarBalance(insufficientMember)
                    return@withContext Result.failure(
                        Exception(
                            "Insufficient PUNDAR balance for ${insufficientMember.take(6)}...${insufficientMember.takeLast(4)} " +
                                "(has ${String.format(java.util.Locale.US, "%,.2f", actualBal)} PUNDAR, needs ${String.format(java.util.Locale.US, "%,.2f", contributionAmountXlm)} PUNDAR). " +
                                "Obtain Testnet PUNDAR from the authorized issuer ($CIRCLE_ASSET_ISSUER) before activating."
                        )
                    )
                }
            }

            // Never silently substitute NATIVE_SAC_ID for a PUNDAR Circle
            val chosenTokenAddress = if (isPundarCircle) CIRCLE_ASSET_SAC_ID else NATIVE_SAC_ID

            val sorobanRes = createCircle(
                adminPublicKey = adminPublicKey,
                adminEncryptedSeed = adminEncryptedSeed,
                adminMpin = adminMpin,
                members = members,
                contributionAmount = contributionAmountXlm,
                payoutOrder = payoutOrder,
                tokenAddress = chosenTokenAddress,
                cycleDurationSeconds = cycleDurationSeconds
            )
            if (sorobanRes.isSuccess && lastContractTxHash.isNotBlank()) {
                return@withContext Result.success(
                    CircleActivationResult(
                        sorobanCircleId = sorobanRes.getOrThrow(),
                        txHash = lastContractTxHash,
                        ledger = lastContractLedger
                    )
                )
            }
            Result.failure(
                sorobanRes.exceptionOrNull() ?: Exception("Soroban Circle activation failed on Stellar Testnet.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Submits a member's fixed contribution for the active round on Stellar Testnet
     * strictly via Soroban `contribute`, returning the confirmed Tx hash and ledger.
     * Never substitutes a plain XLM payment if Soroban fails.
     */
    suspend fun contributeToCircleOnTestnet(
        memberPublicKey: String,
        memberEncryptedSeed: String,
        memberMpin: String,
        sorobanCircleId: Long,
        amountXlm: Double,
        roundNumber: Int,
        escrowDestinationKey: String,
        circleCurrency: String = "PHP"
    ): Result<CircleContractTxResult> = withContext(Dispatchers.IO) {
        try {
            if (!PayStellarClient.isValidStellarPublicKey(memberPublicKey) || memberEncryptedSeed.isBlank()) {
                return@withContext Result.failure(Exception("Disconnected or invalid member Stellar wallet."))
            }
            if (sorobanCircleId <= 0L) {
                return@withContext Result.failure(Exception("Circle is not deployed on Soroban (invalid sorobanCircleId)."))
            }
            if (circleCurrency.equals(CIRCLE_ASSET_CODE, ignoreCase = true)) {
                if (!hasPundarTrustline(memberPublicKey)) {
                    return@withContext Result.failure(
                        Exception("Enable the PUNDAR Testnet trustline on Home before contributing to a PUNDAR Circle.")
                    )
                }
                val currentPundar = getPundarBalance(memberPublicKey)
                if (currentPundar < amountXlm) {
                    return@withContext Result.failure(
                        Exception(
                            "Insufficient PUNDAR balance (${String.format(java.util.Locale.US, "%,.2f", currentPundar)} PUNDAR available, " +
                                "${String.format(java.util.Locale.US, "%,.2f", amountXlm)} PUNDAR required). Obtain PUNDAR from the authorized Testnet issuer ($CIRCLE_ASSET_ISSUER) and retry."
                        )
                    )
                }
            }
            val res = contributeToCircle(
                memberPublicKey = memberPublicKey,
                memberEncryptedSeed = memberEncryptedSeed,
                memberMpin = memberMpin,
                circleId = sorobanCircleId,
                amount = amountXlm
            )
            if (res.isSuccess && lastContractTxHash.isNotBlank()) {
                return@withContext Result.success(
                    CircleContractTxResult(
                        txHash = lastContractTxHash,
                        ledger = lastContractLedger
                    )
                )
            }
            Result.failure(
                res.exceptionOrNull() ?: Exception("Soroban contribution failed on Stellar Testnet.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Invokes the scheduled payout for the active round on Stellar Testnet strictly via
     * Soroban `request_payout` (or legacy `check_and_payout` if the Circle is on an older deployment),
     * returning the confirmed Tx hash and ledger. Never falls back to a plain XLM payment.
     */
    suspend fun invokePayoutOnTestnet(
        callerPublicKey: String,
        callerEncryptedSeed: String,
        callerMpin: String,
        sorobanCircleId: Long,
        scheduledRecipientKey: String,
        scheduledPayoutXlm: Double,
        roundNumber: Int,
        contributionXlm: Double = 0.0,
        memberCount: Int = 0
    ): Result<CircleContractTxResult> = withContext(Dispatchers.IO) {
        try {
            if (!PayStellarClient.isValidStellarPublicKey(callerPublicKey) || callerEncryptedSeed.isBlank()) {
                return@withContext Result.failure(Exception("Disconnected or invalid caller Stellar wallet."))
            }
            if (sorobanCircleId <= 0L) {
                return@withContext Result.failure(Exception("Circle is not deployed on Soroban (invalid sorobanCircleId)."))
            }
            if (!PayStellarClient.isValidStellarPublicKey(scheduledRecipientKey)) {
                return@withContext Result.failure(Exception("Invalid scheduled recipient Stellar address."))
            }

            val payoutStroops = if (contributionXlm > 0.0 && memberCount > 0) {
                (contributionXlm * 10_000_000).toLong().toBigInteger() * memberCount.toBigInteger()
            } else {
                (scheduledPayoutXlm * 10_000_000).toLong().toBigInteger()
            }

            val res = requestPayout(
                callerPublicKey = callerPublicKey,
                callerEncryptedSeed = callerEncryptedSeed,
                callerMpin = callerMpin,
                circleId = sorobanCircleId,
                recipientPublicKey = scheduledRecipientKey,
                amountStroops = payoutStroops
            )
            if (res.isSuccess && lastContractTxHash.isNotBlank()) {
                return@withContext Result.success(
                    CircleContractTxResult(
                        txHash = lastContractTxHash,
                        ledger = lastContractLedger
                    )
                )
            }
            Result.failure(
                res.exceptionOrNull() ?: Exception("Soroban contract rejected the payout request.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createCircle(
        adminPublicKey: String,
        adminEncryptedSeed: String,
        adminMpin: String,
        members: List<String>,
        contributionAmount: Double,
        payoutOrder: List<String>,
        tokenAddress: String = CIRCLE_ASSET_SAC_ID,
        cycleDurationSeconds: Long = 604800 // 7 days
    ): Result<Long> = withContext(Dispatchers.IO) {
        Log.d(TAG, "createCircle started for admin $adminPublicKey")
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(adminEncryptedSeed, adminMpin)
            val adminKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            
            val amountStroops = (contributionAmount * 10_000_000).toLong().toBigInteger()

            val args = listOf(
                Scv.toVec(members.map { Scv.toAddress(it) }),
                Scv.toInt128(amountStroops),
                Scv.toVec(payoutOrder.map { Scv.toAddress(it) }),
                Scv.toAddress(tokenAddress),
                Scv.toUint64(BigInteger.valueOf(cycleDurationSeconds))
            )

            Log.d(TAG, "Ensuring account is funded before contract invocation...")
            try {
                val server = Server(HORIZON_URL)
                server.accounts().account(adminPublicKey)
            } catch (e: Exception) {
                Log.d(TAG, "Account not found or not funded. Attempting to fund with Friendbot...")
                fundTestnetAccount(adminPublicKey)
                kotlinx.coroutines.delay(3000) // Wait for funding to complete
            }

            Log.d(TAG, "Invoking create_circle contract function...")
            val result = invokeContract(adminPublicKey, adminKeyPair, "create_circle", args)
            if (result.isSuccess) {
                val scVal = result.getOrNull()
                val circleId = scVal?.u64?.uint64?.number?.toLong() ?: 0L
                Log.d(TAG, "create_circle success, circleId: $circleId")
                Result.success(circleId)
            } else {
                val error = result.exceptionOrNull()
                Log.e(TAG, "create_circle contract invocation failed: ${error?.message}")
                Result.failure(error ?: Exception("Unknown error in createCircle"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "createCircle failed with exception", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun contributeToCircle(
        memberPublicKey: String,
        memberEncryptedSeed: String,
        memberMpin: String,
        circleId: Long,
        amount: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(memberEncryptedSeed, memberMpin)
            val memberKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            
            val amountStroops = (amount * 10_000_000).toLong().toBigInteger()

            val args = listOf(
                Scv.toUint64(BigInteger.valueOf(circleId)),
                Scv.toAddress(memberPublicKey),
                Scv.toInt128(amountStroops)
            )

            val result = invokeContract(memberPublicKey, memberKeyPair, "contribute", args)
            if (result.isSuccess) {
                Result.success("Contribution successful")
            } else {
                Result.failure(result.exceptionOrNull()!!)
            }
        } catch (e: Exception) {
            Log.e(TAG, "contribute failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun requestPayout(
        callerPublicKey: String,
        callerEncryptedSeed: String,
        callerMpin: String,
        circleId: Long,
        recipientPublicKey: String,
        amountStroops: BigInteger
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(callerEncryptedSeed, callerMpin)
            val callerKeyPair = KeyPair.fromSecretSeed(decryptedSeed)

            val args = listOf(
                Scv.toUint64(BigInteger.valueOf(circleId)),
                Scv.toAddress(callerPublicKey),
                Scv.toAddress(recipientPublicKey),
                Scv.toInt128(amountStroops)
            )
            val result = invokeContract(callerPublicKey, callerKeyPair, "request_payout", args)
            if (result.isSuccess) {
                Result.success("Payout successful")
            } else {
                Result.failure(result.exceptionOrNull()!!)
            }
        } catch (e: Exception) {
            Log.e(TAG, "requestPayout failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun checkAndPayout(
        callerPublicKey: String,
        callerEncryptedSeed: String,
        callerMpin: String,
        circleId: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(callerEncryptedSeed, callerMpin)
            val callerKeyPair = KeyPair.fromSecretSeed(decryptedSeed)

            val args = listOf(Scv.toUint64(BigInteger.valueOf(circleId)))
            val result = invokeContract(callerPublicKey, callerKeyPair, "check_and_payout", args)
            if (result.isSuccess) {
                Result.success("Payout successful")
            } else {
                Result.failure(result.exceptionOrNull()!!)
            }
        } catch (e: Exception) {
            Log.e(TAG, "checkAndPayout failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun checkAndDissolve(
        callerPublicKey: String,
        callerEncryptedSeed: String,
        callerMpin: String,
        circleId: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(callerEncryptedSeed, callerMpin)
            val callerKeyPair = KeyPair.fromSecretSeed(decryptedSeed)

            val args = listOf(Scv.toUint64(BigInteger.valueOf(circleId)))
            val result = invokeContract(callerPublicKey, callerKeyPair, "check_and_dissolve", args)
            if (result.isSuccess) {
                Result.success("Circle dissolved and members refunded")
            } else {
                Result.failure(result.exceptionOrNull()!!)
            }
        } catch (e: Exception) {
            Log.e(TAG, "checkAndDissolve failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun getCircleState(circleId: Long): Result<CircleStateData> = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "getCircleState for circle $circleId")
            val server = Server(HORIZON_URL)
            // Use a funded public address for simulation
            val sourceAccount = server.accounts().account("GCID46I7QIVBZJKEOMKD5LPBIO6UO5RPAJCUN52L546WNS3HAJD434XQ")

            val invokeOp = InvokeHostFunctionOperation.invokeContractFunctionOperationBuilder(
                CIRCLE_CONTRACT_ID,
                "get_circle_state",
                listOf(Scv.toUint64(BigInteger.valueOf(circleId)))
            ).build()

            val transaction = TransactionBuilder(sourceAccount, Network.TESTNET)
                    .addOperation(invokeOp)
                    .setTimeout(180L)
                    .setBaseFee(Transaction.MIN_BASE_FEE)
                    .build()
            
            Log.d(TAG, "Simulating get_circle_state...")
            val simulateResponse = withTimeout(20000) {
                sorobanServer.simulateTransaction(transaction)
            }
            
            if (simulateResponse.error != null) {
                Log.e(TAG, "Simulation error in getCircleState: ${simulateResponse.error}")
                return@withContext Result.failure(Exception("Simulation error: ${simulateResponse.error}"))
            }

            val scVal = simulateResponse.results[0].parseXdr()
            val entries = scVal.map.scMap
            
            var currentCycle = 0
            var nextPayoutIndex = 0
            var pooledAmount = "0"
            var cycleDeadline = 0L
            var dissolved = false
            var contributionsMap = emptyMap<String, Boolean>()

            for (i in entries.indices) {
                val entry = entries[i]
                val key = Scv.fromSymbol(entry.key)
                when (key) {
                    "current_cycle" -> currentCycle = Scv.fromUint32(entry.`val`).toInt()
                    "next_payout_index" -> nextPayoutIndex = Scv.fromUint32(entry.`val`).toInt()
                    "pooled_amount" -> pooledAmount = Scv.fromInt128(entry.`val`).toString()
                    "cycle_deadline" -> cycleDeadline = Scv.fromUint64(entry.`val`).toLong()
                    "dissolved" -> dissolved = Scv.fromBoolean(entry.`val`)
                    "contributions" -> {
                        val cMapEntries = entry.`val`.map.scMap
                        val tempMap = mutableMapOf<String, Boolean>()
                        for (j in cMapEntries.indices) {
                            val cEntry = cMapEntries[j]
                            tempMap[Scv.fromAddress(cEntry.key).toString()] = Scv.fromBoolean(cEntry.`val`)
                        }
                        contributionsMap = tempMap
                    }
                }
            }

            Result.success(CircleStateData(
                currentCycle = currentCycle,
                nextPayoutIndex = nextPayoutIndex,
                pooledAmount = pooledAmount.toBigDecimal().movePointLeft(7).toDouble(),
                cycleDeadline = cycleDeadline,
                dissolved = dissolved,
                contributions = contributionsMap
            ))
        } catch (e: Exception) {
            Log.e(TAG, "getCircleState failed", e)
            Result.failure(e)
        }
    }

    private suspend fun invokeContract(
        sourcePublicKey: String,
        sourceKeyPair: KeyPair,
        functionName: String,
        args: List<SCVal>
    ): Result<SCVal?> = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "invokeContract: $functionName")
            val server = Server(HORIZON_URL)
            val sourceAccount = server.accounts().account(sourcePublicKey)

            val invokeOp = InvokeHostFunctionOperation.invokeContractFunctionOperationBuilder(
                CIRCLE_CONTRACT_ID,
                functionName,
                args
            ).build()

            // Preflight (Simulation) with 30s timeout
            Log.d(TAG, "Simulating transaction...")
            val simulateResponse = withTimeout(30000) {
                val transactionPreflight = TransactionBuilder(sourceAccount, Network.TESTNET)
                        .addOperation(invokeOp)
                        .setTimeout(180L)
                        .setBaseFee(Transaction.MIN_BASE_FEE)
                        .build()
                sorobanServer.simulateTransaction(transactionPreflight)
            }
            
            if (simulateResponse.error != null) {
                Log.e(TAG, "Simulation error: ${simulateResponse.error}")
                return@withContext Result.failure(Exception("Soroban simulation rejected: ${simulateResponse.error}"))
            }

            val preparedTransaction = sorobanServer.prepareTransaction(
                TransactionBuilder(sourceAccount, Network.TESTNET)
                    .addOperation(invokeOp)
                    .setTimeout(180L)
                    .setBaseFee(Transaction.MIN_BASE_FEE)
                    .build(),
                simulateResponse
            )

            preparedTransaction.sign(sourceKeyPair)

            Log.d(TAG, "Sending transaction...")
            val sendResponse = withTimeout(30000) {
                sorobanServer.sendTransaction(preparedTransaction)
            }

            when (sendResponse.status) {
                SendTransactionResponse.SendTransactionStatus.ERROR -> {
                    val detail = sendResponse.errorResultXdr ?: "Unknown Soroban submission error"
                    Log.e(TAG, "Send error: $detail")
                    return@withContext Result.failure(Exception("Soroban submission error: $detail"))
                }
                SendTransactionResponse.SendTransactionStatus.TRY_AGAIN_LATER -> {
                    return@withContext Result.failure(Exception("Soroban RPC is busy (TRY_AGAIN_LATER). Please retry."))
                }
                SendTransactionResponse.SendTransactionStatus.PENDING,
                SendTransactionResponse.SendTransactionStatus.DUPLICATE -> {
                    val txHash = sendResponse.hash?.takeIf { it.isNotBlank() }
                        ?: return@withContext Result.failure(Exception("Soroban RPC did not return a transaction hash."))
                    Log.d(TAG, "Transaction sent. Hash: $txHash. Polling for confirmation...")

                    val (resultScVal, confirmedLedger) = withTimeout(60000) {
                        var getResponse = sorobanServer.getTransaction(txHash)
                        var attempts = 0
                        while (getResponse.status == GetTransactionResponse.GetTransactionStatus.NOT_FOUND) {
                            if (attempts >= 30) break
                            Log.d(TAG, "Transaction pending, polling... (attempt $attempts)")
                            delay(2000)
                            getResponse = sorobanServer.getTransaction(txHash)
                            attempts++
                        }

                        when (getResponse.status) {
                            GetTransactionResponse.GetTransactionStatus.SUCCESS -> {
                                Log.d(TAG, "Transaction confirmed at ledger ${getResponse.ledger}!")
                                val meta = getResponse.parseResultMetaXdr()
                                val returnVal = meta.v4?.sorobanMeta?.returnValue
                                    ?: meta.v3?.sorobanMeta?.returnValue
                                lastContractTxHash = txHash
                                lastContractLedger = getResponse.ledger ?: 0L
                                returnVal to (getResponse.ledger ?: 0L)
                            }
                            GetTransactionResponse.GetTransactionStatus.FAILED -> {
                                throw Exception("Soroban contract transaction failed on-chain (Tx: $txHash).")
                            }
                            GetTransactionResponse.GetTransactionStatus.NOT_FOUND, null -> {
                                throw Exception("Soroban transaction timed out / expired before confirmation (Tx: $txHash).")
                            }
                        }
                    }
                    Log.d(TAG, "Confirmed $functionName ($txHash) at ledger $confirmedLedger")
                    Result.success(resultScVal)
                }
                null -> {
                    return@withContext Result.failure(Exception("Soroban RPC returned null status."))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "invokeContract failed with exception", e)
            Result.failure(e)
        }
    }

    fun clearCharArray(array: CharArray) {
        array.fill('0')
    }
    // ── MOCK RWA PROTOTYPE ───────────────────────────────────────────

    suspend fun fundMockIssuerIfNecessary(): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            try {
                server.accounts().account(MockRwaIssuer.ISSUER_KEYPAIR.accountId)
                Result.success(true)
            } catch (e: Exception) {
                // Not found, fund it
                fundTestnetAccount(MockRwaIssuer.ISSUER_KEYPAIR.accountId)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getRwaBalance(publicKey: String): String = withContext(Dispatchers.IO) {
        try {
            val server = Server(HORIZON_URL)
            val account = server.accounts().account(publicKey)
            
            val balance = account.balances.find { 
                it.assetCode == MockRwaIssuer.ASSET_CODE && it.assetIssuer == MockRwaIssuer.ISSUER_KEYPAIR.accountId 
            }
            balance?.balance ?: "0.00"
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching RWA balance", e)
            "0.00"
        }
    }

    suspend fun buyMockRwa(
        userPublicKey: String,
        userEncryptedSeed: String,
        userMpin: String,
        amount: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            // 1. Ensure issuer is funded
            fundMockIssuerIfNecessary()

            decryptedSeed = decryptSecretSeed(userEncryptedSeed, userMpin)
            val userKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)
            val userAccount = server.accounts().account(userPublicKey)

            // 2. Check if trustline exists
            val hasTrustline = userAccount.balances.any {
                it.assetCode == MockRwaIssuer.ASSET_CODE && it.assetIssuer == MockRwaIssuer.ISSUER_KEYPAIR.accountId
            }

            val transactionBuilder = TransactionBuilder(userAccount, Network.TESTNET)
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .setTimeout(180L)

            var operationsAdded = 0
            if (!hasTrustline) {
                transactionBuilder.addOperation(
                    ChangeTrustOperation.builder()
                        .asset(ChangeTrustAsset(MockRwaIssuer.ASSET))
                        .limit(BigDecimal("1000000000"))
                        .build()
                )
                operationsAdded++
            }
            
            if (operationsAdded > 0) {
                val tx = transactionBuilder.build()
                tx.sign(userKeyPair)
                val response = server.submitTransaction(tx)
                if (response.successful != true) {
                    return@withContext Result.failure(Exception("Failed to establish trustline"))
                }
            }

            // 3. Issuer sends asset to user
            val issuerAccount = server.accounts().account(MockRwaIssuer.ISSUER_KEYPAIR.accountId)
            val issuerTx = TransactionBuilder(issuerAccount, Network.TESTNET)
                .addOperation(
                    PaymentOperation.builder()
                        .destination(userPublicKey)
                        .asset(MockRwaIssuer.ASSET)
                        .amount(BigDecimal(amount))
                        .build()
                )
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .setTimeout(180L)
                .build()

            issuerTx.sign(MockRwaIssuer.ISSUER_KEYPAIR)
            val issuerResponse = server.submitTransaction(issuerTx)

            if (issuerResponse.successful == true) {
                Result.success(issuerResponse.hash)
            } else {
                Result.failure(Exception("Failed to buy asset"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "buyMockRwa failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }

    suspend fun sellMockRwa(
        userPublicKey: String,
        userEncryptedSeed: String,
        userMpin: String,
        amount: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var decryptedSeed: CharArray? = null
        try {
            decryptedSeed = decryptSecretSeed(userEncryptedSeed, userMpin)
            val userKeyPair = KeyPair.fromSecretSeed(decryptedSeed)
            val server = Server(HORIZON_URL)
            val userAccount = server.accounts().account(userPublicKey)

            val tx = TransactionBuilder(userAccount, Network.TESTNET)
                .addOperation(
                    PaymentOperation.builder()
                        .destination(MockRwaIssuer.ISSUER_KEYPAIR.accountId)
                        .asset(MockRwaIssuer.ASSET)
                        .amount(BigDecimal(amount))
                        .build()
                )
                .setBaseFee(Transaction.MIN_BASE_FEE)
                .setTimeout(180L)
                .build()

            tx.sign(userKeyPair)
            val response = server.submitTransaction(tx)

            if (response.successful == true) {
                Result.success(response.hash)
            } else {
                Result.failure(Exception("Failed to sell asset"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "sellMockRwa failed", e)
            Result.failure(e)
        } finally {
            decryptedSeed?.let { clearCharArray(it) }
        }
    }
}

data class CircleStateData(
    val currentCycle: Int,
    val nextPayoutIndex: Int,
    val pooledAmount: Double,
    val cycleDeadline: Long,
    val dissolved: Boolean,
    val contributions: Map<String, Boolean>
)
