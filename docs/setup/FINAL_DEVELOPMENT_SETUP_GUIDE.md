# PUNDAR Final Development Setup Guide

This guide enables a developer outside the PUNDAR team to clone, configure, build, run, and verify the PUNDAR Android MVP and PundarCircleContract Soroban smart contract on Stellar Testnet.

PUNDAR is a Testnet-only MVP. Its XLM, PUNDAR asset, and Soroban transactions have no real-world monetary value.

## 1. Project Overview

The repository contains two integrated application modules:

- PUNDAR Pay: creates shared-expense bills and performs user-authorized native XLM payment settlements on Stellar Testnet.
- PUNDAR Circle: manages voluntary rotating community savings through a Soroban contract on Stellar Testnet.

The Android application is implemented with Kotlin and Jetpack Compose. Firebase Firestore is used for off-chain app metadata and member synchronization; critical Circle rules are enforced by the Soroban contract.

PUNDAR uses a non-custodial in-app wallet model. The app generates a Stellar keypair, encrypts the secret seed locally, and requires the user's 4-digit MPIN before signing Pay or Circle transactions.

## 2. Development Environment

### Required software

| Software | Requirement |
|---|---|
| Git | Recent supported release |
| JDK | Java 17 or newer; Java 17 is the Kotlin target |
| Android Studio | Android Studio Ladybug, Meerkat, or a newer release |
| Android SDK | API 26 minimum; compile API 36; target API 35 |
| Android SDK Platform Tools | Required for `adb` |
| Android emulator or USB-debuggable Android device | Android 8.0 (API 26) or newer |
| Rust and Cargo | Rust stable/Cargo; repository contract uses Edition 2021 |
| Rust WASM target | `wasm32v1-none` |
| Stellar CLI | 27.1.0 or compatible Testnet-supported release |

Verified project versions:

- Android Gradle Plugin: 8.12.0
- Gradle Wrapper: 8.13
- Kotlin: 2.2.21
- Soneso Stellar SDK: 1.16.0
- Lightsail Stellar SDK: 4.0.0
- Soroban SDK: 22.0.11
- Firebase BOM: 33.8.0

### Install the tools

1. Install JDK 17 and Android Studio.
2. In Android Studio, open SDK Manager and install:
   - Android 15 (API 35)
   - Android 16 (API 36)
   - Android SDK Platform-Tools
   - Android SDK Build-Tools
   - Android Emulator
3. Install Rust:

```powershell
rustup default stable
rustup target add wasm32v1-none
rustc --version
cargo --version
rustup target list --installed
```

4. Install Stellar CLI:

```powershell
cargo install --locked stellar-cli
stellar --version
```

## 3. Repository Setup

Clone and open the repository:

```powershell
git clone https://github.com/VIP1019/Pundar-stellar.git
cd Pundar-stellar
```

Open the repository root in Android Studio. Android Studio may offer to install missing SDK components or sync Gradle automatically.

macOS or Linux users can replace `gradlew.bat` with `./gradlew`.

## 4. Dependencies and Configuration

Gradle downloads Android and Stellar dependencies during the first build. The main dependency sources are:

- `gradle/libs.versions.toml`
- `app/build.gradle.kts`
- `circle_contract/Cargo.toml`

### Android SDK

Create or update `local.properties` in the repository root. This file is git-ignored.

Windows example:

```properties
sdk.dir=C\:\\Users\\<username>\\AppData\\Local\\Android\\Sdk
```

macOS example:

```properties
sdk.dir=/Users/<username>/Library/Android/sdk
```

Linux example:

```properties
sdk.dir=/home/<username>/Android/Sdk
```

Alternatively, set `ANDROID_HOME` or open the project through Android Studio to let it generate this file.

### Java configuration

