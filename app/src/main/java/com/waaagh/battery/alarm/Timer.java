package com.waaagh.battery.alarm;

import android.content.Context;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/** The countdown. While it runs it is an ordinary one-time alarm in the common list, so it survives reboots and Doze. */
final class Timer {
    static final long MINUTE = 60_000L;

    /** When it rings, 0 = not running. */
    static long end(Context c) {
        Alarm a = Store.find(Store.load(c), Alarm.TIMER);
        return a != null && a.enabled ? a.at : 0;
    }

    /** What is left of a paused countdown, 0 = not paused. */
    static long paused(Context c) { return Store.prefs(c).getLong("timerLeft", 0); }

    /** When it went off, if nobody has stopped it yet; it counts on below zero. 0 = no. */
    static long over(Context c) { return Store.prefs(c).getLong("timerOver", 0); }

    /** The length chosen last time, in seconds. */
    static int length(Context c) { return Store.prefs(c).getInt("timerLength", 5 * 60); }

    static void start(Context c, int seconds) {
        Store.prefs(c).edit().putInt("timerLength", seconds).commit();
        run(c, seconds * 1000L);
    }

    static void run(Context c, long ms) { set(c, System.currentTimeMillis() + ms, 0); }

    static void pause(Context c) {
        long left = end(c) - System.currentTimeMillis();
        if (left > 0) set(c, 0, left);                   // otherwise it is ringing already
    }

    static void resume(Context c) { if (paused(c) > 0) run(c, paused(c)); }

    static void stop(Context c) {
        clear(c);
        if (RingService.ringingId == Alarm.TIMER) RingService.send(c, "DISMISS");
    }

    static void clear(Context c) { set(c, 0, 0); }

    static void fired(Context c, long at) { Store.prefs(c).edit().putLong("timerOver", at).commit(); }

    static void addMinute(Context c) {
        long end = end(c);
        if (end > System.currentTimeMillis()) set(c, end + MINUTE, 0);
        else if (paused(c) > 0) set(c, 0, paused(c) + MINUTE);
    }

    private static void set(Context c, long end, long left) {
        List<Alarm> list = Store.load(c);
        Alarm a = Store.find(list, Alarm.TIMER);
        if (a == null) { a = new Alarm(); a.id = Alarm.TIMER; list.add(a); }
        a.label = "ВРЕМЯ ВЫШЛА! ВАААГХ!";
        a.enabled = end > 0;
        a.at = end;
        a.snoozeAt = 0;
        if (end > 0) {                                   // for the "missed" note
            LocalTime t = Instant.ofEpochMilli(end).atZone(ZoneId.systemDefault()).toLocalTime();
            a.hour = t.getHour(); a.minute = t.getMinute();
        }
        Store.save(c, list);
        Store.prefs(c).edit().putLong("timerLeft", left).putLong("timerOver", 0).commit();
        Scheduler.sync(c);
        note(c);
    }

    /** Brings the countdown in the notification shade in line with the state. */
    static void note(Context c) {
        boolean ringing = RingService.ringingId == Alarm.TIMER;      // then the ringing has a notification of its own
        Notes.timer(c, end(c), paused(c), ringing ? 0 : over(c));
    }

    /** How long until the text for `left` changes. */
    static long tick(long left) { return Math.floorMod(left - 1, 1000L) + 1; }

    /** 4:05 or 1:04:05; a started second counts as a whole one, so 0:00 means "now"; then -0:01, -0:02. */
    static String text(long ms) {
        long n = Math.floorDiv(ms + 999, 1000L), s = Math.abs(n);
        return (n < 0 ? "-" : "") + (s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60));
    }
}
