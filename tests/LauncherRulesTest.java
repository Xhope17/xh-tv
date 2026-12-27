import com.bmodev.xhtv.domain.LauncherRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * JVM unit tests for pure launcher domain rules (zero Android dependencies).
 */
public class LauncherRulesTest {

    private static int passed = 0;

    public static void main(String[] args) {
        testSeedInitialDockPrefersCurated();
        testSeedInitialDockFallsBackWhenNoPreferred();
        testFilterAndOrderForDrawer();
        testClampWindowStart();
        testMoveItem();
        testIsDarkColor();
        System.out.println("ALL " + passed + " ASSERTIONS PASSED");
    }

    private static void testSeedInitialDockPrefersCurated() {
        Set<String> installed = new HashSet<>(Arrays.asList("a", "b", "c", "d", "yt", "nf"));
        List<String> fallback = Arrays.asList("a", "b", "c", "d", "yt", "nf");
        String[] preferred = new String[]{"nf", "missing", "yt", "nf"};
        List<String> out = LauncherRules.seedInitialDock(installed, fallback, preferred, 6);
        eq(Arrays.asList("nf", "yt"), out, "seed prefers curated order without dupes");
    }

    private static void testSeedInitialDockFallsBackWhenNoPreferred() {
        Set<String> installed = new HashSet<>(Arrays.asList("app1", "app2", "app3"));
        List<String> fallback = Arrays.asList("app1", "app2", "app3");
        String[] preferred = new String[]{"missing1", "missing2"};
        List<String> out = LauncherRules.seedInitialDock(installed, fallback, preferred, 2);
        eq(Arrays.asList("app1", "app2"), out, "seed fallback respects maxApps");
    }

    private static void testFilterAndOrderForDrawer() {
        List<String[]> apps = Arrays.asList(
                new String[]{"pkg.z", "Zebra"},
                new String[]{"pkg.hidden", "Alpha Hidden"},
                new String[]{"pkg.a", "alpha"},
                new String[]{"pkg.pin2", "Second Pin"},
                new String[]{"pkg.pin1", "First Pin"},
                new String[]{"pkg.m", "Mango"}
        );
        Set<String> hidden = new HashSet<>(Collections.singletonList("pkg.hidden"));
        List<String> dock = Arrays.asList("pkg.pin1", "pkg.pin2");
        List<String[]> out = LauncherRules.filterAndOrderForDrawer(
                apps, hidden, dock,
                new Function<String[], String>() {
                    @Override public String apply(String[] a) { return a[0]; }
                },
                new Function<String[], String>() {
                    @Override public String apply(String[] a) { return a[1]; }
                });
        eq(5, out.size(), "hidden app removed");
        eq("pkg.pin1", out.get(0)[0], "pin1 first");
        eq("pkg.pin2", out.get(1)[0], "pin2 second");
        eq("pkg.a", out.get(2)[0], "alphabetical a");
        eq("pkg.m", out.get(3)[0], "alphabetical m");
        eq("pkg.z", out.get(4)[0], "alphabetical z");
    }

    private static void testClampWindowStart() {
        eq(0, LauncherRules.clampWindowStart(-2, 6, 3), "negative clamps to 0");
        eq(0, LauncherRules.clampWindowStart(2, 2, 3), "fewer than window clamps to 0");
        eq(2, LauncherRules.clampWindowStart(2, 6, 3), "valid start kept");
        eq(3, LauncherRules.clampWindowStart(9, 6, 3), "overflow clamps to total-window");
    }

    private static void testMoveItem() {
        List<String> list = new ArrayList<>(Arrays.asList("a", "b", "c"));
        eq(true, LauncherRules.moveItem(list, 1, -1), "move left succeeds");
        eq(Arrays.asList("b", "a", "c"), list, "after move left");
        eq(false, LauncherRules.moveItem(list, 0, -1), "move before 0 rejected");
        eq(false, LauncherRules.moveItem(list, 2, 1), "move past end rejected");
        eq(true, LauncherRules.moveItem(list, 0, 1), "move right succeeds");
        eq(Arrays.asList("a", "b", "c"), list, "after move right");
    }

    private static void testIsDarkColor() {
        eq(true, LauncherRules.isDarkColor(0xFF0A0D18), "midnight is dark");
        eq(true, LauncherRules.isDarkColor(0xFF1F273B), "slate is dark");
        eq(false, LauncherRules.isDarkColor(0xFFFFFFFF), "white is light");
        eq(false, LauncherRules.isDarkColor(0xFFE8EEF8), "mist is light");
    }

    private static void eq(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
        passed++;
    }
}
