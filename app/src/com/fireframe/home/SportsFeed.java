package com.fireframe.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fixture data and calendar reminders. All network and file reads run off the UI thread. */
final class SportsFeed {
    static final long MINUTE = 60_000L;
    static final long DAY = 24 * 60 * MINUTE;
    static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    static final String[] KEYS = {"bundesliga", "champions", "premier", "iran_football", "volleyball", "table_tennis", "athletics", "wrestling", "olympics"};
    static final String[] LABELS = {"Bundesliga", "Champions League", "Premier League", "Iran football", "Volleyball", "Table tennis", "Athletics / running", "Wrestling", "Olympics"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static List<Event> events = Collections.emptyList();
    private static final Set<Listener> waiting = new HashSet<>();
    private static long nextRefresh;
    private static boolean loading;
    private static boolean fetched;
    private static boolean partial;
    private SportsFeed() {}

    interface Listener { void show(List<Event> events); }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
    }
    static boolean enabled(Context context, String key) { return prefs(context).getBoolean("sports_" + key, true); }
    static boolean spoilerFree(Context context) { return prefs(context).getBoolean("sportsSpoilerFree", true); }
    static boolean widgetEnabled(Context context) { return prefs(context).getBoolean("sportsWidget", true); }
    static boolean hasFetched() { return fetched; }
    static boolean partial() { return partial; }
    static String label(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return LABELS[i];
        return key;
    }

    static final class Event {
        final String id, category, title, source, url, broadcaster, score, status;
        final long start, end;
        final boolean timed, iran;
        final List<String> iptvChannels;
        final long listingCheckedAt;
        final boolean listingMatched;
        Event(String id, String category, String title, long start, long end, boolean timed, boolean iran,
              String status, String source, String url, String broadcaster, String score) {
            this(id, category, title, start, end, timed, iran, status, source, url, broadcaster, score, Collections.emptyList(), 0, false);
        }
        Event(String id, String category, String title, long start, long end, boolean timed, boolean iran,
              String status, String source, String url, String broadcaster, String score,
              List<String> channels, long checkedAt, boolean matched) {
            this.iptvChannels=Collections.unmodifiableList(new ArrayList<>(channels));
            this.listingCheckedAt=checkedAt; this.listingMatched=matched;
            this.id=id; this.category=category; this.title=title; this.start=start; this.end=end;
            this.timed=timed; this.iran=iran; this.status=status; this.source=source;
            this.url=url; this.broadcaster=broadcaster; this.score=score;
        }
        boolean live(long now) { return timed && "live".equals(status) && now >= start && now < end; }
        boolean upcoming(long now) { return end > now && !"finished".equals(status) && !"cancelled".equals(status); }
        boolean watchable() { return !"postponed".equals(status) && !"cancelled".equals(status) && !"finished".equals(status); }
        boolean listingValid(long now) { return listingCheckedAt > 0 && now >= listingCheckedAt && now-listingCheckedAt <= IranGuide.MAX_AGE; }
        boolean soon(long now) { return watchable() && timed && start > now && start-now <= 30*MINUTE; }
        String when(long now) {
            if ("postponed".equals(status)) return "Postponed";
            if ("cancelled".equals(status)) return "Cancelled";
            if (live(now)) return "LIVE";
            if (soon(now)) return "Starts in " + Math.max(1, (start-now+MINUTE-1)/MINUTE) + " min";
            if (timed && start <= now) return "Scheduled now";
            if (!timed && start <= now) return "Tournament dates";
            String datePattern = format(start,"yyyy",BERLIN).equals(format(now,"yyyy",BERLIN))
                    ? "EEE d MMM" : "EEE d MMM yyyy";
            String date = format(start, datePattern, BERLIN);
            if (timed) return date + " · " + format(start, "HH:mm", BERLIN);
            String endDate = format(end-1, datePattern, BERLIN);
            return date.equals(endDate) ? date : date + " – " + endDate;
        }
        String meta(long now, boolean spoilerFree, boolean showBroadcaster) {
            String name=label(category);
            if (iran && !category.equals("iran_football")) name="Iran · "+name;
            return name + "  ·  " + when(now) + (!showBroadcaster || broadcaster.isEmpty() ? "" : "  ·  " + broadcaster)
                    + (!spoilerFree && !score.isEmpty() && live(now) ? "  ·  " + score : "");
        }
    }

