# PUNDAR System Architecture

## 1. System Overview

**PUNDAR** (*Progressive Unified Network for Digital Asset Resilience*) is a mobile-first Android application that integrates two Stellar Testnet workflows into a single non-custodial experience:
1. **PUNDAR Pay:** Shared-expense calculation and user-authorized payment settlement on Stellar Testnet.
2. **PUNDAR Circle:** Voluntary, deterministic rotating community savings (*paluwagan*) governed by a Rust Soroban smart contract (`PundarCircleContract`) on Stellar Testnet.

The architecture enforces strict separation between user interface metadata (stored off-chain) and financial settlement / Circle rule enforcement (executed and verified on Stellar Testnet).

---

## 2. Architecture Diagram

```mermaid
flowchart TB
    subgraph AndroidApp["Android Application (app/)"]
        UI_Pay["PUNDAR Pay Screens\nPayScreen · NewGroupBillScreen · BillDetailScreen · BillQrScreen"]
        UI_Circle["PUNDAR Circle Screens\nCircleScreen · CreateCircleScreen · CircleInviteScreen · CircleDetailScreen"]
        UI_Shared["Unified Wallet & Activity Screens\nHomeScreen · ActivityHistoryScreen · SendMoneyScreen · ScanScreen"]
        State["AppState & Repositories\nPayRepository · CircleRepository · AuthRepository · NotificationRepository"]
        WalletMgr["StellarWalletManager & PayStellarClient\nPBKDF2 + AES-256-GCM MPIN Key Encryption · XDR Builder"]
    end

    subgraph OffChain["Off-Chain Metadata Layer"]
        Firestore["Firebase Firestore (users/{phone})\nDisplay names · Bill descriptions · Pre-activation Circle consent · Notifications"]
    end

    subgraph StellarTestnet["Stellar Testnet Layer"]
        Horizon["Horizon Testnet API\nhttps://horizon-testnet.stellar.org"]
        Friendbot["Stellar Friendbot\nhttps://friendbot.stellar.org"]
        SorobanRPC["Soroban Testnet RPC\nhttps://soroban-testnet.stellar.org:443"]
    end

    subgraph SorobanContracts["Soroban Smart Contracts (circle_contract/)"]
        CircleSC["PundarCircleContract\nCDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS"]
        PundarSAC["Project-Issued PUNDAR Asset SAC\nCBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD"]
        NativeSAC["Native Testnet XLM SAC\nCDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC"]
    end

    UI_Pay --> State
    UI_Circle --> State
    UI_Shared --> State
    State <--> Firestore
    State --> WalletMgr
    WalletMgr -->|Account lookup & Payment tx| Horizon
    WalletMgr -->|Testnet account funding| Friendbot
    WalletMgr -->|Simulate, sign & send Soroban tx| SorobanRPC
    SorobanRPC --> CircleSC
    CircleSC -->|Escrow contribute & payout transfer| PundarSAC
    CircleSC -->|Fallback SAC transfer| NativeSAC
```

---

## 3. Android Application Structure (`app/src/main/java/com/example/pundarapp`)

- **`data/stellar/`**
  - `StellarWalletManager.kt`: Keypair generation, MPIN-based PBKDF2 + AES-256-GCM seed encryption/decryption, Friendbot funding, Horizon payment submission, and Soroban contract invocations (`create_circle`, `contribute`, `request_payout`, `check_and_payout`, `check_and_dissolve`, `get_circle_state`).
  - `PayStellarClient.kt`: Soneso KMP Stellar SDK client for shared-expense payment settlements, balance queries, and stroop conversions.
- **`data/remote/`**
  - `AuthRepository.kt`: Verified user registration, phone/Stellar public key lookup (`findRegisteredUser`), encrypted seed persistence, and off-chain participation standing.
  - `PayRepository.kt`: Shared-expense bill creation, participant share tracking, and settlement synchronization.
  - `CircleRepository.kt`: Pre-activation Circle proposal persistence, terms versioning (`v1`, `v2`, ...), member consent/decline recording, pre-activation member replacement/addition/terms revision, Soroban activation locking, round contribution recording, and payout recording.
  - `NotificationRepository.kt`: Cross-user notification delivery for bill requests, Circle invitations, declines, and terms revisions.
- **`ui/screens/pay/`**
  - `PayScreen.kt`, `NewGroupBillScreen.kt`, `BillDetailScreen.kt`, `BillQrScreen.kt`, `InstantSettlementScreen.kt`.
- **`ui/screens/circle/`**
  - `CircleScreen.kt`, `CreateCircleScreen.kt`, `CircleInviteScreen.kt`, `CircleDetailScreen.kt`.
- **`ui/screens/home/`**
  - `HomeScreen.kt`, `ActivityHistoryScreen.kt`, `RequestsScreen.kt`, `NotificationScreen.kt`, `SendMoneyScreen.kt`, `ReceiveMoneyScreen.kt`, `ScanScreen.kt`, `QrSendConfirmScreen.kt`.

---

