# PUNDAR Final 3–5 Minute Demonstration Guide

This guide provides a structured script and pre-recording checklist for recording the **3–5 minute end-to-end demonstration video** (Deliverable 3) showing **PUNDAR Pay** and **PUNDAR Circle** operating together as one unified Stellar Testnet MVP.

---

## 1. Pre-Recording Checklist

- [ ] **Two or three registered Testnet user accounts ready** (e.g., Organizer Wallet A, Member Wallet B, Member Wallet C), each funded on Stellar Testnet via Friendbot.
- [ ] **Latest debug APK installed** (`app/build/outputs/apk/debug/app-debug.apk`).
- [ ] **Browser tab open to Stellar Expert Testnet Explorer** (`https://stellar.expert/explorer/testnet`) to show live on-chain transaction verification.
- [ ] **Screen recorder (Loom / OBS) set to 1080p** with microphone audio enabled.

---

## 2. Minute-by-Minute Demo Script (3–5 Minutes Total)

### Segment 1: Introduction & Unified Non-Custodial Wallet (0:00 – 0:35)
1. **Show the PUNDAR Home Screen:**
   - Point out the user's non-custodial Stellar Testnet wallet balance and the two core modules: **PUNDAR Pay** (shared-expense settlement) and **PUNDAR Circle** (deterministic rotating community savings).
2. **Explain the Trust Model (1 sentence):**
   - *"PUNDAR operates on Stellar Testnet using a non-custodial wallet architecture where every payment, Circle activation, contribution, and payout is signed locally with the user's 4-digit MPIN."*

---

### Segment 2: Module 1 — PUNDAR Pay Shared-Expense Settlement (0:35 – 1:40)
1. **Create a Shared Expense (`PUNDAR Pay -> New Bill`):**
   - Enter a bill name (e.g., *"Team Capstone Printing"*) and total amount.
   - Add verified registered participants by mobile number or Stellar ID.
   - Show how PUNDAR automatically calculates each participant's exact share and generates the split bill.
2. **Authorize & Settle Share on Stellar Testnet:**
   - Open the bill as a participant, review the assigned share, tap **Settle / Pay**, and enter the **4-digit MPIN**.
3. **Show Receipt & On-Chain Verification:**
   - Show the generated payment receipt with its confirmed Stellar Testnet transaction hash and open the link on **Stellar Expert Testnet Explorer**.

---

### Segment 3: Module 2 — PUNDAR Circle Creation, Consent & Revisions (1:40 – 2:55)
1. **Create a Circle Proposal (`PUNDAR Circle -> New Circle`):**
   - Enter the Circle name, fixed contribution amount per round, schedule (`Bi-weekly` or `Monthly`), and add verified members.
   - Show the **Payout Rotation Schedule** using predetermined fixed slot ordering (no random selection).
   - Open the **12-Clause Circle Smart Contract Agreement (`a - l`)**, check the consent box, and send invitations.
2. **Demonstrate Member Consent, Decline & Pre-Activation Revision (Step 2 of 5):**
   - Switch to an invited member's account, open the invitation, review the 12 clauses, and show that **if a member declines**, the Circle turns red (`DECLINED · REVISION NEEDED`) and **cannot be activated**.
   - Switch back to the Admin account and use **Replace Member**, **Continue with N-1 members**, or **Revise Proposed Terms** (`Terms v2`), pointing out that previous approvals reset to `PENDING` until all final members accept the exact same version (`v2`).
3. **Activate & Lock Circle on Soroban (Step 3 of 5):**
   - Once `100% Member Consent Reached` is displayed, tap **Activate & Lock Circle on Soroban**, enter the 4-digit MPIN, and show the `"Active Circle Locked on Soroban"` banner confirming that members, contribution amount, schedule, and payout order are now permanently locked.

---

### Segment 4: Fixed Contributions, Contract-Enforced Payout & Unified History (2:55 – 4:30)
1. **Submit Fixed Round Contributions (Step 4 of 5):**
   - Have each member tap **Pay Fixed Contribution**, enter their 4-digit MPIN, and show the live ledger card updating (`Paid`, timestamp, ledger sequence, and `Stellar Tx Confirmed`).
   - Point out that once activated, all edit/revise controls are permanently locked, contributions are fixed to the exact agreed amount, and **Trigger Soroban Contract Payout** remains disabled until all participating members have paid for the round.
2. **Trigger Deterministic Soroban Payout (Step 4 -> Step 5):**
   - Once all members have paid for the active round (`N/N Collected`), tap **Trigger Soroban Contract Payout** and sign with the 4-digit MPIN.
   - Explain that the caller cannot choose or modify the recipient or amount — `PundarCircleContract` derives both from the locked Circle state (`fixed_contribution * member_count`) and pays the scheduled Round 1 recipient.
3. **Show Released Paluwagan Invoice (Step 5 of 5) & Unified Transaction History:**
   - Show the **Released Paluwagan Invoice** with the recipient, disbursed amount, round number, and clickable Stellar Testnet transaction hash.
   - Use the filter chips (`All / Contributions / Payouts / Unpaid`, `Status`, `Round`, `Newest / Oldest`) in the Circle Transaction History, then tap **All Transactions** to show PUNDAR Pay settlements and PUNDAR Circle contributions/payouts appearing together in the unified app history.
