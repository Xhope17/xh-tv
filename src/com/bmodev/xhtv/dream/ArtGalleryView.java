package com.bmodev.xhtv.dream;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.WallpaperRepository;
import com.bmodev.xhtv.ui.UiFactory;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Full-screen museum artwork frame view with real public-domain masterpieces,
 * favorites/single-fixed mode, zero-crop framing, and adaptive clock placement.
 */
public class ArtGalleryView extends FrameLayout {

    public static class Artwork {
        public final String source;
        public final boolean isAsset;
        public final String title;
        public final String subtitle;
        public final String fontName;
        public final int forcedGravity; // 0 = auto analyze
        public final int forcedColor;   // 0 = auto analyze

        public Artwork(String source, boolean isAsset, String title, String subtitle) {
            this(source, isAsset, title, subtitle, "sans-serif-light", 0, 0);
        }

        public Artwork(String source, boolean isAsset, String title, String subtitle,
                       String fontName, int forcedGravity, int forcedColor) {
            this.source = source;
            this.isAsset = isAsset;
            this.title = title;
            this.subtitle = subtitle;
            this.fontName = fontName;
            this.forcedGravity = forcedGravity;
            this.forcedColor = forcedColor;
        }
    }

    private static class Placement {
        final int gravity;
        final boolean lightText;

        Placement(int gravity, boolean lightText) {
            this.gravity = gravity;
            this.lightText = lightText;
        }
    }

    private static final Map<String, Drawable> THUMB_CACHE = new HashMap<>();

    private final Prefs prefs;
    private final List<Artwork> playlist = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ImageView imgA;
    private ImageView imgB;
    private boolean showingA = true;
    private View subtleScrim;
    private LinearLayout clockBlock;
    private TextClock clockView;
    private TextView dateView;
    private LinearLayout captionBlock;
    private TextView titleView;
    private TextView subtitleView;

    private int currentIndex = -1;
    private volatile int decodeSeq = 0;
    private boolean running = false;

    private final Runnable advanceTask = new Runnable() {
        @Override
        public void run() {
            if (!running || playlist.size() <= 1) return;
            showNextArtwork();
            handler.postDelayed(this, Math.max(10, prefs.getArtIntervalSec()) * 1000L);
        }
    };

