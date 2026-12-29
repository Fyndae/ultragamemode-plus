# Ultra Game Mode+ Ultimate

Advanced **Root + LSPosed (`libxposed` API 102)** gaming performance, thermal control, Direct Drive bypass charging, and OriginOS GameCube/GameBar unlock suite for Vivo/iQOO devices running **OriginOS**.

- **Package:** `com.ultragamemode.plus`
- **Latest Version:** `v10.2-Ultimate` (`versionCode = 1005`)
- **Platform:** Android 12–17 (`minSdk 31`, `targetSdk 35`) — OriginOS 6 / 7 & Android 17 (`GameCube 15.0.08+`)
- **Latest Download:** [v10.2-Ultimate Release](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.2-Ultimate)
- **Author:** Rakibul Islam Rifat / Black Rose

---

## Screenshots

| Dashboard | CPU / GPU | Power & RAM | Display |
| :---: | :---: | :---: | :---: |
| ![Dashboard](screenshots/dashboard.jpg) | ![CPU/GPU](screenshots/cpu-gpu.jpg) | ![Power & RAM](screenshots/power-ram.jpg) | ![Display](screenshots/display.jpg) |

---

## Features

### Dashboard
- Real-time hardware status badges (**Root Ready**, **LSPosed Active**, **Q2 Chip**, detected game count).
- Live telemetry for **CPU peak & per-cluster clocks**, **GPU frequency & load**, **RAM usage**, and **CPU / Battery temperature & wattage**.
- **Temporary-Root Safe Mode**: runtime tweaks revert cleanly on reboot without modifying system partitions.
- Live **Battery Power Flow** graph (`W` / `mA`).

### CPU / GPU
- **Thermal Control**: manual runtime thermal limit bypass with mandatory configurable **Emergency Cutoff Temperature** (e.g. `105°C` real-temp ceiling that restores stock thermals & halves clocks automatically).
- **Auto Thermal Bypass in MONSTER+**: suspends thermal limits during MONSTER+ and restores stock thermals on game exit.
- **Lock All CPU Clusters**: applies `performance` governor and peak frequency across all clusters in MONSTER+.
- **Peak GPU Frequency Lock**: pins Adreno KGSL OPP 0 with force clock, bus, rail, and no-nap in MONSTER+.

### Power & RAM
- Live battery readout (**W**, **mA**, **%**, **°C**, **V**, charging state, node status).
- **Direct Drive Hardware Bypass**: routes power directly to the system when USB charger is plugged in, with a **≥25% floor** and **250ms safety guard**.
- **Use Direct Drive in GameBar**: integrates Vivo GameBar's Bypass Charging toggle directly with true hardware Direct Drive.
- **Auto-Off Bypass on Game Exit**: automatically restores normal charging when exiting a game (and always disables on unplug or `<25%`).

### Display & Touch
- **Panel Refresh Rate Unlock**: unlocks hardware display modes via SurfaceFlinger (`Auto`, `60Hz`, `90Hz`, `120Hz`, `144Hz`) without modifying system partitions.
- **Color Saturation**: runtime SurfaceFlinger vibrancy boost (`1.00x` stock, auto-resets on reboot).
- **Keep Screen On While Monitoring**: prevents screen timeout while Ultra Game Mode+ is open.
- **Unlock Max GameCube Touch Rate**: unlocks maximum hardware touch polling tiers and competition parameters inside OriginOS GameBar.
- **Runtime Touch Response Boost**.

### Compatibility & Localization
- **OriginOS 6/7 & Android 17** support (`GameCube 15.0.08.02_de`+) with dual/dynamic hook resolution.
- **4 Languages**: English (`en`), Simplified Chinese (`zh-CN`), Vietnamese (`vi`), and Russian (`ru`) with live in-app switching.
- Protected with R8 minification, rolling-XOR string vault (`StrVault`), runtime SHA-256 signature verification (`IntegrityGuard`), and native shield (`libugm_shield.so`).

---

## Requirements

- Root access (Magisk / KernelSU / APatch)
- **LSPosed** (modern `libxposed` API 102 support)
- Supported Vivo / iQOO device running OriginOS

---

## Installation

1. Download `UltraGameModePlus-v10.2-Ultimate.apk` from [Releases](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.2-Ultimate).
2. Install the APK and enable the module in **LSPosed Manager**.
3. Check the required scopes (GameCube / System UI / target services) and reboot if prompted.
4. Grant root permission on first launch.

---

## Disclaimer

This tool modifies runtime kernel, thermal, power, and display parameters via root and LSPosed hooks. Use responsibly and monitor device temperatures — especially when using manual thermal bypass.
