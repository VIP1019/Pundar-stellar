# PUNDAR — Progressive Unified Network for Digital Asset Resilience

> **30-Day Stellar Testnet MVP — Stellar Philippines Instawards Sprint**
> **Builder / Team:** UCAN INNOVATOR (Prince Jheck Tugade Juan, Yasmine Abarca, Quintin Buena, Mark James De Rosa, Marc Lester Acunin)
> **Ambassador Chapter:** Stellar Philippines (Chapter Lead: Armielyn Obinguar)

---

## 1. Project Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application built on **Stellar Testnet** and **Soroban smart contracts**. This repository delivers the focused 30-day technical MVP defined in the approved Instawards Statement of Work (SOW), consisting strictly of two integrated application modules:

1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement using Stellar Testnet transactions.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) enforced by a Soroban smart contract (`PundarCircleContract`) on Stellar Testnet.

**Important Notice:** PUNDAR is a **Stellar Testnet MVP** designed for functional validation and independent on-chain verification. It is **not** a Mainnet financial service, and all blockchain activity uses Testnet assets with no real-world monetary value.

---

## 2. Main Features

### PUNDAR Pay (Deliverable 1)
- **Shared Expense Creation & Discovery:** Create group bills or split requests and invite verified registered PUNDAR participants by phone number, Stellar public key, or QR code.
- **Deterministic Share Calculation:** Automatically calculates each participant's exact share based on the total bill and participating members.
- **Non-Custodial Wallet Authorization:** Participants review their assigned share and authorize settlement locally using their 4-digit MPIN (`PBKDF2WithHmacSHA256` + `AES-256-GCM` key decryption).
- **Stellar Testnet Settlement & Receipts:** Submits payment operations to Stellar Testnet via Horizon and generates verifiable digital receipts with direct links to Stellar Expert Testnet Explorer.

### PUNDAR Circle (Deliverable 2)
- **Circle Proposal Creation:** An organizer defines the Circle name, verified member roster, fixed contribution amount per round, contribution schedule (`Bi-weekly` or `Monthly`), and predetermined fixed rotating payout order (`1..N`). No random or lottery-based recipient selection is used.
- **12-Clause Smart Contract Agreement (`a - l`):** Every invited participant must review all 12 mandatory contract clauses and explicitly opt in before the Circle can be activated.
- **Decline Handling & Pre-Activation Revisions:** If any invited member declines, the Circle transitions to `DECLINED_REVISION_NEEDED` and cannot be activated. Before activation, the organizer may remove or replace a declined invitee, add a participant, or revise the proposed terms (`termsVersion + 1`), which resets all previous member approvals to `PENDING` so 100% of final members must accept the exact same version.
- **Soroban Activation & Immutability Lock:** Once 100% of members accept the current `termsVersion`, the organizer invokes `create_circle` on the Soroban smart contract. At activation, the member list, fixed contribution amount, schedule, rotating payout order, and derived scheduled payout amount (`fixed_contribution * member_count`) are permanently locked.
- **Fixed Contributions & Contract-Enforced Payouts:** In each round, enrolled members authorize their exact fixed contribution (`contribute`) from their Main Wallet. Once 100% of required contributions for the active round are recorded in contract escrow, the scheduled recipient invokes `request_payout` (the Soroban contract also supports any enrolled member invoking `request_payout` / `check_and_payout`). The Soroban contract independently verifies round completeness, validates the scheduled recipient and exact derived payout amount (`contribution_amount * members.len()`), enforces single-payout-per-round (`paid_rounds`), transfers the pooled escrow to the scheduled recipient, and advances the Circle to the next round.

---

## 3. Technology Stack

All versions below are taken directly from `gradle/libs.versions.toml`, `app/build.gradle.kts`, and `circle_contract/Cargo.toml`:

