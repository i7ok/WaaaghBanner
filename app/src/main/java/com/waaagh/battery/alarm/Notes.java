package com.waaagh.battery.alarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import com.waaagh.battery.R;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Notes {
    static final int RING = 101, SLEEP = 102, RING_QUIET = 103, TIMER = 104;

    static String time(long t) { return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(t)); }

    /** The first versions of these channels put a number on the app icon, and an existing channel cannot be told not to. */
    private static final String[] OLD = {"ring", "ring_cover", "sleep", "missed", "waaagh_test"};

    private static NotificationChannel channel(String id, String name, int importance) {
        NotificationChannel ch = new NotificationChannel(id, name, importance);
        ch.setShowBadge(false);                          // no numbers or dots over the app icon
        return ch;
    }

    private static NotificationManager nm(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        for (String id : OLD) nm.deleteNotificationChannel(id);
        NotificationChannel ring = channel("ring2", "Будила орёт (звонок будильника)", NotificationManager.IMPORTANCE_HIGH);
        ring.setSound(null, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); // the service plays the sound
        ring.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ring);
        NotificationChannel quiet = channel("ring_cover2", "Будила на внешнем экране", NotificationManager.IMPORTANCE_LOW);
        quiet.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(quiet);
        nm.createNotificationChannel(channel("sleep2", "Дрых (режим сна)", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(channel("timer", "Тикалка (таймер)", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(channel("missed2", "Проспанные будилы", NotificationManager.IMPORTANCE_DEFAULT));
        return nm;
    }

    private static Notification.Action service(Context c, String action, String title) {
        PendingIntent p = PendingIntent.getService(c, 0, new Intent(c, RingService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, title, p).build();
    }

    /**
     * @param loud with the full-screen window. The quiet one keeps the service in the foreground while the cover
     *             shows the banner: Samsung would cover it with its own pop-up for a loud notification.
     */
    static Notification ring(Context c, Alarm a, boolean loud) {
        nm(c);
        PendingIntent full = PendingIntent.getActivity(c, 1,
            new Intent(c, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, loud ? "ring2" : "ring_cover2").setSmallIcon(R.drawable.ic_stat_waaagh)
            .setContentTitle(a.label.isEmpty() ? "ПАДЪЁМ! ВАААГХ!" : a.label)
            .setContentText(time(System.currentTimeMillis()))
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true).setContentIntent(full)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (a.id == Alarm.TIMER) b.setContentText("").setWhen(Timer.over(c)).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .addAction(service(c, "DISMISS", "Заткнись!"));
        else b.addAction(service(c, "SNOOZE", "Ещё 10 минут")).addAction(service(c, "DISMISS", "Заткнись, встал!"));
        if (loud) b.setFullScreenIntent(full, true);
        return b.build();
    }

    static void sleep(Context c, long until) {
        PendingIntent stop = PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class).setAction("SLEEP_STOP"), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm(c).notify(SLEEP, new Notification.Builder(c, "sleep2").setSmallIcon(R.drawable.ic_stat_waaagh)
            .setContentTitle("Дрыхнем до " + time(until)).setContentText("Гроты молчат, орут тока будилы")
            .setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "Харэ дрыхнуть", stop).build()).build());
    }

    static void cancelSleep(Context c) { nm(c).cancel(SLEEP); }

    private static Notification.Action timerAction(Context c, String action, String title) {
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, title, p).build();
    }

    /** The countdown in the shade; all zeros = none. */
    static void timer(Context c, long end, long paused, long over) {
        if (end == 0 && paused == 0 && over == 0) { nm(c).cancel(TIMER); return; }
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).putExtra("timer", true),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, "timer").setSmallIcon(R.drawable.ic_stat_waaagh)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open);
        if (end > 0) b.setContentTitle("Тикалка тикает").setContentText("Рванёт в " + time(end))
            .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .addAction(timerAction(c, "TIMER_PAUSE", "Пагоди"));
        else if (over > 0) b.setContentTitle("Тикалка рванула!").setContentText("Рвануло в " + time(over))
            .setWhen(over).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);     // below zero
        else b.setContentTitle("Тикалка ждёт").setContentText("Осталась " + Timer.text(paused)).setShowWhen(false)
            .addAction(timerAction(c, "TIMER_RESUME", "Тикай дальше"));
        nm(c).notify(TIMER, b.addAction(timerAction(c, "TIMER_STOP", over > 0 ? "Заткнись!" : "Сломать")).build());
    }

    static void missed(Context c, Alarm a) {
        nm(c).notify(100_000 + a.id, new Notification.Builder(c, "missed2").setSmallIcon(R.drawable.ic_stat_waaagh)
            .setContentTitle((a.id == Alarm.TIMER ? "Тикалка рванула в " : "Проспали будилу ") + String.format(Locale.ROOT, "%02d:%02d", a.hour, a.minute))
            .setContentText(a.id == Alarm.TIMER ? "" : a.label).setAutoCancel(true).build());
    }
}