Install JDK 17 and set `JAVA_HOME`:

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-17"
java -version
```

The repository's `gradle.properties` contains an example JDK 23 path (`org.gradle.java.home`). If that path is not present on the developer machine, remove or update that line. Do not commit machine-specific SDK or JDK paths.

### Firebase configuration

Place a Firebase project `google-services.json` in:

```text
app/google-services.json
```

The file is ignored by Git. It is required for Firebase-backed profiles, bill metadata, Circle synchronization, and notifications. Obtain a development Firebase configuration from the project owner or create your own Firebase project and enable Firestore. The repository does not ship service-account private keys.

### Build properties

`gradle.properties` supports these build properties:

| Property | Purpose |
|---|---|
| `stellar.pepper` | Input added to local MPIN key derivation for encrypted Stellar secret seeds |
| `pundar.faucet.url` | Optional custom faucet URL |

Use a development-specific `stellar.pepper` value. Never commit production keys or replace the seed-storage mechanism with a plaintext secret.

## 5. Stellar Testnet Setup

PUNDAR uses Stellar Testnet:

| Setting | Value |
|---|---|
| Network passphrase | `Test SDF Network ; September 2015` |
| Horizon | `https://horizon-testnet.stellar.org` |
| Soroban RPC | `https://soroban-testnet.stellar.org:443` |
| Friendbot | `https://friendbot.stellar.org` |

The Android app uses the Horizon and Soroban endpoints configured in:

```text
app/src/main/java/com/example/pundarapp/data/stellar/StellarWalletManager.kt
```

Configure the Stellar CLI for Testnet:

```powershell
stellar network add testnet `
  --rpc-url https://soroban-testnet.stellar.org:443 `
  --network-passphrase "Test SDF Network ; September 2015"
stellar keys generate developer --network testnet --fund
stellar keys address developer
```

Verify Horizon:

```powershell
curl https://horizon-testnet.stellar.org
```

Verify the registered account by replacing `<PUBLIC_KEY>`:

```powershell
curl "https://horizon-testnet.stellar.org/accounts/<PUBLIC_KEY>"
```

Use only Testnet accounts and Testnet assets. Do not use Mainnet secret keys or Mainnet passphrases.

## 6. Wallet Integration Setup

PUNDAR does not require a browser or mobile external-wallet extension for its in-app flow. It creates and manages a Stellar keypair locally:

1. Register or log in in the Android app.
2. Set a 4-digit MPIN.
3. The app generates a Stellar Ed25519 keypair.
4. Friendbot funds the public key on Testnet.
5. The secret seed is encrypted locally with PBKDF2-HMAC-SHA256 and AES-256-GCM.
6. PUNDAR Pay and PUNDAR Circle decrypt the seed only when the user enters the MPIN, sign the transaction, and wipe the in-memory seed.

The user must keep the registered account, MPIN, and recovery credentials. The app's secret seed backup and recovery behavior should be verified before using an account for meaningful Testnet activity.

For PUNDAR Pay:

- Enter or scan a valid Stellar `G...` account address.
- The app validates the public key and memo.
- Review the amount.
- Enter the MPIN to authorize the Horizon payment.

For PUNDAR Circle:

- The app uses the same MPIN-authorized in-app keypair.
- Circle activation, contribution, payout, and dissolution operations invoke the Soroban contract.
- The contract requires authentication for member operations.

## 7. PUNDAR Asset Setup

The repository identifies the project-issued PUNDAR Testnet asset by:

| Item | Value |
|---|---|
| Asset code | `PUNDAR` |
| Issuer | `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57` |
| PUNDAR SAC contract | `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD` |

PUNDAR Circle users need a trustline to `PUNDAR:<ISSUER_PUBLIC_KEY>` before holding or receiving PUNDAR. PUNDAR is a Testnet asset and has no real-world monetary value.

The Android app can establish the trustline after MPIN authorization:

1. Open PUNDAR Circle.
2. Create or open a PUNDAR-denominated Circle.
3. The app checks the account for the PUNDAR trustline.
4. If missing, authorize the Change Trust operation with the MPIN.

To confirm the trustline directly:

```powershell
curl "https://horizon-testnet.stellar.org/accounts/<PUBLIC_KEY>"
```

Look for a balance whose `asset_code` is `PUNDAR` and `asset_issuer` is the issuer above.

To deploy a separate development asset and SAC, generate an issuer and deployer:

```powershell
stellar keys generate pundar-issuer --network testnet --fund
stellar keys generate pundar-deployer --network testnet --fund
stellar keys address pundar-issuer
stellar contract asset deploy `
  --asset "PUNDAR:<ISSUER_PUBLIC_KEY>" `
  --source pundar-deployer `
  --network testnet
```

