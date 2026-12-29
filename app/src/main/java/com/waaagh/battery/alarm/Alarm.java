package com.waaagh.battery.alarm;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.json.JSONException;
import org.json.JSONObject;

final class Alarm {
    static final int WAKE = 1_000_000;   // id of the alarm at the end of sleep mode; its time belongs to Sleep
    static final int TIMER = 1_000_001;  // id of the countdown; ids from WAKE up are not shown among the alarms
    static final String[] DAYS = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};

    int id, hour = 7, minute = 0;
    int days;           // bit 0 = Monday; 0 = rings once
    boolean enabled = true;
    String label = "";
    long at;            // scheduled time, 0 = none
    long snoozeAt;      // snoozed until, 0 = not snoozed
    int autoSnoozes;    // how many times in a row nobody answered

    /** The nearest moment it will ring; switched-off alarms come last. */
    long nextRing() {
        if (snoozeAt > 0) return at > 0 ? Math.min(at, snoozeAt) : snoozeAt;
        return at > 0 ? at : Long.MAX_VALUE;
    }

    JSONObject json() {
        try {
            return new JSONObject().put("id", id).put("h", hour).put("m", minute).put("days", days)
                .put("on", enabled).put("label", label).put("at", at)
                .put("snooze", snoozeAt).put("auto", autoSnoozes);
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static Alarm from(JSONObject o) throws JSONException {
        Alarm a = new Alarm();
        a.id = o.getInt("id"); a.hour = o.getInt("h"); a.minute = o.getInt("m"); a.days = o.getInt("days");
        a.enabled = o.getBoolean("on"); a.label = o.getString("label");
        a.at = o.getLong("at"); a.snoozeAt = o.getLong("snooze"); a.autoSnoozes = o.getInt("auto");
        return a;
    }

    /** Next moment strictly after `after` with this wall-clock time on one of the days (0 = any day). */
    static long next(int hour, int minute, int days, long after) {
        ZoneId z = ZoneId.systemDefault();
        ZonedDateTime from = java.time.Instant.ofEpochMilli(after).atZone(z);
        for (int i = 0; i <= 8; i++) {
            ZonedDateTime t = LocalDateTime.of(from.toLocalDate().plusDays(i), java.time.LocalTime.of(hour, minute)).atZone(z);
            boolean dayOk = days == 0 || (days >> (t.getDayOfWeek().getValue() - 1) & 1) == 1;
            if (dayOk && t.toInstant().toEpochMilli() > after) return t.toInstant().toEpochMilli();
        }
        throw new IllegalStateException("No next time");
    }

    /** Days on which a night ends, given the days on which it starts (minutes of the day; `end` <= `start` = next morning). */
    static int wakeDays(int nights, int start, int end) {
        return end > start ? nights : (nights << 1 | nights >> 6) & 127;
    }

    static String daysText(int days) {
        if (days == 0) return "Адин раз и хватит";
        if (days == 127) return "Кажный день";
        if (days == 31) return "Па будням";
        if (days == 96) return "Па выхадным";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((days >> i & 1) == 1) s.append(s.length() > 0 ? ", " : "").append(DAYS[i]);
        return s.toString();
    }
}
