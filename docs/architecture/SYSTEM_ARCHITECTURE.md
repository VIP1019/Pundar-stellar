# PUNDAR Final System Architecture

**Document status:** MVP architecture baseline - not yet final system-wide architecture
**Architecture date:** 2026-12-05
**System scope:** Android client, Firebase/Firestore metadata, Stellar Testnet, and the Pundar Circle Soroban contract
**Network:** Stellar Testnet only; no real-world monetary value

## 1. Executive Summary

PUNDAR (Progressive Unified Network for Digital Asset Resilience) is a mobile-first Android fintech MVP with two integrated financial workflows:

1. **PUNDAR Pay** calculates and records shared expenses, then submits separately authorized Stellar Testnet payments.
2. **PUNDAR Circle** manages proposal consent, fixed member terms, on-chain contributions, deterministic payouts, and deadline refunds through the `PundarCircleContract` Soroban smart contract.

The application follows a hybrid architecture:

- **Off-chain:** user profiles, bill metadata, Circle proposals and consent, notifications, UI state, and PUNDAR Points.
- **On-chain:** PUNDAR Pay settlements, locked Circle configuration and round state, Circle escrow contributions, payouts, and refunds.
- **Local:** Compose UI state and the encrypted Stellar secret seed held by the Android wallet implementation.

PUNDAR is non-custodial: each member provides an MPIN to authorize signing locally. The app does not hold one shared escrow key.

## 1A. Coverage Assessment

This document is **not yet a complete "entire system" architecture**. It covers the core PUNDAR Pay, PUNDAR Circle, wallet, Firestore, Stellar, and Soroban flows, but several implemented or prototype modules need dedicated architectural sections:

**Explicitly excluded from this architecture scope:** PUNDAR Grow/portfolio/RWA features and Buy Load. These modules remain implemented in the source tree but are outside the Pay/Circle MVP architecture requested here.

| Area | Current status | Architecture follow-up required |
|---|---|---|
| Authentication and registration | Implemented over phone-number documents and SharedPreferences | Document session lifecycle, MPIN verification, Firebase Auth migration, and key recovery |
| Navigation and app shell | Jetpack Compose navigation and bottom navigation are implemented | Add the route inventory and screen-to-feature matrix |
| Home, requests, notifications, score, activity | Implemented through multiple repositories and in-memory state | Document synchronization and source-of-truth boundaries |
| QR scan/send/receive | Implemented with PUNDAR/Stellar payload parsing and Firestore anti-replay records | Add QR state machine and replay/expiry trust boundaries |
| Cash-in and bridge flows | UI includes simulated methods plus Testnet Stellar payment execution | Distinguish UI simulation from real settlement; document payment limits and provider integration |
| Link card, receive/send, XLM converter | Present as application features/routes | Document maturity, external dependencies, and which actions are real, simulated, or placeholder |
| Location and currency | GPS/country detection plus CoinGecko XLM-fiat rates | Document permissions, cache/fallback behavior, and trust assumptions |
| Settings and MPIN change | Implemented presentation and repository flows | Document credential changes, session invalidation, and encrypted-seed migration |
| Supabase bootstrap schema | Present in the repository but not runtime-integrated | Separate it as legacy/non-runtime or define a future migration architecture |

Accordingly, this document should be extended with a route inventory, module maturity matrix, complete sequence diagrams, external integration inventory, and operational/deployment/security runbooks before it is labeled **Final Enterprise/System-Wide Architecture**.

## 2. Architectural Goals and Constraints

| Goal | Architectural approach |
|---|---|
| Verifiable settlement | Stellar transaction hashes are persisted and can be opened in Stellar Expert Testnet |
| Member-controlled signing | Each wallet decrypts its own secret seed briefly in memory after MPIN verification |
| Deterministic Circle rules | Members, fixed contribution, payout order, token, and cycle duration are locked at Circle creation |
| Coordinated off-chain workflows | Firestore repositories hold proposals and synchronization metadata |
| No custody by PUNDAR | The app submits user-signed Testnet transactions to public Stellar services |
| Testnet isolation | Horizon, Soroban RPC, Friendbot, and Testnet assets are the only active blockchain targets |
| Resilient UI | Compose state and repositories support local rendering even when remote synchronization is unavailable |