| Component | Technology / Library | Version |
|---|---|---|
| **Mobile Platform** | Android (Jetpack Compose, Material 3) | `compileSdk = 36`, `minSdk = 26`, `targetSdk = 35` |
| **Language (App)** | Kotlin / Java Toolchain | Kotlin `2.2.21` / JVM Target `17` |
| **Android Gradle Plugin** | `com.android.application` | `8.12.0` (Gradle Wrapper `8.13`) |
| **Stellar SDK (Pay)** | Soneso Kotlin Multiplatform Stellar SDK (`com.soneso.stellar:stellar-sdk`) | `1.16.0` |
| **Stellar & Soroban SDK (Circle)** | Lightsail Java Stellar SDK (`network.lightsail:stellar-sdk` / `org.stellar.sdk`) | `4.0.0` |
| **Smart Contract Language** | Rust (`wasm32v1-none` target) | Cargo `1.97.1` / Edition `2021` |
| **Soroban Smart Contract SDK** | `soroban-sdk` | `22.0.11` |
| **Stellar CLI** | `stellar` CLI | `27.1.0` (`stellar-xdr 27.0.0`) |
| **Off-Chain Metadata Sync** | Firebase Firestore (`com.google.firebase:firebase-bom`) | `33.8.0` |
| **QR Scanning & Generation** | Google ML Kit Barcode (`17.2.0`), CameraX (`1.3.1`), ZXing Core | `3.5.3` |

---

## 4. System Architecture

```mermaid
flowchart TD
    subgraph Platform["1. Platform Layer (Android Jetpack Compose)"]
        PayUI["PUNDAR Pay UI\n(PayScreen, NewGroupBillScreen, BillDetailScreen)"]
        CircleUI["PUNDAR Circle UI\n(CircleScreen, CreateCircleScreen, CircleInviteScreen, CircleDetailScreen)"]
        HistoryUI["Unified Transaction History\n(ActivityHistoryScreen)"]
        AppState["Shared AppState & Repositories\n(PayRepository, CircleRepository, AuthRepository)"]
    end

    subgraph Wallet["2. Non-Custodial Wallet & Authorization Layer"]
        KeyGen["Stellar KeyPair Generation\n(Ed25519 KeyPair.random())"]
        Encryption["Local Key Protection\n(PBKDF2WithHmacSHA256 + AES-256-GCM + 4-Digit MPIN)"]
        Signer["Local Transaction Signer\n(In-Memory Decryption & Zeroization)"]
    end

    subgraph Settlement["3. Stellar Settlement Layer (Testnet)"]
        Horizon["Horizon Testnet API\n(https://horizon-testnet.stellar.org)"]
        SorobanRPC["Soroban Testnet RPC\n(https://soroban-testnet.stellar.org:443)"]
    end

    subgraph Contract["4. Soroban Smart Contract Layer (Stellar Testnet)"]
        CircleContract["PundarCircleContract\n(CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS)"]
        NativeSAC["Native Testnet XLM SAC (Active Circle & Fees)\n(CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC)"]
        AssetSAC["Project-Issued Testnet Asset SAC (PUNDAR)\n(CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD)"]
    end

    PayUI --> AppState
    CircleUI --> AppState
    HistoryUI --> AppState
    AppState --> Signer
    KeyGen --> Encryption --> Signer
    Signer -->|Payment Operations| Horizon
    Signer -->|InvokeHostFunctionOperation| SorobanRPC
    SorobanRPC --> CircleContract
    CircleContract -->|token::Client::transfer| NativeSAC
    CircleContract -.->|Supported Custom Asset SAC| AssetSAC
```

### On-Chain vs. Off-Chain Data Separation
- **On-Chain (Stellar Testnet & Soroban Persistent Storage):**
  - PUNDAR Pay payment settlement transactions and memos.
  - Locked `CircleConfig` (`members`, `contribution_amount`, `payout_order`, `token_address`, `cycle_duration`) and `CircleState` (`current_cycle`, `contributions` map, `next_payout_index`, `pooled_amount`, `cycle_deadline`, `paid_rounds`, `completed`, `dissolved`).
  - Circle contribution transfers into contract escrow and scheduled payout transfers from contract escrow to the assigned round recipient.
- **Off-Chain (Firestore & Local State):**
  - Pre-activation Circle proposal drafts, 12-clause member consent timestamps, decline reasons, and revision history prior to on-chain locking.
  - Expense titles, participant display names, notifications, and UI filter preferences.
  - Off-chain informational reliability standing (`pundarScore`), which has no monetary value and never deducts or slashes on-chain funds.

---

## 5. Stellar Testnet Integration

| Parameter | Configured Value |
|---|---|
| **Network** | Stellar Testnet (`Test SDF Network ; September 2015`) |
| **Horizon Testnet Endpoint** | `https://horizon-testnet.stellar.org` |
| **Soroban Testnet RPC Endpoint** | `https://soroban-testnet.stellar.org:443` |
| **Active `PundarCircleContract` ID** | `CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS` |
| **Previous Week 2 Contract ID** | `CBGZJWLQHJSRWFS2HMBD5SRWY5BAIB76PS7S5MGFJXNN34NF4QDSE3Y3` |
| **Active Circle SAC ID (Native Testnet XLM)** | `CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC` |
| **Project-Issued Asset Code** | `PUNDAR` (Testnet-only asset, no real-world monetary value) |
| **Project-Issued Asset Issuer** | `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57` |
| **Project-Issued Asset SAC ID** | `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD` |

