import com.bmodev.xhtv.domain.WatchNextLogic;
import com.bmodev.xhtv.model.WatchItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * JVM unit tests for pure Watch Next / Continue Watching ranking, deduplication, and formatting logic.
 */
public class WatchNextLogicTest {

    private static int passed = 0;

    public static void main(String[] args) {
        testStrictGlobalRecency();
        testDedupeKeepsNewestEpisode();
        testAntiFloodCapAndOverflowBackfill();
        testUnknownTimestampsGoLast();
        testSubtitleFormatting();
        testParseLeadingInt();
        testContinueChannelDetection();
        testSignatureDetectsChanges();
        System.out.println("ALL " + passed + " ASSERTIONS PASSED");
    }

    private static void testStrictGlobalRecency() {
        List<WatchItem> input = Arrays.asList(
                item("app.a", "Old Show", 1000L, 0.3f, 0, 1, 1),
                item("app.b", "Newest Movie", 9000L, 0.2f, 0, -1, -1),
                item("app.a", "Recent Ep", 8000L, 0.5f, 0, 2, 4),
                item("app.c", "Mid Show", 5000L, 0.1f, 0, 1, 2)
        );
        List<WatchItem> out = WatchNextLogic.rankAndFilter(input, 6, 2);
        eq("Newest Movie", out.get(0).title, "recency #1");
        eq("Recent Ep", out.get(1).title, "recency #2");
        eq("Mid Show", out.get(2).title, "recency #3");
        eq("Old Show", out.get(3).title, "recency #4");
    }

    private static void testDedupeKeepsNewestEpisode() {
        List<WatchItem> input = Arrays.asList(
                item("app.anime", "One Piece", 1000L, 0.5f, 0, 1, 100),
                item("app.anime", "one piece", 9000L, 0.1f, 0, 1, 101),
                item("app.anime", "One Piece", 9000L, 0.1f, 0, 1, 102)
        );
        List<WatchItem> out = WatchNextLogic.rankAndFilter(input, 6, 2);
        eq(1, out.size(), "dedupe count");
        eq(102, out.get(0).episodeNum, "dedupe keeps highest ep on tie");
    }

    private static void testAntiFloodCapAndOverflowBackfill() {
        List<WatchItem> input = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            input.add(item("app.a", "Show A" + i, 10000L - i, 0.2f, 0, 1, i));
        }
        input.add(item("app.b", "Show B0", 5000L, 0.2f, 0, 1, 1));
        List<WatchItem> out = WatchNextLogic.rankAndFilter(input, 6, 2);
        eq(6, out.size(), "limit respected with backfill");
        eq("Show A0", out.get(0).title, "primary A0");
        eq("Show A1", out.get(1).title, "primary A1");
        eq("Show B0", out.get(2).title, "app B not starved by A flood");
    }

    private static void testUnknownTimestampsGoLast() {
        List<WatchItem> input = Arrays.asList(
                item("app.stremio", "Unknown Old", 0L, 0.2f, 0, -1, -1),
                item("app.hbo", "Weeks Old", 1000L, 0.3f, 0, 1, 2),
                item("app.stremio", "Just Opened", 9000L, 0.1f, 0, 2, 7)
        );
        List<WatchItem> out = WatchNextLogic.rankAndFilter(input, 6, 2);
        eq("Just Opened", out.get(0).title, "recent top item first");
        eq("Weeks Old", out.get(1).title, "dated item before unknown");
        eq("Unknown Old", out.get(2).title, "unknown timestamp last");
    }

    private static void testSubtitleFormatting() {
        eq("T2 E7 · Pilot", WatchNextLogic.buildSubtitle("2", "7", "Pilot"), "full subtitle");
        eq("T1 E3", WatchNextLogic.buildSubtitle("1", "3", ""), "season/ep only");
        eq("Movie Cut", WatchNextLogic.buildSubtitle(null, null, "Movie Cut"), "ep title only");
        eq("", WatchNextLogic.buildSubtitle("", "", null), "empty subtitle");
    }

    private static void testParseLeadingInt() {
        eq(128, WatchNextLogic.parseLeadingInt("128"), "plain int");
        eq(2, WatchNextLogic.parseLeadingInt("S2"), "prefixed int");
        eq(14, WatchNextLogic.parseLeadingInt("14b"), "suffixed int");
        eq(-1, WatchNextLogic.parseLeadingInt("abc"), "non-numeric");
        eq(-1, WatchNextLogic.parseLeadingInt(null), "null int");
    }

    private static void testContinueChannelDetection() {
        eq(true, WatchNextLogic.isContinueWatchingChannelName("Seguir Viendo"), "spanish name");
        eq(true, WatchNextLogic.isContinueWatchingChannelName("Continue Watching"), "english name");
        eq(true, WatchNextLogic.isContinueWatchingChannelName("Watch Next"), "watch next");
        eq(false, WatchNextLogic.isContinueWatchingChannelName("Recomendaciones para ti"), "promo channel");
        eq(false, WatchNextLogic.isContinueWatchingChannelName("Tendencias"), "trending channel");
        eq(false, WatchNextLogic.isContinueWatchingChannelName(null), "null channel");
    }

    private static void testSignatureDetectsChanges() {
        List<WatchItem> a = Arrays.asList(item("app.x", "Show", 100L, 0.2f, 0, 1, 1));
        List<WatchItem> b = Arrays.asList(item("app.x", "Show", 100L, 0.5f, 0, 1, 1));
        String sa = WatchNextLogic.buildSignature(a);
        String sb = WatchNextLogic.buildSignature(b);
        if (sa.equals(sb)) throw new AssertionError("signature should change on progress update");
        passed++;
        eq("", WatchNextLogic.buildSignature(new ArrayList<WatchItem>()), "empty signature");
    }

    private static WatchItem item(String pkg, String title, long ts, float prog, int type, int s, int e) {
        return new WatchItem(pkg, title, "", "", "", prog, ts, type, s, e);
    }

    private static void eq(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
        passed++;
    }
}
