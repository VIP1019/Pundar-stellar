package com.example.pundarapp

import com.example.pundarapp.data.stellar.StellarWalletManager
import com.example.pundarapp.ui.data.Circle
import com.example.pundarapp.ui.data.CircleMember
import com.example.pundarapp.ui.data.ContributionStatus
import org.junit.Assert.*
import org.junit.Test

/**
 * Functional test suite for Deliverable 2 — PUNDAR Circle, covering:
 * 1. Membership restrictions
 * 2. Fixed contribution validation
 * 3. Revised-term re-acceptance before activation
 * 4. Payout-amount derivation
 * 5. Activated configuration enforcement
 * 6. Recipient eligibility
 * 7. Unauthorized recipient/amount change prevention
 * 8. Duplicate payout prevention (and duplicate contribution prevention)
 * 9. Incomplete contributions
 */
class CircleLifecycleTest {

    private fun sampleProposal(): Circle {
        val members = listOf(
            CircleMember(
                userId = "09170000001",
                name = "Alice (Organizer)",
                initials = "AL",
                payoutRound = 1,
                acceptanceStatus = "ACCEPTED",
                acceptedTermsVersion = 1,
                stellarPublicKey = "GDS74PTXOXWFXSG4LSAK24LL4TSMWOMQZTVIAHF4J4FXRWMTQFMQTRBZ"
            ),
            CircleMember(
                userId = "09170000002",
                name = "Bob",
                initials = "BO",
                payoutRound = 2,
                acceptanceStatus = "PENDING",
                acceptedTermsVersion = 0,
                stellarPublicKey = "GA4E7Z4JS2IBL4WSXQ6Z3HOWRQBM3AHM566WUSXK2H6XJYR3AXCEWIDK"
            ),
            CircleMember(
                userId = "09170000003",
                name = "Charlie",
                initials = "CH",
                payoutRound = 3,
                acceptanceStatus = "PENDING",
                acceptedTermsVersion = 0,
                stellarPublicKey = "GBRHI4TF5VMIDVR6LY6M7L6SZSBD6T6MU277ZHXIHUGEDPZC7AFSECMN"
            )
        )
        return Circle(
            id = "circle_test_1",
            name = "Bicol Community Circle",
            contributionPerMonth = 50.0,
            memberCount = members.size,
            maxMembers = members.size,
            targetAmount = 150.0,
            members = members,
            isActive = false,
            currency = "XLM",
            creatorId = "09170000001",
            creatorName = "Alice (Organizer)",
            lifecycleStatus = "AWAITING_ACCEPTANCE",
            termsVersion = 1,
            currentRound = 1
        )
    }

