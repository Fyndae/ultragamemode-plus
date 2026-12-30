/*
 * Ultra Game Mode+ Ultimate — XOR-Protected Hardware Sysfs Nodes & Safety Thresholds
 * Author: Rakibul Islam Rifat / Black Rose
 */
package com.ultragamemode.plus.core

import com.ultragamemode.plus.security.StrVault

/**
 * Hardware sysfs paths & safety constants for iQOO / Vivo Direct Drive hardware bypass charging.
 * Resolved dynamically via [StrVault] so plain-text sysfs paths are never inlined into classes.dex.
 */
object SysfsPaths {
    // Priority 1 on Vivo / iQOO OriginOS: dedicated CMS game bypass charging node
    val GAME_BYPASS_CHARGE_FLAG: String get() = StrVault.s(StrVault.SYS_BYPASS_FLAG)
    // Priority 2 fallback: CMS charge-disable node
    val DISABLE_CHARGE: String get() = StrVault.s(StrVault.SYS_DISABLE_CHARGE)
    // Priority 3 fallback: generic PMIC input_suspend
    const val INPUT_SUSPEND: String = "/sys/class/power_supply/battery/input_suspend"

    val USB_ONLINE: String get() = StrVault.s(StrVault.SYS_USB_ONLINE)
    val BATTERY_CURRENT_NOW: String get() = StrVault.s(StrVault.SYS_BATT_CURR)
    val BATTERY_CAPACITY: String get() = StrVault.s(StrVault.SYS_BATT_CAP)
    val BATTERY_TEMP: String get() = StrVault.s(StrVault.SYS_BATT_TEMP)

    val BATTERY_VOLTAGE_NOW: String get() = StrVault.s(StrVault.SYS_BATT_VOLT)
    val BATTERY_STATUS: String get() = StrVault.s(StrVault.SYS_BATT_STATUS)
    val USB_VOLTAGE_NOW: String get() = StrVault.s(StrVault.SYS_USB_VOLT)
    val USB_CURRENT_NOW: String get() = StrVault.s(StrVault.SYS_USB_CURR)

    const val MIN_SAFE_CAPACITY = 25
    const val MAX_SAFE_BATT_TEMP_TENTHS_C = 460 // 46.0°C battery thermal cutoff
    const val GUARD_CHECK_INTERVAL_MS = 250L
    const val GUARD_NOTIF_TICKS = 8 // 8 * 250ms = 2.0s notification & full telemetry cadence
    const val BYPASS_VERIFIED_MAX_MA = 150.0
}