## 3. System Context

```mermaid
flowchart LR
    Users["PUNDAR users\nOrganizers, members, payees"]

    subgraph Pundar["PUNDAR MVP"]
        App["Android application\nJetpack Compose"]
    end

    Firestore["Firebase Firestore\nProfiles and app metadata"]
    Horizon["Horizon Testnet API"]
    Soroban["Soroban Testnet RPC"]
    Friendbot["Stellar Friendbot"]
    Expert["Stellar Expert Testnet"]

    Users -->|"Register, review, authorize, scan"| App
    App <-->|"Users, bills, Circles, notifications"| Firestore
    App <-->|"Accounts, balances, payments"| Horizon
    App <-->|"Preflight, submit, poll, invoke"| Soroban
    App -->|"Fund new Testnet accounts"| Friendbot
    Users -->|"Verify transaction evidence"| Expert
    Horizon --> Expert
    Soroban --> Expert
```

## 4. Container Architecture

| Container | Responsibility | Primary implementation |
|---|---|---|
| Android presentation | Navigation, forms, receipts, QR capture, status rendering | Jetpack Compose; `ui/screens`, `ui/components`, `PundarNavigation.kt` |
| Application state | Shared in-memory state and cross-screen coordination | `ui/data/AppState.kt` |
| Remote repositories | Firestore CRUD, synchronization, notifications, consent state | `data/remote/*.kt` |
| Stellar wallet | Key generation, encrypted seed storage, signing, Horizon calls, Soroban invocations | `data/stellar/StellarWalletManager.kt` |
| PUNDAR Pay SDK adapter | Payment construction, balance checks, stroop conversion | `data/stellar/PayStellarClient.kt` |
| QR subsystem | PUNDAR/Stellar payload parsing and QR generation | `data/qr/*.kt` |
| Navigation and app shell | Splash, auth, bottom navigation, feature routes, and permission handling | `PundarNavigation.kt`, `MainActivity.kt` |
| Currency and location | Country detection, CoinGecko XLM-fiat rates, local cache/fallback | `LocationCurrencyManager.kt`, `CurrencyRepository.kt`, `CurrencyApi.kt` |
| Home/payment utilities | Home, score, settings, notifications, send/receive, cash-in, card-linking, and XLM conversion | `ui/screens/home/*.kt` |
| Firebase metadata store | Profiles, bills, Circles, transactions, notifications | Cloud Firestore |
| Stellar services | Account and ledger operations | Horizon Testnet, Soroban RPC, Friendbot |
| Circle contract | Circle config/state and SAC token escrow enforcement | Rust/Soroban `PundarCircleContract` |

## 5. Final Component Diagram