    @Test
    fun `1 and 3 - pre-activation decline blocks activation and revised terms require re-acceptance`() {
        var circle = sampleProposal()

        // Premature activation before all members accept v1 must fail
        val prematureActivate = circle.applyActivation(
            organizerId = "09170000001",
            newSorobanCircleId = 1L,
            txHash = "TX_PREMATURE",
            contractId = StellarWalletManager.CIRCLE_CONTRACT_ID
        )
        assertTrue(prematureActivate.isFailure)

        // Bob accepts v1 -> still awaiting Charlie
        circle = circle.applyMemberTermsResponse("09170000002", accept = true, forTermsVersion = 1).getOrThrow()
        assertEquals("AWAITING_ACCEPTANCE", circle.lifecycleStatus)
        assertFalse(circle.allMembersAcceptedCurrentTerms)

        // Charlie declines v1 -> status becomes DECLINED_REVISION_NEEDED and activation is blocked
        circle = circle.applyMemberTermsResponse("09170000003", accept = false, forTermsVersion = 1).getOrThrow()
        assertEquals("DECLINED_REVISION_NEEDED", circle.lifecycleStatus)
        assertTrue(circle.hasDeclinedMember)
        assertFalse(circle.allMembersAcceptedCurrentTerms)

        // Non-organizer cannot revise terms
        assertTrue(circle.applyDeclinedMemberRemovalAndReviseTerms("09170000003", organizerId = "09170000002").isFailure)

        // Organizer removes declined Charlie and issues Revised Terms v2
        circle = circle.applyDeclinedMemberRemovalAndReviseTerms("09170000003", organizerId = "09170000001").getOrThrow()
        assertEquals(2, circle.termsVersion)
        assertEquals(2, circle.members.size)
        assertEquals(100.0, circle.scheduledPayoutAmount, 0.001) // 50 * 2 remaining members
        assertEquals("AWAITING_ACCEPTANCE", circle.lifecycleStatus)

        // Bob's prior v1 acceptance is no longer sufficient; Bob is reset to PENDING for v2
        val bob = circle.members.first { it.userId == "09170000002" }
        assertEquals("PENDING", bob.acceptanceStatus)
        assertFalse(circle.allMembersAcceptedCurrentTerms)

        // Activation before Bob re-accepts v2 must fail
        assertTrue(
            circle.applyActivation("09170000001", 1L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).isFailure
        )

        // Stale acceptance for v1 must be rejected
        assertTrue(circle.applyMemberTermsResponse("09170000002", accept = true, forTermsVersion = 1).isFailure)

        // Bob accepts revised v2 -> Circle transitions to READY_TO_ACTIVATE
        circle = circle.applyMemberTermsResponse("09170000002", accept = true, forTermsVersion = 2).getOrThrow()
        assertEquals("READY_TO_ACTIVATE", circle.lifecycleStatus)
        assertTrue(circle.allMembersAcceptedCurrentTerms)

        // If organizer revises terms (contribution amount or schedule) before activation -> v3, previous v2 approval does NOT count
        circle = circle.applyTermsRevision(
            organizerId = "09170000001",
            newContributionAmount = 75.0,
            newScheduleText = "Monthly (End of month)"
        ).getOrThrow()
        assertEquals(3, circle.termsVersion)
        assertEquals(150.0, circle.scheduledPayoutAmount, 0.001) // 75 * 2 members
        assertEquals("AWAITING_ACCEPTANCE", circle.lifecycleStatus)
        assertFalse(circle.allMembersAcceptedCurrentTerms)
        assertEquals("PENDING", circle.members.first { it.userId == "09170000002" }.acceptanceStatus)

        // Bob must explicitly accept v3 before activation can proceed
        circle = circle.applyMemberTermsResponse("09170000002", accept = true, forTermsVersion = 3).getOrThrow()
        assertEquals("READY_TO_ACTIVATE", circle.lifecycleStatus)
        assertTrue(circle.allMembersAcceptedCurrentTerms)
    }

