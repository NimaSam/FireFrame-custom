package com.fireframe.home;

import java.text.Normalizer;
import java.util.*;

/** Conservative bilingual team identities. Unknown names match only their normalized spelling. */
final class SportsMatch {
    private static final Map<String,String> TEAMS = new HashMap<>();
    static {
        team("tottenham", "Tottenham Hotspur", "Tottenham", "Spurs", "تاتنهام", "تاتنهام هاتسپر");
        team("brighton", "Brighton & Hove Albion", "Brighton and Hove Albion", "Brighton", "برایتون");
        team("mancity", "Manchester City", "Man City", "منچسترسیتی", "منچستر سیتی");
        team("manutd", "Manchester United", "Man United", "Man Utd", "منچستریونایتد", "منچستر یونایتد");
        team("everton", "Everton", "اورتون");
        team("leeds", "Leeds United", "Leeds", "لیدزیونایتد", "لیدز یونایتد", "لیدز");
        team("hull", "Hull City", "Hull", "هال سیتی", "هال‌سیتی");
        team("astonvilla", "Aston Villa", "استون ویلا", "استون‌ویلا");
        team("liverpool", "Liverpool", "لیورپول");
        team("arsenal", "Arsenal", "آرسنال");
        team("chelsea", "Chelsea", "چلسی");
        team("newcastle", "Newcastle United", "Newcastle", "نیوکاسل", "نیوکاسل یونایتد");
        team("bournemouth", "AFC Bournemouth", "Bournemouth", "بورنموث");
        team("fulham", "Fulham", "فولام");
        team("westham", "West Ham United", "West Ham", "وستهام", "وستهم");
        team("nottingham", "Nottingham Forest", "ناتینگهام فارست", "ناتینگهام");
        team("bayern", "Bayern Munich", "Bayern München", "Bayern Munchen", "بایرن مونیخ");
        team("dortmund", "Borussia Dortmund", "Dortmund", "دورتموند", "بوروسیا دورتموند");
        team("leverkusen", "Bayer Leverkusen", "Bayer 04 Leverkusen", "بایر لورکوزن", "لورکوزن");
        team("frankfurt", "Eintracht Frankfurt", "اینتراخت فرانکفورت", "فرانکفورت");
        team("leipzig", "RB Leipzig", "لایپزیش", "لایپزیگ");
        team("barcelona", "Barcelona", "بارسلونا");
        team("realmadrid", "Real Madrid", "رئال مادرید");
        team("atletico", "Atletico Madrid", "Atlético Madrid", "اتلتیکو مادرید");
        team("psg", "Paris Saint-Germain", "Paris Saint Germain", "PSG", "پاری سن ژرمن", "پاری‌سن‌ژرمن");
        team("inter", "Internazionale", "Inter Milan", "Inter", "اینتر", "اینتر میلان");
        team("milan", "AC Milan", "Milan", "آث میلان", "میلان");
        team("juventus", "Juventus", "یوونتوس");
        team("esteghlal", "Esteghlal", "استقلال");
        team("kheybar", "Kheybar Khorramabad", "Kheybar Khorram Abad", "خیبر خرم آباد", "خیبر خرم‌آباد");
        team("mes", "Mes Shahr Babak", "Mes Shahrbabak", "مس شهربابک", "مس شهر بابک");
        team("tractor", "Tractor", "Tractor Sazi", "Tractor FC", "تراکتور", "تراکتورسازی");
        team("persepolis", "Persepolis", "پرسپولیس");
        team("sepahan", "Sepahan", "سپاهان");
        team("iran", "Iran", "ایران");
        team("germany", "Germany", "آلمان");
    }
    private static void team(String id, String... names) { for (String name : names) TEAMS.put(normalize(name), id); }
    static String normalize(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                .replace('ي','ی').replace('ك','ک').replaceAll("\\p{M}", "")
                .replaceAll("\\b(?:fc|afc|cf|sc|sv|vfb|vfl|f\\.c\\.)\\b", "")
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }
    static String team(String text) { String n = normalize(text); return TEAMS.containsKey(n) ? TEAMS.get(n) : n; }
    static String[] sides(String title) {
        String[] parts = title.split("(?i)\\s+(?:vs\\.?|v\\.?|–|—|-)\\s+", 2);
        if (parts.length != 2) return null;
        String home = team(parts[0]), away = team(parts[1]);
        if (home.isEmpty() || away.isEmpty() || home.equals(away)) return null;
        return new String[]{home, away};
    }
    static String fixtureKey(String title) {
        String[] s = sides(title);
        if (s == null) return "";
        Arrays.sort(s); return s[0] + ":" + s[1];
    }
    static boolean sameTeams(String first, String second) {
        String key = fixtureKey(first); return !key.isEmpty() && key.equals(fixtureKey(second));
    }
}
