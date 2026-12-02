package com.example.pundarapp.data.stellar

import android.util.Log
import com.soneso.stellar.sdk.AbstractTransaction
import com.soneso.stellar.sdk.AssetTypeCreditAlphaNum12
import com.soneso.stellar.sdk.AssetTypeNative
import com.soneso.stellar.sdk.FriendBot
import com.soneso.stellar.sdk.KeyPair
import com.soneso.stellar.sdk.MemoText
import com.soneso.stellar.sdk.Network
import com.soneso.stellar.sdk.PaymentOperation
import com.soneso.stellar.sdk.TransactionBuilder
import com.soneso.stellar.sdk.horizon.HorizonServer
import com.soneso.stellar.sdk.horizon.exceptions.BadRequestException
import com.soneso.stellar.sdk.horizon.exceptions.ConnectionErrorException
import com.soneso.stellar.sdk.horizon.exceptions.NetworkException
import com.soneso.stellar.sdk.horizon.exceptions.RequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Outcome of a payment attempt. */
sealed class PaymentResult {
    data class Success(val hash: String) : PaymentResult()
    data class Failure(val code: String, val message: String) : PaymentResult()
    /** Submitted but outcome unknown (timeout/connection). Resolve by hash on Horizon. */
    data class Unknown(val hash: String?) : PaymentResult()
}

/**
 * Pay-side Stellar Testnet client on the Soneso KMP SDK (`com.soneso.stellar.sdk.*`).
 */
object PayStellarClient {
    private const val TAG = "PayStellarClient"
    const val HORIZON_URL = "https://horizon-testnet.stellar.org"
    private const val FRIENDBOT_ATTEMPTS = 3

    private val horizon by lazy { HorizonServer(HORIZON_URL) }

    suspend fun generateKeyPair(): KeyPair = KeyPair.random()