    static List<Event> upcoming(Context context, List<Event> all, long horizon) {
        long now=System.currentTimeMillis();
        List<Event> result=new ArrayList<>();
        for (Event event:all) if (enabled(context,event.category) && event.upcoming(now) && event.start<=now+horizon) result.add(event);
        result.sort(Comparator.comparingLong((Event e)->e.start).thenComparing(e->!e.iran).thenComparing(e->e.title));
        return result;
    }
    static List<Event> home(Context context, List<Event> all) {
        long now=System.currentTimeMillis();
        List<Event> result=new ArrayList<>();
        for (Event event:all) {
            if (enabled(context,event.category) && event.upcoming(now) && (event.live(now) || event.soon(now))) {
                result.add(event);
            }
        }
        result.sort(Comparator.comparing((Event e)->!e.live(now))
                .thenComparing(e->!e.iran).thenComparingLong(e->e.start));
        return result;
    }

    static void update(Context context, Listener listener) {
        listener.show(events);
        long now=SystemClock.elapsedRealtime();
        if (now<nextRefresh) return;
        waiting.add(listener);
        if (loading) return;
        loading=true;
        Context app=context.getApplicationContext();
        new Thread(()->{
            List<Event> saved = loadSnapshot(app);
            if (!saved.isEmpty()) MAIN.post(() -> {
                if (!fetched) {
                    events = saved;
                    partial = true;
                    for (Listener pending : new ArrayList<>(waiting)) pending.show(events);
                }
            });
            Fetcher fetcher=new Fetcher(app);
            List<Event> result=fetcher.fetch();
            if (!fetcher.partial) saveSnapshot(app, result);
            MAIN.post(()->{
                events=result;
                fetched=true;
                partial=fetcher.partial;
                loading=false;
                nextRefresh=SystemClock.elapsedRealtime()+(partial ? 1 : 5)*MINUTE;
                for (Listener pending:new ArrayList<>(waiting)) pending.show(events);
                waiting.clear();
            });
        },"Sports schedules").start();
    }

    private static List<Event> loadSnapshot(Context context) {
        List<Event> saved = new ArrayList<>();
        try {
            SharedPreferences p = context.getSharedPreferences("sportsSnapshot", Context.MODE_PRIVATE);
            long now = System.currentTimeMillis(), age = now - p.getLong("time", 0);
            if (age < 0 || age > 2*DAY) return mergeIranGuide(saved, IranGuide.programmes(context), IranGuide.snapshot(context).optLong("fetchedAt"), now);
            JSONArray rows = new JSONArray(p.getString("events", "[]"));
            for (int i=0; i<rows.length(); i++) {
                JSONObject e = rows.getJSONObject(i);
                Event event = new Event(e.getString("id"), e.getString("category"), e.getString("title"), e.getLong("start"), e.getLong("end"),
                        e.getBoolean("timed"), e.getBoolean("iran"), Arrays.asList("postponed", "cancelled", "finished").contains(e.optString("status")) ? e.optString("status") : "scheduled", e.getString("source"), e.getString("url"),
                        age <= 30*MINUTE ? e.getString("broadcaster") : "", "");
                if (event.upcoming(now) || !event.watchable() && event.start>=now-2*DAY) saved.add(event);
            }
        } catch (Exception ignored) { saved.clear(); }
        return mergeIranGuide(saved, IranGuide.programmes(context), IranGuide.snapshot(context).optLong("fetchedAt"), System.currentTimeMillis());
    }

