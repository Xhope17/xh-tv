package com.bmodev.xhtv.domain;

import java.util.Locale;

/**
 * Pure Java mapping, validation, and stepping for Android Private DNS presets (zero Android dependencies).
 */
public final class PrivateDnsMode {

    public static final PrivateDnsMode OFF =
            new PrivateDnsMode("off", null, "Desactivado", false);
    public static final PrivateDnsMode AUTO =
            new PrivateDnsMode("opportunistic", null, "Automático", false);
    public static final PrivateDnsMode CLOUDFLARE =
            new PrivateDnsMode("hostname", "one.one.one.one", "Cloudflare (1.1.1.1)", false);
    public static final PrivateDnsMode GOOGLE =
            new PrivateDnsMode("hostname", "dns.google", "Google (8.8.8.8)", false);
    public static final PrivateDnsMode ADGUARD =
            new PrivateDnsMode("hostname", "dns.adguard-dns.com", "AdGuard (sin anuncios)", false);
    public static final PrivateDnsMode ADGUARD_FAMILY =
            new PrivateDnsMode("hostname", "family.adguard-dns.com", "AdGuard Family", false);
    public static final PrivateDnsMode CUSTOM_SLOT =
            new PrivateDnsMode("hostname", "", "Personalizado", true);

    public static final PrivateDnsMode[] PRESETS = new PrivateDnsMode[]{
            OFF, AUTO, CLOUDFLARE, GOOGLE, ADGUARD, ADGUARD_FAMILY, CUSTOM_SLOT
    };

    public final String androidMode;
    public final String hostname;
    public final String label;
    public final boolean isCustom;

    private PrivateDnsMode(String androidMode, String hostname, String label, boolean isCustom) {
        this.androidMode = androidMode;
        this.hostname = hostname;
        this.label = label;
        this.isCustom = isCustom;
    }

    public static PrivateDnsMode custom(String rawHost) {
        String norm = normalizeHostname(rawHost);
        return new PrivateDnsMode("hostname", norm, "Personalizado", true);
    }

    public static String normalizeHostname(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Validates a DNS-over-TLS hostname (RFC 1035 labels, no spaces/scheme/slashes, must contain a dot).
     */
    public static boolean isValidHostname(String raw) {
        String h = normalizeHostname(raw);
        if (h.isEmpty() || h.length() > 253 || !h.contains(".")) return false;
        if (h.startsWith(".") || h.endsWith(".")) return false;
        String[] labels = h.split("\\.", -1);
        for (String lbl : labels) {
            if (lbl.isEmpty() || lbl.length() > 63) return false;
            if (lbl.startsWith("-") || lbl.endsWith("-")) return false;
            for (int i = 0; i < lbl.length(); i++) {
                char c = lbl.charAt(i);
                boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-';
                if (!ok) return false;
            }
        }
        return true;
    }

    /**
     * Resolves current system Global settings values into a preset,
     * preserving an unrecognized external hostname as a custom mode.
     */
    public static PrivateDnsMode fromSystem(String mode, String specifier) {
        String m = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
        String s = normalizeHostname(specifier);

        if ("off".equals(m)) return OFF;
        if ("hostname".equals(m)) {
            if ("one.one.one.one".equals(s) || "1dot1dot1dot1.cloudflare-dns.com".equals(s)) {
                return CLOUDFLARE;
            }
            if ("dns.google".equals(s)) {
                return GOOGLE;
            }
            if ("dns.adguard-dns.com".equals(s) || "dns.adguard.com".equals(s)) {
                return ADGUARD;
            }
            if ("family.adguard-dns.com".equals(s) || "dns-family.adguard.com".equals(s)) {
                return ADGUARD_FAMILY;
            }
            if (!s.isEmpty()) {
                return custom(s);
            }
            return AUTO;
        }
        return AUTO;
    }

    public static int presetIndex(PrivateDnsMode current) {
        if (current == null) return 1; // AUTO
        if (current.isCustom) return PRESETS.length - 1;
        for (int i = 0; i < PRESETS.length; i++) {
            PrivateDnsMode p = PRESETS[i];
            if (!p.isCustom
                    && p.androidMode.equals(current.androidMode)
                    && (p.hostname == null ? current.hostname == null : p.hostname.equalsIgnoreCase(current.hostname))) {
                return i;
            }
        }
        return 1;
    }

    public static PrivateDnsMode step(PrivateDnsMode current, int delta) {
        int n = PRESETS.length;
        int idx = presetIndex(current);
        int next = ((idx + delta) % n + n) % n;
        return PRESETS[next];
    }
}
