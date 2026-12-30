package com.fireframe.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

final class WeatherLocation {
    private static final String LOCATION = "weatherLocation";
    private static final String AUTOMATIC = "weatherAutomatic";
    private static final String LAST_DETECTION = "weatherLastDetection";
    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static boolean detecting;
    static final WeatherLocation DEFAULT = new WeatherLocation("Darmstadt", "Hessen", "Germany", "DE", "DE-HE", 49.87, 8.65);

    final String city, region, country, countryCode, subdivisions;
    final double latitude, longitude;

    WeatherLocation(String city, String region, String country, String countryCode, String subdivisions,
                    double latitude, double longitude) {
        if (city.isEmpty() || !countryCode.matches("[A-Z]{2}") || Double.isNaN(latitude)
                || Double.isNaN(longitude) || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw new IllegalArgumentException("Invalid weather location");
        }
        this.city = city;
        this.region = region;
        this.country = country;
        this.countryCode = countryCode;
        this.subdivisions = subdivisions;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    String description() {
        return city + (region.isEmpty() || region.equals(city) ? "" : ", " + region)
                + (country.isEmpty() ? "" : ", " + country);
    }

    String key() {
        return city + "|" + countryCode + "|" + subdivisions + "|" + latitude + "|" + longitude;
    }

    boolean inSubdivision(String code) {
        for (String part : subdivisions.split(",")) if (part.equals(code)) return true;
        return false;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
    }

    static WeatherLocation load(Context context) {
        try {
            JSONObject json = new JSONObject(prefs(context).getString(LOCATION, ""));
            return new WeatherLocation(json.getString("city"), json.optString("region"), json.optString("country"),
                    json.getString("countryCode"), json.optString("subdivisions"),
                    json.getDouble("latitude"), json.getDouble("longitude"));
        } catch (Exception ignored) {
            return DEFAULT;
        }
    }

    static boolean automatic(Context context) {
        return prefs(context).getBoolean(AUTOMATIC, false);
    }

    static void save(Context context, WeatherLocation location, boolean automatic) {
        try {
            JSONObject json = new JSONObject();
            json.put("city", location.city);
            json.put("region", location.region);
            json.put("country", location.country);
            json.put("countryCode", location.countryCode);
            json.put("subdivisions", location.subdivisions);
            json.put("latitude", location.latitude);
            json.put("longitude", location.longitude);
            prefs(context).edit().putString(LOCATION, json.toString()).putBoolean(AUTOMATIC, automatic)
                    .putLong(LAST_DETECTION, automatic ? System.currentTimeMillis() : 0).apply();
        } catch (Exception failure) {
            throw new IllegalStateException("Couldn't save weather location", failure);
        }
    }

    // Only selected automatic mode performs IP lookup; the last usable location survives failures.
    static void refreshAutomatic(Context context, Runnable changed) {
        Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        long previous = prefs(app).getLong(LAST_DETECTION, 0);
        if (!automatic(app) || detecting || (now >= previous && now - previous < DAY)) return;
        prefs(app).edit().putLong(LAST_DETECTION, now).apply();
        detecting = true;
        String previousKey = load(app).key();
        new Thread(() -> {
            WeatherLocation result = null;
            try { result = detect(); } catch (Exception ignored) {}
            WeatherLocation detected = result;
            new Handler(Looper.getMainLooper()).post(() -> {
                detecting = false;
                if (detected != null && automatic(app) && previousKey.equals(load(app).key())
                        && prefs(app).getLong(LAST_DETECTION, 0) == now) {
                    save(app, detected, true);
                    changed.run();
                }
            });
        }, "Weather automatic location").start();
    }

    static WeatherLocation detect() throws Exception {
        JSONObject json = new JSONObject(get("https://ipapi.co/json/"));
        if (json.optBoolean("error")) throw new IllegalStateException("Automatic location unavailable");
        String countryCode = json.getString("country_code").toUpperCase(Locale.ROOT);
        String region = json.optString("region", "");
        String code = json.optString("region_code", "").toUpperCase(Locale.ROOT);
        String subdivision = code.matches("[A-Z0-9]{1,3}") ? countryCode + "-" + code : "";
        return new WeatherLocation(json.getString("city"), region, json.optString("country_name"),
                countryCode, subdivision, json.getDouble("latitude"), json.getDouble("longitude"));
    }

    // A user-submitted city search. Nominatim provides ISO subdivision codes for holiday matching.
    static List<WeatherLocation> search(String query) throws Exception {
        String url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=6"
                + "&accept-language=en&q=" + URLEncoder.encode(query, "UTF-8");
        JSONArray json = new JSONArray(get(url));
        List<WeatherLocation> results = new ArrayList<>();
        for (int i = 0; i < json.length(); i++) {
            JSONObject item = json.getJSONObject(i);
            JSONObject address = item.optJSONObject("address");
            if (address == null) continue;
            String country = address.optString("country_code").toUpperCase(Locale.ROOT);
            String city = item.optString("name");
            String region = address.optString("state", address.optString("region", address.optString("province")));
            StringBuilder subdivisions = new StringBuilder();
            Iterator<String> keys = address.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!key.startsWith("ISO3166-2-lvl")) continue;
                String code = address.optString(key).toUpperCase(Locale.ROOT);
                if (code.startsWith(country + "-")) {
                    if (subdivisions.length() > 0) subdivisions.append(',');
                    subdivisions.append(code);
                }
            }
            try {
                WeatherLocation location = new WeatherLocation(city, region, address.optString("country"),
                        country, subdivisions.toString(), item.getDouble("lat"), item.getDouble("lon"));
                results.add(location);
            } catch (IllegalArgumentException ignored) {}
        }
        return results;
    }

    static String get(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("User-Agent", "FireFrameWeather/1.3 (personal Fire TV weather dashboard)");
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, count);
                if (bytes.size() > 1_000_000) throw new IllegalStateException("Response too large");
            }
            return bytes.toString("UTF-8");
        } finally {
            connection.disconnect();
        }
    }
}
