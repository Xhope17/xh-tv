package com.bmodev.xhtv.data;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

import com.bmodev.xhtv.domain.PrivateDnsMode;

/**
 * Reads and updates Android Global Private DNS settings (off / opportunistic / hostname).
 * Writing requires android.permission.WRITE_SECURE_SETTINGS granted via ADB.
 */
public final class PrivateDnsRepository {

    private static final String KEY_MODE = "private_dns_mode";
    private static final String KEY_SPECIFIER = "private_dns_specifier";

    private PrivateDnsRepository() {}

    public static boolean hasWritePermission(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static PrivateDnsMode readCurrent(Context ctx) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            String mode = Settings.Global.getString(cr, KEY_MODE);
            String spec = Settings.Global.getString(cr, KEY_SPECIFIER);
            return PrivateDnsMode.fromSystem(mode, spec);
        } catch (Throwable ignored) {
            return PrivateDnsMode.AUTO;
        }
    }

    /**
     * Applies the chosen DNS mode to Settings.Global.
     * Returns true on success, false if permission is missing or system rejected the write.
     */
    public static boolean apply(Context ctx, PrivateDnsMode mode) {
        if (mode == null || !hasWritePermission(ctx)) return false;
        try {
            ContentResolver cr = ctx.getContentResolver();
            if (mode.hostname != null && !mode.hostname.isEmpty()) {
                Settings.Global.putString(cr, KEY_SPECIFIER, mode.hostname);
            }
            return Settings.Global.putString(cr, KEY_MODE, mode.androidMode);
        } catch (SecurityException ignored) {
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