```mermaid
flowchart TB
    subgraph Device["Android device"]
        subgraph Presentation["Presentation layer"]
            Auth["Login / Register"]
            PayUI["Pay / Bill / QR screens"]
            CircleUI["Circle / Proposal / Invite / Detail screens"]
            HomeUI["Home / Activity / Send / Receive / Scan screens"]
            UtilityUI["Cash-in / card / converter / bridge screens"]
        end

        subgraph AppCore["Application core"]
            Nav["PundarNavigation"]
            State["AppState"]
            QR["QR payload and generation"]
        end

        subgraph Repositories["Data repositories"]
            AuthRepo["AuthRepository"]
            PayRepo["PayRepository"]
            CircleRepo["CircleRepository"]
            TxRepo["TransactionRepository"]
            NotifyRepo["NotificationRepository"]
            OtherRepos["Home / QR / Bill QR repositories"]
            CurrencyRepo["CurrencyRepository and LocationCurrencyManager"]
        end

        subgraph Blockchain["Stellar integration"]
            Wallet["StellarWalletManager"]
            PayClient["PayStellarClient"]
            Crypto["AES-256-GCM secret seed encryption"]
        end
    end

    subgraph Firestore["Firebase Firestore"]
        Users["users/{phone}"]
        Bills["group_bills"]
        Circles["circles and circle_join_requests"]
        TxMeta["transactions / bill_qrs / qr_tokens"]
        Notifications["users/{phone}/notifications"]
    end

    subgraph Stellar["Stellar Testnet"]
        Horizon["Horizon"]
        RPC["Soroban RPC"]
        Faucet["Friendbot"]
    end

    subgraph Contract["Soroban contract"]
        CircleContract["PundarCircleContract"]
        Persistent["Persistent storage\nCircleConfig\nCircleState"]
    end

    subgraph Assets["Testnet assets"]
        Native["Native XLM SAC"]
        PundarAsset["PUNDAR asset and SAC"]
    end

    Auth --> AuthRepo
    PayUI --> State
    CircleUI --> State
    HomeUI --> State
    UtilityUI --> State
    PayUI --> QR
    Nav --> Presentation
    State --> Repositories
    Repositories --> Blockchain

    AuthRepo --> Users
    PayRepo --> Bills
    PayRepo --> TxMeta
    CircleRepo --> Circles
    NotifyRepo --> Notifications
    TxRepo --> TxMeta
    OtherRepos --> Firestore
    State --> CurrencyRepo

    Wallet --> Crypto
    Wallet --> Horizon
    Wallet --> RPC
    Wallet --> Faucet
    PayClient --> Horizon

    RPC --> CircleContract
    CircleContract --> Persistent
    CircleContract -->|"token transfer escrow/payout/refund"| Native
    CircleContract -. "contract support; configured asset option" .-> PundarAsset
```

The standalone source for this diagram is [`SYSTEM_ARCHITECTURE.mmd`](./SYSTEM_ARCHITECTURE.mmd). In Markdown, GitHub and Mermaid-compatible viewers render the source above directly.

## 6. PUNDAR Pay Flow

1. The organizer creates a group bill and selects registered PUNDAR participants.
2. `NewGroupBillScreen` and `PayRepository` divide the bill and persist the bill/member metadata.
3. Participants review pending requests and authorize their own settlement.
4. `StellarWalletManager` decrypts the participant's secret seed using the MPIN, builds and signs a Stellar payment, and submits it through Horizon.
5. Horizon returns a transaction hash and ledger information.
6. `PayRepository`, `AppState`, and `TransactionRepository` record the member settlement and append UI/transaction evidence.
7. The bill becomes `SETTLED` when all tracked participants are paid.

Payment and bill amounts in the app are display/domain values. On-chain submission uses Stellar stroops (1 XLM = 10,000,000 stroops) and a validated Stellar public key.

## 7. PUNDAR Circle Lifecycle

### 7.1 Proposal and consent

1. The organizer defines the name, fixed contribution, schedule, and fixed payout order.
2. `CircleRepository` stores the proposal with `AWAITING_ACCEPTANCE`.
3. The twelve contract clauses and complete roster are presented for explicit member review.
4. Acceptance is recorded for a specific terms version. Stale or mismatched acceptance is rejected.
5. A decline changes the lifecycle to `DECLINED_REVISION_NEEDED`. The organizer may replace/remove the declined member or revise terms.
6. Any roster or terms revision increments the terms version and resets non-organizer consent to pending.

Activation is permitted only when all final members accept the exact current terms version.

### 7.2 Activation

The organizer calls `activateCircleOnTestnet` with the approved member list and payout order.

The Android wallet:

1. Validates every Stellar address.
2. Funds missing Testnet member accounts through Friendbot.
3. Converts the contribution to stroops.
4. Builds a `create_circle` Soroban invocation.
5. Simulates the transaction, adds transaction data and resource fee, signs, submits, and polls until success.
6. Persists the returned Soroban Circle ID and activation transaction hash off-chain.

Current activation behavior uses the native Testnet XLM SAC as `token_address`. It does not silently replace a failed Soroban call with a plain XLM payment.

### 7.3 Contributions

Each member:

1. Reviews the fixed on-chain contribution.
2. Supplies the MPIN.
3. Locally decrypts the secret seed.
4. Calls Soroban `contribute(circle_id, member, amount)`.

The contract requires the sender to authorize, a member address, the exact fixed amount, an active round, and no duplicate contribution. It transfers the SAC token from the member to the contract and updates persistent round state.

### 7.4 Payout

