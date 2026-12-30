package com.fireframe.home;

import java.util.Calendar;
import java.util.TimeZone;

/** Local Solar Hijri day and month, without a network or Android API dependency. */
final class PersianDate {
    private static final String[] MONTHS = {"فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};

    static String format(long instant, TimeZone zone) {
        Calendar c = new java.util.GregorianCalendar(zone, java.util.Locale.ROOT);
        c.setTimeInMillis(instant);
        return format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static String format(int year, int month, int day) {
        int[] before = {0,31,59,90,120,151,181,212,243,273,304,334};
        int y = year - 1600;
        int leapYear = month > 2 ? y + 1 : y;
        int days = 365 * y + (leapYear + 3) / 4 - (leapYear + 99) / 100
                + (leapYear + 399) / 400 - 80 + day + before[month - 1];
        days %= 12053;
        days %= 1461;
        if (days > 365) days = (days - 1) % 365;
        int m = days < 186 ? 1 + days / 31 : 7 + (days - 186) / 30;
        int d = 1 + (days < 186 ? days % 31 : (days - 186) % 30);
        String number = Integer.toString(d);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < number.length(); i++) text.append((char) ('۰' + number.charAt(i) - '0'));
        return text + " " + MONTHS[m - 1];
    }
}
