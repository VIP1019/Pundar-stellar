# PUNDAR Initial Development Setup Guide

This guide describes the environment setup needed before PUNDAR Pay and PUNDAR Circle implementation work begins.

## 1. Project Overview

PUNDAR includes PUNDAR Pay for shared-expense settlement and PUNDAR Circle for Soroban-managed rotating community savings. The Android application uses Kotlin, Jetpack Compose, Firebase Firestore, Stellar Testnet, and Soroban.

## 2. Development Environment

Install:

- Git
- JDK 17 or newer
- Android Studio Ladybug or Meerkat
- Android SDK 35 and 36
- Android SDK Platform Tools
- Android emulator or physical Android 8.0 or newer device
- Rust and Cargo
- Rust target `wasm32v1-none`
- Stellar CLI 27.1.0 or a compatible Testnet release

Project versions:

- Android compile SDK 36
- Android target SDK 35
- Android minimum SDK 26
- Android Gradle Plugin 8.12.0
- Gradle 8.13
- Kotlin 2.2.21
- Soneso Stellar SDK 1.16.0
- Lightsail Stellar SDK 4.0.0
- Soroban SDK 22.0.11
- Firebase BOM 33.8.0

Install Rust and Stellar CLI:

```powershell
rustup default stable
rustup target add wasm32v1-none
cargo install --locked stellar-cli
```

Verify:

```powershell
java -version
rustc --version
cargo --version
rustup target list --installed
stellar --version
adb version
```

## 3. Repository Setup

```powershell
git clone https://github.com/VIP1019/Pundar-stellar.git
cd Pundar-stellar
```

Open the repository root in Android Studio and allow Gradle to sync.

## 4. Dependencies and Configuration

Create `local.properties` in the repository root:

```properties
sdk.dir=C\:\\Users\\<username>\\AppData\\Local\\Android\\Sdk
```

Place Firebase configuration at `app/google-services.json`. This file is git-ignored. The project owner must provide a development Firebase configuration or enable Firestore in a separate Firebase project.

The Gradle build properties include:

- `stellar.pepper`: application pepper used in local key derivation
- `pundar.faucet.url`: optional development faucet URL

Do not commit private keys, secret seeds, Firebase service-account keys, or production credentials.

## 5. Stellar Testnet Setup

Use:

- Network passphrase: `Test SDF Network ; September 2015`
- Horizon: `https://horizon-testnet.stellar.org`
- Soroban RPC: `https://soroban-testnet.stellar.org:443`
- Friendbot: `https://friendbot.stellar.org`

Configure the Stellar CLI:

```powershell
stellar network add testnet `
  --rpc-url https://soroban-testnet.stellar.org:443 `
  --network-passphrase "Test SDF Network ; September 2015"
stellar keys generate developer --network testnet --fund
stellar keys address developer
```

## 6. Wallet Integration Setup

PUNDAR uses an in-app non-custodial Stellar wallet. Registration generates a keypair, Friendbot funds the Testnet account, and the secret seed is encrypted locally. Enter the 4-digit MPIN before signing PUNDAR Pay or PUNDAR Circle transactions.

Do not place the secret seed or MPIN in source files or Firebase.

## 7. PUNDAR Asset Setup

Initial PUNDAR Testnet values:

- Asset code: `PUNDAR`
- Issuer: `GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57`
- PUNDAR SAC: `CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD`

The receiving account needs a PUNDAR trustline before holding PUNDAR.

## 8. Soroban Contract Setup

The contract source is in `circle_contract/src/lib.rs`.

```powershell
stellar contract build --manifest-path circle_contract/Cargo.toml
```

Initial contract ID:

```text
CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS
```

## 9. Build Instructions

Windows:

```powershell
.\gradlew.bat compileDebugKotlin --console=plain
.\gradlew.bat assembleDebug --console=plain
```

Contract:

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

The app can also run directly from Android Studio.

## 11. Integration Verification

At initial setup, verify that:

- Gradle builds the Android application.
- A device or emulator starts PUNDAR.
- Horizon recognizes a funded Testnet account.
- The PUNDAR Circle contract ID can be loaded through Soroban RPC.
- Contract unit tests pass.

## 12. Troubleshooting and Limitations

- SDK location not found: set `sdk.dir` in `local.properties`.
- Wrong JDK path: update or remove `org.gradle.java.home`.
- Gradle file locks: run `.\gradlew.bat --stop`.
- Missing WASM target: run `rustup target add wasm32v1-none`.
- Firebase errors: confirm `app/google-services.json` exists.
- Horizon 404: the account may not have been funded.
- Soroban failure: verify the passphrase, RPC endpoint, funded identity, and contract ID.
- PUNDAR and Testnet XLM have no real-world monetary value.