After deploying a separate asset, update `CIRCLE_ASSET_CODE`, `CIRCLE_ASSET_ISSUER`, and `CIRCLE_ASSET_SAC_ID` in `StellarWalletManager.kt`. Distribution is controlled by the issuer-side test configuration and must not expose the issuer secret key in the Android application.

## 8. Soroban Contract Setup

The Circle smart contract source is in `circle_contract/src/lib.rs`. Contract entry points include:

- `init`
- `create_circle`
- `contribute`
- `request_payout`
- `check_and_payout`
- `check_and_dissolve`
- `get_circle_state`

The currently configured contract and asset IDs are:

| Item | ID |
|---|---|
| Active PundarCircleContract | `CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS` |
| PUNDAR SAC | `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD` |
| Native XLM SAC | `CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC` |

Verify the deployed contract and asset IDs in [StellarWalletManager.kt](app/src/main/java/com/example/pundarapp/data/stellar/StellarWalletManager.kt) before deployment.

To deploy a new contract:

```powershell
stellar keys generate pundar-deployer --network testnet --fund

stellar contract build --manifest-path circle_contract/Cargo.toml

stellar contract deploy `
  --wasm circle_contract\target\wasm32v1-none\release\circle_contract.wasm `
  --source pundar-deployer `
  --network testnet
```

The deploy command prints the deployed contract ID. Initialize it once:

```powershell
stellar contract invoke `
  --id <DEPLOYED_CONTRACT_ID> `
  --source pundar-deployer `
  --network testnet `
  -- init --admin pundar-deployer
```

Update `CIRCLE_CONTRACT_ID` in `StellarWalletManager.kt` to use a newly deployed contract. Existing Circle records may belong to the previously deployed contract and should not be assumed compatible.

## 9. Build Instructions

### Build and test the Android application

Windows:

```powershell
.\gradlew.bat --stop
.\gradlew.bat compileDebugKotlin --console=plain
.\gradlew.bat testDebugUnitTest --console=plain
.\gradlew.bat assembleDebug --console=plain
```

macOS/Linux:

```bash
./gradlew --stop
./gradlew compileDebugKotlin --console=plain
./gradlew testDebugUnitTest --console=plain
./gradlew assembleDebug --console=plain
```

Expected APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Build and test the Soroban contract

```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
stellar contract build --manifest-path circle_contract/Cargo.toml
```

Expected contract WASM:

```text
circle_contract\target\wasm32v1-none\release\circle_contract.wasm
```

On macOS/Linux, use forward slashes in the path.

## 10. Run Instructions

Start an emulator or connect a physical Android device:

```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.example.pundarapp/.MainActivity
```

You can alternatively run the app by selecting the `app` module and pressing Run in Android Studio.

After registration:

1. Complete account registration.
2. Confirm Friendbot-funded Testnet XLM.
3. Open PUNDAR Pay and create or settle a shared expense.
4. Open PUNDAR Circle and establish the PUNDAR trustline if needed.
5. Create a Circle, accept invitations, activate it after all participants consent, and test a single round.

For a live Android Pay smoke test on a connected emulator or device:

```powershell
.\gradlew.bat connectedDebugAndroidTest --tests com.example.pundarapp.StellarPaySmokeTest --console=plain
```

This test creates two accounts, funds them, sends 1 XLM, and verifies the destination balance.

## 11. Integration Verification

### Verify Horizon connectivity

- Horizon endpoint: `https://horizon-testnet.stellar.org`
- Confirm the registration public key exists in Horizon.
- Confirm the account has Testnet XLM.
- Confirm PUNDAR Trustline:
  - asset code: `PUNDAR`
  - issuer: `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57`

