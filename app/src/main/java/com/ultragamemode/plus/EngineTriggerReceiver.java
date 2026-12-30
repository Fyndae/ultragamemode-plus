/*
 * Ultra Game Mode+ Ultimate — Event-Driven Lifecycle & Direct Drive Trigger Receiver
 * Author: Rakibul Islam Rifat / Black Rose
 */
package com.ultragamemode.plus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;

import com.ultragamemode.plus.core.BypassBridge;
import com.ultragamemode.plus.hooks.BypassChargeHook;
import com.ultragamemode.plus.security.IntegrityGuard;
import com.ultragamemode.plus.security.StrVault;

import java.lang.reflect.Method;

/**
 * Event-driven Ultra Game Mode+ lifecycle & GameBar Direct Drive trigger receiver.
 *
 * 1. ACTION_GAME_STATE: Auto-starts/stops root hardware engine when Ultra Game Mode games start/exit.
 * 2. ACTION_HW_BYPASS: Invoked by BypassChargeHook when user taps Bypass Charging in the GameBar,
 *    routing straight to true hardware Direct Drive (/sys/class/cms_class/game_bypass_charge_flag priority)
 *    with safety guardrails.
 */
public class EngineTriggerReceiver extends BroadcastReceiver {
    public static final String ACTION_GAME_STATE = StrVault.s(StrVault.ACTION_GAME_STATE);
    public static final String EXTRA_IN_GAME = "in_game";
    public static final String EXTRA_PKG = "pkg";
    public static final String EXTRA_IPC_TOKEN = "ugm_token";
    public static final String GLOBAL_IPC_TOKEN_KEY = "ugm_ipc_token";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (action == null) return;

        final Context appCtx = context.getApplicationContext();
        if (IntegrityGuard.isTampered(appCtx)) {
            Log.w(UltraConf.TAG, "EngineTriggerReceiver blocked: integrity verification failed.");
            return;
        }
        if (!isAuthorizedSender(appCtx, intent)) {
            Log.w(UltraConf.TAG, "EngineTriggerReceiver rejected unauthorized broadcast for " + action);
            return;
        }
        final PendingResult pending = goAsync();
        UltraBridge.initForBackground(appCtx);

        if (BypassChargeHook.ACTION_HW_BYPASS.equals(action)) {
            final boolean enable = intent.getBooleanExtra("enable", false);
            final String source = intent.getStringExtra("source");
            Log.i(UltraConf.TAG, "GameBar Hardware Direct Drive request -> enable=" + enable + " (" + source + ")");
            if (!enable && ("gamebar_internal".equals(source) || "gamebar_global".equals(source))) {
                BypassBridge.autoDisableOnGameExitIfDesired(appCtx, () -> {
                    try { pending.finish(); } catch (Throwable ignored) {}
                });
            } else {
                BypassBridge.toggleFromBroadcast(appCtx, enable, () -> {
                    try { pending.finish(); } catch (Throwable ignored) {}
                });
            }
            return;
        }

        if (ACTION_GAME_STATE.equals(action)) {
            final boolean inGame = intent.getBooleanExtra(EXTRA_IN_GAME, false);
            final String pkg = intent.getStringExtra(EXTRA_PKG);
            if (inGame) {
                Log.i(UltraConf.TAG, "Ultra Game Mode entered (" + (pkg != null ? pkg : "unknown") + ") -> auto-starting engine");
                UltraBridge.autoStartEngineForGameAsync(appCtx, pkg, ok -> {
                    Log.i(UltraConf.TAG, "Auto-start engine result=" + ok);
                    try { pending.finish(); } catch (Throwable ignored) {}
                });
            } else {
                Log.i(UltraConf.TAG, "Ultra Game Mode exited -> auto-stopping engine");
                final boolean autoOffBypass = UltraBridge.getBool("persist.ugm.hw_bypass_auto_off_exit", false);
                UltraBridge.autoStopEngineAsync(ok -> {
                    Log.i(UltraConf.TAG, "Auto-stop engine result=" + ok);
                    if (autoOffBypass) {
                        BypassBridge.autoDisableOnGameExitIfDesired(appCtx, () -> {
                            try { pending.finish(); } catch (Throwable ignored) {}
                        });
                    } else {
                        try { pending.finish(); } catch (Throwable ignored) {}
                    }
                });
            }
            return;
        }

        try { pending.finish(); } catch (Throwable ignored) {}
    }

    private boolean isAuthorizedSender(Context appCtx, Intent intent) {
        // 1. Android 14+ (API 34+): verify kernel-enforced Binder sender UID / package directly
        int sentUid = -1;
        String sentPkg = null;
        try {
            Method mUid = BroadcastReceiver.class.getMethod("getSentFromUid");
            Object u = mUid.invoke(this);
            if (u instanceof Integer) sentUid = (Integer) u;
        } catch (Throwable ignored) {}
        try {
            Method mPkg = BroadcastReceiver.class.getMethod("getSentFromPackage");
            Object p = mPkg.invoke(this);
            if (p instanceof String) sentPkg = (String) p;
        } catch (Throwable ignored) {}

        if (sentUid >= 0) {
            if (sentUid == Process.myUid()
                    || sentUid == Process.SYSTEM_UID
                    || sentUid == 0
                    || sentUid == 2000) {
                return true;
            }
            if (isAllowedTargetPackage(sentPkg)) return true;
            try {
                PackageManager pm = appCtx.getPackageManager();
                String[] pkgs = pm != null ? pm.getPackagesForUid(sentUid) : null;
                if (pkgs != null) {
                    for (String p : pkgs) {
                        if (isAllowedTargetPackage(p)) return true;
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }

        // 2. Android 12–13 (API 31–33) fallback: verify privileged Settings.Global IPC token
        // (Only WRITE_SECURE_SETTINGS privileged system apps like GameCube or root/shell can write Settings.Global)
        try {
            String extraTok = intent.getStringExtra(EXTRA_IPC_TOKEN);
            String globalTok = Settings.Global.getString(appCtx.getContentResolver(), GLOBAL_IPC_TOKEN_KEY);
            if (extraTok != null && !extraTok.isEmpty() && extraTok.equals(globalTok)) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isAllowedTargetPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return pkg.equals(StrVault.s(StrVault.PKG_SELF))
                || pkg.equals(StrVault.s(StrVault.PKG_GAMECUBE))
                || pkg.equals(StrVault.s(StrVault.PKG_GAMESPACE))
                || pkg.equals(StrVault.s(StrVault.PKG_GAMEWATCH));
    }
}
