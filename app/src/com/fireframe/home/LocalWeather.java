package com.fireframe.home;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

final class LocalWeather {
    private static final String FORECAST = "https://api.open-meteo.com/v1/forecast";
    private static final long MINUTE = 60_000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Reading reading;
    private static long lastSuccess;
    private static long nextRequest;
    private static boolean loading;
    private static String requestedDate;
    private static String locationKey;
    private static int generation;

    private LocalWeather() {}

    interface Listener {
        void display(Reading weather);
    }

    private static final List<Listener> waiting = new ArrayList<>();

    static void update(Context context, Listener listener) {
        Context app = context.getApplicationContext();
        WeatherLocation.refreshAutomatic(app, () -> update(app, listener));
        WeatherLocation location = WeatherLocation.load(app);
        if (!location.key().equals(locationKey)) {
            locationKey = location.key();
            generation++;
            reading = null;
            lastSuccess = 0;
            nextRequest = 0;
            requestedDate = null;
            loading = false;
            waiting.clear();
        }
        long now = SystemClock.elapsedRealtime();
        SimpleDateFormat localDate = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        if (reading != null) localDate.setTimeZone(reading.timeZone);
        String today = localDate.format(new Date());
        if (!today.equals(requestedDate)) {
            requestedDate = today;
            nextRequest = 0;
        }
        listener.display(now - lastSuccess < 60 * MINUTE ? reading : null);
        if (now < nextRequest) return;
        if (waiting.size() < 8) waiting.add(listener);
        if (loading) return;
        loading = true;
        int requestGeneration = generation;
        new Thread(() -> {
            Reading cached = cachedReading(app, location);
            if (cached != null) MAIN.post(() -> {
                if (generation == requestGeneration && reading == null) {
                    reading = cached;
                    lastSuccess = SystemClock.elapsedRealtime();
                    for (Listener pending : waiting) pending.display(cached);
                }
            });
            Reading result = fetch(app, location);
            MAIN.post(() -> {
                // A slow response for the old city must never overwrite a newly selected city.
                if (generation != requestGeneration || !location.key().equals(WeatherLocation.load(app).key())) return;
                loading = false;
                long completed = SystemClock.elapsedRealtime();
                nextRequest = completed + (result == null ? 1 : 15) * MINUTE;
                if (result != null) {
                    reading = result;
                    lastSuccess = completed;
                }
                Reading fresh = completed - lastSuccess < 60 * MINUTE ? reading : null;
                for (Listener pending : waiting) pending.display(fresh);
                waiting.clear();
            });
        }, "Local weather").start();
    }

    static final class Reading {
        final String icon, temperature, condition;
        final List<Day> forecast;
        final TimeZone timeZone;
        final boolean holidaysAvailable;

        Reading(String icon, String temperature, String condition, List<Day> forecast,
                TimeZone timeZone, boolean holidaysAvailable) {
            this.icon = icon;
            this.temperature = temperature;
            this.condition = condition;
            this.forecast = forecast;
            this.timeZone = timeZone;
            this.holidaysAvailable = holidaysAvailable;
        }
    }

    static final class Day {
        final String label, icon, condition, highLow, holiday;
        final int weekday;

        Day(String label, Calendar date, String holiday, int code, long high, long low) {
            this.label = label;
            this.weekday = date.get(Calendar.DAY_OF_WEEK);
            this.holiday = holiday;
            this.icon = icon(code);
            this.condition = condition(code);
            this.highLow = high + "° / " + low + "°";
        }
    }

