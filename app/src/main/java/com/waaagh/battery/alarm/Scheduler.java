package com.waaagh.battery.alarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import java.util.List;

final class Scheduler {
    static final long GRACE = 10 * 60_000L;          // an alarm missed by less than this still rings
    static final long MIN_VALID_CLOCK = 1_766_000_000_000L; // clock not set yet after a boot

    static PendingIntent pending(Context c, int id, boolean snooze) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(snooze ? "SNOOZED" : "FIRE").putExtra("id", id);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 0 = nothing planned (only for the alarm of the sleep mode). A countdown keeps its moment. */
    static long next(Context c, Alarm a, long now) {
        if (a.id == Alarm.TIMER) return a.at;
        return a.id == Alarm.WAKE ? Sleep.nextWake(c, now) : Alarm.next(a.hour, a.minute, a.days, now);
    }

    /** Re-registers every alarm with the system. Safe to call at any time. */
    static void sync(Context c) {
        long now = System.currentTimeMillis();
        if (now < MIN_VALID_CLOCK) return;
        List<Alarm> list = Store.load(c);
        for (Alarm a : list) {
            if (a.enabled) {
                boolean past = a.at > 0 && a.at <= now;
                if (past && now - a.at < GRACE) {
                    // due but not delivered yet: keep it, the system fires it at once
                } else if (past && a.days == 0) {
                    a.enabled = false;
                    a.at = 0;
                    Notes.missed(c, a);
                } else {
                    if (past) Notes.missed(c, a);
                    a.at = next(c, a, now);
                }
            } else a.at = 0;
            if (a.snoozeAt > 0 && now - a.snoozeAt >= GRACE) { a.snoozeAt = 0; Notes.missed(c, a); }
            set(c, a.id, false, a.at);
            set(c, a.id, true, a.snoozeAt);
        }
        Store.save(c, list);
    }

    static void set(Context c, int id, boolean snooze, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent p = pending(c, id, snooze);
        if (at == 0) { am.cancel(p); return; }
        PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), p); // the one kind that ignores Doze
    }

    static void remove(Context c, int id) {
        set(c, id, false, 0);
        set(c, id, true, 0);
        List<Alarm> list = Store.load(c);
        list.removeIf(a -> a.id == id);
        Store.save(c, list);
    }
}
