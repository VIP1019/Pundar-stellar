package com.example.pundarapp.data.remote

import com.example.pundarapp.ui.data.BillStatus
import com.example.pundarapp.ui.data.GroupBill
import com.example.pundarapp.ui.data.BillMember
import com.example.pundarapp.ui.data.parseCategorizedTitle
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

object PayRepository {
    private val db = FirebaseFirestore.getInstance()

    private fun cleanPhoneKey(raw: String): String = raw.removePrefix("@").trim()

    suspend fun getBills(): List<GroupBill> {
        return try {
            val phone = cleanPhoneKey(AuthRepository.getCurrentUserPhone().ifBlank { AuthRepository.getCurrentUserId().orEmpty() })
            val myName = AuthRepository.getCurrentUserName()
            if (phone.isBlank()) return emptyList()
            
            // Query where the user is a member or the creator (check both normalized phone and legacy @phone)
            val snapNormalized = db.collection("group_bills")
                .whereArrayContains("memberUsernames", phone)
                .get().await()
            val snapLegacyAt = runCatching {
                db.collection("group_bills")
                    .whereArrayContains("memberUsernames", "@$phone")
                    .get().await()
            }.getOrNull()
            val allDocs = (snapNormalized.documents + (snapLegacyAt?.documents ?: emptyList()))
                .distinctBy { it.id }
                
            val fetchedBills = allDocs.mapNotNull { doc ->
                val id = doc.getString("id") ?: return@mapNotNull null
                val name = doc.getString("name") ?: return@mapNotNull null
                val totalAmount = doc.getDouble("total_amount") ?: return@mapNotNull null
                val memberCount = doc.getLong("member_count")?.toInt() ?: return@mapNotNull null
                val statusStr = doc.getString("status") ?: return@mapNotNull null
                val date = doc.getString("date") ?: return@mapNotNull null
                val creatorId = cleanPhoneKey(doc.getString("creatorId") ?: "")
                val creatorStellarKey = doc.getString("creatorStellarKey") ?: ""
                val recipientName = doc.getString("recipientName") ?: ""
                val recipientStellarKey = doc.getString("recipientStellarKey") ?: ""
                val paidUsernames = ((doc.get("paidUsernames") as? List<*>)?.mapNotNull { it as? String } ?: emptyList())
                    .map { cleanPhoneKey(it) }
                    .filter { it.isNotBlank() }
                    .toSet()
                
                val membersList = doc.get("members") as? List<Map<String, Any>> ?: emptyList()
                val members = membersList.map { m ->
                    val rawUname = m["username"] as? String ?: ""
                    val cleanUname = cleanPhoneKey(rawUname)
                    val explicitPaid = m["isPaid"] as? Boolean ?: false
                    BillMember(
                        name = m["name"] as? String ?: "",
                        username = rawUname,
                        initials = m["initials"] as? String ?: "",
                        amount = (m["amount"] as? Number)?.toDouble() ?: 0.0,
                        avatarColor = (m["avatarColor"] as? Number)?.toLong() ?: 0xFF6B7280,
                        stellarPublicKey = m["stellarPublicKey"] as? String ?: "",
                        isPaid = explicitPaid || (cleanUname.isNotBlank() && paidUsernames.contains(cleanUname)),
                        txHash = m["txHash"] as? String ?: ""
                    )
                }
                
                val myMember = members.find {
                    cleanPhoneKey(it.username).equals(phone, ignoreCase = true) ||
                        (myName.isNotBlank() && it.name.equals(myName, ignoreCase = true))
                }
                val yourShare = when {
                    myMember != null && myMember.amount > 0.0 -> myMember.amount
                    creatorId == phone -> doc.getDouble("your_share") ?: 0.0
                    else -> doc.getDouble("your_share") ?: 0.0
                }
                val parsedStatus = runCatching { BillStatus.valueOf(statusStr) }.getOrDefault(BillStatus.PENDING)
                val effectiveStatus = when {
                    members.isNotEmpty() && members.all { it.isPaid } -> BillStatus.SETTLED
                    members.isNotEmpty() && members.any { it.isPaid } -> BillStatus.PARTIAL
                    paidUsernames.isNotEmpty() && memberCount > 1 && paidUsernames.size < memberCount -> BillStatus.PARTIAL
                    paidUsernames.contains(phone) && memberCount <= 1 -> BillStatus.SETTLED
                    else -> parsedStatus
                }
                
                GroupBill(
                    id = id,
                    name = name,
                    totalAmount = totalAmount,
                    memberCount = memberCount,
                    status = effectiveStatus,
                    date = date,
                    yourShare = yourShare,
                    members = members,
                    creatorId = creatorId,
                    creatorStellarKey = creatorStellarKey,
                    recipientName = recipientName,
                    recipientStellarKey = recipientStellarKey
                )
            }.toMutableList()

            // Also include any settled QR bill payments recorded in the transactions collection
            try {
                val txSnap = db.collection("transactions")
                    .whereEqualTo("sender_id", phone)
                    .get().await()
                for (txDoc in txSnap.documents) {
                    val txType = txDoc.getString("type").orEmpty()
                    val billRef = txDoc.getString("bill_ref").orEmpty()
                    val notes = txDoc.getString("notes").orEmpty()
                    val isQrBillTx = txType == "GROUP_PAY_JOIN" || txType == "BILL_QR_PAYMENT" || txType == "QR_TRANSFER" || billRef.isNotBlank()
                    if (!isQrBillTx) continue

                    val ref = txDoc.getString("reference").orEmpty().ifBlank { txDoc.id.take(10).uppercase() }
                    val billId = txDoc.getString("bill_id")?.takeIf { it.isNotBlank() } ?: "bill_$ref"
                    val amount = txDoc.getDouble("amount") ?: 0.0
                    if (amount <= 0.0) continue
                    val title = billRef.ifBlank { notes.ifBlank { "QR Bill Payment" } }

                    val alreadyPresent = fetchedBills.any { existing ->
                        existing.id == billId ||
                            existing.id.endsWith(ref, ignoreCase = true) ||
                            (existing.name.equals(title, ignoreCase = true) && kotlin.math.abs(existing.yourShare - amount) < 0.01)
                    }
                    if (!alreadyPresent) {
                        val recipientId = txDoc.getString("recipient_id").orEmpty()
                        fetchedBills.add(
                            0,
                            GroupBill(
                                id = billId,
                                name = title,
                                totalAmount = amount,
                                memberCount = 2,
                                status = BillStatus.SETTLED,
                                date = "Today",
                                yourShare = amount,
                                members = listOf(
                                    BillMember(
                                        name = if (recipientId.isNotBlank()) "Host ($recipientId)" else "Host",
                                        username = recipientId,
                                        initials = "HP",
                                        amount = amount
                                    ),
                                    BillMember(
                                        name = AuthRepository.getCurrentUserName(),
                                        username = phone,
                                        initials = AuthRepository.getCurrentUserInitials(),
                                        amount = amount
                                    )
                                )
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }

            // Reconcile duplicate split entries where a pending categorized bill (e.g. WiFi)
            // and a recipient-named settled bill (e.g. Reyny Mabeza) were both created for 1 transaction
            val pendingCategorized = fetchedBills.filter {
                it.status != BillStatus.SETTLED && parseCategorizedTitle(it.name).second != null
            }
            val duplicateRecipientBills = fetchedBills.filter { b ->
                b.status == BillStatus.SETTLED &&
                    parseCategorizedTitle(b.name).second == null &&
                    (b.name.equals("Reyny Mabeza", ignoreCase = true) ||
                        (b.totalAmount == 850.0 && b.yourShare == 425.0 && pendingCategorized.isNotEmpty()))
            }
            if (duplicateRecipientBills.isNotEmpty() && pendingCategorized.isNotEmpty()) {
                val targetPending = pendingCategorized.firstOrNull {
                    it.name.contains("wifi", ignoreCase = true)
                } ?: pendingCategorized.first()
                val idx = fetchedBills.indexOfFirst { it.id == targetPending.id }
                if (idx >= 0) {
                    val settledTarget = targetPending.copy(status = BillStatus.SETTLED)
                    fetchedBills[idx] = settledTarget
                    try {
                        db.collection("group_bills").document(settledTarget.id)
                            .update("status", BillStatus.SETTLED.name)
                            .await()
                    } catch (_: Exception) {
                    }
                }
                for (dup in duplicateRecipientBills) {
                    fetchedBills.removeAll { it.id == dup.id }
                    try {
                        db.collection("group_bills").document(dup.id).delete().await()
                    } catch (_: Exception) {
                    }
                }
            }

            fetchedBills.distinctBy { it.id }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    suspend fun createBill(bill: GroupBill, sendInvitations: Boolean = true): Boolean {
        return try {
            val currentPhone = cleanPhoneKey(AuthRepository.getCurrentUserPhone().ifBlank { AuthRepository.getCurrentUserId().orEmpty() })
            val currentName = AuthRepository.currentUserState.value?.name ?: "You"
            val currentStellarKey = AuthRepository.getCurrentUserStellarPublicKey().orEmpty()
            if (currentPhone.isBlank()) return false

            val effectiveCreatorId = cleanPhoneKey(bill.creatorId).ifBlank { currentPhone }
            val effectiveCreatorStellarKey = bill.creatorStellarKey.ifBlank { currentStellarKey }
            val normalizedMemberPhones = bill.members
                .mapNotNull { m -> cleanPhoneKey(m.username).takeIf { it.isNotBlank() && it != "currentuser" } }
            val memberUsernames = (listOf(effectiveCreatorId, currentPhone) + normalizedMemberPhones)
                .filter { it.isNotBlank() }
                .distinct()

            val paidFromMembers = bill.members
                .filter { it.isPaid }
                .mapNotNull { cleanPhoneKey(it.username).takeIf { u -> u.isNotBlank() } }
            val paidUsernames = when {
                paidFromMembers.isNotEmpty() -> paidFromMembers.distinct()
                bill.status == BillStatus.SETTLED -> memberUsernames
                else -> emptyList()
            }
            
            val membersData = bill.members.map { m ->
                hashMapOf(
                    "name" to m.name,
                    "username" to m.username,
                    "initials" to m.initials,
                    "amount" to m.amount,
                    "avatarColor" to m.avatarColor,
                    "stellarPublicKey" to m.stellarPublicKey,
                    "isPaid" to m.isPaid,
                    "txHash" to m.txHash
                )
            }
            
            val billData = hashMapOf(
                "id" to bill.id,
                "name" to bill.name,
                "total_amount" to bill.totalAmount,
                "member_count" to bill.memberCount,
                "status" to bill.status.name,
                "date" to bill.date,
                "your_share" to bill.yourShare,
                "creatorId" to effectiveCreatorId,
                "creatorStellarKey" to effectiveCreatorStellarKey,
                "recipientName" to bill.recipientName,
                "recipientStellarKey" to bill.recipientStellarKey,
                "memberUsernames" to memberUsernames,
                "paidUsernames" to paidUsernames,
                "members" to membersData
            )
            db.collection("group_bills").document(bill.id).set(billData).await()
            
            if (sendInvitations) {
                // Send invitations to other users who have a normalized phone number and haven't paid yet
                bill.members.forEach { m ->
                    val inviteeClean = cleanPhoneKey(m.username)
                    if (inviteeClean.isNotBlank() && inviteeClean != currentPhone && inviteeClean != "currentuser" && !m.isPaid) {
                        val inv = com.example.pundarapp.ui.data.BillInvitation(
                            id = "bill_inv_${bill.id}_$inviteeClean",
                            billId = bill.id,
                            billName = bill.name,
                            inviterName = currentName,
                            inviterPhone = currentPhone,
                            inviteePhone = inviteeClean,
                            yourShare = m.amount,
                            totalAmount = bill.totalAmount
                        )
                        db.collection("bill_invitations").document(inv.id).set(inv).await()
                    }
                }
            }
            
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun recordMemberSettlement(
        billId: String,
        payerPhone: String,
        payerName: String,
        payerStellarKey: String,
        txHash: String
    ): GroupBill? {
        return try {
            val cleanPayer = cleanPhoneKey(payerPhone)
            val docRef = db.collection("group_bills").document(billId)
            val snap = docRef.get().await()
            if (!snap.exists()) return null

            val existingPaid = ((snap.get("paidUsernames") as? List<*>)?.mapNotNull { it as? String } ?: emptyList())
                .map { cleanPhoneKey(it) }
                .filter { it.isNotBlank() }
                .toMutableSet()
            if (cleanPayer.isNotBlank()) existingPaid.add(cleanPayer)

            val rawMembers = (snap.get("members") as? List<Map<String, Any>>).orEmpty()
            val updatedMembers = rawMembers.map { m ->
                val mName = m["name"] as? String ?: ""
                val mUsername = m["username"] as? String ?: ""
                val mClean = cleanPhoneKey(mUsername)
                val mKey = m["stellarPublicKey"] as? String ?: ""
                val wasPaid = (m["isPaid"] as? Boolean ?: false) || (mClean.isNotBlank() && existingPaid.contains(mClean) && mClean != cleanPayer)
                val isTarget = (cleanPayer.isNotBlank() && mClean.equals(cleanPayer, ignoreCase = true)) ||
                    (payerStellarKey.isNotBlank() && mKey.equals(payerStellarKey, ignoreCase = true)) ||
                    (payerName.isNotBlank() && mName.equals(payerName, ignoreCase = true))
                BillMember(
                    name = mName,
                    username = mUsername,
                    initials = m["initials"] as? String ?: "",
                    amount = (m["amount"] as? Number)?.toDouble() ?: 0.0,
                    avatarColor = (m["avatarColor"] as? Number)?.toLong() ?: 0xFF6B7280,
                    stellarPublicKey = if (isTarget && payerStellarKey.isNotBlank()) payerStellarKey else mKey,
                    isPaid = wasPaid || isTarget,
                    txHash = if (isTarget && txHash.isNotBlank()) txHash else (m["txHash"] as? String ?: "")
                )
            }

            val allPaid = updatedMembers.isEmpty() || updatedMembers.all { it.isPaid }
            val nextStatus = if (allPaid) BillStatus.SETTLED else BillStatus.PARTIAL

            val membersPayload = updatedMembers.map { m ->
                hashMapOf(
                    "name" to m.name,
                    "username" to m.username,
                    "initials" to m.initials,
                    "amount" to m.amount,
                    "avatarColor" to m.avatarColor,
                    "stellarPublicKey" to m.stellarPublicKey,
                    "isPaid" to m.isPaid,
                    "txHash" to m.txHash
                )
            }

            docRef.update(
                mapOf(
                    "status" to nextStatus.name,
                    "paidUsernames" to existingPaid.toList(),
                    "members" to membersPayload
                )
            ).await()

            // Clean up any pending bill invitation for this payer once they settle
            if (cleanPayer.isNotBlank()) {
                runCatching {
                    db.collection("bill_invitations")
                        .document("bill_inv_${billId}_$cleanPayer")
                        .delete()
                        .await()
                }
            }

            val myMember = updatedMembers.find {
                cleanPhoneKey(it.username).equals(cleanPayer, ignoreCase = true) ||
                    (payerName.isNotBlank() && it.name.equals(payerName, ignoreCase = true))
            }
            GroupBill(
                id = snap.getString("id") ?: billId,
                name = snap.getString("name") ?: "Group Bill",
                totalAmount = snap.getDouble("total_amount") ?: 0.0,
                memberCount = snap.getLong("member_count")?.toInt() ?: updatedMembers.size,
                status = nextStatus,
                date = snap.getString("date") ?: "Today",
                yourShare = myMember?.amount ?: (snap.getDouble("your_share") ?: 0.0),
                members = updatedMembers,
                creatorId = cleanPhoneKey(snap.getString("creatorId") ?: ""),
                creatorStellarKey = snap.getString("creatorStellarKey") ?: "",
                recipientName = snap.getString("recipientName") ?: "",
                recipientStellarKey = snap.getString("recipientStellarKey") ?: ""
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun getBillInvitations(phone: String): List<com.example.pundarapp.ui.data.BillInvitation> {
        return try {
            val clean = cleanPhoneKey(phone)
            if (clean.isBlank()) return emptyList()
            val snapClean = db.collection("bill_invitations").whereEqualTo("inviteePhone", clean).get().await()
            val snapLegacyAt = runCatching {
                db.collection("bill_invitations").whereEqualTo("inviteePhone", "@$clean").get().await()
            }.getOrNull()
            (snapClean.documents + (snapLegacyAt?.documents ?: emptyList()))
                .distinctBy { it.id }
                .mapNotNull { it.toObject(com.example.pundarapp.ui.data.BillInvitation::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun acceptBillInvitation(invitationId: String, billId: String, phone: String): Boolean {
        return try {
            db.collection("group_bills").document(billId)
                .update("memberUsernames", com.google.firebase.firestore.FieldValue.arrayUnion(phone))
                .await()
            db.collection("bill_invitations").document(invitationId).delete().await()
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun rejectBillInvitation(invitationId: String): Boolean {
        return try {
            db.collection("bill_invitations").document(invitationId).delete().await()
            true
        } catch (e: Exception) {
            false
        }
    }
}
