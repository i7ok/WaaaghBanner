package com.waaagh.battery.alarm;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Everything is in device-protected storage, so alarms work after a reboot even before the first unlock. */
final class Store {
    static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("alarm", Context.MODE_PRIVATE);
    }

    static File soundFile(Context c) { return new File(c.createDeviceProtectedStorageContext().getFilesDir(), "alarm_sound"); }

    static List<Alarm> load(Context c) {
        List<Alarm> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("alarms", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Alarm.from(a.getJSONObject(i)));
        } catch (JSONException e) {
            throw new IllegalStateException("Corrupt alarm list", e);
        }
        out.sort(Comparator.comparingLong(Alarm::nextRing).thenComparingInt(a -> a.hour * 60 + a.minute));
        return out;
    }

    static void save(Context c, List<Alarm> list) {
        JSONArray a = new JSONArray();
        for (Alarm x : list) a.put(x.json());
        prefs(c).edit().putString("alarms", a.toString()).commit();
    }

    static Alarm find(List<Alarm> list, int id) {
        for (Alarm a : list) if (a.id == id) return a;
        return null;
    }
}
