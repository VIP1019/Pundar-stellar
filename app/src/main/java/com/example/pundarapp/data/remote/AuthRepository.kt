package com.example.pundarapp.data.remote

import android.util.Log
import androidx.compose.runtime.mutableStateOf
import com.example.pundarapp.data.stellar.PayStellarClient
import com.example.pundarapp.data.stellar.StellarWalletManager
import com.example.pundarapp.ui.data.AppState
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

object AuthRepository {
    private const val TAG = "AuthRepository"
    private val db = FirebaseFirestore.getInstance()
    private val usersCollection = db.collection("users")

    /** Observable session — screens recompose when this changes. */
    val currentUserState = mutableStateOf<UserData?>(null)
    
    private var prefs: android.content.SharedPreferences? = null

    fun initPrefs(context: android.content.Context) {
        prefs = context.getSharedPreferences("auth_prefs", android.content.Context.MODE_PRIVATE)
        val id = prefs?.getString("user_id", null)
        val name = prefs?.getString("user_name", null)
        val phone = prefs?.getString("user_phone", null)
        val pk = prefs?.getString("user_pk", null)
        val pi = prefs?.getString("user_pi", null)
        
        if (id != null && name != null && phone != null) {
            val effectivePi = pi?.takeIf { it.isNotBlank() }
                ?: prefs?.getString("profile_image_$phone", null)?.takeIf { it.isNotBlank() }
            currentUserState.value = UserData(
                id = id,
                name = name,
                phone = phone,
                stellarPublicKey = pk,
                profileImageUrl = effectivePi
            )
        }
    }
    
    private fun saveSession(user: UserData) {
        prefs?.edit()?.apply {
            putString("user_id", user.id)
            putString("user_name", user.name)
            putString("user_phone", user.phone)
            putString("user_pk", user.stellarPublicKey)
            putString("user_pi", user.profileImageUrl)
            apply()
        }
    }


    data class UserData(
        val id: String,
        val name: String,
        val phone: String,
        val stellarPublicKey: String? = null,
        val profileImageUrl: String? = null,
        val walletBalance: Double = 0.0,
        val pundarScore: Int = 800,
        val isCircleBanned: Boolean = false,
        val circleBanReason: String = ""
    )

    suspend fun registerWithPhone(phone: String, fullName: String, mpin: String): Result<Boolean> {
        return try {
            val cleanPhone = phone.trim()
            Log.d(TAG, "registerWithPhone: phone=$cleanPhone")

            // Check if phone number already exists with a timeout
            val existing = kotlinx.coroutines.withTimeout(5000) { usersCollection.document(cleanPhone).get().await() }
            if (existing.exists()) {
                Log.w(TAG, "registerWithPhone: phone already exists")
                return Result.failure(Exception("This mobile number is already registered."))
            }

            // Generate Stellar Wallet
            val keyPair = PayStellarClient.generateKeyPair()
            val publicKey = keyPair.getAccountId()
            val seed = keyPair.getSecretSeed() ?: throw IllegalStateException("Keypair has no seed")

            // Fund account on Testnet via Friendbot (20s timeout for mobile networks)
            try {
                kotlinx.coroutines.withTimeout(20000) {
                    PayStellarClient.fundTestnetAccount(publicKey)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Friendbot funding failed or timed out. Continuing registration.", e)
            }

            // Fetch initial on-chain balance if funded
            val initialBalance = try {
                val bal = PayStellarClient.getXlmBalance(publicKey).getOrNull()
                if (bal != null) bal.toDouble() / com.example.pundarapp.data.stellar.Stroops.PER_XLM else 0.0
            } catch (_: Exception) { 0.0 }

            // Encrypt seed
            val encryptedSeed = StellarWalletManager.encryptSecretSeed(seed, mpin)
            // Clear seed
            StellarWalletManager.clearCharArray(seed)

            // Store user directly in Firestore
            val userData = hashMapOf(
                "phone_number" to cleanPhone,
                "full_name" to fullName.trim(),
                "mpin" to mpin.trim(),
                "pundar_score" to 800,
                "created_at" to System.currentTimeMillis(),
                "stellarPublicKey" to publicKey,
                "encryptedStellarSeed" to encryptedSeed,
                "isCustodial" to true,
                "wallet_balance" to initialBalance,
                "walletBalance" to initialBalance
            )
            kotlinx.coroutines.withTimeout(5000) { usersCollection.document(cleanPhone).set(userData).await() }
            Log.d(TAG, "registerWithPhone: success (initialBalance=$initialBalance)")

            // Auto-login: set session & load balance
            val user = UserData(
                id = cleanPhone,
                name = fullName.trim(),
                phone = cleanPhone,
                stellarPublicKey = publicKey,
                walletBalance = initialBalance
            )
            currentUserState.value = user
            saveSession(user)
            AppState.syncAuthenticatedWalletSession(cleanPhone, initialBalance)

            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "registerWithPhone failed", e)
            // Map common Firestore failures to user-friendly messages
            val friendly = mapFirestoreError(e)
            Result.failure(Exception(friendly, e))
        }
    }