## 4. PUNDAR Pay Component

1. **Creation & Share Calculation:** An organizer creates a bill in `NewGroupBillScreen.kt` with a total amount and selects verified registered participants. The platform divides or allocates each participant's share deterministically.
2. **Invitation & Review:** Invited participants see the bill in `PayScreen.kt` and `RequestsScreen.kt`.
3. **Non-Custodial Settlement:** When a participant taps settle, they enter their 4-digit MPIN. `StellarWalletManager.decryptSecretSeed` decrypts their Stellar secret seed locally in memory, signs a Stellar Testnet payment transaction to the bill creator's Stellar public key, and submits it to `https://horizon-testnet.stellar.org`.
4. **Verification:** The returned Stellar transaction hash is saved on the bill record and rendered as a clickable Stellar Expert Testnet link.

---

## 5. PUNDAR Circle Component

1. **Step 1 & 1B — Parameters & Member Allocation (`CreateCircleScreen.kt`):**
   - Organizer sets the Circle name, fixed contribution amount, schedule (`Bi-weekly` or `Monthly`), and predetermined fixed rotating payout order (`1..N`). Random selection is prohibited.
   - Organizer reviews all 12 contract clauses (`a - l`) and issues the proposal (`termsVersion = 1`, `lifecycleStatus = "AWAITING_ACCEPTANCE"`).
2. **Step 2 — Member Consent & Pre-Activation Revisions (`CircleInviteScreen.kt` & `CircleDetailScreen.kt`):**
   - Each invited member logs into their own account, reviews the 12 clauses and full member roster, and explicitly accepts or declines.
   - If any member declines, `lifecycleStatus` becomes `"DECLINED_REVISION_NEEDED"`, keeping the Circle inactive and notifying the organizer and all other members.
   - Only the organizer can replace a declined member, remove a declined member (`Continue with N-1 members`), add a verified member, or revise the proposed terms before activation. Every pre-activation change increments `termsVersion + 1` and resets all non-organizer members to `PENDING` (`acceptedTermsVersion = 0`).
3. **Step 3 — Soroban Activation & Immutability Lock (`CircleDetailScreen.kt` -> `StellarWalletManager.activateCircleOnTestnet`):**
   - Enabled only when 100% of final members have accepted the exact same `termsVersion`.
   - Invokes `create_circle` on `PundarCircleContract`, locking the member list, fixed contribution, schedule, payout order, and derived payout amount (`contribution * memberCount`).
4. **Step 4 — Fixed Round Contributions & Deterministic Payout (`CircleDetailScreen.kt`):**
   - Each enrolled member authorizes their own fixed contribution (`contribute`) using their 4-digit MPIN.
   - Once `contributedCount == totalMembers`, any enrolled member can invoke `request_payout` / `check_and_payout`.
5. **Step 5 — Released Paluwagan Invoice (`Step5ReleasedPaluwaganInvoice`):**
   - Displays the recipient, deterministic payout amount, round number, timestamp, and clickable Stellar Testnet transaction hash.

---

## 6. Wallet Manager and Authorization Flow

- **Key Generation:** `KeyPair.random()` generates an Ed25519 Stellar keypair during registration.
- **Local Encryption:** The 56-character `S...` secret seed is encrypted with `AES/GCM/NoPadding` using a 256-bit key derived from `(userMpin + BuildConfig.STELLAR_PEPPER)` via `PBKDF2WithHmacSHA256` (10,000 iterations, random 16-byte salt, 12-byte GCM IV).
- **In-Memory Signing & Zeroization:** During transaction signing, the seed is decrypted into a `CharArray`, used to construct a `KeyPair`, and cleared immediately inside a `finally { clearCharArray(it) }` block. Private keys are never logged or sent over the network.

---

## 7. Stellar SDK, Horizon API, and Soroban RPC Interaction

- **Horizon Testnet (`https://horizon-testnet.stellar.org`):** Used for account existence/sequence checks (`server.accounts().account(publicKey)`), balance queries, and PUNDAR Pay payment transaction submission.
- **Soroban Testnet RPC (`https://soroban-testnet.stellar.org:443`):**
  1. Builds an `InvokeHostFunctionOperation` with XDR-encoded `SCVal` arguments (`Scv.toVec`, `Scv.toAddress`, `Scv.toInt128`, `Scv.toUint64`).
  2. Runs preflight simulation via `sorobanServer.simulateTransaction(transactionPreflight)` to obtain footprint data (`transactionData`) and `minResourceFee`, or to catch contract panics early.
  3. Attaches `setSorobanData(simulateResponse.transactionData)`, signs with the user's `KeyPair`, and submits via `sorobanServer.sendTransaction(transaction)`.
  4. Polls `sorobanServer.getTransaction(hash)` until `GetTransactionStatus.SUCCESS` and parses the XDR return value (`meta.v3.sorobanMeta.returnValue`).

---

## 8. Smart Contract Architecture (`circle_contract/src/lib.rs`)