    @Test
    fun `5 - activated configuration enforcement locks rules and blocks post-activation edits`() {
        var circle = sampleProposal()
        circle = circle.applyMemberTermsResponse("09170000002", accept = true, forTermsVersion = 1).getOrThrow()
        circle = circle.applyMemberTermsResponse("09170000003", accept = true, forTermsVersion = 1).getOrThrow()
        assertEquals("READY_TO_ACTIVATE", circle.lifecycleStatus)

        // Activate on Soroban
        circle = circle.applyActivation(
            organizerId = "09170000001",
            newSorobanCircleId = 42L,
            txHash = "TX_SOROBAN_ACTIVATE_42",
            contractId = StellarWalletManager.CIRCLE_CONTRACT_ID
        ).getOrThrow()

        assertEquals("ACTIVE", circle.lifecycleStatus)
        assertTrue(circle.isActive)
        assertEquals(42L, circle.sorobanCircleId)
        assertEquals(StellarWalletManager.CIRCLE_CONTRACT_ID, circle.escrowAddress)

        // Post-activation attempts to change terms, decline, or remove members must fail
        assertTrue(circle.applyMemberTermsResponse("09170000002", accept = false, forTermsVersion = 1).isFailure)
        assertTrue(circle.applyDeclinedMemberRemovalAndReviseTerms("09170000002", "09170000001").isFailure)
        assertTrue(circle.applyActivation("09170000001", 43L, "TX_DUP_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).isFailure)
    }

    @Test
    fun `1, 2, 8 - membership restrictions, fixed contribution validation, and duplicate contribution prevention`() {
        var circle = sampleProposal()
            .applyMemberTermsResponse("09170000002", true, 1).getOrThrow()
            .applyMemberTermsResponse("09170000003", true, 1).getOrThrow()
            .applyActivation("09170000001", 10L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).getOrThrow()

        // Non-member cannot contribute
        val outsiderRes = circle.applyMemberContribution("09999999999", amountContributed = 50.0, txHash = "TX_OUTSIDER")
        assertTrue(outsiderRes.isFailure)

        // Partial or custom contribution amount must be rejected
        assertTrue(circle.applyMemberContribution("09170000001", amountContributed = 25.0, txHash = "TX_PARTIAL").isFailure)
        assertTrue(circle.applyMemberContribution("09170000001", amountContributed = 75.0, txHash = "TX_OVER").isFailure)
        assertTrue(circle.applyMemberContribution("09170000001", amountContributed = 0.0, txHash = "TX_ZERO").isFailure)

        // Exact fixed contribution succeeds
        circle = circle.applyMemberContribution("09170000001", amountContributed = 50.0, txHash = "TX_R1_M1").getOrThrow()
        assertEquals(50.0, circle.savedAmount, 0.001)

        // Duplicate contribution in the same round by the same member must be rejected
        val dupContrib = circle.applyMemberContribution("09170000001", amountContributed = 50.0, txHash = "TX_R1_M1_DUP")
        assertTrue(dupContrib.isFailure)
    }

    @Test
    fun `4, 6, 7, 8, 9 - payout derivation, incomplete contribution block, recipient rotation, and duplicate payout prevention`() {
        var circle = sampleProposal()
            .applyMemberTermsResponse("09170000002", true, 1).getOrThrow()
            .applyMemberTermsResponse("09170000003", true, 1).getOrThrow()
            .applyActivation("09170000001", 10L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).getOrThrow()

        // Requirement 4: Payout amount is deterministically derived as 50.0 * 3 = 150.0 XLM
        assertEquals(150.0, circle.scheduledPayoutAmount, 0.001)

        // Requirement 9: Incomplete contributions (only 2 of 3 paid) must block payout
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_R1_M1").getOrThrow()
        circle = circle.applyMemberContribution("09170000002", 50.0, "TX_R1_M2").getOrThrow()
        assertFalse(circle.allCurrentRoundContributionsComplete)
        assertFalse(circle.isCurrentRoundPayoutEligible)
        assertTrue(circle.applyRoundPayout("09170000001", "Alice (Organizer)", "TX_PREMATURE_PAYOUT").isFailure)

        // 3rd member contributes -> Round 1 becomes payout-eligible
        circle = circle.applyMemberContribution("09170000003", 50.0, "TX_R1_M3").getOrThrow()
        assertTrue(circle.allCurrentRoundContributionsComplete)
        assertTrue(circle.isCurrentRoundPayoutEligible)
        assertEquals("09170000001", circle.currentRoundRecipient?.userId)

        // Non-member cannot invoke payout
        assertTrue(circle.applyRoundPayout("09999999999", "Outsider", "TX_OUTSIDER_PAYOUT").isFailure)

        // Round 1 Payout -> pays Alice (Round 1 recipient) exact derived 150.0 XLM, advances to Round 2
        circle = circle.applyRoundPayout("09170000002", "Bob", "TX_PAYOUT_R1").getOrThrow()
        assertEquals(2, circle.currentRound)
        assertEquals(listOf(1), circle.paidRounds)
        assertEquals("09170000002", circle.currentRoundRecipient?.userId) // Round 2 recipient is Bob
        assertTrue(circle.members.first { it.userId == "09170000001" }.hasReceivedPayout)

        // Round 2 contributions & payout -> pays Bob (Round 2 recipient)
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_R2_M1").getOrThrow()
        circle = circle.applyMemberContribution("09170000002", 50.0, "TX_R2_M2").getOrThrow()
        circle = circle.applyMemberContribution("09170000003", 50.0, "TX_R2_M3").getOrThrow()
        circle = circle.applyRoundPayout("09170000001", "Alice (Organizer)", "TX_PAYOUT_R2").getOrThrow()
        assertEquals(3, circle.currentRound)
        assertEquals(listOf(1, 2), circle.paidRounds)
        assertEquals("09170000003", circle.currentRoundRecipient?.userId) // Round 3 recipient is Charlie

        // Round 3 contributions & payout -> pays Charlie (Round 3 recipient) and completes Circle
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_R3_M1").getOrThrow()
        circle = circle.applyMemberContribution("09170000002", 50.0, "TX_R3_M2").getOrThrow()
        circle = circle.applyMemberContribution("09170000003", 50.0, "TX_R3_M3").getOrThrow()
        circle = circle.applyRoundPayout("09170000003", "Charlie", "TX_PAYOUT_R3").getOrThrow()

        assertEquals("COMPLETED", circle.lifecycleStatus)
        assertFalse(circle.isActive)
        assertEquals(listOf(1, 2, 3), circle.paidRounds)

        // Requirement 8: Duplicate payout attempt after completion must be rejected
        assertTrue(circle.applyRoundPayout("09170000001", "Alice (Organizer)", "TX_DUP_PAYOUT").isFailure)
    }

    private fun activeCircleAllPaid(): Circle {
        var circle = sampleProposal()
            .applyMemberTermsResponse("09170000002", true, 1).getOrThrow()
            .applyMemberTermsResponse("09170000003", true, 1).getOrThrow()
            .applyActivation("09170000001", 10L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).getOrThrow()
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_R1_M1").getOrThrow()
        circle = circle.applyMemberContribution("09170000002", 50.0, "TX_R1_M2").getOrThrow()
        circle = circle.applyMemberContribution("09170000003", 50.0, "TX_R1_M3").getOrThrow()
        return circle
    }

    @Test
    fun `week 3 - wrong recipient is rejected and correct recipient is accepted`() {
        val circle = activeCircleAllPaid()
        // Round 1 recipient is Alice; asking to pay Bob must be rejected
        val wrong = circle.applyRoundPayout("09170000002", "Bob", "TX_WRONG", requestedRecipientId = "09170000002")
        assertTrue(wrong.isFailure)
        // Correct scheduled recipient passes
        val ok = circle.applyRoundPayout("09170000002", "Bob", "TX_OK", requestedRecipientId = "09170000001")
        assertTrue(ok.isSuccess)
    }

    @Test
    fun `week 3 - wrong payout amount is rejected`() {
        val circle = activeCircleAllPaid()
        assertTrue(circle.applyRoundPayout("09170000001", "Alice", "TX_BAD_AMT", requestedAmount = 999.0).isFailure)
        assertTrue(circle.applyRoundPayout("09170000001", "Alice", "TX_AMT_OK", requestedAmount = 150.0).isSuccess)
    }

    @Test
    fun `week 3 - second payout request for the same round is rejected and next round proceeds`() {
        var circle = activeCircleAllPaid()
        circle = circle.applyRoundPayout("09170000001", "Alice", "TX_P1", "09170000001", 150.0).getOrThrow()
        assertEquals(2, circle.currentRound)
        // Repeating the Round 1 payout (to Alice again) is rejected because Round 2 recipient is Bob
        assertTrue(circle.applyRoundPayout("09170000001", "Alice", "TX_P1_DUP", requestedRecipientId = "09170000001").isFailure)
        // And payout cannot fire again until Round 2 contributions are complete
        assertTrue(circle.applyRoundPayout("09170000001", "Alice", "TX_P2_EARLY").isFailure)
        // Round 2 can proceed normally
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_R2_M1").getOrThrow()
        assertFalse(circle.isCurrentRoundPayoutEligible)
    }

    @Test
    fun `week 3 - contribution status shows who paid and who has not`() {
        var circle = sampleProposal()
            .applyMemberTermsResponse("09170000002", true, 1).getOrThrow()
            .applyMemberTermsResponse("09170000003", true, 1).getOrThrow()
            .applyActivation("09170000001", 10L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).getOrThrow()
        circle = circle.applyMemberContribution("09170000002", 50.0, "TX_R1_M2").getOrThrow()
        assertEquals(ContributionStatus.PAID, circle.members.first { it.userId == "09170000002" }.status)
        assertEquals(ContributionStatus.PENDING, circle.members.first { it.userId == "09170000001" }.status)
        assertEquals(ContributionStatus.PENDING, circle.members.first { it.userId == "09170000003" }.status)
        assertFalse(circle.isCurrentRoundPayoutEligible)
        assertEquals("TX_R1_M2", circle.transactionHistory.first().txHash)
    }

    @Test
    fun `sow alignment - project-issued testnet asset SAC and deterministic payout rotation are configured`() {
        assertEquals("PUNDAR", StellarWalletManager.CIRCLE_ASSET_CODE)
        assertEquals("GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57", StellarWalletManager.CIRCLE_ASSET_ISSUER)
        assertEquals("CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD", StellarWalletManager.CIRCLE_ASSET_SAC_ID)
        assertEquals("CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS", StellarWalletManager.CIRCLE_CONTRACT_ID)

        val circle = sampleProposal()
        assertEquals("Deterministic Fixed Rotation", circle.payoutOrderType)
        // Verify no clause contains random selection wording
        val clauses = com.example.pundarapp.ui.data.CircleContractRules.getClauses()
        assertEquals(12, clauses.size)
        assertTrue(clauses.none { it.description.contains("randomized", ignoreCase = true) })
    }

    @Test
    fun `shared round contribution due date and automatic system ban enforcement`() {
        val start = 1_796_000_000_000L
        val round1Due = start + 14L * 86_400_000L
        val end = start + 28L * 86_400_000L

        var circle = sampleProposal().copy(
            startDateMillis = start,
            firstPayoutDateMillis = round1Due,
            endDateMillis = end,
            members = listOf(
                sampleProposal().members[0].copy(payoutDate = "Dec 15, 2026"),
                sampleProposal().members[1].copy(payoutDate = "Dec 29, 2026"),
                sampleProposal().members[2].copy(payoutDate = "Jan 12, 2027")
            )
        )
            .applyMemberTermsResponse("09170000002", true, 1).getOrThrow()
            .applyMemberTermsResponse("09170000003", true, 1).getOrThrow()
            .applyActivation("09170000001", 10L, "TX_ACT", StellarWalletManager.CIRCLE_CONTRACT_ID).getOrThrow()

        // All members share the exact same Round 1 contribution due date, while payout dates differ
        assertEquals(round1Due, circle.currentRoundContributionDueMillis)
        assertEquals("Dec 15, 2026", circle.members[0].payoutDate)
        assertEquals("Dec 29, 2026", circle.members[1].payoutDate)
        assertEquals("Jan 12, 2027", circle.members[2].payoutDate)

        // Alice pays before due date
        circle = circle.applyMemberContribution("09170000001", 50.0, "TX_PAID_ALICE").getOrThrow()

        // Before due date: overdue status does NOT trigger
        val beforeDue = circle.enforceAutomaticMissedPaymentBans(nowMillis = round1Due - 1000L)
        assertEquals(ContributionStatus.PENDING, beforeDue.members[1].status)
        assertFalse(beforeDue.members[1].isBanned)

        // After due date: unpaid members (Bob & Charlie) are marked OVERDUE and PUNDAR Score updates,
        // WITHOUT banning, WITHOUT changing membership/payout order, and payout remains blocked
        val afterDue = circle.enforceAutomaticMissedPaymentBans(nowMillis = round1Due + 1000L)
        assertEquals(ContributionStatus.PAID, afterDue.members[0].status)
        assertFalse(afterDue.members[0].isBanned)
        assertEquals(ContributionStatus.OVERDUE, afterDue.members[1].status)
        assertFalse(afterDue.members[1].isBanned)
        assertEquals(750, afterDue.members[1].pundarScore)
        assertEquals(ContributionStatus.OVERDUE, afterDue.members[2].status)
        assertFalse(afterDue.members[2].isBanned)
        assertEquals(3, afterDue.members.size)
        assertEquals(listOf("09170000001", "09170000002", "09170000003"), afterDue.members.map { it.userId })
        assertEquals(150.0, afterDue.scheduledPayoutAmount, 0.001)
        assertFalse(afterDue.isCurrentRoundPayoutEligible)
        assertTrue(afterDue.applyRoundPayout("09170000001", "Alice (Organizer)", "TX_BLOCKED").isFailure)
    }

    @Test
    fun `custom days, bi-weekly, and monthly schedules compute exact dates for exact participant count`() {
        val zone = java.time.ZoneId.systemDefault()
        val startLocal = java.time.LocalDate.of(2026, 12, 1)
        val startMs = startLocal.atStartOfDay(zone).toInstant().toEpochMilli()

        val baseCircle = sampleProposal().copy(
            startDateMillis = startMs,
            cycleStartDate = "Dec 1, 2026"
        )

        // 1. Custom 10 Days with 3 participants -> Round 1: Dec 11, Round 2: Dec 21, Round 3 (End): Dec 31
        val custom10 = baseCircle.withRecomputedSchedule(
            freqVal = 10,
            freqUnit = "Days",
            newTargetDate = "Every 10 days"
        )
        assertEquals(10L * 86_400L, custom10.cycleDurationSeconds)
        assertEquals(3, custom10.memberCount)
        assertEquals(3, custom10.maxMembers)
        assertEquals("Dec 11, 2026", custom10.members[0].payoutDate)
        assertEquals("Dec 21, 2026", custom10.members[1].payoutDate)
        assertEquals("Dec 31, 2026", custom10.members[2].payoutDate)
        assertEquals("Dec 31, 2026", custom10.cycleEndDate)

        // Adding a 4th participant dynamically extends contract end to Round 4 (+40 days = Jan 10, 2027)
        val fourthMember = CircleMember(
            userId = "09170000004",
            name = "Diana",
            initials = "DI",
            payoutRound = 4,
            acceptanceStatus = "PENDING"
        )
        val custom10Four = custom10.withRecomputedSchedule(
            newMembers = custom10.members + fourthMember,
            freqVal = 10,
            freqUnit = "Days",
            newTargetDate = "Every 10 days"
        )
        assertEquals(4, custom10Four.memberCount)
        assertEquals("Jan 10, 2027", custom10Four.members[3].payoutDate)
        assertEquals("Jan 10, 2027", custom10Four.cycleEndDate)

        // 2. Bi-weekly (14 Days) with 3 participants -> Dec 15, Dec 29, Jan 12, 2027
        val biWeekly = baseCircle.withRecomputedSchedule(
            freqVal = 14,
            freqUnit = "Days",
            newTargetDate = "Bi-weekly (Every 14 days)"
        )
        assertEquals(14L * 86_400L, biWeekly.cycleDurationSeconds)
        assertEquals("Dec 15, 2026", biWeekly.members[0].payoutDate)
        assertEquals("Dec 29, 2026", biWeekly.members[1].payoutDate)
        assertEquals("Jan 12, 2027", biWeekly.members[2].payoutDate)
        assertEquals("Jan 12, 2027", biWeekly.cycleEndDate)

        // 3. Monthly (1 Month) with 3 participants -> Jan 1, 2027, Feb 1, 2027, Mar 1, 2027
        val monthly = baseCircle.withRecomputedSchedule(
            freqVal = 1,
            freqUnit = "Months",
            newTargetDate = "Monthly (Every 1 month)"
        )
        assertEquals(30L * 86_400L, monthly.cycleDurationSeconds)
        assertEquals("Jan 1, 2027", monthly.members[0].payoutDate)
        assertEquals("Feb 1, 2027", monthly.members[1].payoutDate)
        assertEquals("Mar 1, 2027", monthly.members[2].payoutDate)
        assertEquals("Mar 1, 2027", monthly.cycleEndDate)

        // 4. Current participant ("You") lookup and exact payout date resolution (even if stored payoutDate is blank)
        val bobMember = custom10.findCurrentUserMember("09170000002", "Bob")
        assertNotNull(bobMember)
        assertEquals(2, bobMember!!.payoutRound)
        assertEquals("Dec 21, 2026", custom10.exactPayoutDateForSlot(bobMember.payoutRound, bobMember.payoutDate))
        assertEquals("Dec 21, 2026", custom10.exactPayoutDateForSlot(2, ""))
    }
}