    private static void saveSnapshot(Context context, List<Event> events) {
        try {
            JSONArray rows = new JSONArray();
            for (Event e : events) rows.put(new JSONObject().put("id",e.id).put("category",e.category).put("title",e.title)
                    .put("start",e.start).put("end",e.end).put("timed",e.timed).put("iran",e.iran)
                    .put("source",e.source).put("url",e.url).put("status", e.status).put("broadcaster",e.broadcaster));
            context.getSharedPreferences("sportsSnapshot", Context.MODE_PRIVATE).edit().putString("events",rows.toString())
                    .putLong("time",System.currentTimeMillis()).apply();
        } catch (Exception ignored) {}
    }

    /** Merge only unambiguous team identities within five minutes; never attach by time alone. */
    static List<Event> mergeIranGuide(List<Event> fixtures, JSONArray rows, long checkedAt, long now) {
        List<Event> out = new ArrayList<>();
        for (Event e : fixtures) {
            if (e.id.startsWith("ir-guide-") || e.source.equals("Varzesh3 schedule")) continue;
            String broadcaster = cleanBroadcaster(e.broadcaster);
            Event clean = new Event(e.id,e.category,e.title,e.start,e.end,e.timed,e.iran,e.status,e.source,e.url,broadcaster,e.score);
            int duplicate = -1;
            for (int i=0;i<out.size();i++) if (sameFixture(out.get(i),clean,5*MINUTE)) { duplicate=i; break; }
            if (duplicate < 0) out.add(clean);
            else {
                Event prior = out.get(duplicate);
                Event primary = clean.source.equals("ESPN") && !prior.source.equals("ESPN") ? clean : prior;
                Event other = primary == prior ? clean : prior;
                out.set(duplicate, new Event(primary.id,primary.category,primary.title,primary.start,primary.end,primary.timed,
                    primary.iran||other.iran,primary.status,primary.source,primary.url,joinBroadcasters(primary.broadcaster,other.broadcaster),primary.score));
            }
        }
        if (checkedAt <= 0 || checkedAt > now || now-checkedAt > IranGuide.MAX_AGE) return out;
        for (int n=0;n<rows.length();n++) {
            JSONObject row = rows.optJSONObject(n); if (row==null) continue;
            String category = IranGuide.category(row), title=row.optString("title"), channel=row.optString("channel");
            if (category.isEmpty() || !(channel.equals("IRIB 3") || channel.equals("Varzesh TV"))) continue;
            long start=row.optLong("start"), end=row.optLong("end");
            if (start<=0 || end<=now || end<=start || start>now+7*DAY || SportsMatch.fixtureKey(title).isEmpty()) continue;
            Event listing = new Event("ir-guide-"+row.optString("id"),category,title,start,end,true,category.equals("iran_football"),
                "scheduled","Varzesh3 schedule",IranGuide.SOURCE,"","");
            List<Integer> candidates=new ArrayList<>(); boolean conflict=false;
            for (int i=0;i<out.size();i++) {
                Event e=out.get(i);
                if (!e.category.equals(category) || !SportsMatch.sameTeams(e.title,title)) continue;
                long delta=Math.abs(e.start-start);
                if (delta<=DAY && (!e.watchable() || delta>5*MINUTE)) conflict=true;
                if (delta<=5*MINUTE && e.watchable()) candidates.add(i);
            }
            if (conflict || candidates.size()>1) continue;
            int at=candidates.isEmpty()?-1:candidates.get(0);
            Event base=at<0?listing:out.get(at);
            List<String> channels=new ArrayList<>(base.iptvChannels);
            if (!channels.contains(channel)) channels.add(channel);
            String broadcast=channel.equals("IRIB 3")?"IRIB 3 (Iran listing)":"IRIB Varzesh (Iran listing)";
            Event merged=new Event(base.id,base.category,base.title,base.start,base.end,base.timed,base.iran,base.status,
                base.source,base.url,joinBroadcasters(base.broadcaster,broadcast),base.score,channels,checkedAt,
                base.listingMatched || at>=0 && !base.id.startsWith("ir-guide-"));
            if(at<0) out.add(merged); else out.set(at,merged);
        }
        return out;
    }
    private static boolean sameFixture(Event a, Event b, long tolerance) {
        return a.timed && b.timed && a.category.equals(b.category) && Math.abs(a.start-b.start)<=tolerance
                && SportsMatch.sameTeams(a.title,b.title);
    }
    private static String cleanBroadcaster(String text) {
        List<String> keep=new ArrayList<>();
        for(String s:text.split("\\|")) if(!s.contains("(Iran listing)") && !s.trim().isEmpty()) keep.add(s.trim());
        return android.text.TextUtils.join(" | ",keep);
    }
    private static String joinBroadcasters(String first, String second) {
        Set<String> names=new java.util.LinkedHashSet<>();
        for(String raw:(first+"|"+second).split("\\|")) if(!raw.trim().isEmpty()) names.add(raw.trim());
        return android.text.TextUtils.join(" | ",names);
    }

