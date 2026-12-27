package com.waaagh.battery.alarm;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

/** Sleep mode: Do Not Disturb on a schedule or by hand. */
final class Sleep {
    static int start(Context c) { return Store.prefs(c).getInt("sleepStart", 23 * 60); }
    static int end(Context c) { return Store.prefs(c).getInt("sleepEnd", 7 * 60); }
    static int days(Context c) { return Store.prefs(c).getInt("sleepDays", 127); }
    static boolean enabled(Context c) { return Store.prefs(c).getBoolean("sleepOn", false); }
    static boolean active(Context c) { return Store.prefs(c).getBoolean("sleepActive", false); }
    static long until(Context c) { return Store.prefs(c).getLong("sleepUntil", 0); }

    static boolean wakeOn(Context c) { return Store.prefs(c).getBoolean("sleepAlarm", true); }
    private static boolean scheduled(Context c) { return enabled(c) && days(c) != 0 && start(c) != end(c); }

    /**
     * When the alarm at the end of sleep mode rings next, 0 = never. Ending a scheduled night early by hand
     * does not cancel it: picking up the phone at night must not cost the morning alarm.
     */
    static long nextWake(Context c, long now) {
        int e = end(c);
        long t = scheduled(c) ? Alarm.next(e / 60, e % 60, Alarm.wakeDays(days(c), start(c), e), now) : 0;
        long manual = Store.prefs(c).getLong("manualUntil", 0);
        return manual > now && (t == 0 || manual < t) ? manual : t;
    }

    /** Keeps the alarm at the end of sleep mode in the common list in line with the settings. */
    private static void syncWake(Context c) {
        java.util.List<Alarm> list = Store.load(c);
        Alarm a = Store.find(list, Alarm.WAKE);
        if (a == null) { a = new Alarm(); a.id = Alarm.WAKE; list.add(a); }
        int e = end(c), nights = Alarm.wakeDays(days(c), start(c), e);
        boolean on = wakeOn(c);
        boolean moved = a.hour != e / 60 || a.minute != e % 60;
        a.hour = e / 60; a.minute = e % 60;
        a.days = nights == 0 ? 127 : nights;             // never "rings once": nextWake decides
        if (moved || on != a.enabled) { a.at = 0; a.autoSnoozes = 0; }
        if (!on) a.snoozeAt = 0;
        a.enabled = on;
        Store.save(c, list);
        Scheduler.sync(c);
    }

    static void startNow(Context c) {
        int e = end(c);
        Store.prefs(c).edit().putLong("manualUntil", Alarm.next(e / 60, e % 60, 0, System.currentTimeMillis()))
            .putLong("skipUntil", 0).commit();
        sync(c);
    }

    static void stopNow(Context c) {
        Store.prefs(c).edit().putLong("manualUntil", 0)
            .putLong("skipUntil", Math.max(until(c), System.currentTimeMillis())).commit();
        sync(c);
    }

    /** End of the scheduled night that contains `now`, or 0. */
    private static long windowEnd(Context c, long now) {
        int s = start(c), e = end(c);
        // the latest start at or before now is the first start after (now - 24 h)
        long begin = Alarm.next(s / 60, s % 60, 0, now - 86_400_000L);
        if (begin > now) return 0;
        int day = java.time.Instant.ofEpochMilli(begin).atZone(java.time.ZoneId.systemDefault()).getDayOfWeek().getValue() - 1;
        if ((days(c) >> day & 1) == 0) return 0;
        long finish = Alarm.next(e / 60, e % 60, 0, begin);
        return finish > now ? finish : 0;
    }