### Verify PUNDAR Pay

1. Create two accounts or fund an existing Testnet destination.
2. Create a shared expense in PUNDAR Pay.
3. Authorize the payment with the sender MPIN.
4. Confirm success in the app receipt.
5. Open the returned transaction hash in Stellar Expert using the Testnet network setting.
6. Confirm the payment destination, amount, memo, and successful status on Horizon/Stellar Expert.

### Verify Pundar Circle contract

Confirm contract invocation capability:

```powershell
stellar contract invoke `
  --id CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS `
  --source developer `
  --network testnet `
  -- get_circle_state --circle_id 1
```

Verification expectations:

- A newly activated Circle receives a contract Circle ID.
- `create_circle` locks members, fixed contribution amount, Payout order, token SAC, and cycle duration.
- `contribute` requires member authorization and exact fixed amount.
- Partial, overpaid, duplicate, and non-member contributions are rejected.
- `request_payout` requires a member caller and the exact scheduled recipient and amount.
- `check_and_payout` rejects incomplete rounds and advances only after a valid payout.

Run the Rust contract suite and Android lifecycle suite:

```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
.\gradlew.bat testDebugUnitTest --tests *CircleLifecycleTest --console=plain
```

The contract suite validates fixed contributions, duplicate prevention, payout rotation, wrong recipient/amount rejection, incomplete round rejection, and dissolution behavior.

## 12. Troubleshooting and Limitations

### Common setup issues

- SDK location not found: create `local.properties` with a valid `sdk.dir`, or set `ANDROID_HOME`.
- Wrong JDK path: update/remove `org.gradle.java.home` in `gradle.properties` and set `JAVA_HOME`.
- Gradle file locks on Windows: stop stale daemons with `.\gradlew.bat --stop`.
- Missing Rust WASM target: run `rustup target add wasm32v1-none`.
- Stellar CLI network configuration missing: re-run the `stellar network add testnet` command.
- Firebase/Google Services errors: verify `app/google-services.json` exists and belongs to an enabled Firebase project.
- HTTP 404 from Horizon: the Stellar account may not exist or may not have been funded yet.
- Friendbot failure: retry, verify Horizon connectivity, and confirm the public key is a valid `G...` address.
- PUNDAR balance unavailable: establish the PUNDAR trustline and obtain Testnet PUNDAR from the configured issuer/distribution process.
- Soroban invocation fails: confirm the CLI identity is funded, the contract ID is initialized, and the active contract uses the same network passphrase.
- Payout blocked: all required members must submit the exact fixed contribution for the active round.

### Known limitations

- PUNDAR operates on Stellar Testnet only; no Mainnet deployment is included.
- Pundar XLM and PUNDAR assets have no real-world monetary value.
- The in-app wallet is not custodial, but losing the device, MPIN, or recovery credentials can prevent wallet recovery.
- Firebase metadata is off-chain; Soroban contract state is the source of truth for locked contract configuration and on-chain escrow.
- Pre-activation Circle consent and proposal history depend on Firestore synchronization.
- Testnet Friendbot, Horizon, and Soroban RPC availability can affect funding and transaction confirmation.
- A contract cannot force an off-chain member to contribute. An incomplete round cannot payout until every member contributes or is dissolved according to contract rules.
- The repository's contract and asset IDs are deployment-specific. A clean deployment requires rebuilding, redeploying, initializing, updating app constants, and retesting.
- The project has functional tests but no independent third-party security audit claim.
