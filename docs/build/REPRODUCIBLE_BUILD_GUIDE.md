# PUNDAR Reproducible Build Guide

This guide provides the exact, verified commands to build and test both the **PUNDAR Android application** and the **PundarCircleContract Soroban smart contract** from a clean checkout.

---

## 1. Android Application Build & Test

### Verified Environment
- **Gradle Wrapper:** `8.13`
- **Android Gradle Plugin:** `8.12.0`
- **Kotlin:** `2.2.21`
- **Java Compatibility:** `JavaVersion.VERSION_17`
- **Compile / Target / Min SDK:** `36` / `35` / `26`

### Commands (Windows PowerShell / CMD)
```powershell
# 1. Stop any stale Gradle daemons (prevents Windows file locks)
.\gradlew.bat --stop

# 2. Compile debug Kotlin sources
.\gradlew.bat compileDebugKotlin --console=plain

# 3. Run the PUNDAR Circle lifecycle & SOW compliance unit tests
.\gradlew.bat testDebugUnitTest --tests *CircleLifecycleTest --console=plain

# 4. Assemble the installable Debug APK
.\gradlew.bat assembleDebug --console=plain
```

### Commands (macOS / Linux)
```bash
./gradlew compileDebugKotlin --console=plain
./gradlew testDebugUnitTest --tests *CircleLifecycleTest --console=plain
./gradlew assembleDebug --console=plain
```

### Expected APK Output Location
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install & Launch on Connected Emulator or Device
```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.example.pundarapp/.MainActivity
```

---

## 2. Soroban Smart Contract Build & Test (`circle_contract/`)

### Verified Environment
- **Cargo:** `1.97.1`
- **Soroban SDK:** `soroban-sdk = "22.0.11"`
- **Stellar CLI:** `stellar 27.1.0` (`stellar-xdr 27.0.0`)
- **WASM Target:** `wasm32v1-none`
- **Stack Configuration (`circle_contract/.cargo/config.toml`):** `RUST_MIN_STACK = "8388608"`

### Run All Rust Smart Contract Unit Tests
```powershell
cargo test --offline --manifest-path circle_contract/Cargo.toml
```
Expected output:
```text
running 19 tests
test test::test_contribution_after_dissolve - should panic ... ok
test test::test_dissolve_and_refund ... ok
test test::test_full_multi_round_rotation_and_payout_derivation ... ok
test test::test_multiple_wallets_contribution_status_is_tracked_per_member ... ok
test test::test_reject_duplicate_contribution_same_round - should panic ... ok
test test::test_reject_duplicate_members_in_circle - should panic ... ok
test test::test_reject_duplicate_payout_after_completion - should panic ... ok
test test::test_reject_non_member_contribution - should panic ... ok
test test::test_reject_overpaid_contribution_amount - should panic ... ok
test test::test_reject_partial_contribution_amount - should panic ... ok
test test::test_reject_payout_order_with_non_member - should panic ... ok
test test::test_reject_payout_request_from_non_member - should panic ... ok
test test::test_reject_payout_to_wrong_recipient - should panic ... ok
test test::test_reject_payout_with_incomplete_contributions - should panic ... ok
test test::test_reject_payout_with_wrong_amount - should panic ... ok
test test::test_reject_single_member_circle - should panic ... ok
test test::test_request_payout_blocked_when_one_member_has_not_paid - should panic ... ok
test test::test_request_payout_succeeds_and_advances_to_next_round ... ok
test test::test_second_payout_request_for_same_round_is_rejected - should panic ... ok

test result: ok. 19 passed; 0 failed; 0 ignored; 0 measured; 0 filtered out
```

### Build the Optimized Soroban WASM Binary
```powershell
stellar contract build --manifest-path circle_contract/Cargo.toml
```
Expected output location:
```text
circle_contract/target/wasm32v1-none/release/circle_contract.wasm
```
Exported contract functions (8 total):
- `init`
- `create_circle`
- `contribute`
- `request_payout`
- `check_and_payout`
- `check_and_dissolve`
- `get_circle_state`

---

## 3. Stellar Testnet Verification Commands

You can query the deployed `PundarCircleContract` state on Stellar Testnet at any time using the Stellar CLI:

```powershell
stellar contract invoke `
  --id CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS `
  --source <any-funded-testnet-key> `
  --network testnet `
  -- get_circle_state --circle_id 1
```

---

## 4. Build Verification Checklist

- [x] `gradlew.bat compileDebugKotlin` succeeds with `BUILD SUCCESSFUL`.
- [x] `gradlew.bat testDebugUnitTest --tests *CircleLifecycleTest` passes all lifecycle and SOW compliance tests.
- [x] `cargo test --offline --manifest-path circle_contract/Cargo.toml` passes all `19/19` contract unit tests.
- [x] `stellar contract build --manifest-path circle_contract/Cargo.toml` produces `circle_contract.wasm` (`8,690 bytes` optimized) with all expected entrypoints.
- [x] `StellarWalletManager.kt` loads Stellar Testnet endpoints (`horizon-testnet.stellar.org` and `soroban-testnet.stellar.org:443`), the active `CIRCLE_CONTRACT_ID` (`CDXTYQK2RGIHTAXEAJPJKFLT63H2G3SDXNHGOHSXFZJQKI77UJSJP2XS`), and the project-issued `PUNDAR` Testnet Asset SAC (`CBORS4GVXZEHK46DUBRAQX7ZC6URRK6VXOU6JRKRQQN2HYTQYRET6MQD`).
