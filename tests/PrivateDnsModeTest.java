import com.bmodev.xhtv.domain.PrivateDnsMode;

/**
 * JVM unit tests for Android Private DNS preset mapping, hostname validation, and stepping logic.
 */
public class PrivateDnsModeTest {

    private static int passed = 0;

    public static void main(String[] args) {
        testFromSystemNullAndAuto();
        testFromSystemOff();
        testFromSystemKnownHosts();
        testFromSystemCustomHost();
        testHostnameValidation();
        testSteppingWrapsCleanly();
        System.out.println("ALL " + passed + " ASSERTIONS PASSED");
    }

    private static void testFromSystemNullAndAuto() {
        eq(PrivateDnsMode.AUTO, PrivateDnsMode.fromSystem(null, null), "null maps to auto");
        eq(PrivateDnsMode.AUTO, PrivateDnsMode.fromSystem("", ""), "empty maps to auto");
        eq(PrivateDnsMode.AUTO, PrivateDnsMode.fromSystem("opportunistic", "one.one.one.one"), "opportunistic ignores stale host");
        eq(PrivateDnsMode.AUTO, PrivateDnsMode.fromSystem("hostname", ""), "hostname without host maps to auto");
    }

    private static void testFromSystemOff() {
        eq(PrivateDnsMode.OFF, PrivateDnsMode.fromSystem("off", null), "off maps to OFF");
        eq(PrivateDnsMode.OFF, PrivateDnsMode.fromSystem("OFF", "dns.google"), "case-insensitive off");
    }

    private static void testFromSystemKnownHosts() {
        eq(PrivateDnsMode.CLOUDFLARE, PrivateDnsMode.fromSystem("hostname", "one.one.one.one"), "cloudflare short host");
        eq(PrivateDnsMode.CLOUDFLARE, PrivateDnsMode.fromSystem("hostname", "1dot1dot1dot1.cloudflare-dns.com"), "cloudflare alt host");
        eq(PrivateDnsMode.GOOGLE, PrivateDnsMode.fromSystem("hostname", "DNS.GOOGLE"), "google case-insensitive");
        eq(PrivateDnsMode.ADGUARD, PrivateDnsMode.fromSystem("hostname", "dns.adguard-dns.com"), "adguard official host");
        eq(PrivateDnsMode.ADGUARD, PrivateDnsMode.fromSystem("hostname", "dns.adguard.com"), "adguard legacy host");
        eq(PrivateDnsMode.ADGUARD_FAMILY, PrivateDnsMode.fromSystem("hostname", "family.adguard-dns.com"), "adguard family host");
    }

    private static void testFromSystemCustomHost() {
        PrivateDnsMode custom = PrivateDnsMode.fromSystem("hostname", "DNS.Example.org ");
        eq(true, custom.isCustom, "custom flag set");
        eq("hostname", custom.androidMode, "custom mode");
        eq("dns.example.org", custom.hostname, "custom hostname normalized");
        eq("Personalizado", custom.label, "custom label");
        eq(PrivateDnsMode.OFF, PrivateDnsMode.step(custom, 1), "step forward from custom wraps to OFF");
        eq(PrivateDnsMode.ADGUARD_FAMILY, PrivateDnsMode.step(custom, -1), "step back from custom goes to ADGUARD_FAMILY");
    }

    private static void testHostnameValidation() {
        eq(true, PrivateDnsMode.isValidHostname("dns.adguard-dns.com"), "valid dotted host");
        eq(true, PrivateDnsMode.isValidHostname("abc123.dns.nextdns.io"), "valid subdomain host");
        eq(false, PrivateDnsMode.isValidHostname(""), "empty invalid");
        eq(false, PrivateDnsMode.isValidHostname("localhost"), "single label invalid");
        eq(false, PrivateDnsMode.isValidHostname("https://dns.google"), "scheme invalid");
        eq(false, PrivateDnsMode.isValidHostname("bad host.com"), "space invalid");
        eq(false, PrivateDnsMode.isValidHostname("-bad.example.com"), "leading hyphen invalid");
        eq(false, PrivateDnsMode.isValidHostname("bad..example.com"), "empty label invalid");
    }

    private static void testSteppingWrapsCleanly() {
        eq(PrivateDnsMode.AUTO, PrivateDnsMode.step(PrivateDnsMode.OFF, 1), "OFF -> AUTO");
        eq(PrivateDnsMode.CLOUDFLARE, PrivateDnsMode.step(PrivateDnsMode.AUTO, 1), "AUTO -> CLOUDFLARE");
        eq(PrivateDnsMode.GOOGLE, PrivateDnsMode.step(PrivateDnsMode.CLOUDFLARE, 1), "CLOUDFLARE -> GOOGLE");
        eq(PrivateDnsMode.ADGUARD, PrivateDnsMode.step(PrivateDnsMode.GOOGLE, 1), "GOOGLE -> ADGUARD");
        eq(PrivateDnsMode.ADGUARD_FAMILY, PrivateDnsMode.step(PrivateDnsMode.ADGUARD, 1), "ADGUARD -> ADGUARD_FAMILY");
        eq(PrivateDnsMode.CUSTOM_SLOT, PrivateDnsMode.step(PrivateDnsMode.ADGUARD_FAMILY, 1), "ADGUARD_FAMILY -> CUSTOM_SLOT");
        eq(PrivateDnsMode.OFF, PrivateDnsMode.step(PrivateDnsMode.CUSTOM_SLOT, 1), "CUSTOM_SLOT -> OFF");
        eq(PrivateDnsMode.CUSTOM_SLOT, PrivateDnsMode.step(PrivateDnsMode.OFF, -1), "OFF - 1 -> CUSTOM_SLOT");
    }

    private static void eq(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
        passed++;
    }
}
