# PUNDAR Development Setup Guide

This guide explains how to set up a clean development environment to build, run, and test the **PUNDAR** Android application and **PundarCircleContract** Soroban smart contract on **Stellar Testnet**.

---

## 1. Prerequisites & Verified Toolchain Versions

| Requirement | Verified Version in Repository | Purpose |
|---|---|---|
| **Operating System** | Windows 10/11, macOS, or Linux | Development host |
| **JDK** | JDK 17+ (JVM Target `17` in `app/build.gradle.kts`) | Android & Gradle compilation |
| **Android Studio** | Ladybug / Meerkat (or Android SDK CLI) | Android SDK `36` (`minSdk = 26`, `targetSdk = 35`) |
| **Gradle** | Gradle `8.13` (included via `./gradlew` / `gradlew.bat`) | Android build system (AGP `8.12.0`, Kotlin `2.2.21`) |
| **Rust & Cargo** | Cargo `1.97.1` (Rust Edition `2021`) | Soroban smart contract compilation & testing |
| **Rust WASM Target** | `wasm32v1-none` | Soroban WASM compilation target |
| **Stellar CLI** | `stellar 27.1.0` (`stellar-xdr 27.0.0`) | Building, deploying, and invoking Soroban contracts |

---

## 2. Step-by-Step Software Installation

### A. Install JDK 17+ and Android Studio
1. Install **Android Studio** and open the **SDK Manager**.
2. Under **SDK Platforms**, install **Android 15 (API 35)** and **Android 16 (API 36)**.
3. Under **SDK Tools**, install **Android SDK Build-Tools**, **Android Emulator**, and **Android SDK Platform-Tools**.

### B. Install Rust and the Soroban WASM Target
1. Install Rust via [rustup.rs](https://rustup.rs):
   ```powershell
   rustup default stable
   ```
2. Add the Soroban WebAssembly target required by `soroban-sdk 22.0.11` and `stellar-cli 27.1.0`:
   ```powershell
   rustup target add wasm32v1-none
   ```
3. Verify your Rust installation:
   ```powershell
   rustc --version
   cargo --version
   rustup target list --installed
   ```

### C. Install Stellar CLI
Install `stellar-cli` via Cargo or official binary release:
```powershell
cargo install --locked stellar-cli
stellar --version
```

---

## 3. Clone the Repository

```powershell
git clone https://github.com/VIP1019/Pundar-stellar.git
cd Pundar-stellar
```

---

## 4. Environment & Project Configuration

### A. `local.properties` (Android SDK Location)
Ensure `local.properties` in the project root points to your local Android SDK installation (this file is git-ignored):
```properties
# Windows example
sdk.dir=C\:\\Users\\<your-username>\\AppData\\Local\\Android\\Sdk

# macOS / Linux example
# sdk.dir=/Users/<your-username>/Library/Android/sdk
```

### B. `gradle.properties` (JDK & Key Derivation Pepper)
- Check `org.gradle.java.home` in `gradle.properties`. If your JDK is installed in a different path than `C:/Program Files/Java/jdk-23`, either update `org.gradle.java.home` to match your local JDK 17+ path or comment out that line so Gradle uses your `JAVA_HOME`.
- `stellar.pepper` in `gradle.properties` provides the build-time `BuildConfig.STELLAR_PEPPER` constant used alongside the user's 4-digit MPIN for local PBKDF2 key derivation. Never commit production secrets to version control.

### C. Firebase Configuration (`app/google-services.json`)
- The Android app uses Firebase Firestore for off-chain profile discovery, bill metadata, pre-activation Circle consent sync, and notifications.
- Place your Firebase project's `google-services.json` inside `app/google-services.json` (git-ignored to avoid committing project keys).

---

## 5. Stellar Testnet & Project-Issued Asset Configuration

All Stellar Testnet constants are centrally configured in `app/src/main/java/com/example/pundarapp/data/stellar/StellarWalletManager.kt`:

```kotlin
private const val HORIZON_URL = "https://horizon-testnet.stellar.org"
private const val SOROBAN_URL = "https://soroban-testnet.stellar.org:443"
private const val FRIEND_BOT_URL = "https://friendbot.stellar.org/?addr="

// Deployed PundarCircleContract on Stellar Testnet
const val CIRCLE_CONTRACT_ID = "CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS"

// Project-issued Stellar Testnet asset (no real-world monetary value)
const val CIRCLE_ASSET_CODE = "PUNDAR"
const val CIRCLE_ASSET_ISSUER = "GCAF5BKYUJGBPVMVOKKKLQMIHSGFGBB2D32L62N2LPRCZWSXJGIH3L57"
const val CIRCLE_ASSET_SAC_ID = "CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD"

// Native Testnet XLM SAC (used for network fees, reserves, and native Testnet fallback)
const val NATIVE_SAC_ID = "CDLZFC3SYJYDZT7K67VZ75HPJVIEUVNIXF47ZG2FB2RMQQVU2HHGCYSC"
```

### Optional: Deploying Your Own Testnet Contract & Asset Instance
If you want to deploy a fresh contract or project asset on Stellar Testnet using the Stellar CLI:
```powershell
# 1. Generate and fund a Testnet deployer identity via Friendbot
stellar keys generate <deployer-alias> --network testnet --fund

# 2. Build and deploy PundarCircleContract
stellar contract build --manifest-path circle_contract/Cargo.toml
stellar contract deploy `
  --wasm circle_contract/target/wasm32v1-none/release/circle_contract.wasm `
  --source <deployer-alias> `
  --network testnet

# 3. Initialize the deployed contract
stellar contract invoke `
  --id <DEPLOYED_CONTRACT_ID> `
  --source <deployer-alias> `
  --network testnet `
  -- init --admin <deployer-alias>

# 4. Deploy a project-issued Testnet Asset SAC
stellar contract asset deploy `
  --asset "PUNDAR:<ISSUER_PUBLIC_KEY>" `
  --source <deployer-alias> `
  --network testnet
```

---

## 6. Wallet & Emulator / Device Setup

1. Launch an Android Emulator (API 26–36) or connect a physical Android device with USB debugging enabled.
2. When you register a new account in PUNDAR:
   - You set a 4-digit MPIN.
   - `StellarWalletManager.generateKeyPair()` generates a non-custodial Ed25519 Stellar keypair.
   - `StellarWalletManager.fundTestnetAccount(publicKey)` automatically funds the new account on Stellar Testnet via Friendbot (`10,000` Testnet XLM for network fees, reserves, and Testnet settlements).
   - The secret seed is encrypted locally with your MPIN using `PBKDF2WithHmacSHA256` and `AES-256-GCM`.

---

## 7. Common Setup Issues & Fixes

1. **`SDK location not found. Define a valid SDK location with an ANDROID_HOME environment variable or by setting the sdk.dir path in local.properties`:**
   - Create or update `local.properties` in the root folder with your valid `sdk.dir` path.
2. **`org.gradle.java.home` points to a missing JDK path on your machine:**
   - Edit `gradle.properties` line 10 (`org.gradle.java.home=...`) to point to your installed JDK 17+ directory, or remove the line to use your system `JAVA_HOME`.
3. **Windows Gradle Transform Cache File Lock (`...\transforms\... -> ...`):**
   - Stop competing Gradle daemons before switching between CLI and Android Studio builds:
     ```powershell
     .\gradlew.bat --stop
     ```
4. **`error[E0463]: can't find crate for core` when running `stellar contract build`:**
   - Install the `wasm32v1-none` Rust target:
     ```powershell
     rustup target add wasm32v1-none
     ```
