package com.fireframe.home;

import java.util.TimeZone;

public final class PersianDateTest {
    static int checks;
    static void expect(String expected, String actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }
    public static void main(String[] args) {
        expect("۹ دی", PersianDate.format(2026, 12, 30));
        expect("۱ فروردین", PersianDate.format(2024, 3, 20));
        expect("۳۰ اسفند", PersianDate.format(2025, 3, 20));
        expect("۱ فروردین", PersianDate.format(2025, 3, 21));
        expect("۱ فروردین", PersianDate.format(2026, 3, 21));
        long boundary = java.time.Instant.parse("2026-12-29T23:00:00Z").toEpochMilli();
        expect("۸ دی", PersianDate.format(boundary - 1, TimeZone.getTimeZone("Europe/Berlin")));
        expect("۹ دی", PersianDate.format(boundary, TimeZone.getTimeZone("Europe/Berlin")));
        expect("۸ دی", PersianDate.format(boundary, TimeZone.getTimeZone("UTC")));
        android.icu.util.Calendar reference = android.icu.util.Calendar.getInstance(
                android.icu.util.TimeZone.getTimeZone("UTC"), new android.icu.util.ULocale("fa_IR@calendar=persian"));
        android.icu.text.SimpleDateFormat format = new android.icu.text.SimpleDateFormat("d MMMM", new android.icu.util.ULocale("fa_IR@calendar=persian"));
        format.setCalendar(reference);
        long start = java.time.Instant.parse("2000-01-01T12:00:00Z").toEpochMilli();
        long end = java.time.Instant.parse("2036-01-01T12:00:00Z").toEpochMilli();
        for (long instant = start; instant < end; instant += 86400000L)
            expect(format.format(new java.util.Date(instant)), PersianDate.format(instant, TimeZone.getTimeZone("UTC")));
        System.out.println("Persian date: " + checks + " checks passed");
    }
}
