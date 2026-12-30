package com.fireframe.home;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks the HLS manifests configured in the local Iran IPTV playlist, from the TV itself. */
final class IptvAvailability {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2);
    private static final Map<String, Result> results = new HashMap<>();
    private static final Map<String, Set<Runnable>> waiting = new HashMap<>();
    private static final long TTL = 60_000L;
    private static final long PLAYBACK_FAILURE_TTL = 30 * 60_000L;

    enum State { CHECKING, AVAILABLE, BLOCKED, UNAVAILABLE, PLAYER_FAILED }

    static final class Result {
        final State state;
        final int code;
        final long checkedAt;

        Result(State state, int code) {
            this.state = state;
            this.code = code;
            this.checkedAt = SystemClock.elapsedRealtime();
        }
    }

    private IptvAvailability() {}

    // These are the two channels from the playlist imported into IMD TV.
    private static String streamUrl(String channel) {
        if ("Varzesh TV".equals(channel)) return "https://ncdn.telewebion.ir/varzesh/live/playlist.m3u8";
        if ("IRIB 3".equals(channel)) return "https://ncdn.telewebion.ir/tv3/live/playlist.m3u8";
        return null;
    }

    // Called on the main thread. A cache miss or expired check has no verified availability.
    static Result check(Context context, String channel, Runnable listener) {
        long failedUntil = context.getSharedPreferences("iptvAvailability", Context.MODE_PRIVATE)
                .getLong(channel, 0);
        if (failedUntil > System.currentTimeMillis())
            return new Result(State.PLAYER_FAILED, 0);
        String url = streamUrl(channel);
        if (url == null) return new Result(State.UNAVAILABLE, 0);
        Result cached = results.get(channel);
        if (cached != null && SystemClock.elapsedRealtime() - cached.checkedAt < TTL) return cached;
        Set<Runnable> listeners = waiting.get(channel);
        if (listeners == null) {
            listeners = new HashSet<>();
            waiting.put(channel, listeners);
            WORKERS.execute(() -> {
                Result result = probe(url);
                Log.i("FireFrameIPTV", channel + ": " + result.state + " HTTP " + result.code);
                MAIN.post(() -> {
                    results.put(channel, result);
                    Set<Runnable> complete = waiting.remove(channel);
                    if (complete != null) for (Runnable callback : new ArrayList<>(complete)) callback.run();
                });
            });
        }
        listeners.add(listener);
        return new Result(State.CHECKING, 0);
    }

    static void reportPlayerFailure(Context context, String channel) {
        if (streamUrl(channel) == null) return;
        long now = System.currentTimeMillis();
        android.content.SharedPreferences prefs = context.getSharedPreferences("iptvAvailability", Context.MODE_PRIVATE);
        long old = prefs.getLong(channel, 0);
        // Repeated content events from the same error screen must not keep extending the failure.
        if (old > now) return;
        prefs.edit().putLong(channel, now + PLAYBACK_FAILURE_TTL).apply();
        Log.i("FireFrameIPTV", channel + ": IMD TV reported HTTP playback failure");
    }

    private static Result probe(String url) {
        try {
            Manifest master = readManifest(new URL(url));
            if (master.result.state != State.AVAILABLE) return master.result;
            // A successful master can still point at an unavailable rendition. Check the
            // advertised playlists, without downloading media segments.
            for (String variant : master.variants) {
                Result result = readManifest(new URL(master.url, variant)).result;
                if (result.state != State.AVAILABLE) return result;
            }
            return master.result;
        } catch (Exception failure) {
            Log.i("FireFrameIPTV", "Manifest check failed: " + failure.getClass().getSimpleName());
            return new Result(State.UNAVAILABLE, 0);
        }
    }

    private static final class Manifest {
        final Result result;
        final URL url;
        final ArrayList<String> variants;
        Manifest(Result result, URL url, ArrayList<String> variants) {
            this.result = result;
            this.url = url;
            this.variants = variants;
        }
    }

    private static Manifest readManifest(URL url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(true);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/vnd.apple.mpegurl, application/x-mpegURL, */*");
        try {
            int code = connection.getResponseCode();
            if (code == 401 || code == 403 || code == 451)
                return new Manifest(new Result(State.BLOCKED, code), connection.getURL(), null);
            if (code < 200 || code >= 300)
                return new Manifest(new Result(State.UNAVAILABLE, code), connection.getURL(), null);
            ArrayList<String> variants = new ArrayList<>();
            boolean playlist = false, expectVariant = false, media = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                String line;
                int lines = 0;
                while (lines++ < 250 && (line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.equals("#EXTM3U")) playlist = true;
                    if (line.startsWith("#EXT-X-STREAM-INF:")) expectVariant = true;
                    else if (expectVariant && !line.isEmpty() && !line.startsWith("#")) {
                        variants.add(line);
                        expectVariant = false;
                        if (variants.size() >= 5) break;
                    }
                    if (line.startsWith("#EXTINF:") || line.startsWith("#EXT-X-PART:")) { media = true; break; }
                }
            }
            return new Manifest(new Result(playlist && (media || !variants.isEmpty()) ? State.AVAILABLE : State.UNAVAILABLE, code),
                    connection.getURL(), variants);
        } finally {
            connection.disconnect();
        }
    }
}
