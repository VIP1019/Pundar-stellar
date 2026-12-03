# PUNDAR Final Development Setup Guide

This guide documents the complete verified setup for building, running, and verifying the PUNDAR Android application and PundarCircleContract on Stellar Testnet.

PUNDAR is Testnet-only and is not a Mainnet financial service.

## 1. Project Overview

PUNDAR includes:

- PUNDAR Pay: shared-expense calculation and MPIN-authorized Stellar Testnet XLM payments.
- PUNDAR Circle: fixed-contribution rotating savings enforced by a Soroban smart contract.

The Android application uses Jetpack Compose and Firebase Firestore for off-chain data. Stellar Horizon provides Pay settlement and account queries, while Soroban RPC invokes the Circle contract.

## 2. Development Environment

Required software:

- Windows 10/11, macOS, or Linux
- JDK 17 or newer
- Android Studio Ladybug or newer
- Android SDK 26 through 36
- Android SDK Platform Tools
- Rust stable and Cargo
- Rust target `wasm32v1-none`
- Stellar CLI 27.1.0 or compatible

Verified versions:

- Android Gradle Plugin 8.12.0
- Gradle 8.13
- Kotlin 2.2.21
- Soneso Stellar SDK 1.16.0
- Lightsail Stellar SDK 4.0.0
- Soroban SDK 22.0.11
- Firebase BOM 33.8.0

## 3. Repository Setup

```powershell
git clone https://github.com/VIP1019/Pundar-stellar.git
cd Pundar-stellar
```

Open the repository root in Android Studio. macOS/Linux users replace `gradlew.bat` with `./gradlew`.

## 4. Dependencies and Configuration

Create `local.properties`:

```properties
sdk.dir=C\:\\Users\\<username>\\AppData\\Local\\Android\\Sdk
```

Place `google-services.json` at `app/google-services.json`. The file is git-ignored and required for Firebase-backed app data.

Configure JDK 17 and set `JAVA_HOME` if needed. Update or remove `org.gradle.java.home` when it references a JDK path unavailable on the development machine.

Relevant build properties:

- `stellar.pepper`: MPIN key-derivation pepper
- `pundar.faucet.url`: optional faucet URL

Dependencies are resolved from `gradle/libs.versions.toml`, `app/build.gradle.kts`, and `circle_contract/Cargo.toml`.

## 5. Stellar Testnet Setup

- Network passphrase: `Test SDF Network ; September 2015`
- Horizon: `https://horizon-testnet.stellar.org`
- Soroban RPC: `https://soroban-testnet.stellar.org:443`
- Friendbot: `https://friendbot.stellar.org`

Configure and fund a CLI identity:

```powershell
stellar network add testnet `
  --rpc-url https://soroban-testnet.stellar.org:443 `
  --network-passphrase "Test SDF Network ; September 2015"
stellar keys generate developer --network testnet --fund
stellar keys address developer
```

## 6. Wallet Integration Setup

PUNDAR generates its own Ed25519 Stellar keypair and funds it through Friendbot. The secret seed is encrypted locally using PBKDF2-HMAC-SHA256 and AES-256-GCM. PUNDAR Pay and PUNDAR Circle decrypt the keypair only after MPIN authorization, sign the transaction, and remove the in-memory seed.

## 7. PUNDAR Asset Setup

- Asset code: `PUNDAR`
- Issuer: `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57`
- PUNDAR SAC: `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD`
- Native XLM SAC: `CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC`

The account needs a PUNDAR trustline before holding PUNDAR. The app establishes it through an authorized Change Trust transaction.

Deploying a separate asset:

```powershell
stellar keys generate pundar-issuer --network testnet --fund
stellar keys generate pundar-deployer --network testnet --fund
stellar contract asset deploy `
  --asset "PUNDAR:<ISSUER_PUBLIC_KEY>" `
  --source pundar-deployer `
  --network testnet
```

Update the asset constants in `StellarWalletManager.kt` after a separate deployment.

## 8. Soroban Contract Setup

Active PundarCircleContract ID:

```text
CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS
```

Build, deploy, and initialize:

```powershell
stellar contract build --manifest-path circle_contract/Cargo.toml
stellar contract deploy `
  --wasm circle_contract\target\wasm32v1-none\release\circle_contract.wasm `
  --source developer `
  --network testnet
stellar contract invoke `
  --id <DEPLOYED_CONTRACT_ID> `
  --source developer `
  --network testnet `
  -- init --admin developer
```

For a separate deployment, update `CIRCLE_CONTRACT_ID` in `StellarWalletManager.kt`.

## 9. Build Instructions

Android:

```powershell
.\gradlew.bat --stop
.\gradlew.bat compileDebugKotlin --console=plain
.\gradlew.bat testDebugUnitTest --console=plain
.\gradlew.bat assembleDebug --console=plain
```

Smart contract:

```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
stellar contract build --manifest-path circle_contract/Cargo.toml
```

## 10. Run Instructions

```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.example.pundarapp/.MainActivity
```

Then register, confirm Testnet funding, open PUNDAR Pay for a payment, or open PUNDAR Circle for trustline and Circle operations.

## 11. Integration Verification

Verify Horizon by confirming that the registered public key exists and has Testnet XLM. Confirm PUNDAR trustline asset code `PUNDAR` and issuer `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57`.

Verify PUNDAR Pay by sending a Testnet payment and checking the transaction hash on Stellar Expert using the Testnet network.

Verify PUNDAR Circle:

```powershell
stellar contract invoke `
  --id CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS `
  --source developer `
  --network testnet `
  -- get_circle_state --circle_id 1
```

Run the contract and Android lifecycle tests:

```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
.\gradlew.bat testDebugUnitTest --tests *CircleLifecycleTest --console=plain
```

## 12. Troubleshooting and Limitations

- SDK location not found: create or update `local.properties`.
- Wrong JDK path: update `org.gradle.java.home` or set `JAVA_HOME`.
- Gradle file locks: stop daemons with `.\gradlew.bat --stop`.
- Missing WASM target: run `rustup target add wasm32v1-none`.
- Friendbot failure: verify the public key and Horizon connectivity.
- PUNDAR unavailable: establish the PUNDAR trustline and obtain issuer-distributed Testnet PUNDAR.
- Soroban failure: verify passphrase, RPC endpoint, funded CLI identity, initialized contract, and contract ID.
- Payout blocked: every member must submit the exact fixed contribution for the active round.
- PUNDAR, PUNDAR assets, and Testnet XLM have no real-world monetary value.
- Firebase metadata is off-chain; Soroban state is the on-chain source for locked Circle configuration and escrow.
- Testnet service availability can affect funding and transaction confirmation.
- Losing the device, MPIN, or recovery credentials may prevent wallet recovery.
