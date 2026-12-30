package com.fireframe.home;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.Calendar;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The whole home screen as one view. MainActivity shows it as an app; HomeService shows the same view
// as an overlay the instant Amazon's home screen opens, because Fire OS holds app launches back for
// 5 seconds after the Home button.
public class HomeScreen extends FrameLayout {
    // The dock when nothing is saved yet: these, in order, if installed, topped up to six with other apps.
    static final String[] DEFAULT_DOCK = {
        "com.netflix.ninja",
        "com.amazon.firetv.youtube", "com.google.android.youtube.tv",
        "com.disney.disneyplus",
        "com.hulu.plus", "com.hulu.livingroomplus",
        "com.crunchyroll.crunchyroid",
        "com.amazon.firebat", "com.amazon.amazonvideo.livingroom",
        "com.wbd.stream", "com.hbo.hbonow",
        "com.apple.atve.amazon.appletv", "com.apple.atve.androidtv.appletv",
        "com.cbs.ott", "com.plexapp.android", "com.spotify.tv.android",
    };

    // White logos in assets/logos. Apps without one show their own icon in grey.
    static final Map<String, String> LOGOS = new HashMap<>();
    static {
        String[][] m = {
            {"com.netflix.ninja", "netflix"},
            {"com.amazon.firebat", "primevideo"}, {"com.amazon.amazonvideo.livingroom", "primevideo"},
            {"com.amazon.firetv.youtube", "youtube"}, {"com.google.android.youtube.tv", "youtube"},
            {"com.amazon.firetv.youtube.tv", "youtube"}, {"com.google.android.youtube.tvunplugged", "youtube"},
            {"com.crunchyroll.crunchyroid", "crunchyroll"},
            {"com.wbd.stream", "max"}, {"com.hbo.hbonow", "hbo"},
            {"com.apple.atve.amazon.appletv", "appletv"}, {"com.apple.atve.androidtv.appletv", "appletv"},
            {"com.cbs.ott", "paramountplus"}, {"com.plexapp.android", "plex"},
            {"com.spotify.tv.android", "spotify"},
            {"tv.twitch.android.viewer", "twitch"}, {"tv.twitch.android.app", "twitch"},
            {"com.tubitv", "tubi"}, {"com.tubitv.ott", "tubi"},
            {"org.jellyfin.androidtv", "jellyfin"}, {"org.xbmc.kodi", "kodi"},
            {"com.zdf.android.mediathek", "zdf"},
            {"de.swr.ard.avp.mobile.android.amazon", "ard"},
        };
        for (String[] e : m) LOGOS.put(e[0], e[1]);
    }

