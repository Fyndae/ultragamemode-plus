# Ultra Game Mode+ Ultimate

[![Version](https://img.shields.io/badge/Version-v10.4--Ultimate-blue?style=flat-square)](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.4-Ultimate)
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
| **Dashboard** | Live hardware status badges (**Root Ready**, **LSPosed Active**, **Q2 Chip**, detected games), Floating **Performance HUD** (`FPS`, CPU/GPU/RAM/Battery), CPU peak & per-cluster clocks, GPU clock/load, temps, and real-time **Battery Power Flow** (`W` / `mA`). |
| **CPU / GPU** | Manual runtime thermal limit bypass with mandatory **Emergency Cutoff Temperature** (`80–95°C`, default `90°C`, plus `46°C` battery cutoff with hysteresis), **MONSTER+ Thermal Bypass**, **Lock All CPU Clusters**, and **Peak GPU Frequency Lock** (Adreno KGSL & MediaTek GPU devfreq). |
| **Power & RAM** | Live battery telemetry (`W`, `mA`, `%`, `°C`, `V`), **Direct Drive Hardware Bypass** (`game_bypass_charge_flag` priority) with `≥25%` floor, `<46°C` thermal guard, and `250ms` watchdog, **Smart Charge Limit** (boot re-armed, 0% CPU unplug standby), **Use Direct Drive in GameBar**, and **Auto-Off Bypass on Game Exit**. |
| **Display & Touch** | **Panel Refresh Rate Unlock** (`Auto` / `60` / `90` / `120` / `144Hz+`) via Android 12–17 SurfaceFlinger, **Q-Chip MEMC / SR / VAA** (`NATIVE_XPQ_SAFE_GAMES` protected), **Resolution Downscale**, runtime **Color Saturation** boost (`1.00x` stock), **Keep Screen On**, and **Touch Response Boost**. |
| **Safety** | **Full Cleanup / Revert All** — scrubs `persist.*` props, global whitelists, `/data/vendor/gaming/*-gpu` profiles, and `/data/local/tmp/ugm_*` runtime files in one tap. |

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

1. Download **`UltraGameModePlus-v10.4-Ultimate.apk`** from [Releases](https://github.com/Fyndae/ultragamemode-plus/releases/tag/v10.4-Ultimate).
2. Install the APK and enable the module in **LSPosed Manager**.
3. Select the required module scopes (GameCube / System UI / target services) and reboot if prompted.
4. Open **Ultra Game Mode+** and grant root access on first launch.

---

## Security & Architecture

- **Package:** `com.ultragamemode.plus` (`v10.4-Ultimate`, `versionCode = 1007`, `arm64-v8a`)
- **Engine:** LSPosed `libxposed` API 102 + `libsu` persistent root shell
- **Protection:** R8 minification, rolling-XOR string encryption (`StrVault`), runtime SHA-256 signature verification (`IntegrityGuard`), Binder sender-authenticated IPC (`EngineTriggerReceiver`), and 16 KB-aligned native shield (`libugm_shield.so`)

---

## Credits & Disclaimer

- **Author:** Rakibul Islam Rifat / Black Rose
- **Disclaimer:** This module adjusts runtime kernel, thermal, power, and display parameters via root and LSPosed hooks. Use responsibly and monitor device temperatures — especially when disabling thermal limits manually.
