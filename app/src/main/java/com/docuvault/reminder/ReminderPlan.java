package com.docuvault.reminder;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Date rules for reminders. Plain Java, with no Android dependencies. */
public final class ReminderPlan {
    /** Days before an expiry date on which to notify, one row per Settings choice. */
    private static final int[][] EXPIRY_OPTIONS = {{90, 30, 7, 1, 0}, {30, 7, 1, 0}, {7, 1, 0}};
    /** A reminder the user created notifies the day before and at its own time. */
    private static final int[] REMINDER_STAGES = {1, 0};
    private static final long DAY = 24L * 60 * 60 * 1000;

    private ReminderPlan() { }

    public static int[] expiryStages(int option) {
        return EXPIRY_OPTIONS[option < 0 || option >= EXPIRY_OPTIONS.length ? 0 : option].clone();
    }

    public static int[] reminderStages() { return REMINDER_STAGES.clone(); }

    /** Local time that is daysBefore days ahead of the date, or -1 if the input is invalid. */
    static long triggerAt(String isoDate, String time, int daysBefore) {
        Date parsed = parse(isoDate + " " + time, "yyyy-MM-dd HH:mm", TimeZone.getDefault());
        if (parsed == null) return -1;
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(parsed);
        calendar.add(Calendar.DAY_OF_YEAR, -daysBefore);
        return calendar.getTimeInMillis();
    }

    /** The earliest stage still in the future, or -1 when there is none. */
    public static long nextTrigger(String isoDate, String time, int[] stages, long now) {
        long next = -1;
        for (int days : stages) {
            long at = triggerAt(isoDate, time, days);
            if (at > now && (next < 0 || at < next)) next = at;
        }
        return next;
    }

    /**
     * The stage to schedule. A stage that was planned but not delivered in the last day
     * (phone off, or a delayed alarm) is kept so that it is still shown.
     */
    public static long chooseTrigger(String isoDate, String time, int[] stages, long planned, long now) {
        if (planned > 0 && planned <= now && now - planned < DAY) {
            for (int days : stages) if (triggerAt(isoDate, time, days) == planned) return planned;
        }
        return nextTrigger(isoDate, time, stages, now);
    }

    /** Whole calendar days from today to the date: negative once it has passed. */
    public static int daysUntil(String isoDate, long now) {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        Date end = parse(isoDate, "yyyy-MM-dd", utc), start = parse(today, "yyyy-MM-dd", utc);
        if (end == null || start == null) return Integer.MAX_VALUE;
        return (int) ((end.getTime() - start.getTime()) / DAY);
    }

    /** "today", "tomorrow", "in 12 days" or "3 days ago". */
    public static String relativeDay(int days) {
        if (days == 0) return "today";
        if (days == 1) return "tomorrow";
        if (days == -1) return "yesterday";
        return days > 0 ? "in " + days + " days" : -days + " days ago";
    }

    private static Date parse(String value, String pattern, TimeZone zone) {
        if (value == null) return null;
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
        format.setTimeZone(zone);
        format.setLenient(false);
        try { return format.parse(value); }
        catch (ParseException error) { return null; }
    }
}