An enrolled member may call `request_payout`, providing the currently scheduled recipient and derived amount. The contract independently verifies:

- caller membership and authorization;
- active, non-dissolved state;
- recipient equals `payout_order[next_payout_index]`;
- amount equals fixed contribution multiplied by member count;
- every member contributed;
- pooled escrow equals the deterministic payout; and
- the active round has not already been paid.

`check_and_payout` derives the recipient and amount from locked state and performs the same payout guard and escrow transfer. After success, the contract marks the round paid, advances the round, resets contribution flags, and completes after the final payout.

### 7.5 Dissolution

After the cycle deadline, `check_and_dissolve` may be invoked. The contract refunds each member who contributed that round, sets `dissolved`, and clears pooled amount. The Android wallet authorizes the invocation locally but does not control whether the contract releases funds.

## 8. On-Chain and Off-Chain Data Boundaries

| Data | Location | Authority |
|---|---|---|
| User identity, MPIN field, Stellar public key, encrypted seed | Firestore user document | Firestore repository and app rules |
| Bill description, participant shares, bill status | Firestore `group_bills` | Pay repository |
| Settlement transaction hash | Firestore bill/member and transaction records | Horizon transaction |
| Pre-activation terms, consent, revisions | Firestore Circle metadata | Circle repository |
| Notifications | Firestore subcollection | Notification repository |
| PUNDAR Points | Firestore user profile | Off-chain participation indicator |
| Member list, fixed amount, payout order, token, cycle duration | Soroban persistent `CircleConfig` | Immutable after creation |
| Round, contribution flags, escrow, deadline, payout history | Soroban persistent `CircleState` | Soroban contract |
| Native/XLM and asset balances | Stellar ledger | Stellar/SAC |
| Local MPIN entry and secret seed | Android process memory | User action and wallet encryption |

The Supabase SQL file in the repository is legacy/bootstrap material and is not a runtime dependency of the Kotlin application. The active metadata backend is Firebase Firestore.

## 9. Stellar and Soroban Integration

### 9.1 External endpoints

| Endpoint | Use |
|---|---|
| `https://horizon-testnet.stellar.org` | Account lookup, balances, and Horizon payment submission |
| `https://soroban-testnet.stellar.org:443` | Soroban preflight, transaction submission, polling, and state reads |
| `https://friendbot.stellar.org` | Testnet account funding |
| Stellar Expert Testnet | User-facing verification of transaction hashes |

### 9.2 Soroban invocation sequence

1. Build XDR `SCVal` arguments.
2. Construct an `InvokeHostFunctionOperation`.
3. Preflight with `simulateTransaction`.
4. Attach transaction data and resource fee.
5. Sign with the MPIN-authorized in-memory keypair.
6. Submit with `sendTransaction`.
7. Poll `getTransaction` until success or terminal failure.
8. Read the return value or report a contract/XDR error.

### 9.3 Configured assets

| Asset | Identifier | Current role |
|---|---|---|
| Native Testnet XLM SAC | `CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC` | Default Circle `token_address` in `activateCircleOnTestnet` |
| PUNDAR asset issuer | `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57` | Project-issued Testnet asset identifier |
| PUNDAR asset SAC | `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD` | Contract-compatible asset option; not selected by the current activation path |

The PUNDAR SAC identifier in source is `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD`.

## 10. Wallet Security and Key Management

The secret seed lifecycle is:

1. `KeyPair.random()` creates an Ed25519 Stellar keypair.
2. A 16-byte random salt and 12-byte random GCM IV are generated.
3. PBKDF2-HMAC-SHA256 derives a 256-bit key from `(MPIN + STELLAR_PEPPER)` for 10,000 iterations.
4. AES-256-GCM encrypts the seed before persistence.
5. For signing, the app decrypts the seed into a `CharArray`, creates the keypair, signs locally, and clears the array in a `finally` block.

The MPIN is user-entered authorization for local signing. The current Firestore rules and repositories also require hardening before a production deployment. In particular:

- phone-number document IDs are not proof of end-user identity;
- MPIN is not the only or complete authentication boundary;
- Firestore authorization must not rely on unrestricted read/create paths;
- the compiled pepper must be a secure build/environment secret, not an assumption of trust;
- real authentication and server-side authorization are required for Mainnet or real-value use.

