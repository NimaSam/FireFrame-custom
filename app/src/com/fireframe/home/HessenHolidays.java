package com.fireframe.home;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** Recurring statutory public holidays in Hessen, in the local German calendar. */
final class HessenHolidays {
    private static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");

    private HessenHolidays() {}

    static String name(Calendar day) {
        switch (day.get(Calendar.MONTH)) {
            case Calendar.JANUARY:
                if (day.get(Calendar.DAY_OF_MONTH) == 1) return "New Year's Day";
                break;
            case Calendar.MAY:
                if (day.get(Calendar.DAY_OF_MONTH) == 1) return "Labour Day";
                break;
            case Calendar.OCTOBER:
                if (day.get(Calendar.DAY_OF_MONTH) == 3) return "German Unity Day";
                break;
            case Calendar.DECEMBER:
                if (day.get(Calendar.DAY_OF_MONTH) == 25) return "Christmas Day";
                if (day.get(Calendar.DAY_OF_MONTH) == 26) return "Boxing Day";
                break;
            default:
                break;
        }
        // Hessen's five Easter-relative statutory holidays.
        Calendar easter = easterSunday(day.get(Calendar.YEAR));
        int offset = day.get(Calendar.DAY_OF_YEAR) - easter.get(Calendar.DAY_OF_YEAR);
        switch (offset) {
            case -2: return "Good Friday";
            case 1: return "Easter Monday";
            case 39: return "Ascension Day";
            case 50: return "Whit Monday";
            case 60: return "Corpus Christi";
            default: return null;
        }
    }

    // Gregorian computus (Meeus/Jones/Butcher). Results are Gregorian calendar dates.
    private static Calendar easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int date = h + l - 7 * m + 114;
        GregorianCalendar easter = new GregorianCalendar(BERLIN, Locale.ROOT);
        easter.clear();
        easter.set(year, date / 31 - 1, date % 31 + 1);
        return easter;
    }
}
