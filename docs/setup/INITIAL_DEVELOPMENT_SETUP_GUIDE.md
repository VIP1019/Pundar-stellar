# PUNDAR Initial Development Setup Guide

This document covers the initial setup required to prepare a development workstation for the PUNDAR Android application and PundarCircleContract smart contract.

PUNDAR is a Stellar Testnet MVP. Testnet XLM and PUNDAR assets have no real-world monetary value.

## 1. Project Overview

PUNDAR contains two application modules:

- PUNDAR Pay for shared-expense payments and native XLM settlements.
- PUNDAR Circle for contract-managed rotating community savings.

The Android app uses Kotlin, Jetpack Compose, Firebase Firestore, Stellar Testnet, and Soroban. Firebase stores off-chain application metadata, while the smart contract stores locked Circle configuration and on-chain escrow state.

## 2. Development Environment

Install the following:

| Software | Requirement |
|---|---|
| Git | Recent supported release |
| JDK | Java 17 or newer |
| Android Studio | Ladybug, Meerkat, or newer |
| Android SDK | Compile SDK 36, target SDK 35, minimum SDK 26 |
| Android SDK Platform Tools | Includes `adb` |
| Android emulator or USB device | API 26 or newer |
| Rust and Cargo | Stable Rust |
| Rust WASM target | `wasm32v1-none` |
| Stellar CLI | 27.1.0 or compatible Testnet release |

The repository uses Android Gradle Plugin 8.12.0, Gradle 8.13, Kotlin 2.2.21, Lightsail Stellar SDK 4.0.0, Soneso Stellar SDK 1.16.0, and Soroban SDK 22.0.11.

Install Rust and Stellar CLI:

```powershell
rustup default stable
rustup target add wasm32v1-none
cargo install --locked stellar-cli
```

Verify the installation:

```powershell
java -version
rustc --version
cargo --version
rustup target list --installed
stellar --version
adb version
```

In Android Studio, open SDK Manager and install Android 15 (API 35), Android 16 (API 36), Android SDK Platform-Tools, Android SDK Build-Tools, and Android Emulator.

## 3. Repository Setup

Clone the repository:

```powershell
git clone https://github.com/VIP1019/Pundar-stellar.git
cd Pundar-stellar
```

Open the repository root in Android Studio and allow Gradle to complete the initial sync.

## 4. Dependencies and Configuration

Create `local.properties` in the repository root:

```properties
sdk.dir=C\:\\Users\\<username>\\AppData\\Local\\Android\\Sdk
```

For macOS, use a path similar to:

```properties
sdk.dir=/Users/<username>/Library/Android/sdk
```

This file is git-ignored. Update or remove `org.gradle.java.home` in `gradle.properties` if it points to a JDK that is not installed on the development machine.

Place the Firebase configuration in:

```text
app/google-services.json
```

This file is required for the application's off-chain Firebase features and is intentionally excluded from Git.

The repository build properties include:

| Property | Purpose |
|---|---|
| `stellar.pepper` | Part of local MPIN-based Stellar secret encryption |
| `pundar.faucet.url` | Optional custom faucet URL |

Do not commit production secrets or secret seed values.

## 5. Stellar Testnet Setup

PUNDAR uses the following Testnet configuration:

| Setting | Value |
|---|---|
| Network passphrase | `Test SDF Network ; September 2015` |
| Horizon | `https://horizon-testnet.stellar.org` |
| Soroban RPC | `https://soroban-testnet.stellar.org:443` |
| Friendbot | `https://friendbot.stellar.org` |

Configure the Stellar CLI:

```powershell
stellar network add testnet `
  --rpc-url https://soroban-testnet.stellar.org:443 `
  --network-passphrase "Test SDF Network ; September 2015"

stellar keys generate developer --network testnet --fund
stellar keys address developer
```

Verify Horizon connectivity:

```powershell
curl https://horizon-testnet.stellar.org
```

Do not use Mainnet keys or passphrases during development.

## 6. Wallet Integration Setup

PUNDAR uses an in-app non-custodial wallet rather than an external wallet extension:

1. Register in the app.
2. Set a 4-digit MPIN.
3. Generate a Stellar keypair.
4. Fund the public key through Friendbot.
5. Encrypt the secret seed locally with the MPIN.
6. Enter the MPIN when authorizing PUNDAR Pay or Pundar Circle transactions.

Use only Testnet accounts. Losing the device, MPIN, or recovery credentials may prevent wallet recovery.

## 7. PUNDAR Asset Setup

The initial PUNDAR Testnet asset configuration is:

| Item | Value |
|---|---|
| Asset code | `PUNDAR` |
| Issuer | `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57` |
| Asset SAC | `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD` |

A receiving account needs a PUNDAR trustline before holding PUNDAR. PUNDAR Circle identifies the asset in `StellarWalletManager.kt` and requires MPIN authorization before changing trust.

## 8. Soroban Contract Setup

The contract source is under `circle_contract/src`. The contract can be built with:

```powershell
rustup target add wasm32v1-none
stellar contract build --manifest-path circle_contract/Cargo.toml
```

The initial build produces:

```text
circle_contract\target\wasm32v1-none\release\circle_contract.wasm
```

The active Testnet contract ID used by the app is:

```text
CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS
```

## 9. Initial Build Instructions

Windows:

```powershell
.\gradlew.bat --stop
.\gradlew.bat compileDebugKotlin --console=plain
.\gradlew.bat assembleDebug --console=plain
```

macOS/Linux:

```bash
./gradlew --stop
./gradlew compileDebugKotlin --console=plain
./gradlew assembleDebug --console=plain
```

The Android APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Build the contract:

```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
stellar contract build --manifest-path circle_contract/Cargo.toml
```

## 10. Initial Run Instructions

Connect an emulator or device, then run:

```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.example.pundarapp/.MainActivity
```

The app can also be run directly from Android Studio with the `app` module selected.

## 11. Initial Integration Verification

Before feature development, verify:

- Android Gradle compilation succeeds.
- The application starts on a Testnet-funded emulator or device.
- Horizon can load the registered public key.
- Friendbot can fund a newly generated Testnet account.
- PUNDAR Pay can validate a Stellar `G...` address.
- PUNDAR Circle can use the active contract ID and RPC endpoint.
- Contract unit tests pass.

## 12. Initial Troubleshooting

- SDK location not found: set `sdk.dir` in `local.properties`.
- Wrong JDK: remove or update `org.gradle.java.home`.
- Gradle file locks on Windows: run `.\gradlew.bat --stop`.
- Missing WASM target: run `rustup target add wasm32v1-none`.
- Friendbot failure: verify the account address and retry.
- Firebase configuration errors: confirm `app/google-services.json` exists.
- Horizon 404: the account may not yet be funded.
- Soroban invocation failure: verify the network passphrase, RPC endpoint, funded CLI identity, and contract ID.
