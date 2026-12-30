package com.fireframe.home;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import org.json.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/** One bounded text download per day, shared by the widget and the local XMLTV endpoint. */
final class IranGuide {
    static final long DAY = 86_400_000L, MAX_AGE = 2 * DAY;
    static final String SOURCE = "https://www.varzesh3.ir/";
    private static final int JOB = 87661;
    private static final long FLEX = DAY / 20; // Android minimum: 5% of the interval.
    private static boolean busy;
    private static AtomicFile file(Context c) { return new AtomicFile(new File(c.getFilesDir(), "iran-guide.json")); }

    static void start(Context c) {
        Context app = c.getApplicationContext();
        JobScheduler jobs = (JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        boolean scheduled = false;
        if (jobs != null) for (JobInfo job : jobs.getAllPendingJobs()) if (job.getId() == JOB && job.getIntervalMillis() == DAY &&
                (android.os.Build.VERSION.SDK_INT < 24 || job.getFlexMillis() == FLEX)) scheduled = true;
        if (jobs != null && !scheduled) {
            JobInfo.Builder builder = new JobInfo.Builder(JOB, new ComponentName(c, IranGuideJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setBackoffCriteria(3_600_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true);
            if (android.os.Build.VERSION.SDK_INT >= 24) builder.setPeriodic(DAY, FLEX);
            else builder.setPeriodic(DAY);
            jobs.schedule(builder.build());
        }
        new Thread(() -> refresh(app), "Daily Iran guide").start();
    }

    static synchronized JSONObject snapshot(Context c) {
        try (InputStream in = file(c).openRead()) { return new JSONObject(read(in, 256_000)); }
        catch (Exception e) { return new JSONObject(); }
    }

    static boolean refresh(Context c) {
        long now = System.currentTimeMillis();
        synchronized (IranGuide.class) {
            long success = snapshot(c).optLong("fetchedAt");
            long attempt = c.getSharedPreferences("iranGuide", 0).getLong("attempt", 0);
            if (busy || (now >= success && success > 0 && now - success < DAY)) return true;
            if (now >= attempt && attempt > 0 && now - attempt < 3_600_000L) return false;
            busy = true;
            c.getSharedPreferences("iranGuide", 0).edit().putLong("attempt", now).apply();
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection)new URL(SOURCE).openConnection();
            conn.setConnectTimeout(12_000); conn.setReadTimeout(12_000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 FireFrame schedule/1.0");
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
            String page;
            try (InputStream in = conn.getInputStream()) { page = read(in, 2_000_000); }
            JSONArray rows = parse(page, now);
            JSONObject data = new JSONObject().put("fetchedAt", now).put("source", SOURCE).put("programmes", rows);
            synchronized (IranGuide.class) {
                AtomicFile target = file(c); FileOutputStream out = null;
                try { out = target.startWrite(); out.write(data.toString().getBytes("UTF-8")); target.finishWrite(out); }
                catch (Exception e) { if (out != null) target.failWrite(out); throw e; }
            }
            Log.i("FireFrameGuide", "Saved " + rows.length() + " scheduled broadcasts");
            return true;
        } catch (Exception e) {
            Log.w("FireFrameGuide", "Refresh failed; retaining cache: " + e.getClass().getSimpleName());
            return false;
        } finally {
            if (conn != null) conn.disconnect();
            synchronized (IranGuide.class) { busy = false; }
        }
    }

    static String read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[8192];
        long deadline = android.os.SystemClock.elapsedRealtime() + 25_000L;
        for (int n; (n = in.read(b)) != -1;) {
            if (android.os.SystemClock.elapsedRealtime() > deadline) throw new IOException("Schedule read deadline");
            if (out.size() + n > limit) throw new IOException("Schedule response too large");
            out.write(b, 0, n);
        }
        return new String(out.toByteArray(), "UTF-8");
    }

    /** Reads only the explicit TV listings; Anten-only and unknown channels are excluded. */
    static JSONArray parse(String page, long now) throws Exception {
        Matcher m = Pattern.compile("self\\.__next_f\\.push\\((.*?)\\)</script>", Pattern.DOTALL).matcher(page);
        JSONArray days = null;
        while (m.find()) {
            JSONArray frame = new JSONArray(m.group(1));
            String payload = frame.optString(1);
            String key = "\"dailyConductors\":"; int at = payload.indexOf(key);
            if (at >= 0) { days = (JSONArray)new JSONTokener(payload.substring(at + key.length())).nextValue(); break; }
        }
        if (days == null || days.length() == 0) throw new IOException("Schedule format unavailable");
        JSONArray result = new JSONArray(); Set<String> seen = new HashSet<>();
        for (int i = 0; i < days.length(); i++) {
            JSONArray items = days.getJSONObject(i).getJSONArray("conductors");
            for (int j = 0; j < items.length(); j++) {
                JSONObject e = items.getJSONObject(j); int channel = e.optInt("tvChannel", -1);
                if (channel != 1 && channel != 2) continue;
                String raw = e.optString("scheduledStartOn");
                SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
                fmt.setLenient(false); fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.text.ParsePosition pos = new java.text.ParsePosition(0); Date d = fmt.parse(raw, pos);
                if (d == null || pos.getIndex() != raw.length()) continue;
                long start = d.getTime(), end = start + 3 * 3_600_000L;
                // Validate the source's separate Tehran time to catch timezone/schema changes.
                SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.ROOT);
                clock.setTimeZone(TimeZone.getTimeZone("Asia/Tehran"));
                if (!clock.format(d).equals(e.optString("startTime"))) continue;
                if (end <= now || start > now + 7 * DAY) continue;
                String id = e.optString("id"), home = e.optString("host").trim(), away = e.optString("guest").trim();
                String title = home + (away.isEmpty() ? "" : " vs " + away);
                if (id.isEmpty() || home.isEmpty() || !seen.add(channel + ":" + id)) continue;
                result.put(new JSONObject().put("id", id).put("channel", channel == 1 ? "IRIB 3" : "Varzesh TV")
                        .put("channelId", channel == 1 ? "IRIB3.ir" : "VarzeshTV.ir")
                        .put("title", title).put("competition", e.optString("title"))
                        .put("sport", e.optInt("sport")).put("start", start).put("end", end));
                if (result.length() > 200) throw new IOException("Unexpected schedule size");
            }
        }
        return result;
    }

    static JSONArray programmes(Context c) {
        JSONObject data = snapshot(c); long now = System.currentTimeMillis(), age = now - data.optLong("fetchedAt");
        JSONArray out = new JSONArray(), rows = data.optJSONArray("programmes");
        if (age < 0 || age > MAX_AGE || rows == null) return out;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject e = rows.optJSONObject(i);
            if (e != null && e.optLong("end") > now) out.put(e);
        }
        return out;
    }