---

## 6. System Workflow

### PUNDAR Pay Workflow
1. Organizer creates a shared expense in `NewGroupBillScreen.kt` and selects verified registered participants.
2. The platform calculates each participant's share and sends bill invitations.
3. Each participant opens the bill, reviews their assigned share, and enters their 4-digit MPIN to decrypt their Stellar keypair locally.
4. `PayStellarClient` / `StellarWalletManager` submits the payment transaction to Stellar Testnet via Horizon.
5. The confirmed transaction hash is stored with the bill settlement and displayed in a verifiable receipt linking to Stellar Expert Testnet Explorer.

### PUNDAR Circle Workflow
1. **Proposal & Predetermined Rotation:** Organizer defines the Circle parameters, fixed contribution, schedule, and predetermined rotating payout order (`1..N`).
2. **Explicit Member Consent:** Each invited member reviews the 12 contract clauses (`a - l`) and complete member roster, then explicitly accepts or declines.
3. **Decline & Pre-Activation Revision:** Any decline blocks activation (`DECLINED_REVISION_NEEDED`). If the organizer removes/replaces a declined member, adds a member, or revises terms before activation, `termsVersion` increments (`v+1`) and all prior member approvals reset to `PENDING`.
4. **Activation & Lock:** Once 100% of final members accept the current `termsVersion`, the organizer signs `create_circle` with their MPIN, locking the configuration on Soroban.
5. **Fixed Contributions:** In each active round, enrolled members sign `contribute(circle_id, member, amount)`. The contract rejects non-members, non-matching amounts, and duplicate contributions in the same round.
6. **Deterministic Payout:** Once all members have contributed for the active round, the scheduled recipient invokes `request_payout` from the UI (with `check_and_payout` / `request_payout` also enforced on-chain). The contract verifies 100% contribution completeness, confirms the scheduled recipient and deterministic payout amount (`contribution_amount * members.len()`), transfers the pot from contract escrow, records the round in `paid_rounds`, and advances to `current_cycle + 1` (or marks the Circle `completed`).

---

## 7. 30-Day Sprint Breakdown (Aligned with SOW)

| Sprint Week | SOW Focus | What Was Built & Verified (Plain Overview) |
|---|---|---|
| **Week 1** | **PUNDAR Pay** (Deliverable 1) | Users can create shared bills, automatically split the total among members, approve their own payment with a 4-digit MPIN, and verify completed Testnet payments with receipts and Explorer links. |
| **Week 2** | **PUNDAR Circle Core** (Deliverable 2) | Organizers can create a savings Circle with a fixed contribution, schedule, and payout order. Every member must accept the exact same terms before activation; if someone declines or terms change before activation, everyone must re-accept before the Circle locks. |
| **Week 3** | **Circle Payout Controls & Safety** (Deliverable 2 & 3) | Circles enforce fixed round payments, block payouts until all members have paid, send the exact pool (`contribution × members`) only to the scheduled recipient, reject duplicate payments/payouts, and connect Pay and Circle in one app. |
| **Week 4** | **Full Integration, Multi-Wallet Testing & Docs** (Deliverable 3) | Tested Pay and Circle end-to-end across multiple Testnet wallets, polished the UI and Circle flows, aligned `README.md` and `LICENSE`, and finalized setup, architecture, evidence, and demo guides. |

---

## 8. Development Environment Setup

See the full step-by-step guide in [docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md](docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md).

### Prerequisites
- **JDK:** Java 17 or newer (configured in `gradle.properties`).
- **Android Studio:** Ladybug / Meerkat or newer with Android SDK 35/36.
- **Rust & Cargo:** Rust `1.84+` / Cargo `1.97+` with target `wasm32v1-none` (`rustup target add wasm32v1-none`).
- **Stellar CLI:** `stellar 27.1.0+` (`cargo install --locked stellar-cli` or official binary release).

---

## 9. Build Instructions

See the full reproducible build guide in [docs/build/REPRODUCIBLE_BUILD_GUIDE.md](docs/build/REPRODUCIBLE_BUILD_GUIDE.md).