    private static Reading fetch(Context context, WeatherLocation location) {
        try {
            String url = FORECAST + "?latitude=" + location.latitude + "&longitude=" + location.longitude
                    + "&current=temperature_2m,weather_code,is_day"
                    + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                    + "&temperature_unit=celsius&timezone=auto&forecast_days=8";
            JSONObject data = new JSONObject(WeatherLocation.get(url));
            Reading result = decode(context, location, data, false);
            context.getSharedPreferences("weatherSnapshot", Context.MODE_PRIVATE).edit()
                    .putString("location", location.key()).putString("data", data.toString())
                    .putLong("time", System.currentTimeMillis()).apply();
            return result;
        } catch (Exception failure) {
            android.util.Log.w("FireFrameWeather", "Weather refresh failed", failure);
            return null;
        }
    }

    private static Reading cachedReading(Context context, WeatherLocation location) {
        try {
            android.content.SharedPreferences prefs = context.getSharedPreferences("weatherSnapshot", Context.MODE_PRIVATE);
            long age = System.currentTimeMillis() - prefs.getLong("time", 0);
            if (!location.key().equals(prefs.getString("location", "")) || age < 0 || age > 24 * 60 * MINUTE) return null;
            return decode(context, location, new JSONObject(prefs.getString("data", "")), true);
        } catch (Exception ignored) { return null; }
    }

    private static Reading decode(Context context, WeatherLocation location, JSONObject data, boolean cached) throws Exception {
        JSONObject current = data.getJSONObject("current");
            int code = current.getInt("weather_code");
            String currentIcon = code <= 1 && current.optInt("is_day", 1) == 0 ? "moon" : icon(code);
            String temperature = Math.round(current.getDouble("temperature_2m")) + " °C";
            TimeZone zone = TimeZone.getTimeZone(data.getString("timezone"));
            RegionalHolidays holidays = new RegionalHolidays(context, location);
            List<Day> forecast = parseForecast(data.getJSONObject("daily"), zone, holidays);
            return new Reading(currentIcon, temperature, condition(code) + (cached ? " · Cached" : ""), forecast, zone, holidays.available);
    }

    private static List<Day> parseForecast(JSONObject daily, TimeZone zone, RegionalHolidays holidays) throws Exception {
        JSONArray dates = daily.getJSONArray("time");
        JSONArray codes = daily.getJSONArray("weather_code");
        JSONArray highs = daily.getJSONArray("temperature_2m_max");
        JSONArray lows = daily.getJSONArray("temperature_2m_min");
        SimpleDateFormat input = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        input.setTimeZone(zone);
        input.setLenient(false);
        SimpleDateFormat output = new SimpleDateFormat("EEE d", Locale.getDefault());
        output.setTimeZone(zone);

        List<Day> forecast = new ArrayList<>(7);
        String today = input.format(new Date());
        for (int day = 0; day < dates.length() && forecast.size() < 7; day++) {
            if (dates.getString(day).compareTo(today) <= 0) continue;
            if (codes.isNull(day) || highs.isNull(day) || lows.isNull(day)) continue;
            Date parsed = input.parse(dates.getString(day));
            Calendar date = Calendar.getInstance(zone, Locale.ROOT);
            date.setTime(parsed);
            forecast.add(new Day(output.format(parsed), date, holidays.name(date), codes.getInt(day),
                    Math.round(highs.getDouble(day)), Math.round(lows.getDouble(day))));
        }
        return forecast;
    }

    private static String icon(int code) {
        if (code <= 1) return "sun";
        if (code == 2) return "cloud_sun";
        if (code == 3) return "cloud";
        if (code <= 48) return "cloud_fog";
        if (code >= 95) return "cloud_lightning";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "cloud_snow";
        return "cloud_rain";
    }

    private static String condition(int code) {
        switch (code) {
            case 0: return "Clear";
            case 1: return "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Overcast";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing drizzle";
            case 61: case 63: case 65: return "Rain";
            case 66: case 67: return "Freezing rain";
            case 71: case 73: case 75: case 77: return "Snow";
            case 80: case 81: case 82: return "Showers";
            case 85: case 86: return "Snow showers";
            case 95: case 96: case 97: case 99: return "Thunderstorms";
            default: return "Conditions unavailable";
        }
    }
}
