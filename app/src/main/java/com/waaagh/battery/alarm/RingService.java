package com.waaagh.battery.alarm;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.VibratorManager;
import android.util.Log;
import com.waaagh.battery.R;
import com.waaagh.battery.cover.CoverOverlayService;
import java.io.File;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

public class RingService extends Service {
    static final int SNOOZE_MIN = 10, RING_MIN = 5, MAX_AUTO = 3;
    static volatile int ringingId; // 0 = silent
    static final Set<Runnable> onStop = new CopyOnWriteArraySet<>(); // ring windows close themselves through this

    public static boolean isRinging() { return ringingId != 0; }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private PowerManager.WakeLock wake;
    private AudioFocusRequest focus;
    private int oldVolume = -1;
    private float gain;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String action = i == null ? "" : String.valueOf(i.getAction());
        if (action.equals("RING")) { ring(i.getIntExtra("id", 0)); return START_REDELIVER_INTENT; }
        if (ringingId != 0) {
            if (action.equals("SNOOZE")) snooze(false); else dismiss();
        } else stopSelf();
        return START_NOT_STICKY;
    }

    private void ring(int id) {
        Alarm a = Store.find(Store.load(this), id);
        boolean known = a != null;
        if (!known) a = new Alarm();
        startForeground(Notes.RING_QUIET, Notes.ring(this, a, false), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        if (!known) { finish(); return; }
        silence();
        ringingId = id;
        Timer.note(this);
        Log.i("WAAAGH", "ringing " + id);
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WAAAGH:ring");
        wake.acquire((RING_MIN + 1) * 60_000L);
        try { startSound(); } catch (RuntimeException e) { Log.e("WAAAGH", "sound failed", e); }
        if (Store.prefs(this).getBoolean("vibrate", true)) getSystemService(VibratorManager.class).getDefaultVibrator().vibrate(
            VibrationEffect.createWaveform(new long[]{0, 700, 700}, 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM));
        Alarm shown = a;
        CoverOverlayService.onRing(() -> { if (ringingId == id) showLoud(shown); });
        handler.postDelayed(() -> snooze(true), RING_MIN * 60_000L);
    }

    /** The ordinary way: full-screen window on the main screen. A new id, or the system would not open the window. */
    private void showLoud(Alarm a) {
        startForeground(Notes.RING, Notes.ring(this, a, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        getSystemService(NotificationManager.class).cancel(Notes.RING_QUIET);
        // Phone in use: Samsung shows only a small pill. If our app is open, go straight to the big buttons
        // (the system silently ignores this when another app is in front).
        startActivity(new Intent(this, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void startSound() {
        AudioManager am = getSystemService(AudioManager.class);
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        // own volume every time, so a zeroed alarm slider cannot mute the alarm
        int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
        int percent = Store.prefs(this).getInt("volume", 80);
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(max * percent / 100f)), 0);
        } catch (SecurityException e) { Log.w("WAAAGH", "volume is locked", e); }
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build();
        am.requestAudioFocus(focus);

        boolean inCall = am.getMode() != AudioManager.MODE_NORMAL;
        gain = 0.15f;
        File own = Store.soundFile(this); // our copy: readable before the first unlock and without media access
        Uri uri = own.exists() ? Uri.fromFile(own) : RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
        if (!play(uri, attrs)) play(Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.alarm_beep), attrs);
        if (!inCall) handler.postDelayed(this::louder, 2000);
    }

    private boolean play(Uri uri, AudioAttributes attrs) {
        if (uri == null) return false;
        MediaPlayer p = new MediaPlayer();
        try {
            p.setAudioAttributes(attrs);
            p.setDataSource(this, uri);
            p.setLooping(true);
            p.setVolume(gain, gain);
            p.prepare();
            p.setOnErrorListener((mp, what, extra) -> {
                Log.e("WAAAGH", "player error " + what);
                mp.release();
                player = null;
                Uri beep = Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.alarm_beep);
                if (!uri.equals(beep)) play(beep, attrs);
                return true;
            });
            p.start();
            player = p;
            Log.i("WAAAGH", "playing " + uri);
            return true;
        } catch (Exception e) {
            Log.e("WAAAGH", "cannot play " + uri, e);
            p.release();
            return false;
        }
    }

    private void louder() {
        gain = Math.min(1f, gain + 0.07f);
        if (player != null) player.setVolume(gain, gain);
        if (gain < 1f) handler.postDelayed(this::louder, 2000);
    }

    private void snooze(boolean auto) {
        if (ringingId == Alarm.TIMER) { finish(); return; }      // only the noise ends, the count goes on in the shade
        List<Alarm> list = Store.load(this);
        Alarm a = Store.find(list, ringingId);
        if (a != null) {
            a.autoSnoozes = auto ? a.autoSnoozes + 1 : 0;
            if (a.autoSnoozes > MAX_AUTO) { a.autoSnoozes = 0; Notes.missed(this, a); }
            else a.snoozeAt = System.currentTimeMillis() + SNOOZE_MIN * 60_000L;
            Store.save(this, list);
            Scheduler.sync(this);
        }
        finish();
    }

    private void dismiss() {
        if (ringingId == Alarm.TIMER) { Timer.clear(this); finish(); return; }
        List<Alarm> list = Store.load(this);
        Alarm a = Store.find(list, ringingId);
        if (a != null) { a.autoSnoozes = 0; a.snoozeAt = 0; Store.save(this, list); Scheduler.sync(this); }
        finish();
    }

    private void finish() {
        Log.i("WAAAGH", "stopped " + ringingId);
        silence();
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(Notes.RING);
        getSystemService(NotificationManager.class).cancel(Notes.RING_QUIET);
        Timer.note(this);
        stopSelf();
        for (Runnable r : onStop) r.run();
    }

    private void silence() {
        handler.removeCallbacksAndMessages(null);
        ringingId = 0;
        if (player != null) { player.release(); player = null; }
        getSystemService(VibratorManager.class).getDefaultVibrator().cancel();
        AudioManager am = getSystemService(AudioManager.class);
        if (focus != null) { am.abandonAudioFocusRequest(focus); focus = null; }
        if (oldVolume >= 0) {
            try { am.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0); } catch (SecurityException e) { Log.w("WAAAGH", "volume is locked", e); }
            oldVolume = -1;
        }
        if (wake != null && wake.isHeld()) wake.release();
        wake = null;
    }

    @Override public void onDestroy() { silence(); super.onDestroy(); }

    static void send(Context c, String action) { c.startService(new Intent(c, RingService.class).setAction(action)); }
}
