# PUNDAR — Progressive Unified Network for Digital Asset Resilience

> **30-Day Stellar Testnet MVP — Stellar Philippines Instawards Sprint**
> **Sprint Branch:** Week 3 — **Circle Payout Controls & Pay/Circle Integration (Deliverables 2 & 3)**
> **Builder / Team:** UCAN INNOVATOR (Prince Jheck Tugade Juan, Yasmine Abarca, Quintin Buena, Mark James De Rosa, Marc Lester Acunin)
> **Ambassador Chapter:** Stellar Philippines (Chapter Lead: Armielyn Obinguar)

---

## 1. Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application built on **Stellar Testnet** and **Soroban smart contracts**. Under our 30-day Instawards Statement of Work (SOW), PUNDAR focuses exclusively on two integrated modules:

1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement on Stellar Testnet.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) enforced by Soroban smart contracts.

**Important Notice:** PUNDAR is a **Stellar Testnet MVP** with no real-world monetary value. It is not a Mainnet or real-money financial service.

---

## 2. Week 3 Sprint Focus: Circle Payout Controls & Integration (Deliverables 2 & 3)

Building on Week 1 (**PUNDAR Pay**) and Week 2 (**PUNDAR Circle Core**), this branch (`week3-sprint-pundarcircle`) delivers **Week 3** of the 30-day SOW execution plan:

- **Scheduled Recipient Enforcement:** Payouts are sent only to the member assigned to the current round in the locked payout order (`Slot #1 → Slot #2 → ...`).
- **Deterministic Payout Calculation:** The Soroban contract derives the exact payout amount (`fixed_contribution × locked_member_count`) and rejects any modified or partial amount.
- **Incomplete Contribution Blocking:** Payouts remain locked until 100% of enrolled members have submitted their fixed contribution for the active round.
- **Payout-Only-Once & Duplicate Protection:** Each round can only be paid out once (`paid_rounds`), and members cannot submit duplicate contributions in the same round.
- **Pay & Circle Integration:** Connects PUNDAR Pay and PUNDAR Circle under one unified non-custodial wallet, MPIN authorization flow, and Stellar Testnet transaction history.

### Key Modules Updated in Week 3
- **Soroban Payout & Guard Controls:** `circle_contract/src/lib.rs` (`request_payout`, `execute_payout`, `check_and_payout`), `circle_contract/src/test.rs`
- **Circle UI & Receipts:** `CircleDetailScreen.kt`, `CircleRepository.kt`, `StellarWalletManager.kt`
- **Documentation:** `docs/ARCHITECTURE.md`, `docs/setup/INITIAL_DEVELOPMENT_SETUP_GUIDE.md`

---

## 3. 30-Day Sprint Roadmap (SOW Alignment)

| Sprint Week | SOW Deliverable | Plain Overview |
|---|---|---|
| **Week 1** | **PUNDAR Pay** (Deliverable 1) | Shared-expense splitting, 4-digit MPIN wallet authorization, and verifiable Stellar Testnet payment settlements. |
| **Week 2** | **PUNDAR Circle Core** (Deliverable 2) | Circle proposal creation, explicit member opt-in, decline/revision handling, and locking Circle rules on Soroban. |
| **Week 3 (This Branch)** | **Circle Payout Controls & Integration** (Deliverables 2 & 3) | Fixed round contributions, scheduled recipient validation, payout-only-once checks, and Pay + Circle integration. |
| **Week 4** | **Full Integration, Multi-Wallet Testing & Docs** (Deliverable 3) | End-to-end multi-wallet validation, UI polish, documentation, and final demo evidence. |

---

## 4. Running & Building

```powershell
# Build Android debug APK
.\gradlew.bat assembleDebug

# Run Android unit tests
.\gradlew.bat testDebugUnitTest

# Run Soroban contract tests
cargo test --manifest-path circle_contract/Cargo.toml
```

- **Network:** Stellar Testnet (`https://horizon-testnet.stellar.org`, `https://soroban-testnet.stellar.org:443`)
- **Prerequisites:** JDK 17+, Android Studio (SDK 35/36), Rust & Cargo (`wasm32v1-none`), Stellar CLI

---

## 5. Risks & Limitations

- **Stellar Testnet Only:** All payments, Circle contributions, and payouts use Testnet assets with no real-world monetary value.
- **Non-Custodial Responsibility:** Users are responsible for securing their own wallet credentials and 4-digit MPIN.
- **MVP Validation:** Functional tests verify expected Testnet behavior and do not constitute a formal third-party security audit.

---

## 6. License

This project is licensed under the **PUNDAR Proprietary License (All Rights Reserved)** — Copyright (c) 2026 UCAN INNOVATOR — PUNDAR Team. See the [LICENSE](LICENSE) file in the repository root for complete terms.
