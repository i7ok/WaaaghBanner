package com.waaagh.battery.alarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import java.util.List;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String action = String.valueOf(i.getAction());
        Log.i("WAAAGH", "receive " + action + " id=" + i.getIntExtra("id", 0));
        switch (action) {
            case "FIRE": case "SNOOZED": fire(c, i.getIntExtra("id", 0), action.equals("SNOOZED")); break;
            case "SLEEP_TICK": Sleep.sync(c); break;
            case "SLEEP_STOP": Sleep.stopNow(c); break;
            case "TIMER_PAUSE": Timer.pause(c); break;
            case "TIMER_RESUME": Timer.resume(c); break;
            case "TIMER_STOP": Timer.stop(c); break;
            default: Scheduler.sync(c); Sleep.sync(c); Timer.note(c); // boot, update, clock or time zone change
        }
    }

    private void fire(Context c, int id, boolean snoozed) {
        List<Alarm> list = Store.load(c);
        Alarm a = Store.find(list, id);
        if (a == null || (snoozed ? a.snoozeAt == 0 : !a.enabled)) return;
        // The end of sleep mode comes at the same second and re-books a due alarm: the second copy must not ring again.
        if (!snoozed && a.at > System.currentTimeMillis() + 5_000) return;
        // ring first, bookkeeping second
        boolean busy = id == Alarm.TIMER && RingService.isRinging() && RingService.ringingId != id;
        if (id == Alarm.TIMER) Timer.fired(c, a.at);
        if (busy) Log.i("WAAAGH", "already ringing");                   // a countdown must not take the place of a ringing alarm
        else c.startForegroundService(new Intent(c, RingService.class).setAction("RING").putExtra("id", id));
        if (snoozed) a.snoozeAt = 0;
        else {
            a.autoSnoozes = 0;
            a.snoozeAt = 0;
            if (a.days == 0) { a.enabled = false; a.at = 0; }
            else a.at = Scheduler.next(c, a, System.currentTimeMillis());
        }
        Store.save(c, list);
        Scheduler.sync(c);
        if (busy) Timer.note(c);
    }
}