    suspend fun loginWithPhone(phone: String, mpin: String): Result<Boolean> {
        return try {
            val cleanPhone = phone.trim()
            Log.d(TAG, "loginWithPhone: phone=$cleanPhone")

            // Look up user in Firestore by phone number
            val doc = kotlinx.coroutines.withTimeout(5000) { usersCollection.document(cleanPhone).get().await() }

            if (!doc.exists()) {
                Log.w(TAG, "loginWithPhone: account not found")
                return Result.failure(Exception("Account not found. Please register first."))
            }

            // Verify MPIN
            val storedMpin = doc.getString("mpin") ?: ""
            if (storedMpin != mpin.trim()) {
                Log.w(TAG, "loginWithPhone: incorrect mpin")
                return Result.failure(Exception("Incorrect MPIN. Please try again."))
            }

            // Set session
            val name = doc.getString("full_name") ?: "User"
            val publicKey = doc.getString("stellarPublicKey")
            val remoteProfileImage = doc.getString("profile_image_url")?.takeIf { it.isNotBlank() }
            val localProfileImage = prefs?.getString("profile_image_$cleanPhone", null)?.takeIf { it.isNotBlank() }
            val profileImage = localProfileImage ?: remoteProfileImage
            val balance = doc.getDouble("wallet_balance")
                ?: doc.getDouble("walletBalance")
                ?: 0.0

            val user = UserData(
                id = cleanPhone,
                name = name,
                phone = cleanPhone,
                stellarPublicKey = publicKey,
                profileImageUrl = profileImage,
                walletBalance = balance,
                pundarScore = doc.getLong("pundar_score")?.toInt() ?: 800,
                isCircleBanned = doc.getBoolean("is_circle_banned") ?: false,
                circleBanReason = doc.getString("circle_ban_reason") ?: ""
            )
            currentUserState.value = user
            saveSession(user)
            AppState.pundarScore.intValue = user.pundarScore
            AppState.isCircleBanned.value = user.isCircleBanned
            AppState.circleBanReason.value = user.circleBanReason
            AppState.syncAuthenticatedWalletSession(cleanPhone, balance)
            Log.d(TAG, "loginWithPhone: success (balance=$balance)")

            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "loginWithPhone failed", e)
            val friendly = mapFirestoreError(e)
            Result.failure(Exception(friendly, e))
        }
    }

    private fun mapFirestoreError(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("UNAVAILABLE", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true) ->
                "Cannot reach Firebase. Check your internet connection."
            msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Firestore permission denied. Update your Firestore security rules in the Firebase Console to allow reads/writes on the 'users' collection."
            msg.contains("NOT_FOUND", ignoreCase = true) ||
                msg.contains("does not exist", ignoreCase = true) ->
                "Firestore database has not been created yet. Open the Firebase Console and create a Firestore database for project 'pundar-app'."
            else -> "Auth error: $msg"
        }
    }

    fun isUserLoggedIn(): Boolean = currentUserState.value != null

    fun getCurrentUserId(): String? = currentUserState.value?.id

    fun getCurrentUserName(): String = currentUserState.value?.name ?: "User"

    fun getCurrentUserPhone(): String = currentUserState.value?.phone ?: ""

    fun getCurrentUserStellarPublicKey(): String? = currentUserState.value?.stellarPublicKey

    fun getCurrentUserProfileImageUrl(): String? = currentUserState.value?.profileImageUrl

    suspend fun getCurrentUserEncryptedSeed(): String? {
        val phone = getCurrentUserPhone()
        if (phone.isBlank()) return null
        return try {
            val doc = usersCollection.document(phone).get().await()
            doc.getString("encryptedStellarSeed")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch encrypted seed", e)
            null
        }
    }

    fun getCurrentUserInitials(): String {
        val name = getCurrentUserName()
        if (name == "User" || name.isBlank()) return "U"
        val parts = name.split(" ")
        if (parts.size == 1) return parts[0].take(1).uppercase()
        return (parts.first().take(1) + parts.last().take(1)).uppercase()
    }

    suspend fun changeMpin(currentMpin: String, newMpin: String, confirmMpin: String): Result<Boolean> {
        return try {
            if (currentMpin.length != 4) {
                return Result.failure(Exception("Current PIN must be 4 digits."))
            }
            if (newMpin.length != 4) {
                return Result.failure(Exception("New PIN must be 4 digits."))
            }
            if (newMpin != confirmMpin) {
                return Result.failure(Exception("New PIN and confirmation do not match."))
            }
            if (newMpin == currentMpin) {
                return Result.failure(Exception("New PIN must be different from your current PIN."))
            }

            val phone = getCurrentUserPhone()
            if (phone.isBlank()) {
                return Result.failure(Exception("User not logged in."))
            }

            val doc = usersCollection.document(phone).get().await()
            if (!doc.exists()) {
                return Result.failure(Exception("Account not found."))
            }

            val storedMpin = doc.getString("mpin") ?: ""
            if (storedMpin != currentMpin.trim()) {
                return Result.failure(Exception("Incorrect current PIN."))
            }

            usersCollection.document(phone).update("mpin", newMpin.trim()).await()
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "changeMpin failed", e)
            val friendly = mapFirestoreError(e)
            Result.failure(Exception(friendly, e))
        }
    }

    suspend fun verifyMpin(mpin: String): Result<Boolean> {
        return try {
            val phone = getCurrentUserPhone()
            if (phone.isBlank()) return Result.failure(Exception("User not logged in."))

            val doc = usersCollection.document(phone).get().await()
            if (!doc.exists()) return Result.failure(Exception("Account not found."))

            val storedMpin = doc.getString("mpin") ?: ""
            if (storedMpin != mpin.trim()) {
                return Result.failure(Exception("Incorrect PIN."))
            }
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "verifyMpin failed", e)
            val friendly = mapFirestoreError(e)
            Result.failure(Exception(friendly, e))
        }
    }

    fun logout() {
        currentUserState.value = null
        AppState.clearSession()
        prefs?.edit()?.apply {
            remove("user_id")
            remove("user_name")
            remove("user_phone")
            remove("user_pk")
            remove("user_pi")
            apply()
        }
    }

    suspend fun updateProfileImageUrl(imageUrl: String): Result<Boolean> {
        return try {
            val phone = getCurrentUserPhone()
            if (phone.isBlank()) return Result.failure(Exception("User not logged in."))
            val trimmed = imageUrl.trim()
            val updatedVal = trimmed.ifBlank { null }
            val current = currentUserState.value
            if (current != null) {
                val updatedUser = current.copy(profileImageUrl = updatedVal)
                currentUserState.value = updatedUser
                saveSession(updatedUser)
            }
            prefs?.edit()?.apply {
                if (updatedVal != null) {
                    putString("profile_image_$phone", updatedVal)
                } else {
                    remove("profile_image_$phone")
                }
                apply()
            }
            try {
                kotlinx.coroutines.withTimeout(5000) {
                    usersCollection.document(phone).update("profile_image_url", trimmed).await()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Remote profile_image_url update skipped/failed, kept in local account storage", e)
            }
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "updateProfileImageUrl failed", e)
            Result.failure(e)
        }
    }

    suspend fun saveProfilePictureFromUri(context: android.content.Context, sourceUri: android.net.Uri): Result<String> {
        return try {
            val phone = getCurrentUserPhone().ifBlank { "user" }
            val savedPath = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalStateException("Unable to read selected image.")
                val originalBitmap = android.graphics.BitmapFactory.decodeStream(inputStream)
                inputStream.close()
                if (originalBitmap == null) {
                    throw IllegalStateException("Selected file is not a valid image.")
                }
                saveBitmapToAccountFile(context, phone, originalBitmap)
            }
            updateProfileImageUrl(savedPath)
            Result.success(savedPath)
        } catch (e: Exception) {
            Log.e(TAG, "saveProfilePictureFromUri failed", e)
            Result.failure(e)
        }
    }

    suspend fun saveProfilePictureFromBitmap(context: android.content.Context, bitmap: android.graphics.Bitmap): Result<String> {
        return try {
            val phone = getCurrentUserPhone().ifBlank { "user" }
            val savedPath = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                saveBitmapToAccountFile(context, phone, bitmap)
            }
            updateProfileImageUrl(savedPath)
            Result.success(savedPath)
        } catch (e: Exception) {
            Log.e(TAG, "saveProfilePictureFromBitmap failed", e)
            Result.failure(e)
        }
    }

    private fun saveBitmapToAccountFile(
        context: android.content.Context,
        phone: String,
        bitmap: android.graphics.Bitmap
    ): String {
        val maxDim = 512
        val width = bitmap.width
        val height = bitmap.height
        val scaled = if (width > maxDim || height > maxDim) {
            val ratio = width.toFloat() / height.toFloat()
            val (targetW, targetH) = if (ratio > 1f) {
                maxDim to (maxDim / ratio).toInt().coerceAtLeast(1)
            } else {
                (maxDim * ratio).toInt().coerceAtLeast(1) to maxDim
            }
            android.graphics.Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }

        val dir = java.io.File(context.filesDir, "profile_photos").apply { mkdirs() }
        // Clean up older profile photos for this user to avoid stale files
        dir.listFiles()?.filter { it.name.startsWith("profile_${phone}_") }?.forEach {
            try { it.delete() } catch (_: Exception) {}
        }
        val destFile = java.io.File(dir, "profile_${phone}_${System.currentTimeMillis()}.jpg")
        java.io.FileOutputStream(destFile).use { out ->
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
            out.flush()
        }
        return destFile.absolutePath
    }

    suspend fun searchUsers(query: String): List<UserData> {
        val lowerQuery = query.trim().lowercase()

        return try {
            val snapshot = kotlinx.coroutines.withTimeout(5000) { usersCollection.get().await() }
            val dbUsers = snapshot.documents.mapNotNull { doc ->
                val phone = doc.getString("phone_number") ?: doc.id
                val name = doc.getString("full_name") ?: return@mapNotNull null

                if (phone == currentUserState.value?.id) return@mapNotNull null

                if (lowerQuery.isBlank() || phone.contains(lowerQuery) || name.lowercase().contains(lowerQuery)) {
                    val stellarPublicKey = doc.getString("stellarPublicKey")
                    val bal = doc.getDouble("wallet_balance") ?: doc.getDouble("walletBalance") ?: 0.0
                    val score = doc.getLong("pundar_score")?.toInt() ?: 800
                    val banned = doc.getBoolean("is_circle_banned") ?: false
                    val banReason = doc.getString("circle_ban_reason") ?: ""
                    UserData(
                        id = phone,
                        name = name,
                        phone = phone,
                        stellarPublicKey = stellarPublicKey,
                        walletBalance = bal,
                        pundarScore = score,
                        isCircleBanned = banned,
                        circleBanReason = banReason
                    )
                } else {
                    null
                }
            }
            dbUsers.distinctBy { it.id }
        } catch (e: Exception) {
            Log.e(TAG, "searchUsers failed or timed out", e)
            emptyList()
        }
    }

    /**
     * Exact lookup of a REGISTERED PUNDAR account by phone number (any common format)
     * or Stellar public key. Returns null if no such registered account exists.
     */
    suspend fun findRegisteredUser(identifier: String): UserData? {
        val raw = identifier.trim().removePrefix("@").removeSuffix("*pundar.site")
        if (raw.isBlank()) return null
        return try {
            kotlinx.coroutines.withTimeout(8000) {
                fun toUser(doc: com.google.firebase.firestore.DocumentSnapshot): UserData? {
                    if (!doc.exists()) return null
                    val phone = doc.getString("phone_number") ?: doc.id
                    val name = doc.getString("full_name") ?: return null
                    val bal = doc.getDouble("wallet_balance") ?: doc.getDouble("walletBalance") ?: 0.0
                    val score = doc.getLong("pundar_score")?.toInt() ?: 800
                    val banned = doc.getBoolean("is_circle_banned") ?: false
                    val banReason = doc.getString("circle_ban_reason") ?: ""
                    return UserData(
                        id = doc.id,
                        name = name,
                        phone = phone,
                        stellarPublicKey = doc.getString("stellarPublicKey"),
                        walletBalance = bal,
                        pundarScore = score,
                        isCircleBanned = banned,
                        circleBanReason = banReason
                    )
                }

                if (raw.startsWith("G") && raw.length == 56) {
                    val snap = usersCollection.whereEqualTo("stellarPublicKey", raw).limit(1).get().await()
                    return@withTimeout snap.documents.firstOrNull()?.let { toUser(it) }
                }

                val digits = raw.filter { it.isDigit() }
                val national = when {
                    digits.startsWith("63") && digits.length >= 12 -> digits.drop(2)
                    digits.startsWith("0") -> digits.drop(1)
                    else -> digits
                }
                val candidates = linkedSetOf(raw, digits, national, "0$national", "63$national", "+63$national")
                    .filter { it.isNotBlank() }
                for (candidate in candidates) {
                    val user = toUser(usersCollection.document(candidate).get().await())
                    if (user != null) return@withTimeout user
                }
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "findRegisteredUser failed", e)
            null
        }
    }

    /**
     * Updates a user's PUNDAR Points (`pundar_score`) and optional Circle ban status in Firestore
     * and in local session state if the target user is the currently logged-in user.
     */
    suspend fun updateUserCircleStanding(
        phoneOrId: String,
        scoreDelta: Int,
        setBanned: Boolean? = null,
        banReason: String? = null
    ) {
        val clean = phoneOrId.trim()
        if (clean.isBlank()) return
        try {
            val docRef = usersCollection.document(clean)
            val snap = kotlinx.coroutines.withTimeout(5000) { docRef.get().await() }
            val currentScore = snap.getLong("pundar_score")?.toInt()
                ?: if (clean == getCurrentUserPhone()) AppState.pundarScore.intValue else 800
            val newScore = (currentScore + scoreDelta).coerceIn(300, 999)
            val updates = mutableMapOf<String, Any>("pundar_score" to newScore)
            if (setBanned != null) {
                updates["is_circle_banned"] = setBanned
                updates["circle_ban_reason"] = banReason ?: if (setBanned) "Failed scheduled Circle payment" else ""
            }
            if (snap.exists()) {
                kotlinx.coroutines.withTimeout(5000) { docRef.update(updates).await() }
            }
            if (clean == getCurrentUserPhone()) {
                AppState.pundarScore.intValue = newScore
                prefs?.edit()?.putInt("pundar_score_$clean", newScore)?.apply()
                if (setBanned != null) {
                    AppState.isCircleBanned.value = setBanned
                    AppState.circleBanReason.value = banReason.orEmpty()
                    prefs?.edit()
                        ?.putBoolean("circle_banned_$clean", setBanned)
                        ?.putString("circle_ban_reason_$clean", banReason.orEmpty())
                        ?.apply()
                }
                currentUserState.value = currentUserState.value?.copy(
                    pundarScore = newScore,
                    isCircleBanned = setBanned ?: currentUserState.value?.isCircleBanned ?: false,
                    circleBanReason = banReason ?: currentUserState.value?.circleBanReason.orEmpty()
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "updateUserCircleStanding failed for $clean", e)
            if (clean == getCurrentUserPhone()) {
                val nextScore = (AppState.pundarScore.intValue + scoreDelta).coerceIn(300, 999)
                AppState.pundarScore.intValue = nextScore
                if (setBanned != null) {
                    AppState.isCircleBanned.value = setBanned
                    AppState.circleBanReason.value = banReason.orEmpty()
                }
            }
        }
    }
}