    static String category(JSONObject e) {
        String title = e.optString("competition");
        if (title.contains("والیبال")) return "volleyball";
        if (title.contains("تنیس روی میز") || title.contains("پینگ")) return "table_tennis";
        if (title.contains("کشتی")) return "wrestling";
        if (title.contains("دوومیدانی") || title.contains("دو و میدانی")) return "athletics";
        if (title.contains("المپیک")) return "olympics";
        if (title.contains("بوندسلیگا") || title.equals("لیگ برتر آلمان")) return "bundesliga";
        if (title.equals("لیگ برتر انگلیس")) return "premier";
        if (title.contains("قهرمانان اروپا")) return "champions";
        if (title.contains("ایران") && e.optInt("sport") == 1) return "iran_football";
        return "";
    }

    static String xml(Context c) {
        long fetched = snapshot(c).optLong("fetchedAt");
        boolean stale = System.currentTimeMillis() - fetched >= DAY;
        StringBuilder out = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv generator-info-name=\"FireFrame daily sports listings\">");
        out.append("<channel id=\"IRIB3.ir\"><display-name>IRIB 3</display-name></channel>")
                .append("<channel id=\"VarzeshTV.ir\"><display-name>Varzesh TV</display-name></channel>");
        JSONArray rows = programmes(c);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject e = rows.optJSONObject(i);
            out.append("<programme channel=\"").append(escape(e.optString("channelId")))
                    .append("\" start=\"").append(stamp(e.optLong("start"))).append("\" stop=\"")
                    .append(stamp(e.optLong("end"))).append("\"><title>").append(escape(e.optString("title")))
                    .append("</title><desc>").append(stale ? "Cached schedule; refresh overdue. " : "Scheduled broadcast. ")
                    .append("Source: Varzesh3. End time estimated; online availability unverified. ")
                    .append(escape(e.optString("competition"))).append("</desc><url>").append(SOURCE).append("</url></programme>");
        }
        return out.append("</tv>").toString();
    }
    static String stamp(long time) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.ROOT); f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(time));
    }
    static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;"); }
}