    // Other home screens, and Fire OS internals that list themselves as apps, never show up.
    static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
        HomeService.AMAZON_HOME, "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.amazon.ftv.profilepicker", "com.amazon.ftv.screensaver", "com.amazon.ssm",
        "com.amazon.vizzini.ftvcds", "com.android.providers.downloads.ui"));

    static final int DOCK = 0, DRAWER = 1, FOLDER = 2, PICK = 3; // where an app's tile is shown; PICK: choosing apps for a folder
    static final String HIDDEN_TOKEN = "hidden"; // the grid of hidden apps; OK on one shows it again

    static final String MIRROR = "com.amazon.cast.sink";
    static final String AERIAL = "com.neilturner.aerialviews";
    static final String AERIAL_RESUME = "com.neilturner.aerialviews.debug";
    static final String[] STREAMING = {"com.amazon.firebat", "com.amazon.amazonvideo.livingroom",
        "com.amazon.bueller.music", "com.amazon.audiohome", "com.amazon.imdb.tv.android.app",
        "de.swr.ard.avp.mobile.android.amazon", "com.amazon.firetv.youtube", "com.netflix.ninja",
        "org.imdtv.iptvtv", "lol.filemovie.app"};
    static final Set<String> STREAMING_PACKAGES = new HashSet<>(Arrays.asList(STREAMING));
    static final Set<String> UTILITY_PACKAGES = new HashSet<>(Arrays.asList(
        "com.esaba.downloader", "com.neilturner.aerialviews", "com.amazon.cloud9", "com.amazon.firetv.troubleshooting"));

    static final int WEATHER_PRIMARY = 0xFFF3F4F6;
    static final int WEATHER_SATURDAY = 0xFFFFD278;
    static final int WEATHER_HOLIDAY = 0xFFFF9B91;
    ImageView weatherIcon;
    View weatherSurface, weatherCard;
    LocalWeather.Reading weatherReading;
    TextView weatherTemperature, weatherCondition, weatherCity, weatherCalendarStatus;
    final TextView[] forecastDays = new TextView[3];
    final TextView[] forecastHolidays = new TextView[3];
    final ImageView[] forecastIcons = new ImageView[3];
    final TextView[] forecastTemperatures = new TextView[3];
    GlassView sportsGlass;
    FrameLayout sportsCard;
    TextView featuredName, featuredStatus, featuredAction, sportsMore;
    View sportsWatch;
    SportsFeed.Event featuredEvent;
    List<SportsFeed.Event> sportsEvents = Collections.emptyList();
    View sportsDrawer;
    final SportsFeed.Listener sportsListener = this::showSports;
    final Runnable iptvAvailabilityChanged = () -> showSports(sportsEvents);

    boolean showHiddenApps, showFavourites;
    final View[] homeTabs = new View[4];
    String drawerFocusPackage;
    int drawerFilterFocus = -1;

    final DecelerateInterpolator ease = new DecelerateInterpolator(2f);
    final Map<String, Bitmap> logoCache = new HashMap<>();
    final List<ViewGroup> layers = new ArrayList<>();

    SharedPreferences prefs;
    PackageManager pm;
    int screenW, screenH;
    float s;
    Typeface medium, semibold;
    FrameLayout root, base;
    ImageView wallView, wallFade; // wallFade fades the next photo in over wallView
    GlassView glass;
    LinearLayout dockRow;
    HorizontalScrollView dockScroller;
    TextView arrowLeft, arrowRight; // with separate tiles: more apps off to that side
    TextView caption, clock, dateLine, persianDateLine;
    final SettingsPages settings = new SettingsPages(this);
    final Look look = new Look(this);
    final Wallpapers wall = new Wallpapers(this);
    final MoveMode move = new MoveMode(this);
    final QuickMenu hud = new QuickMenu(this);
    final Folders folders = new Folders(this);
    final Welcome welcome = new Welcome(this);
    final List<ObjectAnimator> wiggles = new ArrayList<>(); // tiles wiggling while their menu is open
    final List<View> wiggling = new ArrayList<>();
    TextView moveHint;

    // TextClock stops ticking in an overlay window, so the time is kept here: updated on the minute.
    // The same minute tick also keeps the date and weather, and moves the slideshow on.
    final Runnable tick = new Runnable() {
        @Override public void run() {
            String clockPref = prefs.getString("clock", "auto");
            boolean h24 = "24".equals(clockPref) || ("auto".equals(clockPref) && android.text.format.DateFormat.is24HourFormat(ctx));
            CharSequence time = android.text.format.DateFormat.format(h24 ? "H:mm" : "h:mm", new java.util.Date());
            if (!android.text.TextUtils.equals(clock.getText(), time)) clock.setText(time); // else no need to draw again
            wall.maybeSlide();
            look.applyNight();
            wall.fetchDaily();
            look.updateDateLine();
            boolean forecastOn = !"off".equals(prefs.getString("weather", "on"));
            weatherSurface.setVisibility(forecastOn ? VISIBLE : GONE);
            weatherCard.setVisibility(forecastOn ? VISIBLE : GONE);
            if (forecastOn) LocalWeather.update(ctx, HomeScreen.this::showWeather);
            SportsFeed.update(ctx, sportsListener);
            removeCallbacks(this);
            postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };
    List<String> dock = new ArrayList<>();
    boolean appsChanged;
    static int dockVersion;
    static int lastDock; // the dock app last focused, in either copy
    static int lastTop = -1; // top-right button last focused (-1 = dock), in either copy
    int seenDockVersion = -1;
    int builtTileW; // the dock tile width the dock was last built with
    String builtLook; // the dock style and icons it was built with: changed in the other copy, it is built again
    boolean dockBuilt;
    ValueAnimator dockAnim;

    final BroadcastReceiver timeChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick.run(); }
    };

    final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            appsChanged = true;
            if (hasWindowFocus() && layers.isEmpty()) buildDock();
            else if (waiting) ((HomeService) ctx).getReadySoon();
        }
    };

    final Context ctx;

    HomeScreen(Context c) {
        super(c);
        ctx = c;
        prefs = ctx.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
        CustomUpgrade.migrate(prefs);
        L.lang = prefs.getString("lang", "auto");
        pm = ctx.getPackageManager();
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        screenW = Math.max(dm.widthPixels, dm.heightPixels);
        screenH = Math.min(dm.widthPixels, dm.heightPixels);
        s = screenW / 1920f; // laid out at 1920x1080, scaled to the real screen
        medium = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter-Medium.ttf");
        semibold = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter-SemiBold.ttf");

        root = this;
        root.setBackgroundColor(0xFF000000);
        wallView = new ImageView(ctx);
        wallView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallView, new FrameLayout.LayoutParams(-1, -1));
        wallFade = new ImageView(ctx);
        wallFade.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallFade.setAlpha(0f);
        root.addView(wallFade, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(ctx);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x66000000, 0}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, px(300)));

        base = new FrameLayout(ctx);
        root.addView(base, new FrameLayout.LayoutParams(-1, -1));
        // Night mode: a dark, warm veil over everything, kept on top of the menus too.
        nightScrim = new View(ctx);
        nightScrim.setBackgroundColor(0xFF140A02);
        nightScrim.setAlpha(0f);
        root.addView(nightScrim, new FrameLayout.LayoutParams(-1, -1));

        clock = new TextView(ctx);
        style(clock, 66, medium);
        clock.setShadowLayer(px(16), 0, px(2), 0x40000000);
        base.addView(clock, at(112, 62, -2, -2));

        // Under the clock: the date and the weather, if they're turned on in the settings.
        dateLine = new TextView(ctx);
        style(dateLine, 28, medium);
        dateLine.setSingleLine();
        dateLine.setMaxWidth(px(1200));
        dateLine.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        dateLine.setAlpha(0.85f);
        dateLine.setShadowLayer(px(10), 0, px(1), 0x80000000);
        dateLine.setVisibility(View.GONE);
        base.addView(dateLine, at(142, 140, -2, -2));
        persianDateLine = new TextView(ctx);
        style(persianDateLine, 26, Typeface.createFromAsset(ctx.getAssets(), "fonts/Vazirmatn-Medium.ttf"));
        persianDateLine.setTextLocale(new java.util.Locale("fa"));
        persianDateLine.setTextDirection(View.TEXT_DIRECTION_RTL);
        persianDateLine.setSingleLine();
        persianDateLine.setTextColor(0xFFE0E7F0);
        persianDateLine.setShadowLayer(px(10), 0, px(1), 0x80000000);
        base.addView(persianDateLine, at(114, 174, -2, -2));

        // Top right: night mode (when turned on in the settings), wallpaper, all apps, settings.
        moonBtn = addIconView(new HudIcon(this, QuickMenu.HUD_SLEEP), 1920 - 140 - 76 * 4 - 24 * 3, new View.OnClickListener() {
            @Override public void onClick(View v) { look.toggleNight(); }
        });
        imageBtn = addIcon("image", 1920 - 140 - 76 * 3 - 24 * 2, new View.OnClickListener() {
            @Override public void onClick(View v) { wall.nextWallpaper(); }
        });
        gridBtn = addIcon("grid_view", 1920 - 140 - 76 * 2 - 24, new View.OnClickListener() {
            @Override public void onClick(View v) { openDrawer(v); }
        });
        settingsBtn = addIcon("settings", 1920 - 140 - 76, new View.OnClickListener() {
            @Override public void onClick(View v) { openSettingsMenu(v); }
        });
        moonBtn.setLayoutParams(at(400,60,76,76)); base.removeView(imageBtn); base.removeView(gridBtn); base.removeView(settingsBtn);
        addNavigation(base, 0);
        imageBtn = homeTabs[0]; gridBtn = homeTabs[1]; settingsBtn = homeTabs[3];
        buildWeatherWidget();
        buildSportsWidget();
        TextView appsHeading = homeLabel(112, 596, 30);
        appsHeading.setTypeface(semibold); appsHeading.setText("Your apps");
        fixTopFocus();

        caption = new TextView(ctx);
        style(caption, 22, medium);
        caption.setAlpha(0);
        caption.setShadowLayer(px(10), 0, px(1), 0x80000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = px(158);
        clp.rightMargin = px(140);
        base.addView(caption, clp);

        // While a dock tile is being moved: what the remote does.
        moveHint = new TextView(ctx);
        style(moveHint, 26, medium);
        moveHint.setGravity(Gravity.CENTER);
        moveHint.setShadowLayer(px(10), 0, px(1), 0x80000000);
        moveHint.setVisibility(View.GONE);
        base.addView(moveHint, at(0, 934, 1920, -2));

        // The dock: a frosted glass bar, its apps scrolling sideways inside it.
        glass = new GlassView(this, 46, look.glassTint());
        dockScroller = new HorizontalScrollView(ctx) {
            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
                if (dockTiles()) return tileScrollDelta(r);
                // The scroll view ignores its own padding here, so after a scroll the first or last tile would sit
                // on the glass bar's edge, under its rounded corner. Keep the padding around the selected tile.
                Rect padded = new Rect(r);
                padded.inset(-getPaddingLeft(), 0);
                return super.computeScrollDeltaToGetChildRectOnScreen(padded);
            }

            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                updateArrows();
            }
        };
        dockScroller.setHorizontalScrollBarEnabled(false);
        dockScroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        dockRow = new LinearLayout(ctx);
        dockRow.setClipChildren(false); // focused tiles grow a little past the row
        dockRow.addOnLayoutChangeListener((rv, l1, t1, r1, b1, l0, t0, r0, b0) -> updateArrows());
        dockScroller.setClipChildren(false);
        dockScroller.addView(dockRow, new FrameLayout.LayoutParams(-2, -1));
        glass.addView(dockScroller, new FrameLayout.LayoutParams(-1, -1));
        base.addView(glass, at(100, 910 - (tileH() + 30), 1720, tileH() + 30));
        arrowLeft = dockArrow("‹");
        arrowRight = dockArrow("›");

        wall.showWallpaper(wall.wallpaperKey());
        buildDock();
        look.applyNight();
        look.applyClockSize();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        ctx.registerReceiver(packagesChanged, f);
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_CHANGED); // the TV syncs its clock after boot
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ctx.registerReceiver(timeChanged, time);
        tick.run();
    }

    @Override
    protected void onDetachedFromWindow() {
        ctx.unregisterReceiver(packagesChanged);
        ctx.unregisterReceiver(timeChanged);
        removeCallbacks(tick);
        move.cancelMoveQuiet();
        super.onDetachedFromWindow();
    }

    // fireframe.sh wallpaper starts the app with --es wallpaper custom (or a bundled name), and
    // --es from <photo in /data/local/tmp>: since Android 11 adb can't write into the app's folder.
    // More extras, for fireframe.sh: --es fromdir <folder of photos in /data/local/tmp> for the slideshow,
    // --es slide <minutes>, --es weather_city <city or off>, and --es welcome run for the setup guide, and --es set key=value,key=value for any setting with a list of values.
    void applyExtras(Intent intent) {
        String w = intent == null ? null : intent.getStringExtra("wallpaper");
        String from = intent == null ? null : intent.getStringExtra("from");
        String fromDir = intent == null ? null : intent.getStringExtra("fromdir");
        String slide = intent == null ? null : intent.getStringExtra("slide");
        String city = intent == null ? null : intent.getStringExtra("weather_city");
        if (intent != null && "run".equals(intent.getStringExtra("welcome"))) post(welcome::start); // from fireframe.sh setup
        if (intent != null && "apps".equals(intent.getStringExtra("open"))) { // from the quick menu
            post(() -> { if (layers.isEmpty() && move.moving == null) openDrawer(dockRow.getChildCount() > 0 ? dockRow.getChildAt(0) : base); });
        }
        String set = intent == null ? null : intent.getStringExtra("set"); // "night=manual,dock_size=compact"
        if (set != null) {
            for (String kv : set.split(",")) {
                String[] p = kv.split("=", 2);
                SettingsPages.Setting st = SettingsPages.find(p[0]);
                if (p.length == 2 && st != null && st.values != null && Arrays.asList(st.values).contains(p[1])) settings.set(st, p[1]);
            }
        }
        if (slide != null && Arrays.asList(SettingsPages.SLIDE_VALUES).contains(slide)) {
            prefs.edit().putString("slide", slide).putLong("slide_at", System.currentTimeMillis()).apply();
        }
        if (city != null) settings.setCity(city.trim(), null);
        if (fromDir != null && wall.copyPhotos(new File(fromDir)) && w == null) {
            List<String> c = wall.choices();
            for (String k : c) if (k.startsWith(Wallpapers.PHOTO)) { w = k; break; }
        }
        if (from != null && wall.customWallpaper() != null) {
            try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(wall.customWallpaper())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            } catch (Exception e) {
                return;
            }
        }
        if (w == null || !wall.choices().contains(w)) return;
        if (Wallpapers.CUSTOM.equals(w)) Wallpapers.photoVersion++; // a new photo under the same name
        prefs.edit().putString("wallpaper", w).apply();
    }

    // Called whenever this screen comes to the front: catch up on changes made by the other copy
    // (the app or the overlay) or by installs and uninstalls. reset: Home was pressed, so close any
    // menus and go back to the dock.
    static long homeResetAt; // when the overlay last took a Home press
    boolean snap; // while set, a focus change shows at once instead of fading
    View nightScrim, moonBtn, imageBtn, gridBtn, settingsBtn;

    // HomeService keeps the overlay drawn in a window that can't be seen. Until that is shown, nothing needs to fade.
    boolean waiting;

    @Override
    public boolean isShown() {
        return !waiting && super.isShown();
    }

    // Makes the waiting overlay look the way the next press on Home shows it: on the dock, and up to date. The app may
    // be in use meanwhile, so what the two share about the focus stays as it is.
    void getReady() {
        int dockApp = lastDock, top = lastTop;
        long resetAt = homeResetAt;
        onShown(true);
        lastDock = dockApp;
        lastTop = top;
        homeResetAt = resetAt;
    }

    // The overlay must not pass its focus on to the first button when it hides or shows: that button would be lit
    // for a moment and the focus would seem to jump from there to the dock. So focus is blocked until onShown
    // has put it on the dock.
    @Override
    public void setVisibility(int visibility) {
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        super.setVisibility(visibility);
    }

    int topIndex(View v) {
        for (int i=0;i<homeTabs.length;i++) if (v==homeTabs[i]) return i;
        return v==moonBtn ? 4 : -1;
    }
    View topButton(int i) {
        return i==4 ? (moonBtn.getVisibility()==VISIBLE ? moonBtn : null) : i>=0 && i<homeTabs.length ? homeTabs[i] : null;
    }
    void onShown(boolean reset) {
        // Home opens the overlay first and the app a moment later. Both must end up the same, or the focus
        // would jump from the dock back to where it was: so the app does the overlay's reset too.
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        long now = System.currentTimeMillis();
        if (reset) {
            homeResetAt = now;
            lastTop = -1;
        } else if (ctx instanceof Activity && now - homeResetAt < 15000) {
            reset = true;
            homeResetAt = 0;
        }
        if (move.moving != null) move.endMove(false); // Home pressed mid-move: put the tile back
        // Settings changed in the other copy (the app or the overlay) show up here too.
        L.lang = prefs.getString("lang", "auto");
        look.applyGlass();
        look.applyNight();
        look.applyClockSize();
        tick.run();

        if (reset) while (!layers.isEmpty()) closeLayer();
        if (!wall.wallpaperKey().equals(wall.shownWallpaper) || wall.seenPhotoVersion != Wallpapers.photoVersion) wall.showWallpaper(wall.wallpaperKey());
        if (layers.isEmpty() && dockChanged()) buildDock();
        if (!layers.isEmpty() || dockRow.getChildCount() == 0) return;
        View f = findFocus();
        // Both copies keep focus on the same dock app or top button, so swapping one for the other can't be seen.
        if (reset || f == null || f.getParent() == dockRow) {
            snap = true;
            View target = lastTop >= 0 ? topButton(lastTop) : null;
            if (target == null) target = dockRow.getChildAt(Math.min(lastDock, dockRow.getChildCount() - 1));
            target.requestFocus();
            snap = false;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (move.moving != null) return move.moveKey(e);
        // A held OK that arrives as a long-press event (adb, some remotes) picks up the dock tile too.
        if ((e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER || e.getKeyCode() == KeyEvent.KEYCODE_ENTER)
                && e.getAction() == KeyEvent.ACTION_DOWN && (e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0 && layers.isEmpty()) {
            View f = findFocus();
            if (f != null && f.getParent() == dockRow) {
                move.startMove(f);
                return true;
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !layers.isEmpty()) closeLayer();
            return true; // home screen: nothing behind it
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == KeyEvent.ACTION_DOWN && layers.isEmpty()
                && "on".equals(prefs.getString("down_apps", "off"))) {
            View f = findFocus();
            if (f != null && f.getParent() == dockRow) {
                openDrawer(f);
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // The keys a move does not take come here, to the usual handling.
    boolean superDispatchKeyEvent(KeyEvent e) { return super.dispatchKeyEvent(e); }

    // ---- Apps ----

    // Every app that can be opened, by name, except the ones the user hid.
    Map<String, String> installed() {
        Map<String, String> all = installedAll(), shown = new LinkedHashMap<>();
        String hidden = prefs.getString("hidden_apps", "");
        for (Map.Entry<String, String> a : all.entrySet()) if (!CsvList.has(hidden, a.getKey())) shown.put(a.getKey(), a.getValue());
        return shown;
    }

    // Every app that can be opened, hidden ones too.
    Map<String, String> installedAll() {
        final Map<String, String> labels = new HashMap<>();
        for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String p = r.activityInfo.packageName;
                if (!p.equals(ctx.getPackageName()) && !HIDDEN.contains(p) && !labels.containsKey(p))
                    labels.put(p, r.activityInfo.applicationInfo.loadLabel(pm).toString());
            }
        }
        if (mirrorAvailable()) labels.put(MIRROR, "Screen mirroring");
        if (!Inputs.available(ctx).isEmpty()) labels.put(HdmiPorts.TILE, L.t("Inputs"));
        if (labels.containsKey(AERIAL)) { labels.put(AERIAL, "Nature screensaver"); labels.remove(AERIAL_RESUME); }
        else if (labels.containsKey(AERIAL_RESUME)) labels.put(AERIAL_RESUME, "Nature screensaver");
        List<String> names = new ArrayList<>(labels.keySet());
        Collections.sort(names, (a, b) -> labels.get(a).compareToIgnoreCase(labels.get(b)));
        Map<String, String> sorted = new LinkedHashMap<>();
        for (String p : names) sorted.put(p, labels.get(p));
        return sorted;
    }

    List<String> dockApps(Map<String, String> apps) {
        List<String> out = new ArrayList<>();
        String saved = prefs.getString("dock", null);
        if (saved != null) {
            for (String p : saved.split(",")) {
                if (p.startsWith(Folders.FOLDER_PREFIX) ? !folders.folderApps(p, apps).isEmpty() : apps.containsKey(p)) out.add(p); // empty folders go
            }
            return out;
        }
        for (String p : DEFAULT_DOCK) if (apps.containsKey(p) && !out.contains(p)) out.add(p);
        for (String p : apps.keySet()) {
            if (out.size() >= 6) break;
            if (!out.contains(p) && !isSystem(p)) out.add(p);
        }
        return out;
    }

    boolean isSystem(String p) {
        if (HdmiPorts.TILE.equals(p)) return true;
        try {
            return (pm.getApplicationInfo(p, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    // Dock size, in the 1920x1080 layout. Compact fits a seventh app on the dock.
    boolean compact() { return "compact".equals(prefs.getString("dock_size", "normal")); }
    int tileW() { return compact() ? 240 : 288; }
    int tileH() { return compact() ? 168 : 200; }

    // Dock style "Separate tiles": no glass bar, the tiles sit lower with a gap between them, and only whole tiles
    // are in view: the dock scrolls one tile at a time and arrows show that more apps are off to the side.
    boolean dockTiles() { return "tiles".equals(prefs.getString("dock_style", "glass")); }
    String iconMode() { return prefs.getString("icons", "white"); }
    boolean colorIcons() { return "color".equals(iconMode()); }
    boolean appUsesDefaultIcon(String packageName) {
        Set<String> overrides = new HashSet<>(Arrays.asList(prefs.getString("icon_default_apps", "").split(",")));
        return overrides.contains(packageName);
    }
    void setAppDefaultIcon(String packageName, boolean enabled) {
        Set<String> overrides = new HashSet<>(Arrays.asList(prefs.getString("icon_default_apps", "").split(",")));
        if (enabled) overrides.add(packageName); else overrides.remove(packageName);
        overrides.remove("");
        prefs.edit().putString("icon_default_apps", joinPackages(overrides)).apply();
        buildDock();
    }
    String joinPackages(Set<String> packages) {
        StringBuilder out = new StringBuilder();
        for (String value : packages) { if (out.length() > 0) out.append(','); out.append(value); }
        return out.toString();
    }
    // Either copy can change these while the other is waiting for the remote.
    String dockLook() {
        return dockTiles() + "," + dockFit() + "," + dockCenter() + "," + prefs.getString("labels", "always")
                + "," + L.code() + "," + iconMode() + "," + prefs.getString("icon_default_apps", "")
                + ";" + prefs.getString("hidden_apps", "");
    }

    boolean dockChanged() {
        return appsChanged || seenDockVersion != dockVersion || builtTileW != tileW() || !dockLook().equals(builtLook);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        // An overlay menu can stay open after the activity resumes.
        if (focused && ctx instanceof Activity && layers.isEmpty() && dockChanged()) buildDock();
    }

    int dockGapPx() { return dockTiles() ? px(8) : 0; } // on each side of a tile
    int dockStepPx() { return px(tileW()) + 2 * dockGapPx(); }
    int dockVisible() { return Math.max(1, (px(1920) - 2 * px(70)) / dockStepPx()); } // 70 leaves the screen edges to the arrows

    LinearLayout.LayoutParams dockTileParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(tileW()), px(tileH()));
        lp.setMargins(dockGapPx(), 0, dockGapPx(), 0);
        return lp;
    }

    // Separate tiles: scroll just far enough to bring the selected tile into view, always by whole tiles.
    int tileScrollDelta(Rect r) {
        int step = dockStepPx(), x = dockScroller.getScrollX(), n = dockVisible();
        int maxFirst = Math.max(0, dockRow.getChildCount() - n);
        int i = (r.centerX() - dockScroller.getPaddingLeft()) / step;
        int first = Math.min(maxFirst, Math.round((float) x / step));
        if (i < first) first = i;
        else if (i >= first + n) first = i - n + 1;
        return Math.max(0, Math.min(maxFirst, first)) * step - x;
    }

    TextView dockArrow(String symbol) {
        TextView a = new TextView(ctx);
        style(a, 48, medium);
        a.setText(symbol);
        a.setGravity(Gravity.CENTER);
        a.setShadowLayer(px(8), 0, 0, 0xCC000000);
        a.setVisibility(View.GONE);
        base.addView(a, at(0, 0, 50, 50));
        return a;
    }

    void updateArrows() {
        if (arrowLeft == null) return;
        boolean on = dockTiles();
        int x = dockScroller.getScrollX();
        int max = dockRow.getWidth() - (dockScroller.getWidth() - dockScroller.getPaddingLeft() - dockScroller.getPaddingRight());
        arrowLeft.setVisibility(on && x > 0 ? View.VISIBLE : View.GONE);
        arrowRight.setVisibility(on && x < max ? View.VISIBLE : View.GONE);
    }

    void saveDock() {
        // Hidden apps aren't in the shown dock, but they keep a place in the saved one: shown again, they are back on the dock.
        List<String> saved = new ArrayList<>(dock);
        for (String p : prefs.getString("dock", "").split(",")) {
            if (!p.isEmpty() && !saved.contains(p) && CsvList.has(prefs.getString("hidden_apps", ""), p)) saved.add(p);
        }
        prefs.edit().putString("dock", TextUtils.join(",", saved)).apply();
        dockVersion++;
    }

    void buildDock() {
        move.cancelMoveQuiet(); // the tiles are about to be replaced
        appsChanged = false;
        seenDockVersion = dockVersion;
        Map<String, String> apps = installed();
        View focused = findFocus();
        boolean onDock = focused != null && focused.getParent() == dockRow;
        int keep = onDock && hasWindowFocus() ? dockRow.indexOfChild(focused) : Math.max(0, lastDock);
        dock = dockApps(apps);
        builtTileW = tileW();
        builtLook = dockLook();
        layoutDock(dockBuilt && !waiting);
        dockBuilt = true;
        // Removing the focused tile makes Android focus something else for a moment, a top button: that isn't the
        // user going there, so without the remote (see onShown) lastTop is put back below.
        int top = lastTop;
        dockRow.removeAllViews();
        for (String p : dock) {
            View t = p.equals(MIRROR) ? mirrorTile() : p.startsWith(Folders.FOLDER_PREFIX) ? folders.folderTile(p, tileW(), tileH()) : tile(p, apps.get(p), tileW(), tileH(), DOCK, null);
            dockRow.addView(t, dockTileParams());
        }
        if (dock.isEmpty()) {
            View add = plusTile();
            add.setOnClickListener(folders::openDockPicker);
            dockRow.addView(add, dockTileParams());
        }
        fixDockEdges();
        if (layers.isEmpty() && (onDock || (focused == null && top < 0))) {
            snap = true;
            dockRow.getChildAt(Math.min(keep, dockRow.getChildCount() - 1)).requestFocus();
            snap = false;
        }
        if (!hasWindowFocus()) lastTop = top;
    }

    boolean dockFit() { return "on".equals(prefs.getString("dock_fit", "off")); }
    boolean dockCenter() { return "center".equals(prefs.getString("dock_align", "center")); }

    // Where a dock for this many tiles sits, in the 1920x1080 layout: the full width, or with "Dynamic dock" on,
    // centred and only as wide as its tiles. The quick menu uses it too, so both docks are the same size.
    int[] dockBox(int tiles) {
        int h = tileH() + 30;
        int w = dockFit() ? Math.min(1800, Math.max(1, tiles) * tileW() + 30) : 1720; // 1800 leaves room for six full tiles
        return new int[] {(1920 - w) / 2, 910 - h, w, h};
    }

    // The dock's place. A change of width glides smoothly, always around the centre.
    void layoutDock(boolean animate) {
        boolean tiles = dockTiles();
        // Separate tiles: the dock spans the screen and its tiles end at y 950. The side padding leaves room for
        // exactly dockVisible() tiles and clips the next one away.
        int[] box = tiles ? new int[] {0, 935 - tileH(), 1920, tileH() + 30} : dockBox(dock.size()); // an empty dock still shows its plus tile
        glass.transparent = tiles;
        glass.invalidate();
        if (tiles) {
            int visible = dockCenter() ? Math.min(dockVisible(), Math.max(1, dock.size())) : dockVisible();
            int side = (px(1920) - visible * dockStepPx()) / 2;
            dockScroller.setPadding(side, 0, side, 0);
            dockScroller.setClipToPadding(true);
            dockRow.setPadding(0, px(15), 0, px(15)); // room for a focused tile to grow, inside the clip
        } else {
            // Centred dock: the scroll view keeps a narrower row on the left, so the leftover space becomes
            // padding on both sides. When the tiles don't fit, the padding goes back to the glass bar's edge.
            int pad = px(15);
            int content = Math.max(1, dock.size()) * px(tileW()); // glass tiles have no gap between them
            int extra = dockCenter() ? Math.max(0, (px(box[2]) - 2 * pad - content) / 2) : 0;
            dockScroller.setPadding(pad + extra, pad, pad + extra, pad);
            dockScroller.setClipToPadding(false);
            dockRow.setPadding(0, 0, 0, 0);
        }
        moveHint.setLayoutParams(at(0, box[1] + box[3] + 24, 1920, -2));
        boolean labelShown = !look.labelsOnFocus() && !look.labelsNever();
        int arrowY = box[1] + 15, arrowH = labelShown ? tileH() - 60 : tileH(); // level with the icon, not the name
        arrowLeft.setLayoutParams(at(10, arrowY, 50, arrowH));
        arrowRight.setLayoutParams(at(1860, arrowY, 50, arrowH));
        updateArrows();
        final FrameLayout.LayoutParams to = at(box[0], box[1], box[2], box[3]);
        if (dockAnim != null) dockAnim.cancel();
        final FrameLayout.LayoutParams now = (FrameLayout.LayoutParams) glass.getLayoutParams();
        if (!animate || glass.getWidth() == 0 || (now.width == to.width && now.leftMargin == to.leftMargin && now.height == to.height)) {
            glass.setLayoutParams(to);
            return;
        }
        final int fromWidth = now.width;
        dockAnim = ValueAnimator.ofFloat(0f, 1f);
        dockAnim.setDuration(260);
        dockAnim.setInterpolator(move.smooth);
        dockAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glass.getLayoutParams();
            int width = Math.round(fromWidth + (to.width - fromWidth) * f);
            lp.width = width;
            lp.leftMargin = Math.round((px(1920) - width) / 2f); // width is in real pixels, so the centre is too
            lp.topMargin = to.topMargin;
            lp.height = to.height;
            glass.setLayoutParams(lp);
        });
        dockAnim.start();
    }

    // Left of the first tile and right of the last one stay on the dock. Only Up leads to the buttons above.
    void fixDockEdges() {
        int n = dockRow.getChildCount();
        for (int i = 0; i < n; i++) {
            View v = dockRow.getChildAt(i);
            if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
            v.setNextFocusLeftId(i == 0 ? v.getId() : View.NO_ID);
            v.setNextFocusRightId(i == n - 1 ? v.getId() : View.NO_ID);
        }
    }

    // The apps opened from FireFrame, latest first, for the "Recently used" row of the app drawer.
    void noteRecent(String p) {
        List<String> r = new ArrayList<>();
        for (String x : prefs.getString("recent_apps", "").split(",")) if (!x.isEmpty() && !x.equals(p)) r.add(x);
        r.add(0, p);
        if (r.size() > 12) r = r.subList(0, 12);
        prefs.edit().putString("recent_apps", TextUtils.join(",", r)).apply();
    }

    void launch(final String p, String label) {
        noteRecent(p);
        // The Appstore's screens are Amazon's launcher on Fire OS 7: leave them alone until Home.
        if (p.equals(HomeService.APPSTORE)) {
            HomeService.pause(false);
            startApp(p);
            return;
        }
        // On the overlay, in the 5 seconds after Home, only Amazon's launcher can open apps right away.
        if (ctx instanceof HomeService) ((HomeService) ctx).launchThroughAmazon(label, () -> startApp(p), 0);
        else startApp(p);
    }

    void startApp(String p) {
        if (MIRROR.equals(p)) { openMirror(); return; }
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            showCaption(L.t("Couldn't open that app"));
        }
    }

    // ---- Tiles ----

    View tile(final String p, String label, int w, int h, final int where, final String folder) {
        return tile(p, label, w, h, where, folder, false);
    }

    View tile(final String p, String label, int w, int h, final int where, final String folder, boolean forceMonochrome) {
        FrameLayout t = focusTile(32, 1.04f);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(ctx);
        styleDockSurface(col);
        boolean appDefaultOverride = appUsesDefaultIcon(p);
        boolean defaultIcon = appDefaultOverride || (!forceMonochrome && "white".equals(iconMode()));
        boolean forceWhite = !appDefaultOverride && (forceMonochrome || "auto".equals(iconMode()));
        boolean inColor = !forceMonochrome && !appDefaultOverride && colorIcons(); // the preview is always white
        String logo = defaultIcon ? LOGOS.get(p) : null;
        if (HdmiPorts.TILE.equals(p)) {
            setInputIcon(icon);
            col.addView(icon, new LinearLayout.LayoutParams(px(82), px(82)));
        } else if (logo != null) {
            icon.setImageBitmap(logo(logo));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            col.addView(icon, new LinearLayout.LayoutParams(px(150), px(78)));
        } else if (inColor) { // the app's own icon, uncropped and in colour
            setAppIcon(icon, p, true);
            col.addView(icon, new LinearLayout.LayoutParams(px(w - 48), px(h - 84)));
        } else if (forceWhite) {
            setAppIcon(icon, p, false);
            col.addView(icon, new LinearLayout.LayoutParams(px(82), px(82)));
        } else { // legacy default: app's own icon with the simple monochrome filter
            setLegacyMonochromeIcon(icon, p);
            col.addView(icon, new LinearLayout.LayoutParams(px(82), px(82)));
        }
        TextView name = new TextView(ctx);
        style(name, where == DOCK ? 27 : 32, medium);
        name.setSingleLine(where != DOCK);
        if (where == DOCK) name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(label);
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(px(w - 36));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = px(forceMonochrome || where == DOCK ? 10 : 22);
        col.addView(name, nlp);
        if (forceMonochrome) {
            t.setTag(p);
            // Keep the override visible even if the app's name is long or hidden.
            TextView marker = new TextView(ctx);
            style(marker, 22, medium);
            marker.setText(L.t("Default"));
            marker.setAlpha(0.75f);
            marker.setVisibility(appDefaultOverride ? View.VISIBLE : View.INVISIBLE);
            col.addView(marker, new LinearLayout.LayoutParams(-2, -2));
        }
        FrameLayout.LayoutParams tileSurface = new FrameLayout.LayoutParams(-1,-1);
        tileSurface.setMargins(px(4),px(4),px(4),px(4));
        t.addView(col, tileSurface);
        if (where == DOCK) {
            if (look.labelsOnFocus()) { // the name shows only while the tile is selected, and the icon fills the room
                t.setTag(new Reveal(name, icon));
            } else if (look.labelsNever()) {
                name.setVisibility(View.GONE);
                icon.setScaleX(HIDDEN_LABEL_SCALE);
                icon.setScaleY(HIDDEN_LABEL_SCALE);
            }
        } else if ("off".equals(prefs.getString("drawer_labels", "on"))) {
            name.setVisibility(View.GONE); // app drawer, folders and pickers
        }

        t.setOnClickListener(v -> {
            if (where == PICK) { // choosing apps for a folder: this one goes in
                folders.pickApp(p, folder);
                return;
            }
            if (HdmiPorts.TILE.equals(p)) {
                Inputs.choose(this, v);
                return;
            }
            if (p.equals(AERIAL) || p.equals(AERIAL_RESUME)) { openScreensaver(v); return; }
            if (where == FOLDER) closeLayer(); // the folder closes as the app opens
            launch(p, label);
        });
        t.setOnLongClickListener(v -> {
            if (forceMonochrome) iconPreviewMenu(v, p, label);
            else if (where == DOCK) move.startMove(v); // holding a dock tile picks it up
            else if (where != PICK) appMenu(v, p, where, folder);
            return true;
        });
        t.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP && forceMonochrome) iconPreviewMenu(v, p, label);
            else if (e.getAction() == KeyEvent.ACTION_UP && where == DOCK) move.startMove(v); // Menu does what holding OK does
            else if (e.getAction() == KeyEvent.ACTION_UP && where != PICK) appMenu(v, p, where, folder);
            return true;
        });
        return t;
    }

    void setInputIcon(ImageView image) {
        image.setImageResource(R.drawable.inputs);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    }

    void setLegacyMonochromeIcon(ImageView image, String packageName) {
        try { image.setImageDrawable(pm.getApplicationIcon(packageName)); }
        catch (PackageManager.NameNotFoundException ignored) { return; }
        image.setColorFilter(grey());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rounded(image, 20);
        image.setTag("legacy-monochrome:" + packageName);
    }

    void setAppIcon(ImageView image, String packageName, boolean inColor) {
        try { image.setImageDrawable(pm.getApplicationIcon(packageName)); }
        catch (PackageManager.NameNotFoundException ignored) { return; }
        if (inColor) {
            image.setColorFilter(null);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setTag(null);
            roundedFit(image);
            return;
        }
        image.setColorFilter(grey());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rounded(image, 20);
        final String tag = "monochrome:" + packageName;
        image.setTag(tag);
        MonochromeIconProcessor.request(pm, packageName, result -> {
            if (!tag.equals(image.getTag()) || result == null || !result.processed()) return;
            image.setImageBitmap(result.bitmap);
            image.setColorFilter(null);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setClipToOutline(false);
            image.setOutlineProvider(null);
        });
    }

    static final float HIDDEN_LABEL_SCALE = 1.2f; // the icon grows a little when there is no name under it

    // "Labels: Only when selected". An unselected tile shows just its icon, a little larger and in the middle of
    // the tile; the selected one moves its icon up and smaller and fades its name in underneath.
    class Reveal {
        final View name, icon;
        final float shift;

        Reveal(View name, View icon) {
            this.name = name;
            this.icon = icon;
            this.shift = px(29); // half the room the name takes: the icon is moved down by this to sit in the middle
            set(false, false);
        }

        void set(boolean selected, boolean animate) {
            float a = selected ? 1f : 0f, y = selected ? 0f : shift, k = selected ? 1f : HIDDEN_LABEL_SCALE;
            if (!animate) {
                name.setAlpha(a);
                icon.setTranslationY(y);
                icon.setScaleX(k);
                icon.setScaleY(k);
                return;
            }
            name.animate().alpha(a).setDuration(selected ? 220 : 120).setStartDelay(selected ? 60 : 0).start();
            icon.animate().translationY(y).scaleX(k).scaleY(k).setDuration(220).setInterpolator(ease).start();
        }
    }

    ColorMatrixColorFilter grey() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0);
        return new ColorMatrixColorFilter(m);
    }

    View textTile(String text, int w, int h) {
        FrameLayout t = focusTile(32, 1.04f);
        TextView label = new TextView(ctx);
        style(label, 32, medium);
        label.setText(text);
        label.setGravity(Gravity.CENTER);
        t.addView(label, new FrameLayout.LayoutParams(-1, -1));
        return t;
    }

    // A thin plus, centred in its tile: the way to add apps to an open folder.
    class PlusView extends View {
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        PlusView(Context c) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(2, px(4)));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) * 0.4f;
            c.drawLine(cx - r, cy, cx + r, cy, stroke);
            c.drawLine(cx, cy - r, cx, cy + r, stroke);
        }
    }

    View plusTile() {
        FrameLayout t = focusTile(32, 1.04f);
        t.addView(new PlusView(ctx), new FrameLayout.LayoutParams(px(56), px(56), Gravity.CENTER));
        return t;
    }

    // A focusable tile: a soft glass pill fades in behind it and it lifts slightly when focused.
    FrameLayout focusTile(int radius, final float lift) {
        final FrameLayout t = new FrameLayout(ctx);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true); // TVs have no touch; this just lets focus land after adb or a reboot
        t.setClickable(true);
        if (android.os.Build.VERSION.SDK_INT>=26) t.setDefaultFocusHighlightEnabled(false);
        // The pill is the tile's background, so it never changes the tile's size.
        final GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x33FFFFFF);
        pill.setCornerRadius(px(radius));
        pill.setAlpha(0);
        t.setBackground(pill);
        final ObjectAnimator[] fading = new ObjectAnimator[1];
        t.setOnFocusChangeListener((v, has) -> {
            // A zero-width Android stroke can still draw a one-pixel hairline.
            // Clear its colour as well so only the focused tile has a border.
            pill.setStroke(has ? px(3) : 0, has ? 0xFFF3F4F6 : android.graphics.Color.TRANSPARENT);
            if (has) {
                if (t.getParent() == dockRow) { lastDock = dockRow.indexOfChild(t); lastTop = -1; }
                else { int ti = topIndex(t); if (ti >= 0) lastTop = ti; }
            }
            // Clear the old highlight immediately; delay the new one slightly during focus travel.
            if (fading[0] != null) fading[0].cancel(); // a delayed fade-in must not outlive a quick focus change
            // Detach the old background rather than fading its display list while the tile shrinks.
            // Fire TV's renderer can otherwise leave clipped edges of the old focus outline behind.
            t.setBackground(has ? pill : null);
            if (!has) pill.setAlpha(0);
            if (t.getParent() instanceof View) ((View)t.getParent()).invalidate();
            Object nm = t.getTag(); // a dock tile whose name shows only when it is selected
            if (nm instanceof Reveal) ((Reveal) nm).set(has, !(snap || !isShown()));
            if (snap || !isShown()) { // out of sight, or put in place by onShown: no fade
                pill.setAlpha(has ? 255 : 0);
                t.animate().cancel();
                t.setScaleX(has ? lift : 1);
                t.setScaleY(has ? lift : 1);
                return;
            }
            ObjectAnimator fade = ObjectAnimator.ofInt(pill, "alpha", pill.getAlpha(), has ? 255 : 0);
            fade.setDuration(has ? 140 : 70);
            fade.setStartDelay(has ? 60 : 0);
            fade.start();
            fading[0] = fade;
            t.animate().scaleX(has ? lift : 1).scaleY(has ? lift : 1).setDuration(has ? 180 : 100).setInterpolator(ease).start();
        });
        return t;
    }

    View addIcon(String asset, int x, View.OnClickListener click) {
        ImageView img = new ImageView(ctx);
        img.setImageBitmap(bitmap("ui/" + asset + ".png"));
        return addIconView(img, x, click);
    }

    View addIconView(View content, int x, View.OnClickListener click) {
        FrameLayout b = focusTile(38, 1.1f);
        b.setId(View.generateViewId());
        b.addView(content, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
        b.setOnClickListener(click);
        base.addView(b, at(x, 56, 76, 76));
        return b;
    }

    // Left of the first button and right of the last one (the night mode button comes and goes) stay in the row.
    void fixTopFocus() {
        if (moonBtn != null && homeTabs[0]!=null) { moonBtn.setNextFocusRightId(homeTabs[0].getId()); }
        for (int i=0;i<homeTabs.length;i++) if (homeTabs[i]!=null) {
            homeTabs[i].setNextFocusLeftId(i==0 && moonBtn!=null && moonBtn.getVisibility()==VISIBLE ? moonBtn.getId() : homeTabs[Math.max(0,i-1)].getId());
            homeTabs[i].setNextFocusRightId(homeTabs[Math.min(3,i+1)].getId());
        }
    }
    Bitmap logo(String name) {
        Bitmap b = logoCache.get(name);
        if (b == null) logoCache.put(name, b = bitmap("logos/" + name + ".png"));
        return b;
    }

    // ---- Menus and the app drawer ----

    interface Pick { void pick(int i); }

    void appMenu(final View anchor, final String p, int where, final String folder) {
        final List<String> items = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        final int i = dock.indexOf(p);
        if (where == DOCK) {
            items.add(L.t("Remove from Home"));
            actions.add(() -> removeFromDock(i));
        } else if (where == FOLDER) {
            items.add(L.t("Take out of folder"));
            actions.add(() -> folders.takeOut(p, folder));
        } else {
            items.add(L.t(i >= 0 ? "Remove from Home" : "Add to Home"));
            actions.add(() -> {
                if (i >= 0) {
                    dock.remove(p);
                    saveDock();
                    buildDock();
                    showCaption(L.t("Removed from Home"));
                    return;
                }
                folders.addToDockAndMove(p);
            });
        }
        if (where != FOLDER) {
            items.add(L.t("Create folder"));
            actions.add(() -> folders.createFolder(p));
        }
        if (where != DOCK && !HdmiPorts.TILE.equals(p)) {
            items.add(L.t("App info"));
            actions.add(() -> start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p))));
        }
        if (canUninstall(p)) {
            items.add(L.t("Uninstall"));
            actions.add(() -> uninstall(p));
        }
        items.add(L.t("Hide app"));
        actions.add(() -> hideApp(p));
        startWiggle(anchor);
        menu(anchor, items.toArray(new String[0]), which -> actions.get(which).run());
    }

    // ---- Dock and folders ----

    // Like the iPhone's home screen when you hold an icon: the tiles around it wiggle while its menu is open.
    void startWiggle(View anchor) {
        startWiggle(anchor, null);
    }

    void startWiggle(View anchor, View skip) {
        stopWiggle();
        if (!(anchor.getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) anchor.getParent();
        java.util.Random random = new java.util.Random();
        for (int i = 0; i < row.getChildCount(); i++) {
            View tile = row.getChildAt(i);
            if (tile == skip || !(tile instanceof FrameLayout)) continue; // headers like "Recently used" stay still
            // The icon and the name wiggle, not the soft pill behind them: that's the tile's first child.
            View target = tile instanceof FrameLayout && ((FrameLayout) tile).getChildCount() > 0 ? ((FrameLayout) tile).getChildAt(0) : tile;
            ObjectAnimator a = ObjectAnimator.ofFloat(target, View.ROTATION, -2.0f, 2.0f);
            a.setDuration(110 + random.nextInt(50));
            a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.REVERSE);
            a.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            a.setCurrentPlayTime(random.nextInt(110)); // so they don't all swing together
            a.start();
            wiggles.add(a);
            wiggling.add(target);
        }
    }

    void stopWiggle() {
        for (ObjectAnimator a : wiggles) a.cancel();
        for (View v : wiggling) v.setRotation(0);
        wiggles.clear();
        wiggling.clear();
    }

    void focusDock(int at) {
        if (at >= 0 && at < dockRow.getChildCount()) dockRow.getChildAt(at).requestFocus();
    }

    boolean canUninstall(String p) {
        return !p.equals(ctx.getPackageName()) && !p.equals(HomeService.AMAZON_HOME) && !isSystem(p);
    }

    // The standard Android dialog asks for the OK.
    void uninstall(String p) {
        if (!start(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)))) showCaption(L.t("Couldn't open that app"));
    }

    // Takes the app out of FireFrame's lists only. Its dock and folder places stay saved, so it comes back there.
    void hideApp(String p) {
        prefs.edit().putString("hidden_apps", CsvList.add(prefs.getString("hidden_apps", ""), p)).apply();
        while (!layers.isEmpty()) closeLayer(); // the drawer or folder it was opened from
        buildDock();
        showCaption(L.t("App hidden"));
    }

    // The hidden apps, as the grid of them shows: the installed ones only.
    Map<String, String> hiddenMap() {
        Map<String, String> all = installedAll(), out = new LinkedHashMap<>();
        String hidden = prefs.getString("hidden_apps", "");
        for (Map.Entry<String, String> a : all.entrySet()) if (CsvList.has(hidden, a.getKey())) out.put(a.getKey(), a.getValue());
        return out;
    }

    void openHidden(View anchor) {
        Map<String, String> hidden = hiddenMap();
        if (hidden.isEmpty()) { // checked before anything opens, so the toast shows over the settings
            Toast.makeText(ctx, L.t("No hidden apps"), Toast.LENGTH_SHORT).show();
            return;
        }
        showGrid(L.t("Hidden apps"), L.t("Press OK on an app to show it again"), hidden, PICK, HIDDEN_TOKEN, anchor);
    }

    void removeFromDock(int i) {
        if (i < 0 || i >= dock.size()) return;
        dock.remove(i);
        saveDock();
        buildDock();
        focusDock(Math.min(i, dock.size() - 1));
    }

    void openAdvancedSettings(final View anchor) {
        settings.openSettingsPage("Advanced settings", SettingsPages.SETTINGS, anchor, false);
    }

    boolean start(Intent i) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean isInstalled(String p) {
        if (HdmiPorts.TILE.equals(p)) return !Inputs.available(ctx).isEmpty();
        try { pm.getPackageInfo(p, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    // A small glass menu by the anchor. Back closes it.
    void menu(View anchor, String[] items, final Pick pick) {
        FrameLayout layer = new FrameLayout(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0202024);
        bg.setCornerRadius(px(30));
        box.setBackground(bg);
        box.setPadding(px(10), px(10), px(10), px(10));
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int which = i;
            FrameLayout row = focusTile(22, 1f);
            TextView t = new TextView(ctx);
            style(t, 28, medium);
            t.setText(items[i]);
            t.setSingleLine();
            t.setMaxWidth(px(1500));
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(px(28), px(18), px(48), px(18));
            row.addView(t, new FrameLayout.LayoutParams(-2, -2));
            row.setOnClickListener(v -> { closeLayer(); pick.pick(which); });
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            if (first == null) first = row;
        }
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.leftMargin = Math.max(px(40), Math.min(loc[0], screenW - box.getMeasuredWidth() - px(40)));
        int below = loc[1] + anchor.getHeight() + px(16);
        lp.topMargin = below + box.getMeasuredHeight() < screenH - px(40)
                ? below : Math.max(px(40), loc[1] - box.getMeasuredHeight() - px(16));
        layer.addView(box, lp);
        openLayer(layer, anchor, first);
    }

    void openDrawer(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 48, semibold);
        title.setText(showHiddenApps ? "Hidden apps" : showFavourites ? "Favourites" : "Apps");
        layer.addView(title, at(140, 54, -2, -2));
        View[] tabs = addNavigation(layer, 1);
        TextView hint = new TextView(ctx);
        style(hint, 28, medium);
        hint.setTextColor(0xFFD0D6DF);
        hint.setText("Hold OK or press Menu for app options");
        layer.addView(hint, at(140, 122, -2, -2));
        String[] filters = {"All apps", "Favourites", "Hidden apps"};
        View[] filterViews = new View[filters.length];
        int activeFilter = showHiddenApps ? 2 : showFavourites ? 1 : 0;
        for (int i = 0; i < filters.length; i++) {
            final int selected = i;
            FrameLayout filter = focusTile(18, 1f);
            weatherLabel(filter, (i == activeFilter ? "✓ " : "") + filters[i], 0, 0, 250, 62, 30, semibold,
                    i == activeFilter ? 0xFFB7DCFF : WEATHER_PRIMARY, true);
            filter.setOnClickListener(v -> {
                showFavourites = selected == 1;
                showHiddenApps = selected == 2;
                drawerFilterFocus = selected;
                closeLayer();
                openDrawer(anchor);
            });
            layer.addView(filter, at(1020 + i * 255, 132, 250, 62));
            filterViews[i] = filter;
        }

        linkControls(tabs[1], filterViews);
        tabs[1].setNextFocusDownId(filterViews[activeFilter].getId());
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(true);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(px(140), px(14), px(120), px(64));
        LinearLayout sections = new LinearLayout(ctx);
        sections.setOrientation(LinearLayout.VERTICAL);
        sections.setClipChildren(false);
        Map<String, String> apps = installedAll();
        Map<String, Map<String, String>> groups = new LinkedHashMap<>();
        for (String section : new String[] {"Streaming & entertainment", "Utilities", "Other apps"})
            groups.put(section, new LinkedHashMap<>());
        for (Map.Entry<String, String> app : apps.entrySet()) {
            String p = app.getKey();
            if (hiddenApps().contains(p) != showHiddenApps || (showFavourites && !dock.contains(p))) continue;
            String group = LOGOS.containsKey(p) || STREAMING_PACKAGES.contains(p) ? "Streaming & entertainment"
                    : UTILITY_PACKAGES.contains(p) || !isSystem(p) ? "Utilities" : "Other apps";
            groups.get(group).put(p, app.getValue());
        }
        View first = null;
        for (Map.Entry<String, Map<String, String>> group : groups.entrySet()) {
            if (group.getValue().isEmpty()) continue;
            TextView heading = new TextView(ctx);
            style(heading, 36, semibold);
            heading.setText(group.getKey());
            heading.setTextColor(0xFFE0E7F0);
            LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
            headingParams.topMargin = px(24);
            headingParams.bottomMargin = px(10);
            sections.addView(heading, headingParams);
            boolean firstGroup = first == null;
            GridLayout grid = new GridLayout(ctx);
            grid.setClipChildren(false);
            grid.setColumnCount(5);
            for (Map.Entry<String, String> app : group.getValue().entrySet()) {
                View t = tile(app.getKey(), app.getValue(), 320, 202, false);
                if (firstGroup && grid.getChildCount() < 5) t.setNextFocusUpId(filterViews[activeFilter].getId());
                View.OnFocusChangeListener originalFocus = t.getOnFocusChangeListener();
                t.setOnFocusChangeListener((v, focused) -> {
                    if (originalFocus != null) originalFocus.onFocusChange(v, focused);
                    if (focused) {
                        drawerFocusPackage = app.getKey();
                        hint.setText(showHiddenApps ? "Hold OK · Show app" : dock.contains(app.getKey())
                                ? "Hold OK · Remove from favourites" : "Hold OK · Add to favourites");
                    } else {
                        hint.setText("Hold OK or press Menu for app options");
                    }
                    v.setSelected(focused);
                });
                if (dock.contains(app.getKey()) && !showHiddenApps) {
                    TextView star = weatherLabel((FrameLayout)t, "★", 263, 6, 48, 48, 34, semibold, 0xFFFFD278, true);
                    t.setContentDescription(app.getValue() + ", favourite");
                }
                if (app.getKey().equals(drawerFocusPackage)) first = t;
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = px(320);
                lp.height = px(202);
                lp.setMargins(px(4), px(4), px(4), px(4));
                grid.addView(t, lp);
                if (first == null) first = t;
            }
            sections.addView(grid);
        }
        if (first == null) {
            TextView empty = new TextView(ctx);
            style(empty, 30, medium);
            empty.setText(showHiddenApps ? "No hidden apps" : showFavourites ? "No favourite apps" : "No apps available");
            sections.addView(empty);
            first = filterViews[activeFilter];
        }
        sv.addView(sections);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = px(210);
        layer.addView(sv, slp);
        if (drawerFilterFocus >= 0) first = filterViews[drawerFilterFocus];
        drawerFilterFocus = -1;
        openLayer(layer, anchor, first);
    }

    View gridTile(GridLayout grid, String p, String label, int where, String folder) {
        return gridTile(grid, p, label, where, folder, false);
    }

    View gridTile(GridLayout grid, String p, String label, int where, String folder, boolean forceMonochrome) {
        View t = tile(p, label, 270, 196, where, folder, forceMonochrome);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = px(270);
        lp.height = px(196);
        lp.setMargins(px(5), px(5), px(5), px(5));
        grid.addView(t, lp);
        return t;
    }

    // A line of small text across the whole grid, to name a group of apps.
    void gridHeader(GridLayout grid, String text) {
        TextView h = new TextView(ctx);
        style(h, 24, medium);
        h.setAlpha(0.6f);
        h.setText(text);
        h.setPadding(px(10), px(14), 0, px(4));
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 6));
        lp.width = px(1650);
        grid.addView(h, lp);
    }

    // A full screen grid of apps: the app drawer, or the inside of a folder.
    void showGrid(String titleText, String hintText, Map<String, String> apps, int where, String folder, View anchor) {
        showGrid(titleText, hintText, apps, where, folder, anchor, false);
    }

    void showIconProcessingPreview(View anchor) {
        Map<String, String> apps = installed();
        apps.remove(HdmiPorts.TILE); // FireFrame draws this icon itself
        showGrid(L.t("Icon processing preview"),
                L.t("Hold OK or press Menu to switch between white and default icons."),
                apps, DRAWER, null, anchor, true);
    }

    void iconPreviewMenu(View anchor, String packageName, String label) {
        boolean overridden = appUsesDefaultIcon(packageName);
        String action = overridden ? "Use White (Beta) for this app" : "Revert to default app icon";
        menu(anchor, new String[] {L.t(action)}, which -> {
            setAppDefaultIcon(packageName, !overridden);
            // Update both copies if the app is also in Recents. Keep the same scroll position and focus.
            GridLayout grid = (GridLayout) anchor.getParent();
            for (int i = 0; i < grid.getChildCount(); i++) {
                View old = grid.getChildAt(i);
                if (!packageName.equals(old.getTag())) continue;
                View updated = tile(packageName, label, 270, 196, DRAWER, null, true);
                grid.removeViewAt(i);
                grid.addView(updated, i, old.getLayoutParams());
                if (old == anchor) updated.requestFocus();
            }
        });
    }

    void showGrid(String titleText, String hintText, Map<String, String> apps, int where, String folder, View anchor, boolean forceMonochrome) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 48, semibold);
        title.setText(titleText);
        layer.addView(title, at(140, 64, -2, -2));
        TextView hint = new TextView(ctx);
        style(hint, 24, medium);
        hint.setAlpha(0.6f);
        hint.setText(hintText);
        layer.addView(hint, at(140, 136, -2, -2));

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(px(110), px(20), px(110), px(80));
        GridLayout grid = new GridLayout(ctx);
        grid.setClipChildren(false);
        grid.setColumnCount(6);
        View first = null;
        List<String> recent = new ArrayList<>();
        if (where == DRAWER && "on".equals(prefs.getString("recent", "on"))) {
            for (String r : prefs.getString("recent_apps", "").split(",")) if (apps.containsKey(r) && recent.size() < 6) recent.add(r);
        }
        if (!recent.isEmpty()) gridHeader(grid, L.t("Recently used"));
        for (String r : recent) {
            View t = gridTile(grid, r, apps.get(r), where, folder, forceMonochrome);
            if (first == null) first = t;
        }
        if (!recent.isEmpty()) gridHeader(grid, L.t("All apps"));
        for (Map.Entry<String, String> a : apps.entrySet()) {
            View t = gridTile(grid, a.getKey(), a.getValue(), where, folder, forceMonochrome);
            if (first == null) first = t;
        }
        if (where == FOLDER) { // the way to put more apps in
            View add = plusTile();
            add.setOnClickListener(v -> folders.openPicker(folder, v));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = px(270);
            lp.height = px(196);
            lp.setMargins(px(5), px(5), px(5), px(5));
            grid.addView(add, lp);
            if (first == null) first = add;
        }
        sv.addView(grid);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = px(190);
        layer.addView(sv, slp);
        openLayer(layer, anchor, first);
    }

    // Layers stack over the home screen; only the top one can take focus.
    void openLayer(ViewGroup layer, View returnFocus, View focus) {
        layer.setTag(returnFocus);
        layer.setClickable(true);
        top().setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        layers.add(layer);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        nightScrim.bringToFront();
        layer.setAlpha(0);
        layer.animate().alpha(1).setDuration(140).start();
        if (focus != null) focus.requestFocus();
    }

    void closeLayer() {
        stopWiggle();
        ViewGroup layer = layers.remove(layers.size() - 1);
        if (layer == hud.hudLayer) { // the quick menu was closed (Back, or Home): Amazon's menu under it goes too
            hud.hudLayer = null;
            if (ctx instanceof HomeService) HomeService.hudClosed(-1);
        }
        root.removeView(layer);
        top().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        View back = (View) layer.getTag();
        if (back != null && !back.isAttachedToWindow() && back.getTag() instanceof String) back = top().findViewWithTag(back.getTag());
        if (back != null && back.isAttachedToWindow() && back.isShown()) back.requestFocus();
        else if (layers.isEmpty() && dockRow.getChildCount() > 0) dockRow.getChildAt(0).requestFocus();
        if (layers.isEmpty()) { // the settings are closed: the update rows start again from the version
            settings.pageRedraws.clear();
            settings.checkStatus = settings.installStatus = null;
        }
        if (layers.isEmpty() && appsChanged) buildDock();
        if (layers.isEmpty() && (ctx instanceof HomeService || ctx instanceof HomeWatcher)) HomeService.menusClosed();
    }

    ViewGroup top() {
        return layers.isEmpty() ? base : layers.get(layers.size() - 1);
    }

    private View[] addNavigation(FrameLayout parent, int active) {
        String[] names = {"Home", "Apps", "Sports", "Settings"};
        View[] tabs = new View[names.length];
        for (int i = 0; i < names.length; i++) {
            final int selected = i;
            FrameLayout tab = focusTile(22, 1f);
            tab.setId(View.generateViewId());
            TextView label = weatherLabel(tab, names[i], 0, 0, 208, 72, 34, semibold,
                    i == active ? 0xFFF3F4F6 : 0xFFCAD2DD, true);
            if (i == active) {
                View indicator = new View(ctx);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFFB7DCFF);
                bg.setCornerRadius(px(3));
                indicator.setBackground(bg);
                tab.addView(indicator, at(38, 68, 132, 5));
            }
            tab.setContentDescription(names[i] + (i == active ? ", selected" : ""));
            tab.setOnClickListener(v -> selectTab(selected));
            parent.addView(tab, at(952 + i * 214, 55, 208, 76));
            tabs[i] = tab;
            if (parent == base) homeTabs[i] = tab;
        }
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setNextFocusLeftId(tabs[Math.max(0, i-1)].getId());
            tabs[i].setNextFocusRightId(tabs[Math.min(tabs.length-1, i+1)].getId());
        }
        return tabs;
    }

    private void linkControls(View activeTab, View[] controls) {
        for (int i = 0; i < controls.length; i++) {
            View control = controls[i];
            if (control.getId() == View.NO_ID) control.setId(View.generateViewId());
            control.setNextFocusUpId(activeTab.getId());
        }
        for (int i = 0; i < controls.length; i++) {
            controls[i].setNextFocusLeftId(controls[Math.max(0, i - 1)].getId());
            controls[i].setNextFocusRightId(controls[Math.min(controls.length - 1, i + 1)].getId());
        }
        activeTab.setNextFocusDownId(controls[0].getId());
    }

    private void selectTab(int index) {
        while (!layers.isEmpty()) closeLayer();
        if (index == 0) {
            if (dockRow.getChildCount() > 0) dockRow.getChildAt(Math.min(lastDock, dockRow.getChildCount()-1)).requestFocus();
        } else if (index == 1) {
            showHiddenApps = false;
            showFavourites = false;
            openDrawer(homeTabs[index]);
        } else if (index == 2) openSportsDrawer(homeTabs[index]);
        else openSettingsMenu(homeTabs[index]);
    }

    private TextView homeLabel(int x, int y, int size) {
        TextView label = new TextView(ctx);
        style(label, size, medium);
        label.setTextColor(WEATHER_PRIMARY);
        label.setShadowLayer(px(10), 0, px(2), 0xA0000000);
        base.addView(label, at(x, y, -2, -2));
        return label;
    }

    private void buildWeatherWidget() {
        FrameLayout surface = new GlassView(this, 28, 0xD017202A);
        weatherSurface = surface;
        base.addView(surface, at(112, 218, 640, 320));
        FrameLayout card = focusTile(28, 1.01f);
        weatherCard = card;
        base.addView(card, at(112, 218, 640, 320));
        card.setOnClickListener(v -> openForecast(v));
        card.setContentDescription("Weather forecast");
        weatherCity = weatherLabel(card, WeatherLocation.load(ctx).city, 26, 15, 370, 36, 30, semibold, WEATHER_PRIMARY, false);
        weatherCity.setSingleLine(true);
        weatherCity.setEllipsize(TextUtils.TruncateAt.END);
        weatherLabel(card, "Forecast ›", 450, 15, 164, 36, 28, medium, 0xFFB7DCFF, true);
        weatherIcon = weatherImage(card, 26, 42, 88);
        weatherTemperature = weatherLabel(card, "", 128, 48, 200, 74, 54, semibold, WEATHER_PRIMARY, false);
        weatherTemperature.setFontFeatureSettings("tnum");
        weatherCondition = weatherLabel(card, "Loading weather…", 285, 58, 325, 50, 25, medium, 0xFFD0D6DF, false);
        weatherCondition.setMaxLines(2);
        weatherCalendarStatus = weatherLabel(card, "", 285, 102, 325, 22, 18, medium, 0xFFFFD278, false);
        View divider = new View(ctx);
        divider.setBackgroundColor(0x35FFFFFF);
        card.addView(divider, at(26, 126, 588, 1));
        for (int day = 0; day < forecastDays.length; day++) {
            int x = 25 + day * 196;
            forecastDays[day] = weatherLabel(card, "", x, 136, 196, 34, 30, semibold, WEATHER_PRIMARY, true);
            forecastHolidays[day] = weatherLabel(card, "", x, 166, 196, 24, 23, medium, WEATHER_HOLIDAY, true);
            forecastHolidays[day].setSingleLine(true);
            forecastHolidays[day].setEllipsize(TextUtils.TruncateAt.END);
            forecastIcons[day] = weatherImage(card, x + 52, 190, 92);
            forecastTemperatures[day] = weatherLabel(card, "", x, 280, 196, 38, 32, semibold, WEATHER_PRIMARY, true);
            forecastTemperatures[day].setFontFeatureSettings("tnum");
        }
    }

    private void openForecast(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, WeatherLocation.load(ctx).description(), 140, 65, 1500, 65, 44, semibold, WEATHER_PRIMARY, false);
        LocalWeather.Reading reading = weatherReading;
        if (reading == null) {
            weatherLabel(layer, "Weather unavailable", 140, 146, 1500, 70, 38, medium, WEATHER_PRIMARY, false);
        } else {
            ImageView currentIcon = weatherImage(layer, 140, 136, 88);
            setWeatherImage(currentIcon, reading.icon);
            currentIcon.setContentDescription(reading.condition);
            weatherLabel(layer, reading.temperature, 250, 146, 300, 70, 50, semibold, WEATHER_PRIMARY, false);
            if (reading.condition.contains("Cached"))
                weatherLabel(layer, "Cached forecast", 560, 146, 600, 70, 26, medium, 0xFFFFD278, false);
        }
        for (int i=0; reading != null && i<reading.forecast.size(); i++) {
            LocalWeather.Day day = reading.forecast.get(i);
            int x = 140 + i * 236;
            FrameLayout panel = new GlassView(this, 24, 0xD017202A);
            layer.addView(panel, at(x, 265, 224, 370));
            int color = day.holiday != null || day.weekday == Calendar.SUNDAY ? WEATHER_HOLIDAY
                    : day.weekday == Calendar.SATURDAY ? WEATHER_SATURDAY : WEATHER_PRIMARY;
            weatherLabel(panel, day.label, 12, 24, 200, 50, 30, semibold, color, true);
            TextView holiday = weatherLabel(panel, day.holiday == null ? "" : day.holiday, 12, 84, 200, 65, 28, medium, color, true);
            holiday.setMaxLines(2);
            ImageView icon = weatherImage(panel, 44, 148, 136);
            setWeatherImage(icon, day.icon);
            icon.setContentDescription(day.condition);
            weatherLabel(panel, day.highLow, 10, 300, 204, 50, 32, semibold, WEATHER_PRIMARY, true);
        }
        View location = textTile("Change location", 320, 70);
        layer.addView(location, at(140, 710, 320, 70));
        location.setOnClickListener(v -> { HomeService.pause(false); start(new Intent(ctx, WeatherLocationActivity.class)); });
        openLayer(layer, anchor, location);
    }

    private void buildSportsWidget() {
        sportsGlass = new GlassView(this, 28, 0xD017202A);
        base.addView(sportsGlass, at(948, 218, 860, 212));
        sportsCard = new FrameLayout(ctx);
        base.addView(sportsCard, at(948, 218, 860, 212));
        featuredStatus = weatherLabel(sportsCard, "", 30, 18, 620, 35, 30, semibold, 0xFFFFD278, false);
        FrameLayout more = focusTile(18, 1f);
        sportsMore = weatherLabel(more, "Sports ›", 8, 0, 174, 42, 28, medium, 0xFFD0D6DF, true);
        sportsCard.addView(more, at(650, 12, 190, 42));
        more.setOnClickListener(v -> openSportsDrawer(v));
        FrameLayout watch = focusTile(22, 1.01f);
        sportsWatch = watch;
        featuredName = weatherLabel(watch, "", 12, 0, 800, 82, 36, semibold, WEATHER_PRIMARY, false);
        featuredName.setMaxLines(2);
        featuredName.setEllipsize(TextUtils.TruncateAt.END);
        featuredAction = weatherLabel(watch, "", 12, 82, 800, 52, 30, semibold, 0xFFB7DCFF, false);
        sportsCard.addView(watch, at(18, 62, 824, 140));
        watch.setOnClickListener(v -> {
            SportsFeed.Event event = featuredEvent;
            Provider provider = confirmedProvider(event);
            if (provider != null) openWatchAction(provider, event);
        });
        watch.setOnLongClickListener(v -> { openSportsDrawer(v); return true; });
        sportsCard.setVisibility(GONE);
        sportsGlass.setVisibility(GONE);
    }

    private void showSports(List<SportsFeed.Event> all) {
        sportsEvents = all;
        List<SportsFeed.Event> visible = SportsFeed.home(ctx, all);
        visible.removeIf(event -> confirmedProvider(event) == null);
        boolean show = SportsFeed.widgetEnabled(ctx) && !visible.isEmpty();
        if (!show && sportsCard.hasFocus() && dockRow != null && dockRow.getChildCount() > 0) {
            dockRow.getChildAt(Math.min(lastDock, dockRow.getChildCount()-1)).requestFocus();
        }
        sportsGlass.setVisibility(show ? VISIBLE : GONE);
        sportsCard.setVisibility(show ? VISIBLE : GONE);
        featuredEvent = show ? visible.get(0) : null;
        if (show) {
            long now = System.currentTimeMillis();
            Provider provider = confirmedProvider(featuredEvent);
            featuredStatus.setText("● " + featuredEvent.when(now) + "  ·  " + SportsFeed.label(featuredEvent.category));
            featuredStatus.setTextColor(featuredEvent.live(now) ? 0xFFFF9B91 : 0xFFFFD278);
            featuredName.setText(featuredEvent.title);
            boolean uncertain = provider == Provider.IPTV;
            String action = watchLabel(provider, featuredEvent);
            featuredAction.setText(uncertain ? uncertainAvailability(action) : action);
            sportsWatch.setContentDescription(featuredEvent.title + ", " + featuredStatus.getText() + ", " + featuredAction.getText()
                    + (uncertain ? ", Availability in Germany unconfirmed" : ""));
            sportsMore.setText(visible.size() > 1 ? "+"+(visible.size()-1)+" more ›" : "Sports ›");
        }
        if (sportsDrawer != null && sportsDrawer.isAttachedToWindow() && top() == sportsDrawer) refreshSportsSchedule();
    }

    private CharSequence uncertainAvailability(String label) {
        android.text.SpannableString text = new android.text.SpannableString(label);
        text.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFD278), 0, 1,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private LinearLayout sportsScheduleRows;
    private TextView sportsScheduleStatus;
    private String sportsScheduleKey;
    private boolean watchableSportsOnly = true;
    private TextView sportsFilterLabel, sportsAllLabel;
    private View sportsWatchFilter, sportsUpcomingFilter;

    private void openSportsDrawer(View anchor) {
        watchableSportsOnly = true;
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 48, semibold);
        title.setText("Sports");
        layer.addView(title, at(140, 55, -2, -2));
        View[] tabs = addNavigation(layer, 2);
        sportsScheduleStatus = new TextView(ctx);
        style(sportsScheduleStatus, 28, medium);
        sportsScheduleStatus.setTextColor(0xFFD0D6DF);
        layer.addView(sportsScheduleStatus, at(140, 123, 760, 72));
        View preferences = textTile("Preferences", 270, 70);
        preferences.setOnClickListener(v -> openSportsPreferences(v));
        layer.addView(preferences, at(1510, 132, 270, 64));
        FrameLayout filter = focusTile(18, 1f);
        FrameLayout all = focusTile(18, 1f);
        sportsFilterLabel = weatherLabel(filter, "", 0, 0, 200, 64, 30, semibold, WEATHER_PRIMARY, true);
        sportsAllLabel = weatherLabel(all, "", 0, 0, 350, 64, 30, semibold, WEATHER_PRIMARY, true);
        updateSportsFilterLabels();
        filter.setOnClickListener(v -> setSportsFilter(true));
        all.setOnClickListener(v -> setSportsFilter(false));
        layer.addView(filter, at(920, 132, 200, 64));
        layer.addView(all, at(1130, 132, 350, 64));
        linkControls(tabs[2], new View[] {filter, all, preferences});
        sportsWatchFilter = filter;
        sportsUpcomingFilter = all;
        ScrollView scroll = new ScrollView(ctx);
        scroll.setPadding(px(140), px(12), px(140), px(60));
        scroll.setClipToPadding(false);
        sportsScheduleRows = new LinearLayout(ctx);
        sportsScheduleRows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(sportsScheduleRows);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.topMargin = px(210);
        layer.addView(scroll, lp);
        sportsDrawer = layer;
        sportsScheduleKey = null;
        refreshSportsSchedule();
        openLayer(layer, anchor, filter);
        SportsFeed.update(ctx, sportsListener);
    }

    private void updateSportsFilterLabels() {
        sportsFilterLabel.setText(watchableSportsOnly ? "✓ Watch" : "Watch");
        sportsAllLabel.setText(watchableSportsOnly ? "Upcoming Events" : "✓ Upcoming Events");
        sportsFilterLabel.setTextColor(watchableSportsOnly ? 0xFFB7DCFF : WEATHER_PRIMARY);
        sportsAllLabel.setTextColor(watchableSportsOnly ? WEATHER_PRIMARY : 0xFFB7DCFF);
    }

    private void setSportsFilter(boolean onlyWatchable) {
        watchableSportsOnly = onlyWatchable;
        updateSportsFilterLabels();
        sportsScheduleKey = null;
        refreshSportsSchedule();
    }

    private void refreshSportsSchedule() {
        List<SportsFeed.Event> upcoming = SportsFeed.upcoming(ctx, sportsEvents, 7 * SportsFeed.DAY);
        List<SportsFeed.Event> future = SportsFeed.upcoming(ctx, sportsEvents, 700 * SportsFeed.DAY);
        if (watchableSportsOnly) {
            upcoming.removeIf(event -> confirmedProvider(event) == null);
            future.removeIf(event -> confirmedProvider(event) == null);
        }
        // Beyond this week, show the next event per sport and the next Iran event where supplied.
        List<SportsFeed.Event> later = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> seenIran = new HashSet<>();
        long now = System.currentTimeMillis();
        for (SportsFeed.Event event : future) {
            if (event.start <= now + 7 * SportsFeed.DAY) continue;
            boolean nextCategory = seen.add(event.category);
            boolean nextIran = event.iran && seenIran.add(event.category);
            if (nextCategory || nextIran) later.add(event);
        }
        String status = watchableSportsOnly ? "German time · OK to watch · Menu for channels" : "German time · OK for event details";
        if (!SportsFeed.hasFetched()) status = sportsEvents.isEmpty() ? "Updating schedules…" : "Saved schedule · German time";
        else if (SportsFeed.partial()) status = "Some schedules unavailable · German time";
        sportsScheduleStatus.setText(status);
        StringBuilder key = new StringBuilder().append(SportsFeed.hasFetched()).append(SportsFeed.partial()).append(watchableSportsOnly);
        for (SportsFeed.Event event : upcoming) key.append(event.id).append(sportsMeta(event, now)).append(event.iptvChannels).append(event.listingCheckedAt);
        for (SportsFeed.Event event : later) key.append(event.id).append(event.start);
        if (key.toString().equals(sportsScheduleKey)) return;
        sportsScheduleKey = key.toString();
        View focusedView = findFocus();
        Object focusedTag = focusedView == null ? null : focusedView.getTag();
        boolean restoreRowFocus = false;
        for (android.view.ViewParent parent = focusedView == null ? null : focusedView.getParent(); parent != null; parent = parent.getParent())
            if (parent == sportsScheduleRows) { restoreRowFocus = true; break; }
        sportsScheduleRows.removeAllViews();
        List<SportsFeed.Event> live = new ArrayList<>(), soon = new ArrayList<>(), scheduled = new ArrayList<>();
        for (SportsFeed.Event event : upcoming) {
            if (event.live(now)) live.add(event);
            else if (event.soon(now)) soon.add(event);
            else if (event.timed && event.start <= now && event.watchable()) scheduled.add(event);
        }
        if (!live.isEmpty()) {
            addSportsHeading("● Live now", 0xFFFFB3AA);
            for (SportsFeed.Event event : live) addSportsRow(event, now, focusedTag);
        }
        if (!soon.isEmpty()) {
            addSportsHeading("Starts within 30 minutes", 0xFFFFD278);
            for (SportsFeed.Event event : soon) addSportsRow(event, now, focusedTag);
        }
        if (!scheduled.isEmpty()) {
            addSportsHeading("Scheduled now · live status unconfirmed", 0xFFE0E7F0);
            for (SportsFeed.Event event : scheduled) addSportsRow(event, now, focusedTag);
        }
        upcoming.removeAll(live); upcoming.removeAll(soon); upcoming.removeAll(scheduled);
        if (!upcoming.isEmpty()) {
            addSportsHeading("Next 7 days", 0xFFB7DCFF);
            for (SportsFeed.Event event : upcoming) addSportsRow(event, now, focusedTag);
        } else if (live.isEmpty() && soon.isEmpty() && scheduled.isEmpty()) {
            addSportsNote(!SportsFeed.hasFetched() && sportsEvents.isEmpty() ? "Loading schedules…"
                    : watchableSportsOnly ? "No available broadcasts yet · select Upcoming Events to see the schedule"
                    : "No upcoming events in your selected sports");
        }
        if (!later.isEmpty()) {
            addSportsHeading("Later events", 0xFFDCE4EF);
            for (SportsFeed.Event event : later) addSportsRow(event, now, focusedTag);
        }
        if (providerEnabled(Provider.IPTV) && isInstalled(ImdConnect.PACKAGE))
            addStreamingRow(sportsScheduleRows, "Open SportsHub", this::openIptvSports);
        FrameLayout sources = focusTile(18, 1f);
        weatherLabel(sources, "Schedule sources  ›", 24, 0, 1000, 64, 28, medium, 0xFFD0D6DF, false);
        sources.setOnClickListener(this::openSportsSources);
        sportsScheduleRows.addView(sources, new LinearLayout.LayoutParams(-1, px(64)));
        if (restoreRowFocus) {
            View restore = focusedTag == null ? null : sportsScheduleRows.findViewWithTag(focusedTag);
            if (restore != null) restore.requestFocus();
            else for (int i=0;i<sportsScheduleRows.getChildCount();i++) {
                View child=sportsScheduleRows.getChildAt(i);
                if (child.isFocusable()) { child.requestFocus(); break; }
            }
        }
    }

    private void openSportsSources(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, "Schedule sources", 140, 55, 1640, 70, 48, semibold, WEATHER_PRIMARY, false);
        weatherLabel(layer, "Fixtures · OpenLigaDB (ODbL), ESPN, TheSportsDB", 140, 160, 1640, 70, 34, medium, WEATHER_PRIMARY, false);
        weatherLabel(layer, "Broadcast listings · ARD, FotMob, Varzesh3 (daily)", 140, 240, 1640, 70, 34, medium, WEATHER_PRIMARY, false);
        weatherLabel(layer, "Federation calendars and viewing availability may change.", 140, 320, 1640, 70, 32, medium, 0xFFD0D6DF, false);
        View back = textTile("Back", 300, 80);
        layer.addView(back, at(140, 430, 300, 80));
        back.setOnClickListener(v -> closeLayer());
        openLayer(layer, anchor, back);
    }

    private void addSportsHeading(String text, int color) {
        TextView heading = new TextView(ctx);
        style(heading, 36, semibold);
        heading.setTextColor(color);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setText(text);
        heading.setPadding(px(24), 0, px(24), 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF293747);
        background.setCornerRadius(px(12));
        heading.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(68));
        params.topMargin = px(24);
        params.bottomMargin = px(12);
        sportsScheduleRows.addView(heading, params);
    }

    private void addSportsNote(String text) {
        TextView note = new TextView(ctx);
        style(note, 26, medium);
        note.setTextColor(0xFFDCE4EF);
        note.setText(text);
        note.setPadding(px(24), px(18), px(24), px(18));
        sportsScheduleRows.addView(note);
    }

    private void addRowSurface(FrameLayout row, int color, int radius) {
        View surface = new View(ctx);
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(px(radius));
        surface.setBackground(background);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1);
        params.setMargins(px(5), px(5), px(5), px(5));
        row.addView(surface, params);
    }

    private void addSportsRow(SportsFeed.Event event, long now, Object focusedTag) {
        FrameLayout row = focusTile(22, 1f);
        row.setTag(event.id);
        if (sportsScheduleRows.getChildCount() == 1) {
            View filter = watchableSportsOnly ? sportsWatchFilter : sportsUpcomingFilter;
            if (filter != null) row.setNextFocusUpId(filter.getId());
        }
        addRowSurface(row, 0xFF24303D, 16);
        TextView title = weatherLabel(row, event.title, 24, 9, 1040, 54, 36, semibold, WEATHER_PRIMARY, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        TextView detail = weatherLabel(row, event.meta(now, SportsFeed.spoilerFree(ctx), false) + (confirmedProvider(event) == null ? iptvUnavailableLabel(event) : ""),
                24, 63, 1040, 44, 30, medium, event.live(now) ? 0xFFFFB3AA : event.soon(now) ? 0xFFFFD278 : 0xFFE0E7F0, false);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        Provider provider = confirmedProvider(event);
        if (provider != null) {
            String action = provider == Provider.IPTV ? iptvWatchLabel(iptvChannel(event)) : "▶ " + provider.label;
            String pkg = providerPackage(provider);
            if (pkg != null) {
                ImageView icon = new ImageView(ctx);
                try { icon.setImageDrawable(pm.getApplicationIcon(pkg)); } catch (PackageManager.NameNotFoundException ignored) {}
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                rounded(icon, 10);
                row.addView(icon, at(1080, 30, 58, 58));
            }
            TextView viewing = weatherLabel(row, action, pkg == null ? 1080 : 1150, 9, pkg == null ? 530 : 460, 100, 30, semibold,
                    provider == Provider.IPTV ? 0xFFFFD278 : 0xFFB7DCFF, false);
            viewing.setSingleLine(true);
            viewing.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            weatherLabel(row, event.watchable() ? "Schedule only" : event.when(now), 1150, 9, 460, 100, 30, medium, 0xFFDCE4EF, false);
        }
        row.setContentDescription(event.title + ", " + sportsMeta(event, now));
        row.setOnClickListener(v -> {
            if (provider != null && watchableSportsOnly) openWatchAction(provider, event);
            else openViewingOptions(v, event);
        });
        row.setOnLongClickListener(v -> { openViewingOptions(v, event); return true; });
        row.setOnKeyListener((v, key, keyEvent) -> {
            if (key != KeyEvent.KEYCODE_MENU) return false;
            if (keyEvent.getAction() == KeyEvent.ACTION_UP) openViewingOptions(v, event);
            return true;
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(120));
        params.bottomMargin = px(10);
        sportsScheduleRows.addView(row, params);
        if (event.id.equals(focusedTag)) row.requestFocus();
    }

    private enum Provider {
        PRIME("Prime Video", "Included with Prime · ARD/ZDF live TV", true, "https://www.primevideo.com/-/de_DE/livetv", "com.amazon.firebat", "com.amazon.amazonvideo.livingroom"),
        ARD("ARD Mediathek", "Free · additional online streams", true, "https://www.ardmediathek.de/sport", "de.swr.ard.avp.mobile.android.amazon"),
        ZDF("ZDF", "Free · additional online streams", true, "https://www.zdf.de/sport", "com.zdf.android.mediathek"),
        IPTV("IMD TV", "Your channels · scheduled coverage", true, "https://www.free-codecs.com/app/iptv-finder/playlist/?c=ir", "org.imdtv.iptvtv.fireframe", "org.imdtv.iptvtv"),
        EUROVISION("Eurovision Sport", "Free · check coverage", true, "https://eurovisionsport.com/en"),
        SPORTDEUTSCHLAND("Sportdeutschland.TV", "Free and paid", false, "https://sportdeutschland.tv/"),
        VOLLEYBALL("Volleyball World", "Viewing schedule", false, "https://www.volleyballworld.com/"),
        SKY("Sky / WOW", "Extra subscription", false, "https://www.sky.de/sport/rechte"),
        DAZN("DAZN", "Extra subscription", false, "https://www.dazn.com/de-DE/home", "com.dazn");

        final String label, description, url;
        final boolean defaultEnabled;
        final String[] packages;
        Provider(String label, String description, boolean defaultEnabled, String url, String... packages) {
            this.label = label;
            this.description = description;
            this.defaultEnabled = defaultEnabled;
            this.url = url;
            this.packages = packages;
        }
        String key() { return "streaming_" + name(); }
    }

    private boolean providerEnabled(Provider provider) {
        return prefs.getBoolean(provider.key(), provider.defaultEnabled);
    }

    private String providerPackage(Provider provider) {
        Map<String, String> apps = installed();
        for (String p : provider.packages) if (apps.containsKey(p)) return p;
        for (Map.Entry<String, String> app : apps.entrySet()) {
            String label = app.getValue().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
            String expected = provider.label.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (label.equals(expected) || (provider == Provider.SKY && label.equals("wow"))) return app.getKey();
        }
        return null;
    }

    private Provider confirmedProvider(SportsFeed.Event event) {
        if (event == null || !event.watchable()) return null;
        String broadcaster = event.broadcaster.toLowerCase(java.util.Locale.ROOT);
        boolean ardOnline = "ARD Sportschau".equals(event.source) || broadcaster.contains("ard mediathek");
        boolean linear = false;
        boolean ard = ardOnline;
        boolean zdf = false;
        boolean prime = false;
        boolean sky = false;
        boolean dazn = false;
        for (String raw : broadcaster.split("\\|")) {
            String name = raw.trim();
            if (Arrays.asList("das erste", "das erste hd", "ard", "zdf", "zdf hd").contains(name)) {
                linear = true;
                ard |= name.contains("ard") || name.contains("erste");
                zdf |= name.contains("zdf");
            }
            prime |= Arrays.asList("prime video", "amazon prime video", "amazon prime").contains(name);
            zdf |= name.contains("zdf");
            sky |= name.contains("sky") || name.equals("wow");
            dazn |= name.contains("dazn");
        }
        if (providerEnabled(Provider.PRIME) && (prime || linear)) return Provider.PRIME;
        if (providerEnabled(Provider.ARD) && ard) return Provider.ARD;
        if (providerEnabled(Provider.ZDF) && zdf) return Provider.ZDF;
        if (providerEnabled(Provider.IPTV) && !iptvChannel(event).isEmpty() && providerPackage(Provider.IPTV) != null
                && IptvAvailability.check(ctx, iptvChannel(event), iptvAvailabilityChanged).state == IptvAvailability.State.AVAILABLE)
            return Provider.IPTV;
        if (providerEnabled(Provider.SKY) && sky) return Provider.SKY;
        if (providerEnabled(Provider.DAZN) && dazn) return Provider.DAZN;
        return null;
    }

    private List<String> iptvChannels(SportsFeed.Event event) {
        return event != null && event.watchable() && event.listingValid(System.currentTimeMillis())
                ? event.iptvChannels : java.util.Collections.emptyList();
    }

    private String iptvChannel(SportsFeed.Event event) {
        List<String> channels = iptvChannels(event);
        for (String channel : channels)
            if (IptvAvailability.check(ctx, channel, iptvAvailabilityChanged).state == IptvAvailability.State.AVAILABLE) return channel;
        return channels.isEmpty() ? "" : channels.get(0);
    }

    private String iptvWatchLabel(String channel) {
        return isInstalled(ImdConnect.PACKAGE) ? "⚠ Watch " + channel : "⚠ Find " + channel + " in IMD TV";
    }

    private void rememberSportsReturn() {
        boolean sports = sportsDrawer != null && sportsDrawer.isAttachedToWindow();
        prefs.edit().putLong("sportsReturnUntil", sports ? System.currentTimeMillis()+12*SportsFeed.DAY/24 : 0)
                .putBoolean("sportsReturnWatch", watchableSportsOnly).apply();
    }

    void restoreSportsReturn() {
        long until=prefs.getLong("sportsReturnUntil",0);
        if (until==0) return;
        boolean watch=prefs.getBoolean("sportsReturnWatch",true);
        prefs.edit().remove("sportsReturnUntil").apply();
        if (until<System.currentTimeMillis()) return;
        if (sportsDrawer==null || !sportsDrawer.isAttachedToWindow()) openSportsDrawer(null);
        setSportsFilter(watch);
    }

    private void openIptvChannel(SportsFeed.Event event, String channel) {
        if (!iptvChannels(event).contains(channel)) { showCaption("This broadcast listing has expired"); return; }
        if (IptvAvailability.check(ctx, channel, iptvAvailabilityChanged).state != IptvAvailability.State.AVAILABLE) {
            showCaption("Channel unavailable · try another listed channel"); return;
        }
        Intent connect = ImdConnect.channel(channel);
        if (connect != null && isInstalled(ImdConnect.PACKAGE)) {
            LocalPlaylists.start(ctx);
            rememberSportsReturn();
            HomeService.pause(false);
            if (start(connect)) return;
        }
        String app = isInstalled("org.imdtv.iptvtv") ? "org.imdtv.iptvtv" : providerPackage(Provider.IPTV);
        if (app != null) { launch(app, "IMD TV"); android.widget.Toast.makeText(ctx, "Select " + channel + " in IMD TV", android.widget.Toast.LENGTH_LONG).show(); }
        else showCaption("IMD TV is not installed");
    }

    private void openIptvSports() {
        rememberSportsReturn();
        LocalPlaylists.start(ctx);
        if (isInstalled(ImdConnect.PACKAGE) && start(ImdConnect.sports())) return;
        String app=providerPackage(Provider.IPTV);
        if(app != null) launch(app, "IMD TV");
    }

    private String watchLabel(Provider provider, SportsFeed.Event event) {
        switch (provider) {
            case PRIME: return "▶ Open Prime Video";
            case ARD: return "▶ Open ARD Mediathek";
            case ZDF: return "▶ Open ZDF";
            case IPTV: return iptvWatchLabel(iptvChannel(event));
            default: return "▶ Open " + provider.label;
        }
    }

    private void openWatchAction(Provider provider, SportsFeed.Event event) {
        if (provider == Provider.IPTV) { openIptvChannel(event, iptvChannel(event)); return; }
        if (provider == Provider.ARD && "ARD Sportschau".equals(event.source) && !event.url.isEmpty()) {
            String app = providerPackage(provider);
            if (app != null && start(new Intent(Intent.ACTION_VIEW, Uri.parse(event.url)).setPackage(app))) return;
            if (app != null) { launch(app, provider.label); return; }
            openStreamingUrl(event.url);
        } else {
            openProvider(provider, event);
        }
    }

    private String sportsMeta(SportsFeed.Event event, long now) {
        Provider provider = confirmedProvider(event);
        String detail = event.meta(now, SportsFeed.spoilerFree(ctx), false);
        if (provider != null) return detail + "  ·  " + (provider == Provider.IPTV ? iptvChannel(event)+" (Iran listing)" : provider.label);
        return detail + iptvUnavailableLabel(event);
    }

    private String iptvUnavailableLabel(SportsFeed.Event event) {
        if (event == null || !providerEnabled(Provider.IPTV) || iptvChannel(event).isEmpty()
                || providerPackage(Provider.IPTV) == null) return "";
        IptvAvailability.Result result = IptvAvailability.check(ctx, iptvChannel(event), iptvAvailabilityChanged);
        if (result.state == IptvAvailability.State.BLOCKED)
            return "  ·  ⚠ Stream blocked (HTTP " + result.code + ")";
        if (result.state == IptvAvailability.State.CHECKING) return "  ·  Checking stream";
        if (result.state == IptvAvailability.State.PLAYER_FAILED) return "  ·  ⚠ IMD TV playback failed";
        if (result.state == IptvAvailability.State.UNAVAILABLE) return "  ·  Stream unavailable";
        return "";
    }

    private void openStreamingUrl(String url) {
        if (!start(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage("com.amazon.cloud9"))
                && !start(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))) showCaption("No browser is available");
    }

    private void openProvider(Provider provider, SportsFeed.Event event) {
        if (provider == Provider.IPTV) {
            if(event != null) openIptvChannel(event, iptvChannel(event)); else openIptvSports();
            return;
        }
        String app = providerPackage(provider);
        if (app != null) {
            if (provider == Provider.ARD && start(new Intent(Intent.ACTION_VIEW, Uri.parse(provider.url)).setPackage(app))) return;
            launch(app, provider.label);
            return;
        }
        String url = provider.url;
        if (provider == Provider.SKY && event != null && event.category.equals("premier"))
            url = "https://www.sky.de/sport/fussball/premier-league/sendeplan";
        openStreamingUrl(url);
    }

    private void openViewingOptions(View anchor, SportsFeed.Event event) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 46, semibold);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setText(event == null ? "Sports streaming" : event.title);
        layer.addView(title, at(140, 50, 1240, 60));
        View preferences = textTile("Providers", 270, 70);
        preferences.setOnClickListener(v -> {
            closeLayer();
            openStreamingPreferences(anchor);
        });
        layer.addView(preferences, at(1510, 48, 270, 70));
        Provider confirmed = confirmedProvider(event);
        boolean available = confirmed != null && providerEnabled(confirmed);
        String hint = event == null ? "Choose a provider · native TV apps open when installed"
                : available && confirmed == Provider.IPTV ? (System.currentTimeMillis()-event.listingCheckedAt > IranGuide.DAY ? "⚠ Cached schedule · " : "Scheduled broadcast · ") + iptvChannel(event)
                : available ? "Listed broadcaster · " + confirmed.label : "No available broadcast on your selected services" + iptvUnavailableLabel(event);
        TextView hintView = weatherLabel(layer, hint, 140, 115, 1640, 48, 30, medium, 0xFFD0D6DF, false);
        if (available && confirmed == Provider.IPTV) {
            hintView.setContentDescription(hint + ", Availability in Germany unconfirmed");
        }
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        if (event != null) {
            weatherLabel(layer, event.meta(System.currentTimeMillis(), SportsFeed.spoilerFree(ctx), false),
                    140, 165, 1640, 50, 30, medium, 0xFFE0E7F0, false);
        }
        layer.addView(scroll, at(140, event == null ? 180 : 240, 1640, event == null ? 820 : 760));
        View first = null;
        List<Provider> ordered = new ArrayList<>(Arrays.asList(Provider.values()));
        if (available) { ordered.remove(confirmed); ordered.add(0, confirmed); }
        for (Provider provider : ordered) {
            if (!providerEnabled(provider) || (event != null && provider != confirmed && provider != Provider.IPTV)) continue;
            if (event != null && provider == Provider.IPTV) {
                for (String channel : iptvChannels(event)) {
                    if (IptvAvailability.check(ctx, channel, iptvAvailabilityChanged).state != IptvAvailability.State.AVAILABLE) continue;
                    View row = addStreamingRow(list, iptvWatchLabel(channel), () -> openIptvChannel(event, channel));
                    if (first == null) first = row;
                }
                continue;
            }
            String app = providerPackage(provider);
            String destination = app == null ? "Website" : "Open TV app";
            String description = provider == confirmed ? watchLabel(provider, event) : provider.label + " · " + provider.description + " · " + destination;
            View row = addStreamingRow(list, description, () -> {
                if (provider == confirmed) openWatchAction(provider, event); else openProvider(provider, event);
            });
            if (first == null) first = row;
            if (provider == Provider.ARD && confirmed == provider && !event.url.isEmpty())
                addStreamingRow(list, "ARD · Open exact event stream in browser", () -> openStreamingUrl(event.url));
            if (event == null && provider == Provider.ZDF && app == null)
                addStreamingRow(list, "Install ZDF from Amazon Appstore", () -> {
                    HomeService.pause(false);
                    if (!start(new Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?asin=B008U8WJ62"))))
                        openStreamingUrl("https://www.zdf.de/smart-tv");
                });
        }
        if (providerEnabled(Provider.IPTV) && isInstalled(ImdConnect.PACKAGE)) {
            View hub = addStreamingRow(list, "Browse SportsHub", this::openIptvSports);
            if (first == null) first = hub;
        }
        if (event != null && !event.url.isEmpty() && !"ARD Sportschau".equals(event.source))
            addStreamingRow(list, "Official event information", () -> openStreamingUrl(event.url));
        if (first == null) first = preferences;
        openLayer(layer, anchor, first);
    }

    private View addStreamingRow(LinearLayout list, String label, Runnable action) {
        FrameLayout row = focusTile(22, 1f);
        addRowSurface(row, 0xFF293747, 16);
        weatherLabel(row, label, 32, 0, 1550, 98, 36, semibold,
                label.startsWith("⚠") ? 0xFFFFD278 : WEATHER_PRIMARY, false);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(98));
        params.bottomMargin = px(12);
        list.addView(row, params);
        return row;
    }

    private void openStreamingPreferences(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, "Streaming preferences", 140, 50, 1640, 60, 40, semibold, WEATHER_PRIMARY, false);
        weatherLabel(layer, "Select your available services", 140, 115, 1640, 48, 30, medium, 0xFFD0D6DF, false);
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        layer.addView(scroll, at(140, 175, 1640, 830));
        View first = null;
        for (Provider provider : Provider.values()) {
            if (provider == Provider.PRIME) settingsHeading(list, "Subscription");
            else if (provider == Provider.ARD) settingsHeading(list, "Free & public services");
            else if (provider == Provider.SPORTDEUTSCHLAND) settingsHeading(list, "Other services");
            FrameLayout row = focusTile(20, 1f);
            addRowSurface(row, 0xFF24303D, 16);
            TextView label = new TextView(ctx);
            style(label, 32, medium);
            label.setPadding(px(28), 0, px(16), 0);
            label.setGravity(Gravity.CENTER_VERTICAL);
            String name = provider.label + " · " + provider.description;
            label.setText(name);
            row.addView(label, at(0, 0, 1400, 90));
            PreferenceSwitch toggle = preferenceSwitch(row, providerEnabled(provider));
            row.setContentDescription(name + (providerEnabled(provider) ? ", enabled" : ", disabled"));
            row.setOnClickListener(v -> {
                boolean enabled = !providerEnabled(provider);
                prefs.edit().putBoolean(provider.key(), enabled).apply();
                toggle.setChecked(enabled);
                row.setContentDescription(name + (enabled ? ", enabled" : ", disabled"));
                showSports(sportsEvents);
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, px(94)));
            if (first == null) first = row;
        }
        openLayer(layer, anchor, first);
    }

    private void openSportsPreferences(View anchor) {
        List<String> options = new ArrayList<>();
        options.add(SportsFeed.widgetEnabled(ctx) ? "✓ Show sports widget" : "○ Show sports widget");
        options.add(SportsFeed.spoilerFree(ctx) ? "✓ Hide scores (spoiler-free)" : "○ Hide scores (spoiler-free)");
        for (int i = 0; i < SportsFeed.KEYS.length; i++) options.add((SportsFeed.enabled(ctx, SportsFeed.KEYS[i]) ? "✓ " : "○ ") + SportsFeed.LABELS[i]);
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 48, semibold);
        title.setText("Sports preferences");
        layer.addView(title, at(140, 55, -2, -2));
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(ctx);
        scroll.setPadding(px(140), px(8), px(140), px(60));
        scroll.addView(list);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.topMargin = px(140);
        layer.addView(scroll, lp);
        View first = null;
        for (int i=0; i<options.size(); i++) {
            final int idx=i;
            FrameLayout row=focusTile(20,1f);
            addRowSurface(row, 0xFF24303D, 16);
            TextView label=new TextView(ctx);
            style(label,32,medium);
            label.setPadding(px(28),0,px(16),0);
            label.setGravity(Gravity.CENTER_VERTICAL);
            String name = options.get(i).substring(2);
            label.setText(name);
            row.addView(label, at(0, 0, 1400, 90));
            String key = idx==0 ? "sportsWidget" : idx==1 ? "sportsSpoilerFree" : "sports_"+SportsFeed.KEYS[idx-2];
            PreferenceSwitch toggle = preferenceSwitch(row, prefs.getBoolean(key, true));
            row.setContentDescription(name + (toggle.isChecked() ? ", enabled" : ", disabled"));
            row.setOnClickListener(v -> {
                boolean value = !prefs.getBoolean(key,true);
                prefs.edit().putBoolean(key,value).apply();
                toggle.setChecked(value);
                row.setContentDescription(name + (value ? ", enabled" : ", disabled"));
                showSports(sportsEvents);
            });
            list.addView(row,new LinearLayout.LayoutParams(-1,px(94)));
            if(first==null)first=row;
        }
        openLayer(layer,anchor,first);
    }

    private final class PreferenceSwitch extends FrameLayout {
        final TextView label;
        final View track, thumb;
        boolean checked;
        PreferenceSwitch(boolean initial) {
            super(ctx);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            label = weatherLabel(this, "", 0, 0, 72, 64, 28, semibold, WEATHER_PRIMARY, true);
            track = new View(ctx);
            thumb = new View(ctx);
            addView(track, at(76, 15, 82, 34));
            addView(thumb, at(80, 18, 28, 28));
            setChecked(initial);
        }
        boolean isChecked() { return checked; }
        void setChecked(boolean value) {
            checked = value;
            label.setText(value ? "On" : "Off");
            label.setTextColor(value ? 0xFFB7DCFF : 0xFFDCE4EF);
            GradientDrawable rail = new GradientDrawable();
            rail.setColor(value ? 0xFF548CC2 : 0xFF657382);
            rail.setCornerRadius(px(18));
            track.setBackground(rail);
            GradientDrawable knob = new GradientDrawable();
            knob.setColor(0xFFF0F5FF);
            knob.setCornerRadius(px(14));
            thumb.setBackground(knob);
            thumb.setTranslationX(value ? px(46) : 0);
        }
    }

    private PreferenceSwitch preferenceSwitch(FrameLayout row, boolean checked) {
        PreferenceSwitch toggle = new PreferenceSwitch(checked);
        row.addView(toggle, at(1430, 13, 170, 64));
        return toggle;
    }

    private ImageView weatherImage(FrameLayout parent, int x, int y, int size) {
        ImageView icon = new ImageView(ctx);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        parent.addView(icon, at(x, y, size, size));
        return icon;
    }

    private void setWeatherImage(ImageView view, String icon) {
        int resource = icon == null ? 0
                : getResources().getIdentifier("weather_" + icon, "drawable", ctx.getPackageName());
        view.setImageResource(resource);
    }

    private TextView weatherLabel(FrameLayout parent, String text, int x, int y, int width, int height,
                                  int size, Typeface face, int color, boolean centered) {
        TextView label = new TextView(ctx);
        style(label, size, face);
        label.setIncludeFontPadding(false);
        label.setGravity(centered ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        label.setTextColor(color);
        label.setText(text);
        parent.addView(label, at(x, y, width, height));
        return label;
    }

    private void showWeather(LocalWeather.Reading reading) {
        weatherReading = reading;
        look.updateDateLine();
        weatherCity.setText(WeatherLocation.load(ctx).city);
        weatherCalendarStatus.setText(reading != null && !reading.holidaysAvailable ? "Holidays unavailable" : "");
        setWeatherImage(weatherIcon, reading == null ? null : reading.icon);
        weatherTemperature.setText(reading == null ? "" : reading.temperature);
        weatherCondition.setText(reading == null ? "Weather unavailable" : reading.condition.contains("Cached") ? "Cached forecast" : "");
        weatherIcon.setContentDescription(reading == null ? null : reading.condition);
        for (int index = 0; index < forecastDays.length; index++) {
            LocalWeather.Day day = reading == null || index >= reading.forecast.size()
                    ? null : reading.forecast.get(index);
            forecastDays[index].setText(day == null ? "" : day.label);
            int color = WEATHER_PRIMARY;
            if (day != null) {
                if (day.holiday != null || day.weekday == Calendar.SUNDAY) color = WEATHER_HOLIDAY;
                else if (day.weekday == Calendar.SATURDAY) color = WEATHER_SATURDAY;
            }
            forecastDays[index].setTextColor(color);
            forecastHolidays[index].setText(day == null || day.holiday == null ? "" : day.holiday);
            forecastDays[index].setContentDescription(day == null ? null : day.label
                    + (day.holiday == null ? "" : ", " + day.holiday));
            setWeatherImage(forecastIcons[index], day == null ? null : day.icon);
            forecastIcons[index].setContentDescription(day == null ? null : day.condition);
            forecastTemperatures[index].setText(day == null ? "" : day.highLow);
        }
    }


    private void sortDockByUsage() {
        android.app.usage.UsageStatsManager manager = (android.app.usage.UsageStatsManager)
                ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        long now = System.currentTimeMillis();
        Map<String, android.app.usage.UsageStats> usage = manager.queryAndAggregateUsageStats(now - 30L * 24 * 60 * 60 * 1000, now);
        if (usage == null || usage.isEmpty()) {
            showCaption("Usage access is needed to sort Home");
            return;
        }
        dock.sort(java.util.Comparator.comparingLong((String p) -> usage.containsKey(p)
                ? usage.get(p).getTotalTimeInForeground() : 0L).reversed());
        saveDock();
        buildDock();
        dockRow.getChildAt(0).requestFocus();
        showCaption("Home sorted by recent usage");
    }


    Set<String> hiddenApps() {
        return new HashSet<>(Arrays.asList(prefs.getString("hidden_apps", "").split(",")));
    }


    void setHidden(String p, boolean hidden) {
        Set<String> updated = new HashSet<>(hiddenApps());
        if (hidden) updated.add(p); else updated.remove(p);
        updated.remove("");
        prefs.edit().putString("hidden_apps", TextUtils.join(",", updated)).apply();
        dockVersion++;
    }


    boolean mirrorAvailable() {
        try {
            android.content.pm.ActivityInfo info = pm.getActivityInfo(new android.content.ComponentName(MIRROR,
                    MIRROR + ".DisplayMirroringSinkActivity"), 0);
            return info.enabled && info.applicationInfo.enabled && info.exported;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }


    void openMirror() {
        HomeService.pause(false);
        Intent mirror = new Intent().setClassName(MIRROR, MIRROR + ".DisplayMirroringSinkActivity");
        if (!start(mirror)) showCaption("Screen mirroring is unavailable");
    }


    private void styleDockSurface(View view) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xB01C2632);
        surface.setCornerRadius(px(24));
        view.setBackground(surface);
    }


    View mirrorTile() { return mirrorTile(true); }

    View mirrorTile(boolean inDock) {
        FrameLayout t = focusTile(26, 1.025f);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        styleDockSurface(col);
        ImageView icon = new ImageView(ctx);
        int resource = getResources().getIdentifier("ic_mirror", "drawable", ctx.getPackageName());
        icon.setImageResource(resource);
        col.addView(icon, new LinearLayout.LayoutParams(px(88), px(88)));
        TextView name = new TextView(ctx);
        style(name, 27, medium);
        name.setText("Screen mirroring");
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(15);
        col.addView(name, lp);
        FrameLayout.LayoutParams surfaceParams = new FrameLayout.LayoutParams(-1, -1);
        surfaceParams.setMargins(px(4), px(4), px(4), px(4));
        t.addView(col, surfaceParams);
        if (inDock && look.labelsOnFocus()) t.setTag(new Reveal(name,icon));
        else if (inDock && look.labelsNever()) { name.setVisibility(GONE); icon.setScaleX(HIDDEN_LABEL_SCALE); icon.setScaleY(HIDDEN_LABEL_SCALE); }
        else if (!inDock && "off".equals(prefs.getString("drawer_labels","on"))) name.setVisibility(GONE);
        t.setContentDescription("Screen mirroring");
        t.setOnClickListener(v -> openMirror());
        t.setOnLongClickListener(v -> { appMenu(v, MIRROR, inDock); return true; });
        t.setOnKeyListener((v, key, e) -> {
            if (key != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) appMenu(v, MIRROR, inDock);
            return true;
        });
        return t;
    }


    void appMenu(View anchor, final String p, boolean inDock) {
        final int i = dock.indexOf(p);
        if (inDock) {
            menu(anchor, p.equals(MIRROR) ? new String[] {"Move left", "Move right"}
                    : new String[] {"Move left", "Move right", "Remove from Home"}, which -> {
                if (which == 2) dock.remove(i);
                else {
                    int j = which == 0 ? i - 1 : i + 1;
                    if (j < 0 || j >= dock.size()) return;
                    Collections.swap(dock, i, j);
                }
                saveDock();
                buildDock();
                int at = which == 2 ? Math.min(i, dock.size() - 1) : (which == 0 ? i - 1 : i + 1);
                if (at >= 0 && at < dockRow.getChildCount()) dockRow.getChildAt(at).requestFocus();
            });
        } else {
            boolean hidden = hiddenApps().contains(p);
            String[] options = hidden ? new String[] {"Show in Apps", "App info"}
                    : new String[] {i >= 0 ? "Remove from favourites" : "Add to favourites", "App info", "Hide app"};
            menu(anchor, options, which -> {
                if (which == 1) {
                    start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p)));
                    return;
                }
                if (hidden || which == 2) {
                    setHidden(p, !hidden);
                    View drawerAnchor = (View) top().getTag();
                    closeLayer();
                    buildDock();
                    if (drawerAnchor != null) openDrawer(drawerAnchor);
                    return;
                }
                if (i >= 0) dock.remove(p); else dock.add(p);
                saveDock();
                View drawerAnchor = (View) top().getTag();
                drawerFocusPackage = p;
                closeLayer();
                buildDock();
                if (drawerAnchor != null) openDrawer(drawerAnchor);
            });
        }
    }


    void openSettingsMenu(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, "Settings", 140, 55, 700, 68, 48, semibold, WEATHER_PRIMARY, false);
        View[] tabs = addNavigation(layer, 3);
        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout right = new LinearLayout(ctx);
        right.setOrientation(LinearLayout.VERTICAL);
        layer.addView(left, at(140, 160, 800, -2));
        layer.addView(right, at(980, 160, 800, -2));

        settingsHeading(left, "Home & appearance");
        View first = settingsRow(left, "Change wallpaper", "›", this::openWallpaperPicker);
        first.setId(View.generateViewId());
        first.setNextFocusUpId(tabs[3].getId());
        tabs[3].setNextFocusDownId(first.getId());
        settingsRow(left, "Sort apps by usage", "›", v -> { closeLayer(); sortDockByUsage(); });
        settingsRow(left, "App icon colours", colorIcons() ? "Colour" : "Mono", v -> {
            boolean enabled = !colorIcons();
            prefs.edit().putBoolean("brandColors", enabled).putString("icons", enabled ? "color" : "white").apply();
            ((TextView)((FrameLayout)v).getChildAt(2)).setText(enabled ? "Colour" : "Mono");
            dockVersion++;
            buildDock();
        });
        settingsHeading(left, "Weather");
        settingsRow(left, "Weather location", WeatherLocation.load(ctx).city, v -> {
            HomeService.pause(false);
            start(new Intent(ctx, WeatherLocationActivity.class));
        });
        settingsHeading(left, "Screensaver");
        settingsRow(left, "Nature screensaver", "›", this::openScreensaver);

        settingsHeading(right, "Sports & streaming");
        View rightFirst = settingsRow(right, "Sports preferences", "›", this::openSportsPreferences);
        rightFirst.setNextFocusUpId(tabs[3].getId());
        settingsRow(right, "Streaming services", "›", this::openStreamingPreferences);
        settingsRow(right, "Open streaming apps", "›", v -> openViewingOptions(v, null));
        settingsRow(right, "Maintenance & backups", "›", v -> start(new Intent(ctx, MaintenanceActivity.class)));
        settingsRow(left, "Advanced settings", "›", this::openAdvancedSettings);
        settingsHeading(right, "Device");
        settingsRow(right, isInstalled(HomeService.AMAZON_HOME) ? "Fire TV settings" : "TV settings", "›", v -> {
            HomeService.pause(true);
            if (!start(new Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_SETTINGS")
                    .setPackage(HomeService.AMAZON_HOME))) start(new Intent(Settings.ACTION_SETTINGS));
        });
        if (isInstalled(HomeService.AMAZON_HOME)) {
            settingsRow(right, "Amazon home screen", "›", v -> {
                closeLayer();
                HomeService.pause(false);
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setPackage(HomeService.AMAZON_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (!start(home)) showCaption("Amazon's home screen isn't available");
                else if (ctx instanceof Activity) ((Activity) ctx).finish();
            });
        }
        try {
            String version = pm.getPackageInfo(ctx.getPackageName(), 0).versionName;
            weatherLabel(layer, "FireFrame  " + version, 980, 940, 800, 42, 26, medium, 0xFFD0D6DF, false);
        } catch (PackageManager.NameNotFoundException ignored) {}
        openLayer(layer, anchor, first);
    }


    private void settingsHeading(LinearLayout list, String title) {
        TextView heading = new TextView(ctx);
        style(heading, 36, semibold);
        heading.setTextColor(0xFFB7DCFF);
        heading.setText(title);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(px(12), 0, 0, 0);
        list.addView(heading, new LinearLayout.LayoutParams(-1, px(66)));
    }


    private FrameLayout settingsRow(LinearLayout list, String title, String value, View.OnClickListener action) {
        FrameLayout row = focusTile(22, 1f);
        addRowSurface(row, 0xFF24303D, 16);
        weatherLabel(row, title, 26, 0, 550, 96, 34, medium, WEATHER_PRIMARY, false);
        TextView detail = weatherLabel(row, value, 560, 0, 212, 96, 28, medium, 0xFFB7DCFF, false);
        detail.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        row.setOnClickListener(action);
        list.addView(row, new LinearLayout.LayoutParams(-1, px(100)));
        return row;
    }


    private String screensaverPackage() {
        String component = Settings.Secure.getString(ctx.getContentResolver(), "screensaver_components");
        if (component != null && component.startsWith(AERIAL_RESUME + "/") && isInstalled(AERIAL_RESUME))
            return AERIAL_RESUME;
        if (isInstalled(AERIAL)) return AERIAL;
        return isInstalled(AERIAL_RESUME) ? AERIAL_RESUME : null;
    }


    private void openScreensaver(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, "Nature screensaver", 140, 55, 1640, 70, 48, semibold, WEATHER_PRIMARY, false);
        String pkg = screensaverPackage();
        boolean enabled = Settings.Secure.getInt(ctx.getContentResolver(), "screensaver_enabled", 0) == 1;
        weatherLabel(layer, pkg == null ? "Aerial Views is unavailable" : enabled ? "Automatic screensaver is on" : "Automatic screensaver is off",
                140, 125, 1640, 55, 32, medium, 0xFFDCE4EF, false);
        if (pkg == null) {
            openLayer(layer, anchor, null);
            return;
        }
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        layer.addView(list, at(140, 220, 1640, 400));
        View preview = addStreamingRow(list, "▶ Start screensaver", () -> startScreensaver(pkg, true));
        addStreamingRow(list, "Screensaver settings  ›", () -> startScreensaver(pkg, false));
        if (pkg.equals(AERIAL_RESUME))
            weatherLabel(layer, "Background music resumes from the last playback position.",
                    140, 460, 1640, 65, 30, medium, 0xFFB7DCFF, false);
        openLayer(layer, anchor, preview);
    }


    private void startScreensaver(String pkg, boolean preview) {
        HomeService.pause(false);
        String activity = AERIAL + (preview ? ".ui.screensaver.TestActivity" : ".ui.MainActivity");
        if (!start(new Intent().setClassName(pkg, activity))) showCaption("Couldn't open the screensaver");
    }


    private void openWallpaperPicker(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
        weatherLabel(layer, "Wallpaper", 140, 55, 1640, 70, 48, semibold, WEATHER_PRIMARY, false);
        View first = null;
        List<String> keys = choices();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            FrameLayout tile = focusTile(22, 1.015f);
            addRowSurface(tile, 0xFF24303D, 16);
            ImageView preview = new ImageView(ctx);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            rounded(preview, 14);
            tile.addView(preview, at(10, 10, 500, 164));
            String title = key.equals(Wallpapers.CUSTOM) ? "Your photo" : key.replace('-', ' ');
            title = title.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + title.substring(1);
            boolean selected = key.equals(wallpaperKey());
            weatherLabel(tile, (selected ? "✓ " : "") + title, 12, 176, 496, 52, 30, semibold, WEATHER_PRIMARY, true);
            tile.setOnClickListener(v -> {
                prefs.edit().putString("wallpaper", key).apply();
                showWallpaper(key);
                closeLayer();
            });
            layer.addView(tile, at(140 + (i % 3) * 550, 150 + (i / 3) * 245, 520, 232));
            if (first == null || selected) first = tile;
            new Thread(() -> {
                try (InputStream input = open(key)) {
                    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                    options.inSampleSize = 4;
                    Bitmap photo = android.graphics.BitmapFactory.decodeStream(input, null, options);
                    post(() -> preview.setImageBitmap(photo));
                } catch (Exception ignored) {}
            }, "Wallpaper preview").start();
        }
        openLayer(layer, anchor, first);
    }


    View tile(String p, String label, int w, int h, boolean inDock) {
        View t = p.equals(MIRROR) ? mirrorTile(inDock) : tile(p,label,w,h,inDock?DOCK:DRAWER,null);
        t.setOnLongClickListener(v -> { appMenu(v,p,inDock); return true; });
        t.setOnKeyListener((v,key,e) -> { if(key!=KeyEvent.KEYCODE_MENU)return false; if(e.getAction()==KeyEvent.ACTION_UP)appMenu(v,p,inDock);return true; });
        return t;
    }
    String wallpaperKey() { return wall.wallpaperKey(); }
    List<String> choices() { return wall.choices(); }
    File customWallpaper() { return wall.customWallpaper(); }
    InputStream open(String key) throws Exception { return wall.open(key); }
    void showWallpaper(String key) { wall.showWallpaper(key); }

    // ---- Helpers ----

    void showCaption(String text) {
        caption.setText(text);
        caption.animate().cancel();
        caption.animate().alpha(1).setStartDelay(0).setDuration(160).withEndAction(() ->
                caption.animate().alpha(0).setStartDelay(2600).setDuration(400).start()).start();
    }

    Bitmap bitmap(String asset) {
        try (InputStream in = ctx.getAssets().open(asset)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }

    void rounded(View v, final int radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px(radius));
            }
        });
        v.setClipToOutline(true);
    }

    // Rounds the corners of a FIT_CENTER image where it is drawn, not the view around it, which is often wider.
    // Some apps' icons come with rounded corners and some square: this makes them all match.
    void roundedFit(final ImageView v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                int vw = view.getWidth(), vh = view.getHeight(), w = vw, h = vh;
                Drawable d = v.getDrawable();
                if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                    float k = Math.min(vw / (float) d.getIntrinsicWidth(), vh / (float) d.getIntrinsicHeight());
                    w = Math.round(d.getIntrinsicWidth() * k);
                    h = Math.round(d.getIntrinsicHeight() * k);
                }
                int l = (vw - w) / 2, t = (vh - h) / 2;
                o.setRoundRect(l, t, l + w, t + h, Math.min(w, h) * 0.22f); // about the corners of the white icons
            }
        });
        v.setClipToOutline(true);
    }

    void style(TextView t, float size, Typeface face) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(face);
        t.setTextColor(0xFFFFFFFF);
        t.setIncludeFontPadding(false);
    }

    FrameLayout.LayoutParams at(int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w < 0 ? w : px(w), h < 0 ? h : px(h));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = px(x);
        lp.topMargin = px(y);
        return lp;
    }

    int px(float v) {
        return Math.round(v * s);
    }
}
