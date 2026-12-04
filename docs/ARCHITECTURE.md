# PUNDAR System Architecture (Initial)

## Purpose and scope

This document describes the architecture visible in the current repository. It is an
initial, implementation-oriented view rather than a target design. In particular,
the app currently combines UI, application state, persistence, and some transaction
orchestration in the Android client.

## System context

```mermaid
flowchart LR
    User[Mobile user] --> App[ PUNDAR Android app ]

    subgraph Android["Android application"]
        UI[Jetpack Compose screens]
        Nav[Compose Navigation]
        State[AppState shared state]
        Repos[Feature repositories]
        Wallet[Stellar wallet clients]
        QR[QR and camera helpers]
        Prefs[SharedPreferences]
        Location[Android location services]
    end

    App --> UI
    UI --> Nav
    UI <--> State
    State --> Repos
    Repos --> Firestore[(Firebase Firestore)]
    State --> Prefs
    Wallet --> Horizon[Stellar Horizon Testnet]
    Wallet --> Soroban[Soroban RPC Testnet]
    Wallet --> Friendbot[Stellar Friendbot]
    Repos --> Rates[CoinGecko rates API]
    QR --> UI
    Location --> State
```

The production-facing integrations shown here are called by the Android client.
There is no separate application server represented in the current implementation.
Stellar transactions are signed by the client and submitted to Stellar Testnet.

## Main runtime components

| Area | Responsibility | Current implementation |
| --- | --- | --- |
| App entry point | Initializes session and preferences, requests location permission, and installs the app UI | `MainActivity` |
| Navigation and presentation | Hosts authentication, home, Pay, Circle, Grow, QR, and settings screens | Jetpack Compose and Compose Navigation |
| Shared application state | Holds observable wallet, bill, circle, portfolio, notification, and activity state; coordinates refreshes and updates | `ui/data/AppState.kt`, a process-wide singleton |
| Feature data access | Reads and writes user, bill, circle, activity, notification, and QR-payment data | Objects under `data/remote` using Firebase Firestore |
| Wallet and chain access | Creates and signs Stellar operations, reads balances, funds test accounts, and makes Soroban calls | `PayStellarClient` and `StellarWalletManager` |
| QR and location helpers | Parses/generates payment payloads, scans barcodes, and detects location/currency | `data/qr`, `data/location`, CameraX, ML Kit, ZXing, and Play Services Location |
| Local preferences | Stores the login session and selected app preferences | Android `SharedPreferences` |

Screens are grouped by feature under `ui/screens` (`auth`, `home`, `pay`, `circle`,
and `grow`). Shared visual elements and theme definitions live under
`ui/components` and `ui/theme`. There is no dedicated ViewModel or dependency
injection layer in the current structure; screens and repositories use `AppState`
and repository singletons directly.

## Key data flows

### Startup and session restoration

1. `MainActivity` initializes `AuthRepository` and `AppState` preferences.
2. `PundarNavigation` starts at the splash route and checks the restored session.
3. `AppState` loads feature data from Firestore for a logged-in user.
4. The activity requests location access and refreshes the location-based currency
   information when the app returns to the foreground.

### Feature reads and writes

Compose screens observe shared state and call state/repository functions. Repositories
perform Firestore operations (typically through Kotlin coroutines) and return results
to the shared state and screens. `AppState` also persists selected settings and
wallet-related values locally in `SharedPreferences`.

The activity-history screen is one example of this pattern: it renders
`AppState.homeActivities`, applies module/direction/order filters in the UI, and opens
a receipt dialog for the selected activity. It does not own a separate repository
or database.

### Stellar payments

1. The user initiates a payment or QR flow from a Compose screen.
2. The app validates the payload/recipient and requests the transaction PIN where
   required.
3. A Stellar client signs and submits the operation to Stellar Testnet through
   Horizon (and Soroban RPC for supported Circle operations).
4. The app records related user, transaction, bill, or notification data in
   Firestore and updates observable app state.

The repository also contains a Rust Soroban Circle contract in `circle_contract`.
The Android code contains a Circle contract ID and Soroban integration; deployment
configuration and contract-version alignment should be verified when preparing an
environment.

## External systems and persistence

| System | Use in the current app |
| --- | --- |
| Firebase Firestore | User/session records, transactions, bills, circles, notifications, QR records, favorites, and activity data |
| Stellar Testnet | Wallet account balances and payment operations through Horizon; Circle contract operations through Soroban RPC |
| Stellar Friendbot | Testnet-only account funding during wallet setup and recovery |
| CoinGecko | XLM-to-fiat exchange-rate lookup |
| Android device | Session/preferences storage and location/camera capabilities |

The app's runtime repository code uses Firestore. `supabase_schema.sql` describes a
separate relational schema, but Supabase is not wired into the app's current Gradle
dependencies or runtime repository calls. Treat it as a schema artifact, not as the
active persistence layer.

## Important current-state boundaries

- The architecture is primarily a single Android client with direct backend and
  blockchain access; it does not currently show a trusted application backend for
  authorizing wallet mutations.
- Login/session handling is implemented in `AuthRepository` with phone-number
  Firestore documents and local session preferences. Firebase Authentication is
  not used by the current app source.
- `AppState` is a broad shared state and orchestration surface. It mixes UI-observable
  state, feature rules, remote synchronization, and local persistence.
- Several feature flows contain sample or locally updated state. Confirm each
  feature's remote persistence and chain behavior before treating it as production
  ready.
- The Firestore rules and schema artifacts must be kept consistent with the
  collections and fields the Android repositories actually use.