`PundarCircleContract` stores two persistent structures per `circle_id`:
- **`CircleConfig` (Immutable after `create_circle`):**
  - `members: Vec<Address>`
  - `contribution_amount: i128`
  - `payout_order: Vec<Address>`
  - `token_address: Address`
  - `cycle_duration: u64`
- **`CircleState` (Updated per contribution/payout):**
  - `current_cycle: u32`
  - `contributions: Map<Address, bool>`
  - `next_payout_index: u32`
  - `pooled_amount: i128`
  - `cycle_deadline: u64`
  - `dissolved: bool`
  - `completed: bool`
  - `paid_rounds: Vec<u32>`

### Contract Entrypoints
- `init(env, admin)`: Initializes the contract instance once.
- `create_circle(env, members, contribution_amount, payout_order, token_address, cycle_duration) -> u64`: Validates `members.len() >= 2`, unique member addresses, `contribution_amount > 0`, `cycle_duration > 0`, and a 1-to-1 permutation between `members` and `payout_order`. Locks `CircleConfig` and initializes Round 1 `CircleState`.
- `contribute(env, circle_id, member, amount)`: Requires `member.require_auth()`, checks `!dissolved && !completed`, verifies `amount == cfg.contribution_amount`, verifies `cfg.members.contains(&member)`, rejects duplicate contribution in the active round, and transfers `amount` from `member` to the contract via `token::Client::new(&env, &cfg.token_address).transfer`.
- `request_payout(env, circle_id, caller, requested_recipient, requested_amount)`: Requires `caller.require_auth()`, verifies `cfg.members.contains(&caller)`, verifies `requested_recipient` equals `cfg.payout_order.get(state.next_payout_index)`, verifies `requested_amount == cfg.contribution_amount * (cfg.members.len() as i128)`, and executes the round payout.
- `check_and_payout(env, circle_id)`: Verifies 100% member contributions for the active round, derives the scheduled recipient and exact payout amount from locked state, prevents duplicate payout via `paid_rounds`, transfers the pooled escrow to the recipient, and advances to the next round (or marks `completed = true`).
- `check_and_dissolve(env, circle_id)`: If `env.ledger().timestamp() >= state.cycle_deadline` and the round is incomplete, refunds all members who contributed during that round and marks `dissolved = true`.
- `get_circle_state(env, circle_id) -> CircleState`: Read-only query returning the current on-chain state.

---

## 9. Project-Issued Testnet Asset Configuration

- **Asset Code:** `PUNDAR`
- **Issuer Public Key (Testnet):** `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57`
- **Stellar Asset Contract (SAC) Address:** `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD`
- **Purpose:** Used as the Soroban `token_address` for PUNDAR Circle contributions, escrow accounting, and payouts. It carries no real-world monetary value. Native Testnet XLM (`CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC`) is used for network transaction fees, minimum account reserves, and fallback Testnet transfers when a wallet has not yet added a custom asset trustline.

---

## 10. On-Chain vs. Off-Chain Data & Error Handling

| Data / Event | Storage Location | Verification Mechanism |
|---|---|---|
| Shared-expense payment settlement | On-Chain (Stellar Testnet) | Horizon / Stellar Expert transaction hash |
| Locked Circle config & round state | On-Chain (Soroban Persistent Storage) | `get_circle_state` simulation & contract deployment tx |
| Circle contributions & payouts | On-Chain (Soroban SAC token transfer events) | Soroban invocation transaction hash on Stellar Expert |
| Pre-activation consent & terms revisions | Off-Chain (Firestore `user_circles`) | Enforced by `CircleRepository` before `create_circle` is enabled |
| Bill descriptions, names, UI filters | Off-Chain (Firestore / Local UI state) | Application display layer |
| PUNDAR Points (`pundarScore`) | Off-Chain (Firestore user profile) | Informational participation indicator only (non-monetary) |

### Error Handling
- **Preflight Simulation Failures:** If a Soroban call violates contract rules (duplicate payment, wrong amount, incomplete round, wrong recipient), `sorobanServer.simulateTransaction` returns an error immediately and the app surfaces the rejection without submitting a failing on-chain transaction.
- **Permission & Network Resilience:** `CircleRepository` and `NotificationRepository` synchronize participant state across each member's permitted `users/{phone}` document and merge state deterministically (`mergeCircleStates`) so multi-user updates succeed reliably.

---

## 11. Trust Model and Security Limitations

- **User-Authorized Non-Custodial Control:** Users authorize every blockchain operation with their 4-digit MPIN. PUNDAR operators cannot redirect a scheduled Circle payout or alter the locked contribution or payout amount after activation.
- **Limitations:**
  - All operations run on **Stellar Testnet** using assets with no real-world value.
  - User-controlled wallets do not eliminate smart-contract bugs; functional tests verify expected contract rules but are not a formal third-party security audit.
  - Losing wallet credentials or MPIN access is irreversible.
  - The smart contract cannot compel an off-chain member to pay; if a member defaults, payout is blocked until all contributions arrive or `check_and_dissolve` refunds contributors after the cycle deadline.