    /**
     * Validates whether [address] is a structurally valid 56-character Stellar Ed25519 public key (`G...`).
     */
    fun isValidStellarPublicKey(address: String): Boolean {
        val trimmed = address.trim()
        if (!trimmed.startsWith("G") || trimmed.length != 56) return false
        return try {
            org.stellar.sdk.KeyPair.fromAccountId(trimmed)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Safely truncates [memo] so its UTF-8 byte length never exceeds Stellar's 28-byte MemoText limit.
     */
    fun truncateMemoUtf8(memo: String, maxBytes: Int = 28): String {
        val trimmed = memo.trim()
        if (trimmed.encodeToByteArray().size <= maxBytes) return trimmed
        val sb = StringBuilder()
        var byteCount = 0
        for (ch in trimmed) {
            val charBytes = ch.toString().encodeToByteArray().size
            if (byteCount + charBytes > maxBytes) break
            sb.append(ch)
            byteCount += charBytes
        }
        return sb.toString()
    }

    /**
     * Returns true ONLY when Horizon confirms the account does not exist on-chain (HTTP 404).
     * In Soneso SDK (`RequestBuilder.executeGetRequest`), HTTP 404 throws `BadRequestException(code = 404, body = ...)`
     * which is a subclass of `NetworkException(code = 404)`.
     * Timeouts (`RequestTimeoutException`), connectivity/cancellation (`ConnectionErrorException` / `CancellationException`),
     * and server errors (`BadResponseException` 5xx) all return false.
     */
    fun isMissingAccountError(t: Throwable?): Boolean =
        t is BadRequestException && t.code == 404

    /** Funds via FriendBot with retries. Succeeds if the account ends up existing on-chain. */
    suspend fun fundTestnetAccount(publicKey: String): Result<Boolean> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        repeat(FRIENDBOT_ATTEMPTS) { attempt ->
            try {
                if (FriendBot.fundTestnetAccount(publicKey)) return@withContext Result.success(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
            // Friendbot rejects already-funded accounts; treat an existing account as success.
            try {
                horizon.loadAccount(publicKey)
                return@withContext Result.success(true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            if (attempt < FRIENDBOT_ATTEMPTS - 1) delay(2000L * (attempt + 1))
        }
        Log.e(TAG, "Friendbot funding failed", lastError)
        Result.failure(lastError ?: Exception("Friendbot funding failed"))
    }

    /** Native XLM balance in stroops. Failure if the account is missing or Horizon is unreachable. */
    suspend fun getXlmBalance(publicKey: String): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val account = horizon.accounts().account(publicKey)
            val native = account.balances.firstOrNull { it.assetType == "native" }?.balance
                ?: return@withContext Result.success(0L)
            Result.success(Stroops.fromXlmString(native) ?: 0L)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching balance", e)
            Result.failure(e)
        }
    }

    /**
     * Recovers an account via Friendbot ONLY when [balanceResult] failed with a confirmed
     * missing-account response from Horizon (`BadRequestException` with HTTP status `404`).
     * Timeouts, offline errors, 5xx responses, and cancellations never trigger Friendbot.
     */
    suspend fun recoverMissingAccountBalance(
        publicKey: String,
        balanceResult: Result<Long>,
        fundAccount: suspend (String) -> Result<Boolean> = ::fundTestnetAccount,
        fetchBalance: suspend (String) -> Result<Long> = ::getXlmBalance
    ): Result<Long> {
        if (balanceResult.isSuccess) return balanceResult
        val error = balanceResult.exceptionOrNull()
        if (error is CancellationException) throw error
        if (!isMissingAccountError(error)) {
            return balanceResult
        }
        runCatching { Log.d(TAG, "Account $publicKey confirmed missing (HTTP 404). Attempting Friendbot recovery...") }
        val funded = fundAccount(publicKey)
        return if (funded.isSuccess) {
            fetchBalance(publicKey)
        } else {
            Result.failure(funded.exceptionOrNull() ?: error!!)
        }
    }

    /**
     * Builds, signs and submits one native XLM payment on Stellar Testnet.
     * Automatically ensures both source and destination accounts exist on Stellar Testnet
     * (recovering via Friendbot on HTTP 404) and truncates [memo] safely to <= 28 UTF-8 bytes.
     * [secret] is wiped before returning.
     */
    suspend fun sendPayment(
        secret: CharArray,
        destination: String,
        amountStroops: Long,
        memo: String
    ): PaymentResult = withContext(Dispatchers.IO) {
        if (amountStroops <= 0) {
            clearCharArray(secret)
            return@withContext PaymentResult.Failure("invalid_amount", "Amount must be greater than zero.")
        }
        val cleanDest = destination.trim()
        if (!isValidStellarPublicKey(cleanDest)) {
            clearCharArray(secret)
            return@withContext PaymentResult.Failure("invalid_destination", "Invalid Stellar Testnet address.")
        }
        val safeMemo = truncateMemoUtf8(memo, 28)

        // Stage 1: build & sign transaction on Stellar Testnet.
        val envelope: String
        val hash: String
        try {
            val keyPair = KeyPair.fromSecretSeed(secret)
            val sourceAccountId = keyPair.getAccountId()

            // Ensure sender account exists on Stellar Testnet (recover via Friendbot if HTTP 404)
            val source = try {
                horizon.loadAccount(sourceAccountId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isMissingAccountError(e)) {
                    fundTestnetAccount(sourceAccountId)
                    horizon.loadAccount(sourceAccountId)
                } else {
                    throw e
                }
            }

            // Ensure destination account exists on Stellar Testnet so PaymentOperation never fails with op_no_destination
            if (cleanDest != sourceAccountId) {
                try {
                    horizon.loadAccount(cleanDest)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isMissingAccountError(e)) {
                        fundTestnetAccount(cleanDest)
                    }
                }
            }

            val builder = TransactionBuilder(source, Network.TESTNET)
                .setBaseFee(AbstractTransaction.MIN_BASE_FEE)
                .addOperation(
                    PaymentOperation(
                        destination = cleanDest,
                        asset = AssetTypeNative,
                        amount = Stroops.toXlmString(amountStroops)
                    )
                )
                .setTimeout(180L)
            if (safeMemo.isNotEmpty()) builder.addMemo(MemoText(safeMemo))
            val tx = builder.build()
            tx.sign(keyPair)
            envelope = tx.toEnvelopeXdrBase64()
            hash = tx.hashHex()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Payment build failed", e)
            return@withContext mapError(e, hash = null, submitted = false)
        } finally {
            clearCharArray(secret)
        }

        // Stage 2: submit to Horizon Testnet. Timeouts here leave the outcome unknown.
        try {
            val response = horizon.submitTransaction(envelope)
            if (response.successful) PaymentResult.Success(response.hash)
            else PaymentResult.Failure("tx_failed", "The transaction was rejected by the network.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Payment submit failed", e)
            mapError(e, hash = hash, submitted = true)
        }
    }

    /**
     * Builds, signs and submits one classic PUNDAR issued-asset payment on Stellar Testnet.
     * Verifies both sender and destination accounts exist and that the destination has an
     * authorized PUNDAR trustline before submitting. [secret] is wiped before returning.
     */
    suspend fun sendPundarAssetPayment(
        secret: CharArray,
        destination: String,
        amountStroops: Long,
        memo: String
    ): PaymentResult = withContext(Dispatchers.IO) {
        if (amountStroops <= 0) {
            clearCharArray(secret)
            return@withContext PaymentResult.Failure("invalid_amount", "Amount must be greater than zero.")
        }
        val cleanDest = destination.trim()
        if (!isValidStellarPublicKey(cleanDest)) {
            clearCharArray(secret)
            return@withContext PaymentResult.Failure("invalid_destination", "Invalid Stellar Testnet address.")
        }
        val safeMemo = truncateMemoUtf8(memo, 28)

        val envelope: String
        val hash: String
        try {
            val keyPair = KeyPair.fromSecretSeed(secret)
            val sourceAccountId = keyPair.getAccountId()

            val source = horizon.loadAccount(sourceAccountId)
            val destAccount = horizon.accounts().account(cleanDest)
            val destHasTrustline = destAccount.balances.any {
                it.assetCode == StellarWalletManager.CIRCLE_ASSET_CODE &&
                    it.assetIssuer == StellarWalletManager.CIRCLE_ASSET_ISSUER
            }
            if (!destHasTrustline) {
                return@withContext PaymentResult.Failure(
                    "op_no_trust",
                    "Recipient wallet has not enabled the PUNDAR Testnet trustline yet."
                )
            }

            val pundarAsset = AssetTypeCreditAlphaNum12(
                code = StellarWalletManager.CIRCLE_ASSET_CODE,
                issuer = StellarWalletManager.CIRCLE_ASSET_ISSUER
            )
            val builder = TransactionBuilder(source, Network.TESTNET)
                .setBaseFee(AbstractTransaction.MIN_BASE_FEE)
                .addOperation(
                    PaymentOperation(
                        destination = cleanDest,
                        asset = pundarAsset,
                        amount = Stroops.toXlmString(amountStroops)
                    )
                )
                .setTimeout(180L)
            if (safeMemo.isNotEmpty()) builder.addMemo(MemoText(safeMemo))
            val tx = builder.build()
            tx.sign(keyPair)
            envelope = tx.toEnvelopeXdrBase64()
            hash = tx.hashHex()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PUNDAR asset payment build failed", e)
            return@withContext mapError(e, hash = null, submitted = false)
        } finally {
            clearCharArray(secret)
        }

        try {
            val response = horizon.submitTransaction(envelope)
            if (response.successful) PaymentResult.Success(response.hash)
            else PaymentResult.Failure("tx_failed", "The PUNDAR transfer was rejected by Stellar Testnet.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PUNDAR asset payment submit failed", e)
            mapError(e, hash = hash, submitted = true)
        }
    }

    /**
     * Executes a real on-chain Stellar Testnet deposit into [destinationPublicKey] by provisioning
     * a Testnet Friendbot bridge account and submitting a native XLM `PaymentOperation` on Testnet.
     * Returns [PaymentResult.Success] with the verifiable 64-hex Stellar Testnet transaction hash.
     */
    suspend fun creditTestnetWalletViaFriendbotBridge(
        destinationPublicKey: String,
        amountStroops: Long,
        memo: String = "PUNDAR Testnet CashIn"
    ): PaymentResult = withContext(Dispatchers.IO) {
        val cleanDest = destinationPublicKey.trim()
        if (!isValidStellarPublicKey(cleanDest)) {
            return@withContext PaymentResult.Failure("invalid_destination", "Wallet does not have a valid Stellar Testnet address.")
        }
        // Cap single Friendbot bridge transfer at 9,900 XLM (99_000_000_000 stroops) so fees + 1 XLM base reserve stay intact
        val safeStroops = amountStroops.coerceIn(10_000L, 99_000_000_000L)
        try {
            // Ensure destination account is initialized on Testnet first
            try {
                horizon.loadAccount(cleanDest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isMissingAccountError(e)) {
                    fundTestnetAccount(cleanDest)
                }
            }

            val bridgeKeyPair = KeyPair.random()
            val bridgeFunded = fundTestnetAccount(bridgeKeyPair.getAccountId())
            if (bridgeFunded.isFailure) {
                return@withContext PaymentResult.Failure(
                    "friendbot_unavailable",
                    "Stellar Testnet Friendbot faucet is temporarily busy. Please try again."
                )
            }
            val bridgeSeed = bridgeKeyPair.getSecretSeed()
                ?: return@withContext PaymentResult.Failure("seed_error", "Unable to initialize Testnet bridge signer.")
            sendPayment(
                secret = bridgeSeed,
                destination = cleanDest,
                amountStroops = safeStroops,
                memo = truncateMemoUtf8(memo, 28)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Testnet bridge Cash In failed", e)
            PaymentResult.Failure("bridge_error", e.message ?: "Stellar Testnet Cash In failed.")
        }
    }

    /** Verifies a submitted transaction hash directly on Horizon Testnet. */
    suspend fun verifyTransaction(hash: String): PaymentResult = withContext(Dispatchers.IO) {
        val cleanHash = hash.trim()
        if (cleanHash.isBlank()) {
            return@withContext PaymentResult.Failure("invalid_hash", "Transaction hash is blank.")
        }
        try {
            val tx = horizon.transactions().transaction(cleanHash)
            if (tx.successful) PaymentResult.Success(tx.hash)
            else PaymentResult.Failure("tx_failed", "Transaction was recorded on Stellar Testnet as failed.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapError(e, hash = cleanHash, submitted = true)
        }
    }

    fun clearCharArray(array: CharArray) {
        array.fill('\u0000')
    }

    internal fun mapError(e: Exception, hash: String?, submitted: Boolean): PaymentResult {
        if (e is RequestTimeoutException || e is ConnectionErrorException) {
            return if (submitted) PaymentResult.Unknown(hash)
            else PaymentResult.Failure("network_error", "Network problem. Please try again.")
        }
        if (e is BadRequestException) {
            if (e.code == 404) {
                return PaymentResult.Failure("account_not_found", "Account not found on Stellar Testnet.")
            }
            val (txCode, opCode) = parseResultCodes(e.body)
            val code = opCode ?: txCode ?: "bad_request"
            return PaymentResult.Failure(code, messageFor(code))
        }
        if (e is NetworkException && e.code == 404) {
            return PaymentResult.Failure("account_not_found", "Account not found on Stellar Testnet.")
        }
        return PaymentResult.Failure("error", e.message ?: "Payment failed.")
    }

    private fun parseResultCodes(body: String?): Pair<String?, String?> {
        if (body.isNullOrBlank()) return null to null
        return try {
            val codes = Json.parseToJsonElement(body).jsonObject["extras"]
                ?.jsonObject?.get("result_codes")?.jsonObject
            val tx = codes?.get("transaction")?.jsonPrimitive?.contentOrNull
            val op = codes?.opCode()
            tx to op
        } catch (e: Exception) {
            null to null
        }
    }

    // First non-success operation code, if any.
    private fun JsonObject.opCode(): String? =
        this["operations"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.firstOrNull { it != "op_success" }

    private fun messageFor(code: String): String = when (code) {
        "tx_bad_seq" -> "Your account changed while sending. Please try again."
        "op_underfunded", "tx_insufficient_balance" -> "Insufficient XLM balance."
        "op_no_destination" -> "The recipient account does not exist on Stellar Testnet."
        "op_low_reserve" -> "Not enough XLM left to keep the minimum account reserve."
        "op_no_trust" -> "Destination wallet has not enabled the PUNDAR Testnet trustline yet."
        "tx_insufficient_fee" -> "Network fee too low. Please try again."
        "tx_too_late" -> "The transaction expired. Please try again."
        else -> "Payment failed ($code)."
    }
}