## 11. Error Handling and Recovery

| Failure | Handling |
|---|---|
| Invalid or missing Stellar public key | Reject locally before transaction construction |
| Insufficient XLM or account reserve | Block signing and show a balance/reserve error |
| Friendbot funding failure | Return failure and preserve the account/wallet state |
| Soroban preflight rejection | Surface the contract rule violation before submission |
| Duplicate contribution or payout | Contract simulation rejects the invocation |
| Transaction submission timeout/failure | Preserve transaction result state and allow a verified retry path |
| Firestore unavailable | Repository errors are mapped to user-facing messages; local state may remain usable |
| Stale Circle terms | Versioned consent rejects acceptance and activation |
| Incomplete contributions | Payout contract entrypoint rejects payout |
| Deadline not reached | Dissolution contract entrypoint rejects refund |

## 12. Deployment and Runtime Topology

```text
Android user device
  ├─ Compose UI
  ├─ AppState
  ├─ Remote repositories
  ├─ Wallet key encryption and signing
  └─ Network clients
       ├─ Firebase Firestore
       ├─ Horizon Testnet
       ├─ Soroban Testnet RPC
       └─ Friendbot Testnet
                    │
                    └─ Stellar Testnet ledger
                         ├─ PundarCircleContract
                         ├─ Native XLM SAC
                         └─ PUNDAR asset/SAC (available, not current default)
```

Build targets:

- Android compile SDK 36; minimum SDK 26; target SDK 35.
- Jetpack Compose, Kotlin 2.2.21, Android Gradle Plugin 8.12.0.
- Firestore SDK through Firebase BoM 33.8.0.
- Soneso Stellar SDK and Lightsail Stellar SDK.
- Soroban SDK 22.0.11 in the Rust contract.

## 13. Contract API

| Entrypoint | Authorization and effect |
|---|---|
| `init(env, admin)` | Initializes contract instance and Circle counter once |
| `create_circle(...) -> u64` | Validates and locks member and payout configuration; initializes round 1 |
| `contribute(circle_id, member, amount)` | Requires member auth and exact fixed amount; transfers SAC escrow |
| `request_payout(circle_id, caller, recipient, amount)` | Requires member auth and validates the deterministic recipient/amount |
| `check_and_payout(circle_id)` | Verifies full contribution and pooled state, then pays and advances |
| `check_and_dissolve(circle_id)` | Refunds contributors after deadline and marks Circle dissolved |
| `get_circle_state(circle_id) -> CircleState` | Read-only round state |

## 14. Quality and Verification

Existing automated coverage includes:

- Android unit tests for Circle lifecycle and member consent/revision;
- multi-wallet Pay and Circle state-transition tests;
- QR payload tests;
- stroop conversion tests;
- Soroban Rust tests for duplicate contributions, incomplete rounds, wrong recipient/amount, wrong callers, payout duplicates, and dissolution/refunds;
- snapshot data for contract behavior.

Validation commands:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
cargo test --manifest-path circle_contract\Cargo.toml
```

Contract tests are functional verification, not a formal security audit.

## 15. Known Limitations and Production Gaps

1. PUNDAR is Testnet-only and must not be presented as a real-money service.
2. The current `CircleActivationResult` uses native Testnet XLM SAC, while PUNDAR asset constants exist but are not used as the default Circle token.
3. Firestore currently has no Firebase Auth dependency in the application; authentication and authorization require strengthening.
4. The Firestore rules allow broad reads and shape-based writes in this MVP. Production needs authenticated, server-side, least-privilege authorization.
5. A lost MPIN or secret seed is not recoverable.
6. The contract can enforce a member's contribution behavior but cannot compel a non-paying user to fund a round.
7. UI and off-chain Circle state must remain synchronized with confirmed on-chain transaction results.
8. Secret seed encryption is local; device compromise remains a key-management risk.
9. Formal adversarial review and a third-party smart-contract audit are needed before real-value use.
10. The Supabase schema is legacy and could drift from Firestore's runtime model unless removed or clearly marked as non-runtime.
