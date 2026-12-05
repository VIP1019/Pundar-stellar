# PUNDAR — Progressive Unified Network for Digital Asset Resilience

> **30-Day Stellar Testnet MVP — Stellar Philippines Instawards Sprint**
> **Sprint Branch:** Week 4 — **Platform Integration, Multi-Wallet Testing & Final Documentation (Deliverable 3)**
> **Builder / Team:** UCAN INNOVATOR (Prince Jheck Tugade Juan, Yasmine Abarca, Quintin Buena, Mark James De Rosa, Marc Lester Acunin)
> **Ambassador Chapter:** Stellar Philippines (Chapter Lead: Armielyn Obinguar)

---

## 1. Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application built on **Stellar Testnet** and **Soroban smart contracts**. Under our 30-day Instawards Statement of Work (SOW), PUNDAR focuses exclusively on two integrated modules:

1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement on Stellar Testnet.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) enforced by Soroban smart contracts.

**Important Notice:** PUNDAR is a **Stellar Testnet MVP** with no real-world monetary value. It is not a Mainnet or real-money financial service.

---

## 2. Week 4 Sprint Focus: Full Integration, Validation & Evidence (Deliverable 3)

Building on Week 1 (**PUNDAR Pay**), Week 2 (**PUNDAR Circle Core**), and Week 3 (**Circle Payout Controls**), this final branch (`week4-sprint-pundar-integration`) delivers **Week 4** of the 30-day SOW execution plan:

- **Unified Pay & Circle MVP:** PUNDAR Pay and PUNDAR Circle work together in one app using one non-custodial Stellar Testnet Main Wallet and 4-digit MPIN signing flow.
- **End-to-End Multi-Wallet Testing:** Validated full flows across multiple Testnet wallets — creating Circles, accepting/declining/revising terms, locking terms on Soroban, paying fixed contributions, and executing scheduled payouts.
- **UI & Flow Stabilization:** Simplified Circle creation and contribution flows directly from the Main Wallet, ensured only the scheduled recipient can trigger Cash Out for their round, and added clear Testnet status & Explorer links.
- **Final Documentation & Licensing:** Aligned `README.md`, `LICENSE`, setup/build guides, architecture notes, and final demo documentation with the SOW.

### Key Documentation in Week 4
- **System Architecture:** [docs/architecture/SYSTEM_ARCHITECTURE.md](docs/architecture/SYSTEM_ARCHITECTURE.md)
- **Setup Guide:** [docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md](docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md)
- **Reproducible Build Guide:** [docs/build/REPRODUCIBLE_BUILD_GUIDE.md](docs/build/REPRODUCIBLE_BUILD_GUIDE.md)
- **Final Demo Guide:** [docs/demo/FINAL_DEMO_GUIDE.md](docs/demo/FINAL_DEMO_GUIDE.md)

---

## 3. 30-Day Sprint Roadmap (SOW Alignment)

| Sprint Week | SOW Deliverable | Plain Overview |
|---|---|---|
| **Week 1** | **PUNDAR Pay** (Deliverable 1) | Shared-expense splitting, 4-digit MPIN wallet authorization, and verifiable Stellar Testnet payment settlements. |
| **Week 2** | **PUNDAR Circle Core** (Deliverable 2) | Circle proposal creation, explicit member opt-in, decline/revision handling, and locking Circle rules on Soroban. |
| **Week 3** | **Circle Payout Controls & Integration** (Deliverables 2 & 3) | Fixed round contributions, scheduled recipient validation, payout-only-once checks, and Pay + Circle integration. |
| **Week 4 (This Branch)** | **Full Integration, Multi-Wallet Testing & Docs** (Deliverable 3) | End-to-end multi-wallet validation, UI polish, documentation, and final demo evidence. |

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