    /** Brings Do Not Disturb in line with the schedule and books the next change. */
    static void sync(Context c) {
        long now = System.currentTimeMillis();
        if (now < Scheduler.MIN_VALID_CLOCK) return;
        SharedPreferences p = Store.prefs(c);
        long manual = p.getLong("manualUntil", 0);
        if (manual <= now) manual = 0;
        long window = enabled(c) && start(c) != end(c) ? windowEnd(c, now) : 0;
        // "ended early by hand" is about the night going on now; in the daytime it must not cancel the next one
        if (window == 0) p.edit().putLong("skipUntil", 0).commit();
        else if (p.getLong("skipUntil", 0) >= window) window = 0;
        long until = Math.max(manual, window);
        boolean was = active(c), should = until > 0;
        p.edit().putBoolean("sleepActive", should).putLong("sleepUntil", until).commit();
        if (should && !was) dndOn(c);
        if (!should && was) dndOff(c);
        gray(c);
        if (should) Notes.sleep(c, until); else Notes.cancelSleep(c);

        syncWake(c);

        long next = until;
        if (next == 0 && enabled(c) && days(c) != 0) next = Alarm.next(start(c) / 60, start(c) % 60, days(c), now);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class).setAction("SLEEP_TICK"),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (next == 0) am.cancel(pi); else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
    }

    static boolean canGray(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    static boolean grayWanted(Context c) { return Store.prefs(c).getBoolean("sleepGray", true); }

    /** Black-and-white screen while sleep mode is on: the system colour correction set to "grayscale" (0). */
    static void gray(Context c) {
        if (!canGray(c)) return;
        SharedPreferences p = Store.prefs(c);
        ContentResolver r = c.getContentResolver();
        boolean mine = p.getBoolean("grayMine", false), want = active(c) && grayWanted(c);
        if (want == mine) return;
        if (want) {
            p.edit().putBoolean("grayMine", true).putInt("grayPrevOn", Settings.Secure.getInt(r, DALTONIZER_ON, 0))
                .putInt("grayPrevMode", Settings.Secure.getInt(r, DALTONIZER, -2)).commit(); // -2 = was never set
            Settings.Secure.putInt(r, DALTONIZER, 0);
            Settings.Secure.putInt(r, DALTONIZER_ON, 1);
        } else {
            boolean ours = Settings.Secure.getInt(r, DALTONIZER_ON, 0) == 1 && Settings.Secure.getInt(r, DALTONIZER, -1) == 0;
            if (ours) {
                int mode = p.getInt("grayPrevMode", -2);
                Settings.Secure.putInt(r, DALTONIZER_ON, p.getInt("grayPrevOn", 0));
                Settings.Secure.putString(r, DALTONIZER, mode == -2 ? null : String.valueOf(mode));
            }
            p.edit().putBoolean("grayMine", false).commit();
        }
    }
    private static final String DALTONIZER_ON = "accessibility_display_daltonizer_enabled", DALTONIZER = "accessibility_display_daltonizer";

    /**
     * The ordinary Do Not Disturb, so that the people allowed in the phone's own settings can call
     * ("alarms only" would silence them too). Unless those settings silence alarms: ours must always ring.
     */
    private static int filter(NotificationManager nm) {
        boolean alarms = (nm.getNotificationPolicy().priorityCategories & NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS) != 0;
        return alarms ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALARMS;
    }

    /** How many people may call during Do Not Disturb, -1 = unknown. Samsung shows its list to apps only in this text. */
    static int callers(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("mExceptionContacts=\\[([^\\]]*)]").matcher(nm.getNotificationPolicy().toString());
        if (!m.find()) return -1;
        return m.group(1).isBlank() ? 0 : m.group(1).split(",").length;
    }

    /** Called when access is granted while sleep mode is already on. */
    static void dndOn(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.isNotificationPolicyAccessGranted()) return;
        SharedPreferences p = Store.prefs(c);
        if (p.getBoolean("dndMine", false)) return;
        int filter = filter(nm);
        p.edit().putInt("dndPrev", nm.getCurrentInterruptionFilter()).putBoolean("dndMine", true).putInt("dndFilter", filter).commit();
        nm.setInterruptionFilter(filter);
    }

    private static void dndOff(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        SharedPreferences p = Store.prefs(c);
        boolean mine = p.getBoolean("dndMine", false);
        p.edit().putBoolean("dndMine", false).commit();
        if (!mine || !nm.isNotificationPolicyAccessGranted()) return;
        // changed by hand during the night: leave the user's choice alone
        if (nm.getCurrentInterruptionFilter() == p.getInt("dndFilter", NotificationManager.INTERRUPTION_FILTER_ALARMS)) {
            int prev = p.getInt("dndPrev", NotificationManager.INTERRUPTION_FILTER_ALL);
            nm.setInterruptionFilter(prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN ? NotificationManager.INTERRUPTION_FILTER_ALL : prev);
        }
    }
}