    public static List<Artwork> buildCatalog(Context ctx) {
        List<Artwork> all = new ArrayList<>();
        // Custom user artworks in /sdcard/Pictures/Artworks take priority
        File sd = Environment.getExternalStorageDirectory();
        if (sd != null) {
            File dir = new File(sd, "Pictures/Artworks");
            if (!dir.exists()) dir.mkdirs();
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) continue;
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")) {
                        String clean = f.getName().replaceAll("\\.[^.]+$", "").replace('_', ' ');
                        all.add(new Artwork(f.getAbsolutePath(), false, clean, "Colección personal"));
                    }
                }
            }
        }
        // Real public-domain museum masterpieces from Wikimedia Commons (offline bundled)
        all.add(new Artwork("art/01_van_gogh_starry_night.jpg", true,
                "La noche estrellada", "Vincent van Gogh · 1889",
                "sans-serif-light", Gravity.TOP | Gravity.END, 0xF2FBF6E9));
        all.add(new Artwork("art/02_hokusai_great_wave.jpg", true,
                "La gran ola de Kanagawa", "Katsushika Hokusai · 1831",
                "serif", Gravity.TOP | Gravity.START, 0xEB22201C));
        all.add(new Artwork("art/03_monet_impression_sunrise.jpg", true,
                "Impresión, sol naciente", "Claude Monet · 1872",
                "serif", Gravity.TOP | Gravity.START, 0xEB252830));
        all.add(new Artwork("art/04_bierstadt_sierra_nevada.jpg", true,
                "En la Sierra Nevada", "Albert Bierstadt · 1868",
                "serif", Gravity.TOP | Gravity.END, 0xEB2B2219));
        all.add(new Artwork("art/05_friedrich_sea_of_ice.jpg", true,
                "El mar de hielo", "Caspar David Friedrich · 1824",
                "serif", Gravity.TOP | Gravity.START, 0xEB212730));
        all.add(new Artwork("art/06_monet_water_lilies.jpg", true,
                "Nenúfares", "Claude Monet · 1906",
                "sans-serif-light", Gravity.TOP | Gravity.END, 0xF0F6F2EC));
        return all;
    }

    public static Drawable buildArtThumb(Context ctx, Artwork art) {
        Drawable cached = THUMB_CACHE.get(art.source);
        if (cached != null) return cached;
        int w = 160, h = 90;
        Bitmap raw = null;
        try {
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            if (art.isAsset) {
                try (InputStream is = ctx.getAssets().open(art.source)) {
                    BitmapFactory.decodeStream(is, null, b);
                }
            } else {
                BitmapFactory.decodeFile(art.source, b);
            }
            int sample = 1;
            while (b.outWidth / sample > w * 2 || b.outHeight / sample > h * 2) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            if (art.isAsset) {
                try (InputStream is = ctx.getAssets().open(art.source)) {
                    raw = BitmapFactory.decodeStream(is, null, o);
                }
            } else {
                raw = BitmapFactory.decodeFile(art.source, o);
            }
        } catch (Throwable ignored) {}
        if (raw == null) return null;
        Bitmap scaled = Bitmap.createScaledBitmap(raw, w, h, true);
        if (scaled != raw) raw.recycle();
        Drawable d = new BitmapDrawable(ctx.getResources(), scaled);
        THUMB_CACHE.put(art.source, d);
        return d;
    }

    public ArtGalleryView(Context ctx) {
        super(ctx);
        this.prefs = new Prefs(ctx);
        setBackgroundColor(0xFF0A0B0E);
        loadPlaylist();
        buildViews();
    }

    private void loadPlaylist() {
        playlist.clear();
        List<Artwork> all = buildCatalog(getContext());
        int mode = prefs.getArtMode();
        if (mode == Prefs.ART_MODE_SINGLE) {
            String fixed = prefs.getArtFixedSource();
            for (Artwork a : all) {
                if (a.source.equals(fixed)) {
                    playlist.add(a);
                    break;
                }
            }
            if (playlist.isEmpty() && !all.isEmpty()) playlist.add(all.get(0));
            return;
        }
        if (mode == Prefs.ART_MODE_FAVORITES) {
            Set<String> favs = prefs.getArtFavorites();
            for (Artwork a : all) {
                if (favs.contains(a.source)) playlist.add(a);
            }
            if (!playlist.isEmpty()) return;
        }
        playlist.addAll(all);
    }

    private void buildViews() {
        imgA = new ImageView(getContext());
        imgA.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imgB = new ImageView(getContext());
        imgB.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imgB.setAlpha(0f);

        addView(imgA, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(imgB, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        subtleScrim = new View(getContext());
        addView(subtleScrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        clockBlock = new LinearLayout(getContext());
        clockBlock.setOrientation(LinearLayout.VERTICAL);

        clockView = new TextClock(getContext());
        clockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clockView.setTextSize(66);
        clockView.setIncludeFontPadding(false);
        clockView.setLetterSpacing(-0.02f);
        String sep = prefs.isUseMiddleDot() ? "·" : ":";
        if (prefs.isClock24h()) {
            clockView.setFormat12Hour("HH'" + sep + "'mm");
            clockView.setFormat24Hour("HH'" + sep + "'mm");
        } else {
            clockView.setFormat12Hour("h'" + sep + "'mm");
            clockView.setFormat24Hour("h'" + sep + "'mm");
        }
        clockBlock.addView(clockView);

        dateView = new TextView(getContext());
        dateView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        dateView.setTextSize(17);
        dateView.setLetterSpacing(0.02f);
        clockBlock.addView(dateView);

        LayoutParams clockLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clockLp.gravity = Gravity.TOP | Gravity.END;
        int m = UiFactory.dp(getContext(), 48);
        clockLp.setMargins(m, UiFactory.dp(getContext(), 38), m, m);
        addView(clockBlock, clockLp);

        captionBlock = new LinearLayout(getContext());
        captionBlock.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(getContext());
        titleView.setTypeface(Typeface.create("serif", Typeface.ITALIC));
        titleView.setTextSize(17);
        captionBlock.addView(titleView);
        subtitleView = new TextView(getContext());
        subtitleView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        subtitleView.setTextSize(12);
        subtitleView.setLetterSpacing(0.06f);
        captionBlock.addView(subtitleView);

        LayoutParams capLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.gravity = Gravity.BOTTOM | Gravity.START;
        capLp.setMargins(m, m, m, UiFactory.dp(getContext(), 34));
        addView(captionBlock, capLp);
        captionBlock.setVisibility(prefs.isArtShowCaption() ? View.VISIBLE : View.GONE);
    }

    public void start() {
        if (running) return;
        running = true;
        showNextArtwork();
        if (playlist.size() > 1) {
            handler.postDelayed(advanceTask, Math.max(10, prefs.getArtIntervalSec()) * 1000L);
        }
    }

    public void stop() {
        running = false;
        decodeSeq++;
        handler.removeCallbacks(advanceTask);
        imgA.animate().cancel();
        imgB.animate().cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }

    public void showNextArtwork() {
        if (playlist.isEmpty()) return;
        currentIndex = (currentIndex + 1) % playlist.size();
        displayArtwork(playlist.get(currentIndex));
    }

    public void showPreviousArtwork() {
        if (playlist.isEmpty()) return;
        currentIndex = (currentIndex - 1 + playlist.size()) % playlist.size();
        displayArtwork(playlist.get(currentIndex));
    }

    private void displayArtwork(final Artwork art) {
        final int seq = ++decodeSeq;
        final Context appCtx = getContext().getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = art.isAsset
                        ? WallpaperRepository.loadAssetBitmap(appCtx, art.source)
                        : decodeFileSampled(art.source);
                if (bmp == null || seq != decodeSeq) return;
                final Placement placement = analyzeBestCorner(bmp);
                final boolean darkCaption = isAreaBright(bmp, 0f, 0.72f, 0.35f, 1f);
                final int edgeColor = sampleEdgeColor(bmp);

                post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != decodeSeq) return;
                        applyArtworkOnUi(art, bmp, placement, darkCaption, edgeColor);
                    }
                });
            }
        }).start();
    }

    private void applyArtworkOnUi(Artwork art, Bitmap bmp, Placement p, boolean darkCaption, int edgeColor) {
        final ImageView nextImg = showingA ? imgB : imgA;
        final ImageView prevImg = showingA ? imgA : imgB;
        showingA = !showingA;

        nextImg.animate().cancel();
        prevImg.animate().cancel();
        // Fill the entire 16:9 TV screen for landscape paintings; preserve portrait user photos cleanly
        float ratio = bmp.getHeight() > 0 ? (bmp.getWidth() / (float) bmp.getHeight()) : 1.77f;
        nextImg.setScaleType(ratio >= 1.35f ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        nextImg.setImageBitmap(bmp);
        nextImg.setAlpha(0f);
        setBackgroundColor(edgeColor);

        nextImg.animate().alpha(1f).setDuration(1100).start();
        prevImg.animate().alpha(0f).setDuration(1100).start();

        SimpleDateFormat sdf = new SimpleDateFormat("EEEE d 'de' MMMM", new Locale("es", "ES"));
        String d = sdf.format(new Date());
        if (!d.isEmpty()) d = d.substring(0, 1).toUpperCase(Locale.ROOT) + d.substring(1);
        dateView.setText(d);

        clockView.setTypeface(Typeface.create(art.fontName, Typeface.NORMAL));
        int effGravity = art.forcedGravity != 0 ? art.forcedGravity : p.gravity;
        int clockColor = art.forcedColor != 0 ? art.forcedColor : (p.lightText ? 0xF0FBF8F1 : 0xEB1D1A16);
        boolean isLight = (0.299 * Color.red(clockColor) + 0.587 * Color.green(clockColor) + 0.114 * Color.blue(clockColor)) > 140.0;

        LayoutParams lp = (LayoutParams) clockBlock.getLayoutParams();
        lp.gravity = effGravity;
        clockBlock.setLayoutParams(lp);
        boolean isRight = (effGravity & Gravity.END) == Gravity.END;
        clockBlock.setGravity(isRight ? Gravity.END : Gravity.START);
        clockView.setGravity(isRight ? Gravity.END : Gravity.START);
        dateView.setGravity(isRight ? Gravity.END : Gravity.START);

        int dateColor = Color.argb(205, Color.red(clockColor), Color.green(clockColor), Color.blue(clockColor));
        int shadowColor = isLight ? 0x80000000 : 0x33FFFFFF;
        clockView.setTextColor(clockColor);
        dateView.setTextColor(dateColor);
        clockView.setShadowLayer(isLight ? 16f : 6f, 0f, 3f, shadowColor);
        dateView.setShadowLayer(isLight ? 10f : 4f, 0f, 2f, shadowColor);

        titleView.setText(art.title);
        subtitleView.setText(art.subtitle.toUpperCase(Locale.ROOT));
        int capMain = darkCaption ? 0xE61D1A16 : 0xEAFBF8F1;
        int capSub = darkCaption ? 0xB31D1A16 : 0xB3FBF8F1;
        titleView.setTextColor(capMain);
        subtitleView.setTextColor(capSub);
        int capShadow = darkCaption ? 0x22FFFFFF : 0x77000000;
        titleView.setShadowLayer(8f, 0f, 2f, capShadow);
        subtitleView.setShadowLayer(6f, 0f, 1f, capShadow);

        LayoutParams capLp = (LayoutParams) captionBlock.getLayoutParams();
        boolean clockBottomLeft = (effGravity == (Gravity.BOTTOM | Gravity.START));
        capLp.gravity = clockBottomLeft ? (Gravity.BOTTOM | Gravity.END) : (Gravity.BOTTOM | Gravity.START);
        captionBlock.setGravity(clockBottomLeft ? Gravity.END : Gravity.START);
        captionBlock.setLayoutParams(capLp);
        captionBlock.setVisibility(prefs.isArtShowCaption() ? View.VISIBLE : View.GONE);

        int scrimColor = isLight ? 0x22000000 : 0x0AFFFFFF;
        GradientDrawable gd = new GradientDrawable(
                (effGravity & Gravity.TOP) == Gravity.TOP
                        ? GradientDrawable.Orientation.TOP_BOTTOM
                        : GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{scrimColor, Color.TRANSPARENT});
        subtleScrim.setBackground(gd);
    }

    private Placement analyzeBestCorner(Bitmap bmp) {
        Bitmap small = Bitmap.createScaledBitmap(bmp, 64, 36, true);
        int[][] boxes = {{4, 2, 24, 14}, {40, 2, 60, 14}, {4, 22, 24, 34}, {40, 22, 60, 34}};
        int[] gravities = {Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END, Gravity.BOTTOM | Gravity.START, Gravity.BOTTOM | Gravity.END};
        int bestIdx = 1;
        double bestScore = Double.MAX_VALUE, bestLum = 100;
        for (int i = 0; i < 4; i++) {
            int[] b = boxes[i];
            double sum = 0, sumSq = 0; int count = 0;
            for (int y = b[1]; y < b[3]; y++) {
                for (int x = b[0]; x < b[2]; x++) {
                    int px = small.getPixel(x, y);
                    double lum = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px);
                    sum += lum; sumSq += lum * lum; count++;
                }
            }
            double mean = sum / count;
            double var = Math.max(0, (sumSq / count) - (mean * mean));
            double score = var * (i < 2 ? 0.85 : 1.25);
            if (score < bestScore) { bestScore = score; bestIdx = i; bestLum = mean; }
        }
        small.recycle();
        return new Placement(gravities[bestIdx], bestLum <= 140.0);
    }

    private boolean isAreaBright(Bitmap bmp, float x0f, float y0f, float x1f, float y1f) {
        Bitmap small = Bitmap.createScaledBitmap(bmp, 48, 27, true);
        int x0 = (int) (48 * x0f), y0 = (int) (27 * y0f), x1 = (int) (48 * x1f), y1 = (int) (27 * y1f);
        double sum = 0; int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int px = small.getPixel(x, y);
                sum += 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px);
                n++;
            }
        }
        small.recycle();
        return n > 0 && (sum / n) > 135.0;
    }

    private int sampleEdgeColor(Bitmap bmp) {
        try {
            Bitmap tiny = Bitmap.createScaledBitmap(bmp, 8, 8, true);
            long r = 0, g = 0, b = 0; int n = 0;
            for (int x = 0; x < 8; x++) {
                int top = tiny.getPixel(x, 0), bot = tiny.getPixel(x, 7);
                r += Color.red(top) + Color.red(bot);
                g += Color.green(top) + Color.green(bot);
                b += Color.blue(top) + Color.blue(bot);
                n += 2;
            }
            tiny.recycle();
            return Color.rgb((int) ((r / n) * 0.55), (int) ((g / n) * 0.55), (int) ((b / n) * 0.55));
        } catch (Throwable ignored) {
            return 0xFF0E0F12;
        }
    }

    private Bitmap decodeFileSampled(String path) {
        try {
            BitmapFactory.Options b = new BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, b);
            int sample = 1;
            while (b.outWidth / sample > 1920 || b.outHeight / sample > 1080) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
