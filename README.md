# PUNDAR — Progressive Unified Network for Digital Asset Resilience

> **30-Day Stellar Testnet MVP — Stellar Philippines Instawards Sprint**
> **Sprint Branch:** Week 2 — **PUNDAR Circle Core (Deliverable 2)**
> **Builder / Team:** UCAN INNOVATOR (Prince Jheck Tugade Juan, Yasmine Abarca, Quintin Buena, Mark James De Rosa, Marc Lester Acunin)
> **Ambassador Chapter:** Stellar Philippines (Chapter Lead: Armielyn Obinguar)

---

## 1. Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application built on **Stellar Testnet** and **Soroban smart contracts**. Under our 30-day Instawards Statement of Work (SOW), PUNDAR focuses exclusively on two modules:

1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement on Stellar Testnet.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) enforced by a Soroban smart contract.

**Important Notice:** PUNDAR is a **Stellar Testnet MVP** with no real-world monetary value. It is not a Mainnet or real-money financial service.

---

## 2. Week 2 Sprint Focus: PUNDAR Circle Core (Deliverable 2)

Building on Week 1 (**PUNDAR Pay**), this branch (`week2-sprint-pundarcircle`) delivers **Week 2** of the 30-day SOW execution plan:

- **Create a Savings Circle Proposal:** An organizer sets the Circle name, invited members, fixed contribution per round, contribution schedule, and predetermined rotating payout order.
- **Explicit Member Opt-In:** Every invited member reviews the full terms and 12 mandatory Circle rules (`a - l`) and must explicitly accept before the Circle can activate.
- **Decline & Pre-Activation Revision Handling:** If any invitee declines, the Circle stays inactive. Before activation, the organizer can remove/replace the declined member or revise terms, which resets prior approvals so all remaining members must re-accept the same final terms.
- **Locking Terms at Activation (Soroban):** Once all members accept, the organizer activates the Circle on Soroban, locking the member list, contribution amount, schedule, payout order, and derived payout amount (`contribution × member_count`).
- **Fixed Round Contributions:** Members contribute their exact fixed amount per round via their non-custodial wallet and 4-digit MPIN.

### Key Modules Updated in Week 2
- **Soroban Smart Contract:** `circle_contract/src/lib.rs`, `circle_contract/src/test.rs`
- **Circle UI & Lifecycle:** `CreateCircleScreen.kt`, `CircleInviteScreen.kt`, `CircleDetailScreen.kt`, `CircleScreen.kt`
- **Repositories & Stellar:** `CircleRepository.kt`, `StellarWalletManager.kt`, `AppState.kt`

---

## 3. 30-Day Sprint Roadmap (SOW Alignment)

| Sprint Week | SOW Deliverable | Plain Overview |
|---|---|---|
| **Week 1** | **PUNDAR Pay** (Deliverable 1) | Shared-expense splitting, 4-digit MPIN wallet authorization, and verifiable Stellar Testnet payment settlements. |
| **Week 2 (This Branch)** | **PUNDAR Circle Core** (Deliverable 2) | Circle proposal creation, explicit member opt-in, decline/revision handling, and locking Circle rules on Soroban. |
| **Week 3** | **Circle Payout Controls & Integration** (Deliverable 2 & 3) | Fixed round contributions, scheduled recipient validation, payout-only-once checks, and Pay + Circle integration. |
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
