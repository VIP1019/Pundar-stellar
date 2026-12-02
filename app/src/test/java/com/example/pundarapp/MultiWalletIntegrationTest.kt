package com.example.pundarapp

import com.example.pundarapp.data.stellar.StellarWalletManager
import com.example.pundarapp.ui.data.BillMember
import com.example.pundarapp.ui.data.BillStatus
import com.example.pundarapp.ui.data.Circle
import com.example.pundarapp.ui.data.CircleMember
import com.example.pundarapp.ui.data.GroupBill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies multi-wallet (Wallet A, Wallet B, Wallet C) state transitions for:
 * 1. PUNDAR Pay shared expense settlements across 3 distinct Stellar Testnet wallets
 * 2. PUNDAR Circle activation, contributions, deterministic payout, and all 5 rejection cases
 */
class MultiWalletIntegrationTest {

    private val walletAPhone = "09170000001"
    private val walletBPhone = "09170000002"
    private val walletCPhone = "09170000003"
    private val outsiderPhone = "09170000099"

    private val walletAKey = "GDS74PTXOXWFXSG4LSAK24LL4TSMWOMQZTVIAHF4J4FXRWMTQFMQTRBZ"
    private val walletBKey = "GA4E7Z4JS2IBL4WSXQ6Z3HOWRQBM3AHM566WUSXK2H6XJYR3AXCEWIDK"
    private val walletCKey = "GCP5Q3E6Z2T4B7K3N8M5X2V9R4W6L8P1Q3S5T7U9V1W3X5Y7Z9A2B4C6"
    private val merchantKey = "GBTRH37NJOLR75Z5VFDC7B7JJRWT4IMGCCK2EKCVF3WVMRVR7FEGDHKJ"

    @Test
    fun threeWalletPaySplit_tracksEachPayerWalletAndTransitionsPartialToSettled() {
        val initialMembers = listOf(
            BillMember(
                name = "Wallet A",
                username = "@$walletAPhone",
                initials = "WA",
                amount = 300.0,
                stellarPublicKey = walletAKey,
                isPaid = true,
                txHash = "tx_hash_wallet_a"
            ),
            BillMember(
                name = "Wallet B",
                username = "@$walletBPhone",
                initials = "WB",
                amount = 300.0,
                stellarPublicKey = walletBKey,
                isPaid = false
            ),
            BillMember(
                name = "Wallet C",
                username = "@$walletCPhone",
                initials = "WC",
                amount = 300.0,
                stellarPublicKey = walletCKey,
                isPaid = false
            )
        )

        val billAfterCreator = GroupBill(
            id = "BILL-MULTI-1",
            name = "[Utilities] Fiber Internet",
            totalAmount = 900.0,
            memberCount = 3,
            status = BillStatus.PARTIAL,
            date = "Today",
            yourShare = 300.0,
            members = initialMembers,
            creatorId = walletAPhone,
            creatorStellarKey = walletAKey,
            recipientName = "Merchant Payee",
            recipientStellarKey = merchantKey
        )

        assertTrue(billAfterCreator.isMemberPaid(walletAPhone))
        assertFalse(billAfterCreator.isMemberPaid(walletBPhone))
        assertFalse(billAfterCreator.isMemberPaid(walletCPhone))
        assertEquals(BillStatus.PARTIAL, billAfterCreator.status)

        // Wallet B settles its share
        val billAfterB = billAfterCreator.applyMemberSettlement(
            payerPhone = walletBPhone,
            payerStellarKey = walletBKey,
            txHash = "tx_hash_wallet_b",
            payerName = "Wallet B"
        )
        assertEquals(BillStatus.PARTIAL, billAfterB.status)
        assertTrue(billAfterB.isMemberPaid(walletBPhone))
        assertEquals("tx_hash_wallet_b", billAfterB.members[1].txHash)
        assertEquals(walletBKey, billAfterB.members[1].stellarPublicKey)
        assertFalse(billAfterB.isMemberPaid(walletCPhone))

        // Wallet C settles its share -> overall status becomes SETTLED
        val billAfterC = billAfterB.applyMemberSettlement(
            payerPhone = walletCPhone,
            payerStellarKey = walletCKey,
            txHash = "tx_hash_wallet_c",
            payerName = "Wallet C"
        )
        assertEquals(BillStatus.SETTLED, billAfterC.status)
        assertTrue(billAfterC.isMemberPaid(walletAPhone))
        assertTrue(billAfterC.isMemberPaid(walletBPhone))
        assertTrue(billAfterC.isMemberPaid(walletCPhone))
        assertEquals("tx_hash_wallet_c", billAfterC.members[2].txHash)
        assertEquals(3, billAfterC.members.map { it.stellarPublicKey }.distinct().size)
    }