    private static final class Fetcher {
        final Context context;
        final long now=System.currentTimeMillis();
        final List<Event> result=new ArrayList<>();
        boolean partial;
        Fetcher(Context context) { this.context=context; }
        List<Event> fetch() {
            Calendar today=Calendar.getInstance(BERLIN); today.setTimeInMillis(now);
            int year=today.get(Calendar.YEAR), season=today.get(Calendar.MONTH)>=Calendar.JULY?year:year-1;
            league("bundesliga","bl1","ger.1",season,"https://www.bundesliga.com/en/bundesliga");
            league("champions","ucl","uefa.champions",season,"https://www.uefa.com/uefachampionsleague/");
            league("premier","pl","eng.1",season,"https://www.premierleague.com/fixtures");
            iranFootball();
            footballBroadcasts("de");
            sportsDb("volleyball","https://www.thesportsdb.com/api/v1/json/123/eventsnext.php?id=141822","iran-vb",true);
            sportsDb("iran_football","https://www.thesportsdb.com/api/v1/json/123/eventsnext.php?id=134511","iran-football",true);
            sportsSeason("volleyball","5083",year); sportsSeason("volleyball","5083",year+1);
            sportsSeason("table_tennis","5641",year); sportsSeason("table_tennis","5641",year+1);
            sportsSeason("athletics","5785",year); sportsSeason("athletics","5785",year+1);
            sportsSeason("athletics","5007",year); sportsSeason("athletics","5007",year+1);
            publishedCalendar();
            ardStreams();
            List<Event> merged = mergeIranGuide(result, IranGuide.programmes(context), IranGuide.snapshot(context).optLong("fetchedAt"), now);
            Map<String,Event> unique=new LinkedHashMap<>();
            for(Event e:merged) {
                if ((!e.upcoming(now) && e.watchable()) || e.start<now-2*DAY || e.start>now+700*DAY) continue;
                String key=e.category+"|"+e.start+"|"+e.title.toLowerCase(Locale.ROOT);
                if(!unique.containsKey(key)) unique.put(key,e);
            }
            return new ArrayList<>(unique.values());
        }

