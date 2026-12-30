package com.fireframe.home;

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
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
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
        };
        for (String[] e : m) LOGOS.put(e[0], e[1]);
    }

    // Other home screens, and Fire OS internals that list themselves as apps, never show up.
    static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
        HomeService.AMAZON_HOME, "com.fireframe.home", "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.amazon.ftv.profilepicker", "com.amazon.ftv.screensaver", "com.amazon.ssm",
        "com.amazon.vizzini.ftvcds", "com.android.providers.downloads.ui"));

    // Bundled wallpapers (assets/wallpapers) and the credit shown when one is picked.
    static final String[][] WALLPAPERS = {
        {"alpine-lake", "Alpine lake at blue hour"},
        {"aurora", "Aurora over Antarctica  ·  ISS Expedition 40, NASA"},
        {"citylights", "City lights under an aurora  ·  ISS Expedition 58, NASA"},
        {"earthrise", "Earthrise  ·  Apollo 17, NASA"},
        {"southernlights", "Aurora over the South Pacific  ·  ISS Expedition 67, NASA"},
        {"sunrise", "Sunrise over the horizon  ·  ISS Expedition 40, NASA"},
    };
    static final String CUSTOM = "custom";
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

    final DecelerateInterpolator ease = new DecelerateInterpolator(2f);
    final Map<String, Bitmap> logoCache = new HashMap<>();
    final List<ViewGroup> layers = new ArrayList<>();

    SharedPreferences prefs;
    PackageManager pm;
    int screenW, screenH;
    float s;
    Typeface medium, semibold;
    FrameLayout root, base;
    ImageView wallView;
    GlassView glass;
    LinearLayout dockRow;
    TextView caption, clock, date;
    static final int WEATHER_PRIMARY = 0xFFF3F4F6;
    static final int WEATHER_SATURDAY = 0xFFFFD278;
    static final int WEATHER_HOLIDAY = 0xFFFF9B91;
    ImageView weatherIcon;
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

    // TextClock stops ticking in an overlay window, so the time is kept here: updated on the minute.
    final Runnable tick = new Runnable() {
        @Override public void run() {
            java.util.Date now = new java.util.Date();
            clock.setText(android.text.format.DateFormat.format(
                    android.text.format.DateFormat.is24HourFormat(ctx) ? "H:mm" : "h:mm", now));
            date.setText(android.text.format.DateFormat.format("EEEE, d MMMM", now));
            LocalWeather.update(ctx, HomeScreen.this::showWeather);
            SportsFeed.update(ctx, sportsListener);
            removeCallbacks(this);
            postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };
    Bitmap blur;
    List<String> dock = new ArrayList<>();
    boolean appsChanged;
    String shownWallpaper;
    static int dockVersion;
    boolean showHiddenApps;
    boolean showFavourites;
    final View[] homeTabs = new View[4];
    String drawerFocusPackage;
    int drawerFilterFocus = -1;
    static int lastDock; // the dock app last focused, in either copy
    int seenDockVersion = -1;
    static int photoVersion; // bumped when fireframe.sh wallpaper sends a new photo
    int seenPhotoVersion;

    // The wallpaper and its blur, shared by the app and the overlay so they're decoded once.
    static String cachedKey;
    static Bitmap cachedPhoto, cachedBlur;

    final BroadcastReceiver timeChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick.run(); }
    };

    final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            appsChanged = true;
            if (hasWindowFocus() && layers.isEmpty()) buildDock();
        }
    };

    final Context ctx;

    HomeScreen(Context c) {
        super(c);
        ctx = c;
        prefs = ctx.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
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
        View scrim = new View(ctx);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xA0000000, 0}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, px(420)));
        View bottomScrim = new View(ctx);
        bottomScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0, 0x85000000}));
        root.addView(bottomScrim, new FrameLayout.LayoutParams(-1, px(480), Gravity.BOTTOM));

        base = new FrameLayout(ctx);
        root.addView(base, new FrameLayout.LayoutParams(-1, -1));

        clock = new TextView(ctx);
        style(clock, 66, semibold);
        clock.setTextColor(WEATHER_PRIMARY);
        clock.setFontFeatureSettings("tnum");
        clock.setShadowLayer(px(16), 0, px(2), 0x40000000);
        base.addView(clock, at(112, 62, -2, -2));

        date = homeLabel(114, 139, 27);
        buildWeatherWidget();
        buildSportsWidget();

        addNavigation(base, 0);

        caption = new TextView(ctx);
        style(caption, 22, medium);
        caption.setAlpha(0);
        caption.setShadowLayer(px(10), 0, px(1), 0x80000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = px(158);
        clp.rightMargin = px(140);
        base.addView(caption, clp);

        // The dock: a frosted glass bar, its apps scrolling sideways inside it.
        glass = new GlassView(ctx, 30, 0x50111822);
        glass.edge.setColor(0);
        HorizontalScrollView scroller = new HorizontalScrollView(ctx);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.setPadding(px(18), px(14), px(18), px(14));
        scroller.setClipToPadding(false);
        dockRow = new LinearLayout(ctx);
        dockRow.setClipChildren(false); // focused tiles grow a little past the row
        scroller.setClipChildren(false);
        scroller.addView(dockRow, new FrameLayout.LayoutParams(-2, -1));
        glass.addView(scroller, new FrameLayout.LayoutParams(-1, -1));
        TextView appsHeading = homeLabel(112, 596, 30);
        appsHeading.setTypeface(semibold);
        appsHeading.setText("Your apps");
        base.addView(glass, at(100, 650, 1720, 244));

        showWallpaper(wallpaperKey());
        buildDock();
    }

    private View[] addNavigation(FrameLayout parent, int active) {
        String[] names = {"Home", "Apps", "Sports", "Settings"};
        View[] tabs = new View[names.length];
        for (int i = 0; i < names.length; i++) {
            final int selected = i;
            FrameLayout tab = focusTile(22, 1.02f);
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
        FrameLayout surface = new GlassView(ctx, 28, 0xD017202A);
        base.addView(surface, at(112, 218, 640, 320));
        FrameLayout card = focusTile(28, 1.01f);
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
            FrameLayout panel = new GlassView(ctx, 24, 0xD017202A);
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
        sportsGlass = new GlassView(ctx, 28, 0xD017202A);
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        super.onDetachedFromWindow();
    }

    // fireframe.sh wallpaper starts the app with --es wallpaper custom (or a bundled name), and
    // --es from <photo in /data/local/tmp>: since Android 11 adb can't write into the app's folder.
    void applyExtras(Intent intent) {
        String w = intent == null ? null : intent.getStringExtra("wallpaper");
        String from = intent == null ? null : intent.getStringExtra("from");
        if (from != null && customWallpaper() != null) {
            try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(customWallpaper())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            } catch (Exception e) {
                return;
            }
        }
        if (w == null || !choices().contains(w)) return;
        if (CUSTOM.equals(w)) { cachedKey = null; photoVersion++; } // a new photo under the same name
        prefs.edit().putString("wallpaper", w).apply();
    }

    // Called whenever this screen comes to the front: catch up on changes made by the other copy
    // (the app or the overlay) or by installs and uninstalls. reset: Home was pressed, so close any
    // menus and go back to the dock.
    void onShown(boolean reset) {
        tick.run();
        if (reset) while (!layers.isEmpty()) closeLayer();
        if (!wallpaperKey().equals(shownWallpaper) || seenPhotoVersion != photoVersion) showWallpaper(wallpaperKey());
        if ((appsChanged || seenDockVersion != dockVersion) && layers.isEmpty()) buildDock();
        if (!layers.isEmpty() || dockRow.getChildCount() == 0) return;
        View f = findFocus();
        // Both copies keep focus on the same dock app, so swapping one for the other can't be seen.
        if (reset || f == null || f.getParent() == dockRow) dockRow.getChildAt(Math.min(lastDock, dockRow.getChildCount() - 1)).requestFocus();
    }

    String wallpaperKey() {
        List<String> c = choices();
        String w = prefs.getString("wallpaper", c.get(0));
        return c.contains(w) ? w : c.get(0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !layers.isEmpty()) closeLayer();
            return true; // home screen: nothing behind it
        }
        return super.dispatchKeyEvent(e);
    }

    // ---- Apps ----

    // Every app that can be opened, by name.
    Map<String, String> installed() {
        final Map<String, String> labels = new HashMap<>();
        for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String p = r.activityInfo.packageName;
                if (!p.equals(ctx.getPackageName()) && !HIDDEN.contains(p) && !labels.containsKey(p))
                    labels.put(p, r.activityInfo.applicationInfo.loadLabel(pm).toString());
            }
        }
        if (labels.containsKey(AERIAL)) {
            labels.put(AERIAL, "Nature screensaver");
            labels.remove(AERIAL_RESUME);
        } else if (labels.containsKey(AERIAL_RESUME)) {
            labels.put(AERIAL_RESUME, "Nature screensaver");
        }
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
                if (p.equals(MIRROR) ? mirrorAvailable() : apps.containsKey(p) && !hiddenApps().contains(p)) {
                    if (!out.contains(p)) out.add(p);
                }
            }
        } else {
            for (String p : DEFAULT_DOCK) if (apps.containsKey(p) && !out.contains(p) && !hiddenApps().contains(p)) out.add(p);
            for (String p : apps.keySet()) {
                if (out.size() >= 6) break;
                if (!out.contains(p) && !isSystem(p) && !hiddenApps().contains(p)) out.add(p);
            }
        }
        if (mirrorAvailable() && !out.contains(MIRROR)) out.add(MIRROR);
        return out;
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
        return prefs.getStringSet("hiddenApps", Collections.emptySet());
    }

    void setHidden(String p, boolean hidden) {
        Set<String> updated = new HashSet<>(hiddenApps());
        if (hidden) updated.add(p); else updated.remove(p);
        prefs.edit().putStringSet("hiddenApps", updated).apply();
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

    boolean isSystem(String p) {
        try {
            return (pm.getApplicationInfo(p, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    void saveDock() {
        prefs.edit().putString("dock", TextUtils.join(",", dock)).apply();
        dockVersion++;
    }

    void buildDock() {
        appsChanged = false;
        seenDockVersion = dockVersion;
        Map<String, String> apps = installed();
        View focused = findFocus();
        int keep = focused != null && focused.getParent() == dockRow ? dockRow.indexOfChild(focused) : 0;
        dock = dockApps(apps);
        dockRow.removeAllViews();
        for (String p : dock) addDockTile(p.equals(MIRROR) ? mirrorTile() : tile(p, apps.get(p), 228, 216, true));
        if (dock.isEmpty()) {
            View add = textTile("Add apps", 228, 216);
            add.setOnClickListener(this::openDrawer);
            addDockTile(add);
        }
        if (layers.isEmpty()) dockRow.getChildAt(Math.min(keep, dockRow.getChildCount() - 1)).requestFocus();
    }

    void addDockTile(View tile) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(228), px(216));
        lp.setMargins(px(6), 0, px(6), 0);
        dockRow.addView(tile, lp);
    }

    private void styleDockSurface(View view) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xB01C2632);
        surface.setCornerRadius(px(24));
        view.setBackground(surface);
    }

    View mirrorTile() {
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
        t.setContentDescription("Screen mirroring");
        t.setOnClickListener(v -> openMirror());
        t.setOnLongClickListener(v -> { appMenu(v, MIRROR, true); return true; });
        t.setOnKeyListener((v, key, e) -> {
            if (key != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) appMenu(v, MIRROR, true);
            return true;
        });
        return t;
    }

    void launch(final String p, String label) {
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
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            showCaption("Couldn't open that app");
        }
    }

    // ---- Tiles ----

    View tile(final String p, String label, int w, int h, final boolean inDock) {
        FrameLayout t = focusTile(26, 1.025f);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(ctx);
        styleDockSurface(col);
        String logo = LOGOS.get(p);
        boolean color = prefs.getBoolean("brandColors", true);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (logo != null) {
            icon.setImageBitmap(logo(logo));
            if (color) {
                if (logo.equals("netflix")) icon.setColorFilter(0xFFE50914);
                else if (logo.equals("youtube")) icon.setColorFilter(0xFFFF3434);
                else if (logo.equals("primevideo")) icon.setColorFilter(0xFF66C9F5);
                else if (logo.equals("spotify")) icon.setColorFilter(0xFF1ED760);
            }
        } else {
            try { icon.setImageDrawable(pm.getApplicationIcon(p)); } catch (PackageManager.NameNotFoundException ignored) {}
            if (!color) {
                ColorMatrix grey = new ColorMatrix();
                grey.setSaturation(0);
                icon.setColorFilter(new ColorMatrixColorFilter(grey));
            }
            rounded(icon, 18);
        }
        col.addView(icon, new LinearLayout.LayoutParams(px(logo != null ? 142 : 104), px(inDock ? 96 : 98)));
        TextView name = new TextView(ctx);
        style(name, inDock ? 30 : 32, medium);
        name.setMaxLines(2);
        name.setText(label);
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(px(w - 18));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = px(15);
        col.addView(name, nlp);
        FrameLayout.LayoutParams surfaceParams = new FrameLayout.LayoutParams(-1, -1);
        surfaceParams.setMargins(px(6), px(6), px(6), px(6));
        t.addView(col, surfaceParams);
        t.setContentDescription(label);

        t.setOnClickListener(v -> {
            if (p.equals(AERIAL) || p.equals(AERIAL_RESUME)) openScreensaver(v);
            else launch(p, label);
        });
        t.setOnLongClickListener(v -> { appMenu(v, p, inDock); return true; });
        t.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) appMenu(v, p, inDock);
            return true;
        });
        return t;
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

    // A focusable tile: a soft glass pill fades in behind it and it lifts slightly when focused.
    FrameLayout focusTile(int radius, final float lift) {
        final FrameLayout t = new FrameLayout(ctx);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true); // TVs have no touch; this just lets focus land after adb or a reboot
        t.setClickable(true);
        // The pill is the tile's background, so it never changes the tile's size.
        final GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x48FFFFFF);
        pill.setStroke(px(5), 0xFFF0F5FF);
        pill.setCornerRadius(px(radius));
        pill.setAlpha(0);
        t.setBackground(pill);
        t.setOnFocusChangeListener((v, has) -> {
            if (has && t.getParent() == dockRow) lastDock = dockRow.indexOfChild(t);
            pill.setAlpha(has ? 255 : 0);
            t.animate().scaleX(has ? lift : 1).scaleY(has ? lift : 1).setDuration(180).setInterpolator(ease).start();
        });
        return t;
    }

    View addIcon(String asset, String label, int x, View.OnClickListener click) {
        FrameLayout b = focusTile(22, 1.025f);
        b.setId(View.generateViewId());
        ImageView img = new ImageView(ctx);
        img.setImageBitmap(bitmap("ui/" + asset + ".png"));
        FrameLayout.LayoutParams icon = new FrameLayout.LayoutParams(px(36), px(36), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        icon.topMargin = px(12);
        b.addView(img, icon);
        TextView text = new TextView(ctx);
        style(text, 20, medium);
        text.setText(label);
        text.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-1, px(30), Gravity.BOTTOM);
        labelParams.bottomMargin = px(6);
        b.addView(text, labelParams);
        b.setContentDescription(label);
        b.setOnClickListener(click);
        base.addView(b, at(x, 58, 132, 90));
        return b;
    }

    Bitmap logo(String name) {
        Bitmap b = logoCache.get(name);
        if (b == null) logoCache.put(name, b = bitmap("logos/" + name + ".png"));
        return b;
    }

    // ---- Menus and the app drawer ----

    interface Pick { void pick(int i); }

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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        settingsRow(left, "App icon colours", prefs.getBoolean("brandColors", true) ? "Colour" : "Mono", v -> {
            boolean enabled = !prefs.getBoolean("brandColors", true);
            prefs.edit().putBoolean("brandColors", enabled).apply();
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
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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

    boolean start(Intent i) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean isInstalled(String p) {
        try { pm.getPackageInfo(p, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    // A small glass menu by the anchor. Back closes it.
    void menu(View anchor, String[] items, final Pick pick) {
        FrameLayout layer = new FrameLayout(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF202934);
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
        lp.topMargin = below + box.getMeasuredHeight() < screenH - px(40) ? below : loc[1] - box.getMeasuredHeight() - px(16);
        layer.addView(box, lp);
        openLayer(layer, anchor, first);
    }

    void openDrawer(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
        Map<String, String> apps = installed();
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

    // Layers stack over the home screen; only the top one can take focus.
    void openLayer(ViewGroup layer, View returnFocus, View focus) {
        layer.setTag(returnFocus);
        layer.setClickable(true);
        top().setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        layers.add(layer);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        layer.setAlpha(0);
        layer.animate().alpha(1).setDuration(140).start();
        if (focus != null) focus.requestFocus();
    }

    void closeLayer() {
        ViewGroup layer = layers.remove(layers.size() - 1);
        root.removeView(layer);
        if (layer == sportsDrawer) {
            sportsDrawer = null;
            sportsScheduleRows = null;
            sportsScheduleStatus = null;
        } else if (sportsDrawer != null && top() == sportsDrawer) {
            refreshSportsSchedule();
        }
        top().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        View back = (View) layer.getTag();
        if (back != null && !back.isAttachedToWindow() && back.getTag() instanceof String) {
            back = top().findViewWithTag(back.getTag());
        }
        boolean returned = back != null && back.isAttachedToWindow() && back.isShown() && back.requestFocus();
        if (!returned && layers.isEmpty() && dockRow.getChildCount() > 0) dockRow.getChildAt(0).requestFocus();
        else if (!returned && !layers.isEmpty()) top().requestFocus();
        if (layers.isEmpty() && appsChanged) buildDock();
        if (layers.isEmpty() && (ctx instanceof HomeService || ctx instanceof HomeWatcher)) HomeService.menusClosed();
    }

    ViewGroup top() {
        return layers.isEmpty() ? base : layers.get(layers.size() - 1);
    }

    // ---- Wallpaper ----

    File customWallpaper() {
        File dir = ctx.getExternalFilesDir(null); // wallpaper.sh pushes a photo here
        return dir == null ? null : new File(dir, "wallpaper.jpg");
    }

    List<String> choices() {
        List<String> c = new ArrayList<>();
        File f = customWallpaper();
        if (f != null && f.exists()) c.add(CUSTOM);
        for (String[] w : WALLPAPERS) c.add(w[0]);
        return c;
    }

    private void openWallpaperPicker(View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(ctx, 0, 0xFF171F2A), new FrameLayout.LayoutParams(-1, -1));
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
            String title = key.equals(CUSTOM) ? "Your photo" : key.replace('-', ' ');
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

    void nextWallpaper() {
        List<String> c = choices();
        String next = c.get((c.indexOf(prefs.getString("wallpaper", c.get(0))) + 1) % c.size());
        prefs.edit().putString("wallpaper", next).apply();
        showWallpaper(next);
        String credit = "Your photo";
        for (String[] w : WALLPAPERS) if (w[0].equals(next)) credit = w[1];
        showCaption(credit);
    }

    // Decoding a photo takes a moment on a Fire TV Stick, so it happens off the UI thread.
    void showWallpaper(final String key) {
        shownWallpaper = key;
        seenPhotoVersion = photoVersion;
        if (key.equals(cachedKey) && cachedPhoto != null) {
            wallView.setImageBitmap(cachedPhoto);
            blur = cachedBlur;
            invalidateGlass(root);
            return;
        }
        new Thread(() -> {
            Bitmap b = decode(key);
            if (b == null) b = decode(WALLPAPERS[0][0]);
            final Bitmap photo = b, soft = blurred(b);
            post(() -> {
                if (!key.equals(shownWallpaper)) return;
                cachedKey = key;
                cachedPhoto = photo;
                cachedBlur = soft;
                wallView.setImageBitmap(photo);
                blur = soft;
                root.invalidate();
                invalidateGlass(root);
            });
        }).start();
    }

    void invalidateGlass(View v) {
        if (v instanceof GlassView) v.invalidate();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) invalidateGlass(((ViewGroup) v).getChildAt(i));
    }

    Bitmap decode(String key) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = open(key)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= screenW && o.outHeight / (o.inSampleSize * 2) >= screenH) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try (InputStream in = open(key)) { return BitmapFactory.decodeStream(in, null, o); }
        } catch (Exception e) {
            return null;
        }
    }

    InputStream open(String key) throws Exception {
        return key.equals(CUSTOM) ? new FileInputStream(customWallpaper()) : ctx.getAssets().open("wallpapers/" + key + ".jpg");
    }

    // The frosted glass: the photo shrunk to 96 pixels wide and box-blurred. Drawn stretched, it reads as blur.
    static Bitmap blurred(Bitmap b) {
        int w = 96, h = Math.max(1, Math.round(96f * b.getHeight() / b.getWidth()));
        Bitmap mid = Bitmap.createScaledBitmap(b, w * 4, h * 4, true);
        Bitmap small = Bitmap.createScaledBitmap(mid, w, h, true);
        int[] a = new int[w * h], t = new int[w * h];
        small.getPixels(a, 0, w, 0, 0, w, h);
        for (int i = 0; i < 3; i++) {
            boxPass(a, t, h, w, w, 1, 3);
            boxPass(t, a, w, h, 1, w, 3);
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888);
    }

    static void boxPass(int[] src, int[] dst, int lines, int len, int lineStep, int step, int r) {
        for (int l = 0; l < lines; l++) {
            int start = l * lineStep;
            for (int i = 0; i < len; i++) {
                int red = 0, green = 0, blue = 0, n = 0;
                for (int k = Math.max(0, i - r); k <= Math.min(len - 1, i + r); k++, n++) {
                    int c = src[start + k * step];
                    red += (c >> 16) & 255;
                    green += (c >> 8) & 255;
                    blue += c & 255;
                }
                dst[start + i * step] = 0xFF000000 | (red / n) << 16 | (green / n) << 8 | blue / n;
            }
        }
    }

    // Draws the blurred photo exactly behind itself, so it looks like frosted glass over the wallpaper.
    class GlassView extends FrameLayout {
        final float radius;
        final Paint photo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final Matrix m = new Matrix();
        final int[] loc = new int[2];
        Bitmap shaderFor;

        GlassView(Context c, int radius, int tintColor) {
            super(c);
            this.radius = px(radius);
            tint.setColor(tintColor);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1, px(1.5f)));
            edge.setColor(radius > 0 ? 0x45FFFFFF : 0);
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas c) {
            rect.set(0, 0, getWidth(), getHeight());
            if (blur != null) {
                if (shaderFor != blur) {
                    photo.setShader(new BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                    shaderFor = blur;
                }
                // Same centre-crop as the wallpaper, shifted to this view's place on screen.
                float k = Math.max((float) screenW / blur.getWidth(), (float) screenH / blur.getHeight());
                getLocationInWindow(loc);
                m.setScale(k, k);
                m.postTranslate((screenW - blur.getWidth() * k) / 2 - loc[0], (screenH - blur.getHeight() * k) / 2 - loc[1]);
                photo.getShader().setLocalMatrix(m);
                c.drawRoundRect(rect, radius, radius, photo);
            }
            c.drawRoundRect(rect, radius, radius, tint);
            if (radius > 0) {
                float e = edge.getStrokeWidth() / 2;
                rect.inset(e, e);
                c.drawRoundRect(rect, radius - e, radius - e, edge);
            }
        }
    }

    // ---- Helpers ----

    void showCaption(String text) {
        caption.setText(text);
        caption.animate().cancel();
        caption.animate().alpha(1).setDuration(160).withEndAction(() ->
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
