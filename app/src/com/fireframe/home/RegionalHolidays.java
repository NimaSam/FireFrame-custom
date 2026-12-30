package com.fireframe.home;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** National and first-level regional public holidays, cached by country and year. */
final class RegionalHolidays {
    private static final long DAY = 24 * 60 * 60 * 1000L;
    final Context context;
    final WeatherLocation location;
    final Map<Integer, JSONArray> years = new HashMap<>();
    boolean available = true;

    RegionalHolidays(Context context, WeatherLocation location) {
        this.context = context;
        this.location = location;
    }

    String name(Calendar date) {
        // Hessen's recurring statutory holidays are calculated locally, even when offline.
        if (location.countryCode.equals("DE") && location.inSubdivision("DE-HE")) return HessenHolidays.name(date);
        int year = date.get(Calendar.YEAR);
        if (!years.containsKey(year)) years.put(year, load(year));
        JSONArray events = years.get(year);
        if (events == null) {
            available = false;
            return null;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setTimeZone(date.getTimeZone());
        String day = format.format(date.getTime());
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null || !day.equals(event.optString("date")) || !isPublic(event)) continue;
            if (!event.optBoolean("global") && !coversRegion(event.optJSONArray("counties"))) continue;
            String name = event.optString("name", event.optString("localName"));
            if (!name.isEmpty()) return name;
        }
        return null;
    }

    private boolean coversRegion(JSONArray counties) {
        if (counties == null) return false;
        for (int i = 0; i < counties.length(); i++) if (location.inSubdivision(counties.optString(i))) return true;
        return false;
    }

    private static boolean isPublic(JSONObject event) {
        JSONArray types = event.optJSONArray("types");
        if (types == null) return false;
        for (int i = 0; i < types.length(); i++) if ("Public".equals(types.optString(i))) return true;
        return false;
    }

    private JSONArray load(int year) {
        SharedPreferences cache = context.getSharedPreferences("weatherHolidayCache", Context.MODE_PRIVATE);
        String key = location.countryCode + "_" + year;
        String saved = cache.getString(key, null);
        long now = System.currentTimeMillis();
        long previous = cache.getLong(key + "_attempt", 0);
        if (now < previous || now - previous >= DAY || previous == 0) {
            cache.edit().putLong(key + "_attempt", now).apply();
            try {
                String response = WeatherLocation.get("https://date.nager.at/api/v3/PublicHolidays/"
                        + year + "/" + location.countryCode);
                JSONArray events = new JSONArray(response);
                cache.edit().putString(key, response).apply();
                return events;
            } catch (Exception ignored) {
                // Weather can still display if a country's holiday data is missing or offline.
            }
        }
        try { return saved == null ? null : new JSONArray(saved); }
        catch (Exception ignored) { return null; }
    }
}