        void league(String category,String league,String espn,int season,String link) {
            List<Event> fixtures=new ArrayList<>();
            try {
                JSONArray rows=new JSONArray(cached("liga-"+league+"-"+season,
                        "https://api.openligadb.de/getmatchdata/"+league+"/"+season,60*MINUTE,2*DAY));
                for(int i=0;i<rows.length();i++) {
                    JSONObject item=rows.getJSONObject(i);
                    if(item.optBoolean("matchIsFinished")) continue;
                    long start=parse(item.optString("matchDateTimeUTC"),UTC);
                    if(start<=0||start+125*MINUTE<now) continue;
                    JSONObject a=item.optJSONObject("team1"),b=item.optJSONObject("team2");
                    if(a==null||b==null) continue;
                    String home=a.optString("teamName"),away=b.optString("teamName");
                    if(home.isEmpty()||away.isEmpty()) continue;
                    fixtures.add(new Event("ol-"+item.optInt("matchID"),category,home+" vs "+away,start,start+125*MINUTE,true,false,
                            "scheduled","OpenLigaDB",link,"",""));
                }
            } catch(Exception failure) { fail(category,failure); }
            // ESPN day scoreboard confirms LIVE/finished and occasionally lists German broadcasters.
            // Replace today's fixtures only when the scoreboard returns actual matches for this league/day.
            String day=format(now,"yyyyMMdd",BERLIN);
            boolean today=false;
            for(Event e:fixtures) if(format(e.start,"yyyyMMdd",BERLIN).equals(day)) today=true;
            if(today) {
                try {
                    JSONObject data=new JSONObject(cached("espn-"+espn+"-"+day,
                            "https://site.api.espn.com/apis/site/v2/sports/soccer/"+espn+"/scoreboard?dates="+day,5*MINUTE,10*MINUTE));
                    JSONArray items=data.optJSONArray("events");
                    if(items!=null&&items.length()>0) {
                        List<Event> official=new ArrayList<>();
                        for(int i=0;i<items.length();i++) {
                            Event e=espnEvent(items.getJSONObject(i),category,false,link);
                            if(e!=null&&format(e.start,"yyyyMMdd",BERLIN).equals(day)) official.add(e);
                        }
                        if(!official.isEmpty()) {
                            fixtures.removeIf(e->format(e.start,"yyyyMMdd",BERLIN).equals(day));
                            fixtures.addAll(official);
                        }
                    }
                } catch(Exception failure){fail(category+" live",failure);}
            }
            result.addAll(fixtures);
        }
        Event espnEvent(JSONObject item,String category,boolean iran,String link) throws Exception {
            JSONArray competitions=item.optJSONArray("competitions"); if(competitions==null||competitions.length()==0)return null;
            JSONObject competition=competitions.getJSONObject(0),state=competition.optJSONObject("status");
            JSONObject type=state==null?null:state.optJSONObject("type");
            if(type==null||!competition.optBoolean("timeValid",true))return null;
            String status=type.optString("state"),name=type.optString("name");
            if(!status.equals("in")&&!status.equals("pre")&&!status.equals("post"))return null;

            long start=parse(item.optString("date"),UTC); if(start<=0)return null;
            JSONArray competitors=competition.optJSONArray("competitors"); if(competitors==null)return null;
            String home="",away="",homeScore="",awayScore="";
            for(int i=0;i<competitors.length();i++) {
                JSONObject c=competitors.getJSONObject(i),team=c.optJSONObject("team"); if(team==null)continue;
                String n=team.optString("displayName");
                if("home".equals(c.optString("homeAway"))) {home=n;homeScore=c.optString("score");} else {away=n;awayScore=c.optString("score");}
            }
            if(home.isEmpty()||away.isEmpty())return null;
            String broadcast=""; JSONArray broadcasts=competition.optJSONArray("geoBroadcasts");
            if(broadcasts!=null)for(int i=0;i<broadcasts.length();i++) {
                JSONObject entry=broadcasts.optJSONObject(i); if(entry==null||!"de".equalsIgnoreCase(entry.optString("region")))continue;
                JSONObject media=entry.optJSONObject("media"); if(media!=null) broadcast=media.optString("shortName");
            }
            String eventStatus=name.contains("POSTPONED")?"postponed":name.contains("CANCELED")||name.contains("CANCELLED")?"cancelled":status.equals("in")?"live":status.equals("post")?"finished":"scheduled";
            String score=homeScore.matches("[0-9]+")&&awayScore.matches("[0-9]+")?homeScore+"–"+awayScore:"";
            return new Event("espn-"+item.optString("id"),category,home+" vs "+away,start,start+150*MINUTE,true,iran,eventStatus,"ESPN",link,broadcast,score);
        }
        void iranFootball() {
            try {
                JSONObject json=new JSONObject(cached("iran-espn","https://site.api.espn.com/apis/site/v2/sports/soccer/all/teams/469/schedule",60*MINUTE,2*DAY));
                JSONArray items=json.optJSONArray("events"); if(items==null)return;
                for(int i=0;i<items.length();i++) {Event e=espnEvent(items.getJSONObject(i),"iran_football",true,"https://www.the-afc.com/en/national/teams.html");if(e!=null)result.add(e);}
            }catch(Exception failure){fail("Iran football",failure);}
        }
        // Public TV listings carry match-specific broadcaster names for each market.
        void footballBroadcasts(String region) {
            try {
                String page = cached("tv-guide-"+region, "https://www.fotmob.com/tv-guide/"+region, 5*MINUTE, 30*MINUTE);
                Matcher data = Pattern.compile("<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL).matcher(page);
                if (!data.find()) throw new IllegalStateException("TV listings unavailable");
                JSONObject days = new JSONObject(data.group(1)).getJSONObject("props").getJSONObject("pageProps")
                        .getJSONObject("fallback").getJSONObject("tvguide-groups:"+region);
                java.util.Iterator<String> dates = days.keys();
                while (dates.hasNext()) {
                    JSONArray leagues = days.getJSONArray(dates.next());
                    for (int i=0; i<leagues.length(); i++) {
                        JSONObject league = leagues.getJSONObject(i);
                        JSONArray matches = league.getJSONArray("matches");
                        for (int j=0; j<matches.length(); j++) {
                            JSONObject match = matches.getJSONObject(j);
                            String home = match.getJSONObject("home").getString("name");
                            String away = match.getJSONObject("away").getString("name");
                            int leagueId = league.optInt("leagueId");
                            boolean iran = home.equalsIgnoreCase("Iran") || away.equalsIgnoreCase("Iran");
                            String category = leagueId==47 ? "premier" : leagueId==54 ? "bundesliga" : leagueId==42 ? "champions" : iran ? "iran_football" : "";
                            if (category.isEmpty()) continue;
                            long start = parse(match.optString("utcTime"),UTC);
                            if (start<=0 || start+150*MINUTE<=now) continue;
                            List<String> channels = new ArrayList<>();
                            JSONArray listings = match.getJSONArray("channels");
                            for (int k=0; k<listings.length(); k++) {
                                String name = listings.getJSONObject(k).optString("name");
                                if (region.equals("de") && !name.isEmpty()) channels.add(name);
                                if (region.equals("ir") && (name.equalsIgnoreCase("IRIB Varzesh") || name.equalsIgnoreCase("Shabake 3") || name.equalsIgnoreCase("IRIB 3")))
                                    channels.add(name + " (Iran listing)");
                            }
                            if (channels.isEmpty()) continue;
                            String title = home+" vs "+away;
                            Event existing = null;
                            for (Event event:result) {
                                if (event.category.equals(category) && Math.abs(event.start-start)<MINUTE && SportsMatch.sameTeams(event.title, title)) {
                                    existing = event;
                                    break;
                                }
                            }
                            String broadcast = android.text.TextUtils.join(" | ", channels);
                            if (existing != null && !existing.broadcaster.isEmpty()) broadcast = existing.broadcaster+" | "+broadcast;
                            String status = match.optBoolean("isLive") ? "live" : existing == null ? "scheduled" : existing.status;
                            if (existing != null) {
                                result.remove(existing);
                                result.add(new Event(existing.id, category, existing.title, existing.start, existing.end, true, iran || existing.iran,
                                        status, existing.source, existing.url, broadcast, existing.score));
                            } else {
                                result.add(new Event("tv-"+match.optInt("id"),category,title,start,start+150*MINUTE,true,iran,status,
                                        "FotMob TV guide","https://www.fotmob.com/tv-guide/"+region,broadcast,""));
                            }
                        }
                    }
                }
            } catch (Exception failure) { fail("football TV guide "+region, failure); }
        }
        String teamKey(String title) { return SportsMatch.fixtureKey(title); }

        void sportsSeason(String category,String league,int year) {
            sportsDb(category,"https://www.thesportsdb.com/api/v1/json/123/eventsseason.php?id="+league+"&s="+year,
                    "tsdb-"+league+"-"+year,false);
        }
        void sportsDb(String category,String url,String cacheKey,boolean forceIran) {
            try {
                JSONObject json=new JSONObject(cached(cacheKey,url,6*60*MINUTE,2*DAY));
                JSONArray items=json.optJSONArray("events"); if(items==null)return;
                for(int i=0;i<items.length();i++) {
                    JSONObject item=items.optJSONObject(i); if(item==null)continue;
                    String title=item.optString("strEvent"),status=item.optString("strStatus");
                    if(title.isEmpty()||title.equals("null")||status.equals("FT")||status.equals("AET")||status.equals("PEN")||status.equals("PST")||status.equals("CANC")||status.equals("ABD"))continue;
                    String stamp=item.optString("strTimestamp"),day=item.optString("dateEvent");
                    // TheSportsDB's documented timestamp is UTC; a date alone stays date-only.
                    long start=parse(stamp,UTC); boolean timed=start>0;
                    if(!timed)start=parseDate(day); if(start<=0)continue;
                    boolean iran=forceIran||title.toLowerCase(Locale.ROOT).contains("iran");
                    result.add(new Event("ts-"+item.optString("idEvent"),category,title,start,start+(timed?150*MINUTE:DAY),timed,iran,
                            "scheduled","TheSportsDB","https://www.thesportsdb.com/event/"+item.optString("idEvent"),"",""));
                }
            }catch(Exception failure){fail(category,failure);}
        }
        void publishedCalendar() {
            try(InputStream input=context.getAssets().open("sports-calendar.json")) {
                JSONArray items=new JSONArray(read(input,500_000));
                for(int i=0;i<items.length();i++) {
                    JSONObject e=items.getJSONObject(i); long a=parseDate(e.getString("start")),b=parseDate(e.getString("end"));
                    if(a<=0||b<a)continue;
                    Calendar end=Calendar.getInstance(BERLIN);end.setTimeInMillis(b);end.add(Calendar.DATE,1);
                    result.add(new Event("calendar-"+i,e.getString("category"),e.getString("title"),a,end.getTimeInMillis(),false,e.optBoolean("iran"),
                            "scheduled",e.getString("source"),e.getString("url"),"",""));
                }
            }catch(Exception failure){fail("published calendar",failure);}
        }
        void ardStreams() {
            try {
                String html=cached("ard-streams","https://www.sportschau.de/streams/",60*MINUTE,DAY);
                Matcher matcher=Pattern.compile("data-v='([^']+)'\\s+data-v-type=\"MediaPlayer\"").matcher(html);
                Set<String> seen=new HashSet<>();
                while(matcher.find()) {
                    JSONObject data=new JSONObject(matcher.group(1).replace("&#39;","'").replace("&quot;","\"").replace("&amp;","&"));
                    if(!"video".equals(data.optString("playerType")))continue;
                    JSONObject mc=data.optJSONObject("mc");if(mc==null)continue;
                    JSONObject live=mc.optJSONObject("live"),meta=mc.optJSONObject("meta"),plugins=mc.optJSONObject("pluginData");
                    if(live==null||meta==null||plugins==null)continue;
                    JSONObject share=plugins.optJSONObject("sharing@web");if(share==null)continue;
                    String link=share.optString("link").replace("$params$","");if(!link.startsWith("https://www.sportschau.de/"))continue;
                    String title=data.optString("mediadescription"),lower=(title+" "+link).toLowerCase(Locale.ROOT);
                    String category=categoryFor(lower); if(category==null)continue;
                    long start=parse(live.optString("availFromDateTime"),UTC);if(start<=0||!seen.add(mc.optString("id")))continue;
                    boolean iran=lower.contains("iran");
                    // This is a verified broadcaster listing, not confirmation of current playback.
                    result.add(new Event("ard-"+mc.optString("id"),category,title,start,start+150*MINUTE,true,iran,
                            "scheduled","ARD Sportschau",link,"ARD Mediathek",""));
                }
            }catch(Exception failure){fail("ARD viewing schedule",failure);}
        }
        String categoryFor(String text) {
            if(text.contains("iran")&&(text.contains("fußball")||text.contains("fussball")))return "iran_football";
            if(text.contains("champions league")||text.contains("champions-league"))return "champions";
            if(text.contains("premier league")||text.contains("premier-league"))return "premier";
            if(text.contains("bundesliga")&&(text.contains("fußball")||text.contains("fussball")))return "bundesliga";
            if(text.contains("volleyball"))return "volleyball";
            if(text.contains("tischtennis"))return "table_tennis";
            if(text.contains("leichtathletik")||text.contains("marathon"))return "athletics";
            if(Pattern.compile("(?:^|[^a-z])(?:ringen|wrestling)(?:[^a-z]|$)").matcher(text).find())return "wrestling";
            if(text.contains("olympia")||text.contains("olympisch"))return "olympics";
            return null;
        }
        void fail(String source,Exception error) {partial=true; Log.w("FireFrameSports",source+" unavailable: "+error.getClass().getSimpleName());}
        String cached(String key,String url,long ttl,long maxAge) throws Exception {
            File file=new File(context.getFilesDir(),"sports-"+key+".json"); long age=now-file.lastModified();
            if(file.isFile()&&age>=0&&age<ttl)try(InputStream in=new FileInputStream(file)){return read(in,4_000_000);}
            try {
                HttpURLConnection con=(HttpURLConnection)new URL(url).openConnection();
                con.setConnectTimeout(5000);con.setReadTimeout(7000);con.setRequestProperty("User-Agent","FireFrameSports/1.0 (personal TV schedule)");
                String body;
                try(InputStream in=con.getInputStream()){body=read(in,4_000_000);}finally{con.disconnect();}
                if(body.isEmpty())throw new IllegalStateException("Empty response");
                if(!key.equals("ard-streams") && !key.startsWith("tv-guide-"))new JSONTokener(body).nextValue();
                File temp=new File(file.getPath()+".tmp");try(FileOutputStream out=new FileOutputStream(temp)){out.write(body.getBytes("UTF-8"));}
                if(!temp.renameTo(file))temp.delete();
                return body;
            }catch(Exception failure){
                if(file.isFile()&&age>=0&&age<maxAge){partial=true;try(InputStream in=new FileInputStream(file)){return read(in,4_000_000);}}
                throw failure;
            }
        }
    }
    static String read(InputStream input,int limit)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
        while((n=input.read(buffer))!=-1){bytes.write(buffer,0,n);if(bytes.size()>limit)throw new IllegalStateException("Response too large");}
        return bytes.toString("UTF-8");
    }
    private static long parse(String value,TimeZone zone) {
        if(value==null||value.length()<16)return -1;
        for(String pattern:new String[]{"yyyy-MM-dd'T'HH:mm:ss.SSSX","yyyy-MM-dd'T'HH:mm:ssX","yyyy-MM-dd'T'HH:mmX","yyyy-MM-dd'T'HH:mm:ss","yyyy-MM-dd'T'HH:mm"}) {
            try {SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.ROOT);f.setLenient(false);f.setTimeZone(zone);
                java.text.ParsePosition pos=new java.text.ParsePosition(0);Date date=f.parse(value,pos);if(date!=null&&pos.getIndex()==value.length())return date.getTime();}
            catch(Exception ignored){}
        }return -1;
    }
    private static long parseDate(String value){try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);f.setLenient(false);f.setTimeZone(BERLIN);return f.parse(value).getTime();}catch(Exception ignored){return -1;}}
    private static String format(long time,String pattern,TimeZone zone){SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);f.setTimeZone(zone);return f.format(new Date(time));}
}
