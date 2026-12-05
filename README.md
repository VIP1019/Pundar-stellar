# PUNDAR — Progressive Unified Network for Digital Asset Resilience

> **30-Day Stellar Testnet MVP — Stellar Philippines Instawards Sprint**
> **Sprint Branch:** Week 1 — **PUNDAR Pay (Deliverable 1)**
> **Builder / Team:** UCAN INNOVATOR (Prince Jheck Tugade Juan, Yasmine Abarca, Quintin Buena, Mark James De Rosa, Marc Lester Acunin)
> **Ambassador Chapter:** Stellar Philippines (Chapter Lead: Armielyn Obinguar)

---

## 1. Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application built on **Stellar Testnet**. Under our 30-day Instawards Statement of Work (SOW), PUNDAR focuses exclusively on two modules:

1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement on Stellar Testnet.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) using Soroban smart contracts.

**Important Notice:** PUNDAR is a **Stellar Testnet MVP** with no real-world monetary value. It is not a Mainnet or real-money financial service.

---

## 2. Week 1 Sprint Focus: PUNDAR Pay (Deliverable 1)

This branch (`pundar-pay-week1-stellar-sprint`) covers **Week 1** of the 30-day SOW execution plan:

- **Create & Join Shared Expenses:** Users can create group bills, add registered PUNDAR participants, and automatically split the total expense into exact participant shares.
- **Non-Custodial Wallet & MPIN Signing:** Users keep control of their own Stellar Testnet wallet and approve each payment locally using their 4-digit MPIN.
- **Verifiable Testnet Settlements:** Payments are submitted to **Stellar Testnet** and recorded with transaction hashes and Stellar Expert Testnet Explorer links so anyone can verify completed settlements.
- **Payment Status Tracking:** Handles pending, completed, and failed payment scenarios clearly without faking confirmation.

### Key Modules Updated in Week 1
- **Shared Bills & Splits:** `NewGroupBillScreen.kt`, `BillDetailScreen.kt`, `BillQrScreen.kt`, `PayScreen.kt`, `PayRepository.kt`
- **Wallet & Stellar Testnet Payments:** `PayStellarClient.kt`, `StellarWalletManager.kt`, `SendMoneyScreen.kt`, `QrSendConfirmScreen.kt`
- **Account Discovery & History:** `AuthRepository.kt`, `ActivityHistoryScreen.kt`, `ReceiptDialog.kt`

---

## 3. 30-Day Sprint Roadmap (SOW Alignment)

| Sprint Week | SOW Deliverable | Plain Overview |
|---|---|---|
| **Week 1 (This Branch)** | **PUNDAR Pay** (Deliverable 1) | Shared-expense splitting, 4-digit MPIN wallet authorization, and verifiable Stellar Testnet payment settlements. |
| **Week 2** | **PUNDAR Circle Core** (Deliverable 2) | Circle proposal creation, explicit member opt-in, decline/revision handling, and locking Circle rules on Soroban. |
| **Week 3** | **Circle Payout Controls & Integration** (Deliverable 2 & 3) | Fixed round contributions, scheduled recipient validation, payout-only-once checks, and Pay + Circle integration. |
| **Week 4** | **Full Integration, Multi-Wallet Testing & Docs** (Deliverable 3) | End-to-end multi-wallet validation, UI polish, documentation, and final demo evidence. |

---

## 4. Running & Building (Android)

```powershell
# Build debug APK
.\gradlew.bat assembleDebug

# Run unit tests
.\gradlew.bat testDebugUnitTest
```

- **Network:** Stellar Testnet (`https://horizon-testnet.stellar.org`)
- **Prerequisites:** JDK 17+, Android Studio (SDK 35/36)

---

## 5. Risks & Limitations

- **Stellar Testnet Only:** All payments and wallet balances use Testnet assets with no real-world monetary value.
- **Non-Custodial Responsibility:** Users are responsible for securing their own wallet credentials and 4-digit MPIN.
- **MVP Validation:** Functional tests verify expected Testnet behavior and do not constitute a formal third-party security audit.

---

## 6. License

This project is licensed under the **PUNDAR Proprietary License (All Rights Reserved)** — Copyright (c) 2026 UCAN INNOVATOR — PUNDAR Team. See the [LICENSE](LICENSE) file in the repository root for complete terms.
