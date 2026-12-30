package com.fireframe.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** A TV-friendly, remote-operated location picker with explicit search and location detection. */
public class WeatherLocationActivity extends Activity {
    private float scale;
    private Typeface medium, semibold;
    private EditText query;
    private TextView status, detect, search;
    private LinearLayout results;
    private boolean busy;
    private int request;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        scale = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) / 1920f;
        medium = Typeface.createFromAsset(getAssets(), "fonts/Inter-Medium.ttf");
        semibold = Typeface.createFromAsset(getAssets(), "fonts/Inter-SemiBold.ttf");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF131C29);
        page.setPadding(px(140), px(52), px(140), px(45));
        setContentView(page);

        TextView title = label("Weather location", 48, semibold, Color.WHITE);
        page.addView(title);
        WeatherLocation current = WeatherLocation.load(this);
        TextView chosen = label(current.description() + "  ·  " + (WeatherLocation.automatic(this) ? "Automatic" : "Manual"),
                28, medium, 0xFFD0D9E5);
        add(page, chosen, 12, 45);
        detect = button("Detect automatically · approximate network location", 30);
        detect.setOnClickListener(v -> detect());
        add(page, detect, 24, 76);

        TextView manual = label("Search for a city", 29, semibold, Color.WHITE);
        add(page, manual, 26, 42);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        query = new EditText(this);
        query.setId(View.generateViewId());
        query.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(31));
        query.setTypeface(medium);
        query.setSingleLine(true);
        query.setTextColor(Color.WHITE);
        query.setHintTextColor(0xFFACB8C7);
        query.setHint("e.g. Munich, Germany");
        query.setPadding(px(24), 0, px(24), 0);
        query.setBackground(focusBackground(20));
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_NEXT
                    || action == EditorInfo.IME_ACTION_DONE) { search(); return true; }
            return false;
        });
        row.addView(query, new LinearLayout.LayoutParams(0, px(76), 1f));
        search = button("Search", 30);
        search.setId(View.generateViewId());
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(px(250), px(76));
        searchParams.leftMargin = px(16);
        row.addView(search, searchParams);
        detect.setId(View.generateViewId());
        detect.setNextFocusDownId(query.getId());
        query.setNextFocusUpId(detect.getId());
        query.setNextFocusRightId(search.getId());
        query.setOnKeyListener((view, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) search.requestFocus();
            return true;
        });
        search.setNextFocusLeftId(query.getId());
        search.setOnClickListener(v -> search());
        add(page, row, 10, 76);

        status = label("Choose a city from the search results.", 24, medium, 0xFFD0D9E5);
        add(page, status, 20, 38);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView attribution = label("City search © OpenStreetMap contributors  ·  Public holidays: Nager.Date", 19, medium, 0xFFA9B8C8);
        add(page, attribution, 12, 28);
        detect.requestFocus();
    }

    private void search() {
        String text = query.getText().toString().trim();
        if (busy) return;
        if (text.length() < 2) { status.setText("Enter a city name."); return; }
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(), 0);
        search.requestFocus();
        setBusy(true, "Searching…");
        int token = ++request;
        new Thread(() -> {
            try {
                List<WeatherLocation> places = WeatherLocation.search(text);
                runOnUiThread(() -> {
                    if (isFinishing() || token != request) return;
                    setBusy(false, places.isEmpty() ? "No cities found. Try adding the country." : "Select a location.");
                    View first = null;
                    for (WeatherLocation place : places) {
                        TextView option = button(place.description(), 28);
                        option.setOnClickListener(v -> choose(place, false));
                        add(results, option, 8, 70);
                        if (first == null) first = option;
                    }
                    if (first != null) first.requestFocus();
                });
            } catch (Exception failure) {
                runOnUiThread(() -> failed(token, "City search is unavailable. Try again."));
            }
        }, "Weather city search").start();
    }

    private void detect() {
        if (busy) return;
        setBusy(true, "Detecting approximate location…");
        int token = ++request;
        new Thread(() -> {
            try {
                WeatherLocation location = WeatherLocation.detect();
                runOnUiThread(() -> {
                    if (isFinishing() || token != request) return;
                    setBusy(false, "Detected location · select to use it");
                    TextView option = button(location.description(), 28);
                    option.setOnClickListener(v -> choose(location, true));
                    add(results, option, 8, 70);
                    option.requestFocus();
                });
            } catch (Exception failure) {
                runOnUiThread(() -> failed(token, "Automatic detection unavailable. Search for a city instead."));
            }
        }, "Weather location detection").start();
    }

    private void failed(int token, String message) {
        if (!isFinishing() && token == request) setBusy(false, message);
    }

    private void setBusy(boolean busy, String message) {
        this.busy = busy;
        status.setText(message);
        results.removeAllViews();
    }

    private void choose(WeatherLocation location, boolean automatic) {
        WeatherLocation.save(this, location, automatic);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    private TextView label(String text, int size, Typeface face, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        view.setTypeface(face);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView button(String text, int size) {
        TextView button = label(text, size, medium, Color.WHITE);
        button.setPadding(px(24), 0, px(24), 0);
        button.setBackground(focusBackground(20));
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        button.setClickable(true);
        return button;
    }

    private StateListDrawable focusBackground(int radius) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_focused}, surface(radius, 0xFF354255, Color.WHITE));
        states.addState(new int[0], surface(radius, 0xFF202C3C, 0xFF48576A));
        return states;
    }

    private GradientDrawable surface(int radius, int fill, int edge) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(px(radius));
        drawable.setStroke(px(2), edge);
        return drawable;
    }

    private void add(LinearLayout container, View view, int gap, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(height));
        params.topMargin = px(gap);
        container.addView(view, params);
    }

    private int px(float value) { return Math.round(value * scale); }
}
