# Ultra Game Mode+ Ultimate

[![Version](https://img.shields.io/badge/Version-v10.2--Ultimate-blue?style=flat-square)](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.2-Ultimate)
[![OriginOS](https://img.shields.io/badge/OriginOS-7%20%7C%206-111111?style=flat-square)](#compatibility)
[![Android](https://img.shields.io/badge/Android-12--17-3DDC84?style=flat-square)](#compatibility)
[![LSPosed](https://img.shields.io/badge/LSPosed-API%20102-orange?style=flat-square)](#requirements)

A clean, hardware-level **Root + LSPosed** gaming performance, thermal control, Direct Drive bypass charging, and **GameCube / GameBar** unlock suite built specifically for **Vivo / iQOO devices running OriginOS 7** (with backward support for OriginOS 6 and Android 17 GameCube 15.0.08+).

---

## Screenshots

| Dashboard | CPU / GPU | Power & RAM | Display |
| :---: | :---: | :---: | :---: |
| ![Dashboard](screenshots/dashboard.jpg) | ![CPU/GPU](screenshots/cpu-gpu.jpg) | ![Power & RAM](screenshots/power-ram.jpg) | ![Display](screenshots/display.jpg) |

---

## Features

| Category | Highlights |
| :--- | :--- |
| **Dashboard** | Live hardware status badges (**Root Ready**, **LSPosed Active**, **Q2 Chip**, detected games), CPU peak & per-cluster clocks, GPU clock/load, RAM usage, CPU/battery temps, and real-time **Battery Power Flow** (`W` / `mA`). |
| **CPU / GPU** | Manual runtime thermal limit bypass with mandatory **Emergency Cutoff Temperature** (e.g. `105°C` ceiling that restores stock thermals & halves clocks), **Auto Thermal Bypass in MONSTER+**, **Lock All CPU Clusters**, and **Peak GPU Frequency Lock** (Adreno KGSL OPP 0). |
| **Power & RAM** | Live battery telemetry (`W`, `mA`, `%`, `°C`, `V`), **Direct Drive Hardware Bypass** with `≥25%` floor and `250ms` safety guard, **Use Direct Drive in GameBar**, and **Auto-Off Bypass on Game Exit**. |
| **Display & Touch** | **Panel Refresh Rate Unlock** (`Auto` / `60` / `90` / `120` / `144Hz`) via SurfaceFlinger, runtime **Color Saturation** boost (`1.00x` stock), **Keep Screen On While Monitoring**, **Unlock Max GameCube Touch Rate**, and **Runtime Touch Response Boost**. |
| **Safety** | **Temporary-Root Safe Mode** — all runtime tweaks revert cleanly on reboot without modifying system partitions. |

---

## Compatibility

| Item | Details |
| :--- | :--- |
| **OS** | **OriginOS 7** (primary target), OriginOS 6 |
| **Android** | Android 12–17 (`minSdk 31`, `targetSdk 35`) |
| **GameCube** | OriginOS GameCube / GameBar (including Android 17 `GameCube 15.0.08+` via dual/dynamic hook resolution) |
| **Devices** | Vivo / iQOO devices with root access |
| **Languages** | English (`en`), Simplified Chinese (`zh-CN`), Vietnamese (`vi`), Russian (`ru`) |

---

## Requirements

- **Root access** (Magisk / KernelSU / APatch)
- **LSPosed** with modern `libxposed` **API 102** support
- **Vivo / iQOO** device running **OriginOS 7** (or compatible OriginOS 6 / Android 17 build)

---

## Installation

1. Download **`UltraGameModePlus-v10.2-Ultimate.apk`** from [Releases](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.2-Ultimate).
2. Install the APK and enable the module in **LSPosed Manager**.
3. Select the required module scopes (GameCube / System UI / target services) and reboot if prompted.
4. Open **Ultra Game Mode+** and grant root access on first launch.

---

## Security & Architecture

- **Package:** `com.ultragamemode.plus` (`v10.2-Ultimate`, `versionCode = 1005`)
- **Engine:** LSPosed `libxposed` API 102 + `libsu` persistent root shell
- **Protection:** R8 minification, rolling-XOR string encryption (`StrVault`), runtime SHA-256 signature verification (`IntegrityGuard`), and native shield (`libugm_shield.so`)

---

## Credits & Disclaimer

- **Author:** Rakibul Islam Rifat / Black Rose
- **Disclaimer:** This module adjusts runtime kernel, thermal, power, and display parameters via root and LSPosed hooks. Use responsibly and monitor device temperatures — especially when disabling thermal limits manually.