### Build the Android Application
```powershell
# Windows (PowerShell / CMD)
.\gradlew.bat compileDebugKotlin
.\gradlew.bat assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Build the Soroban Smart Contract WASM
```powershell
stellar contract build --manifest-path circle_contract/Cargo.toml
```
Output WASM: `circle_contract/target/wasm32v1-none/release/circle_contract.wasm`

---

## 10. Testing

### Run Soroban Smart Contract Unit Tests (20 Rust Tests)
```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
```
Covers multi-round deterministic payout rotation, non-member contribution rejection, partial/overpaid contribution rejection, duplicate contribution rejection, incomplete round payout block, wrong recipient payout rejection, wrong amount payout rejection, non-member payout caller rejection, duplicate payout rejection, multi-wallet contribution tracking, and deadline dissolution/refund.

### Run Android Circle Lifecycle Unit Tests
```powershell
.\gradlew.bat testDebugUnitTest --tests *CircleLifecycleTest
```
Covers pre-activation decline blocking activation, declined member removal (`v1 -> v2`), pre-activation terms revision invalidating prior approvals (`v2 -> v3`), post-activation immutability enforcement, fixed contribution validation, duplicate contribution prevention, deterministic payout derivation, wrong recipient/amount rejection, duplicate payout prevention, and SOW asset/clause compliance.

---

## 11. Security and Trust Model

- **Non-Custodial Architecture:** PUNDAR never takes custody of user funds or transmits private keys to a backend server. Each user's Stellar secret seed is encrypted locally using `PBKDF2WithHmacSHA256` (10,000 iterations, 256-bit key) and `AES/GCM/NoPadding` (12-byte IV, 128-bit authentication tag) derived from the user's 4-digit MPIN and application pepper.
- **Explicit User Authorization:** Every payment settlement, Circle activation, round contribution, and payout invocation requires the user to enter their 4-digit MPIN to decrypt their keypair in memory, sign the transaction, and immediately zeroize the character array.
- **Smart Contract Enforcement:** Critical financial rules (membership verification, exact contribution amount, duplicate contribution prevention, 100% round completion check, deterministic payout calculation, scheduled recipient verification, and single-payout-per-round enforcement) are enforced on-chain by `PundarCircleContract` in Rust, not solely by the Android UI.
- **Off-Chain Standing Clarification:** PUNDAR Points (`pundarScore`) are stored off-chain as an informational participation reliability indicator only. They are not cash, XLM, or token collateral, and no on-chain slashing or financial penalty is performed.

---

## 12. Risk and Limitation Disclosure

- **Stellar Testnet Only:** All PUNDAR Pay and PUNDAR Circle transactions operate exclusively on **Stellar Testnet**.
- **No Real-World Monetary Value:** All Testnet XLM and project-issued `PUNDAR` Testnet assets used in this application have zero real-world monetary value. Mainnet deployment and fiat on/off-ramps are outside the scope of this 30-day MVP.
- **No Formal Security Audit Claim:** Functional tests in this repository validate expected application and smart-contract behavior for the Instawards MVP; they do not constitute an independent third-party security audit.
- **Wallet Recovery Responsibility:** Because the wallet is non-custodial, losing the device or forgetting the MPIN/recovery credentials can result in permanent loss of access to the Testnet wallet.
- **Counterparty & Network Availability Risk:** A smart contract enforces contribution and payout rules once funds are submitted, but cannot force an off-chain participant to submit their contribution. If any member fails to contribute, the round remains incomplete and payout is blocked by the contract until resolved or dissolved after the deadline. Soroban RPC and Horizon Testnet availability can also affect transaction submission and confirmation speed.

---

## 13. License

This project is licensed under the **PUNDAR Proprietary License (All Rights Reserved)** — Copyright (c) 2026 UCAN INNOVATOR — PUNDAR Team. See the [LICENSE](LICENSE) file in the repository root for complete terms.

---

## 14. Documentation

- **System Architecture:** [docs/architecture/SYSTEM_ARCHITECTURE.md](docs/architecture/SYSTEM_ARCHITECTURE.md)
- **Final Development Setup Guide:** [docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md](docs/setup/FINAL_DEVELOPMENT_SETUP_GUIDE.md)
- **Reproducible Build Guide:** [docs/build/REPRODUCIBLE_BUILD_GUIDE.md](docs/build/REPRODUCIBLE_BUILD_GUIDE.md)
- **Final Demo Script & Guide:** [docs/demo/FINAL_DEMO_GUIDE.md](docs/demo/FINAL_DEMO_GUIDE.md)