    @Test
    fun threeWalletCircle_enforcesActivationContributionsPayoutAndAllFiveFailureCases() {
        val circle0 = Circle(
            id = "CIRC-MULTI-3W",
            name = "3-Wallet Test Circle",
            targetAmount = 3000.0,
            savedAmount = 0.0,
            targetDate = "Dec 2026",
            memberCount = 3,
            maxMembers = 3,
            contributionPerMonth = 1000.0,
            currency = "PHP",
            creatorId = walletAPhone,
            creatorName = "Wallet A",
            lifecycleStatus = "AWAITING_ACCEPTANCE",
            isActive = false,
            termsVersion = 1,
            currentRound = 1,
            members = listOf(
                CircleMember(
                    userId = walletAPhone,
                    name = "Wallet A",
                    initials = "WA",
                    payoutRound = 1,
                    acceptanceStatus = "ACCEPTED",
                    acceptedTermsVersion = 1,
                    stellarPublicKey = walletAKey
                ),
                CircleMember(
                    userId = walletBPhone,
                    name = "Wallet B",
                    initials = "WB",
                    payoutRound = 2,
                    acceptanceStatus = "PENDING",
                    acceptedTermsVersion = 0,
                    stellarPublicKey = walletBKey
                ),
                CircleMember(
                    userId = walletCPhone,
                    name = "Wallet C",
                    initials = "WC",
                    payoutRound = 3,
                    acceptanceStatus = "PENDING",
                    acceptedTermsVersion = 0,
                    stellarPublicKey = walletCKey
                )
            )
        )

        // All 3 accept terms -> READY_TO_ACTIVATE -> Wallet A activates
        val acceptedB = circle0.applyMemberTermsResponse(walletBPhone, accept = true, forTermsVersion = 1).getOrThrow()
        val acceptedC = acceptedB.applyMemberTermsResponse(walletCPhone, accept = true, forTermsVersion = 1).getOrThrow()
        assertEquals("READY_TO_ACTIVATE", acceptedC.lifecycleStatus)

        val active = acceptedC.applyActivation(
            organizerId = walletAPhone,
            newSorobanCircleId = 777L,
            txHash = "act_tx",
            contractId = StellarWalletManager.CIRCLE_CONTRACT_ID
        ).getOrThrow()
        assertEquals("ACTIVE", active.lifecycleStatus)

        // Failure case 4: Changing terms / payout order after activation is rejected
        val postActivationRevision = active.applyTermsRevision(walletAPhone, 2000.0, "Monthly")
        assertTrue(postActivationRevision.isFailure)

        // Failure case 1: Non-member wallet tries to contribute -> rejected
        val outsiderContrib = active.applyMemberContribution(outsiderPhone, amountContributed = 1000.0, txHash = "bad_outsider")
        assertTrue(outsiderContrib.isFailure)

        // Failure case 2: Member tries to contribute wrong amount -> rejected
        val wrongAmountContrib = active.applyMemberContribution(walletBPhone, amountContributed = 500.0, txHash = "bad_amt")
        assertTrue(wrongAmountContrib.isFailure)

        // Valid contributions by A, B
        val afterA = active.applyMemberContribution(walletAPhone, amountContributed = 1000.0, txHash = "c_a").getOrThrow()
        val afterB = afterA.applyMemberContribution(walletBPhone, amountContributed = 1000.0, txHash = "c_b").getOrThrow()

        // Failure case 3: Member B tries to contribute twice in same round -> rejected
        val duplicateB = afterB.applyMemberContribution(walletBPhone, amountContributed = 1000.0, txHash = "dup_b")
        assertTrue(duplicateB.isFailure)

        // Failure case 5: Triggering payout before all 3 contributions are complete -> rejected
        val prematurePayout = afterB.applyRoundPayout(callerUserId = walletAPhone, callerName = "Wallet A", txHash = "premature")
        assertTrue(prematurePayout.isFailure)

        // Wallet C completes Round 1 -> Payout succeeds to Wallet A for 3000.0
        val afterC = afterB.applyMemberContribution(walletCPhone, amountContributed = 1000.0, txHash = "c_c").getOrThrow()
        assertTrue(afterC.isCurrentRoundPayoutEligible)

        val afterPayout = afterC.applyRoundPayout(callerUserId = walletAPhone, callerName = "Wallet A", txHash = "pay_r1").getOrThrow()
        assertEquals(2, afterPayout.currentRound)
        assertTrue(afterPayout.paidRounds.contains(1))
    }

    @Test
    fun pundarAssetIdentifiers_matchConfiguredTestnetIssuerAndSac() {
        assertEquals("PUNDAR", com.example.pundarapp.data.stellar.StellarWalletManager.CIRCLE_ASSET_CODE)
        assertEquals(
            "GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57",
            com.example.pundarapp.data.stellar.StellarWalletManager.CIRCLE_ASSET_ISSUER
        )
        assertEquals(
            "CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD",
            com.example.pundarapp.data.stellar.StellarWalletManager.CIRCLE_ASSET_SAC_ID
        )
    }
}
