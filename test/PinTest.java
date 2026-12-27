package com.musicbox.kiosk;

import android.content.SharedPreferences;
import java.util.*;

/** Plain Java test, run by test.sh. */
public class PinTest {
    static class Prefs implements SharedPreferences, SharedPreferences.Editor {
        final Map<String, Object> m = new HashMap<>();
        public Map<String, ?> getAll() { return m; }
        @SuppressWarnings("unchecked") private <T> T get(String k, T d) { return m.containsKey(k) ? (T) m.get(k) : d; }
        public String getString(String k, String d) { return get(k, d); }
        public Set<String> getStringSet(String k, Set<String> d) { return get(k, d); }
        public int getInt(String k, int d) { return get(k, d); }
        public long getLong(String k, long d) { return get(k, d); }
        public float getFloat(String k, float d) { return get(k, d); }
        public boolean getBoolean(String k, boolean d) { return get(k, d); }
        public boolean contains(String k) { return m.containsKey(k); }
        public Editor edit() { return this; }
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        private Editor put(String k, Object v) { m.put(k, v); return this; }
        public Editor putString(String k, String v) { return put(k, v); }
        public Editor putStringSet(String k, Set<String> v) { return put(k, v); }
        public Editor putInt(String k, int v) { return put(k, v); }
        public Editor putLong(String k, long v) { return put(k, v); }
        public Editor putFloat(String k, float v) { return put(k, v); }
        public Editor putBoolean(String k, boolean v) { return put(k, v); }
        public Editor remove(String k) { m.remove(k); return this; }
        public Editor clear() { m.clear(); return this; }
        public boolean commit() { return true; }
        public void apply() { }
    }

    static void ok(boolean b, String what) { if (!b) throw new AssertionError(what); System.out.println("ok  " + what); }

    public static void main(String[] a) {
        long t = 1_000_000_000L;
        Prefs p = new Prefs();
        ok(!new Pin(p).isSet(), "no PIN at first");
        new Pin(p).set("2468");
        ok(!p.m.toString().contains("2468") && !p.m.get("pin").equals(Pin.oldHash("2468")), "PIN stored salted, not plain");
        ok(new Pin(p).check("2468", t), "right PIN opens");
        for (int i = 0; i < 4; i++) ok(!new Pin(p).check("0000", t), "wrong try " + (i + 1) + " refused");
        ok(new Pin(p).blockedFor(t) == 0, "4 wrong tries do not block");
        ok(new Pin(p).check("2468", t) && new Pin(p).blockedFor(t) == 0, "right PIN clears the count");
        // A new Pin object each time stands in for the app or phone restarting.
        for (int i = 0; i < 5; i++) new Pin(p).check("0000", t);
        ok(new Pin(p).blockedFor(t) == Pin.MINUTE, "5th wrong try blocks a minute, kept after a restart");
        ok(!new Pin(p).check("2468", t + 1000), "even the right PIN waits while blocked");
        ok(new Pin(p).blockedFor(t - 900_000_000L) == Pin.MINUTE, "clock going backwards: one more minute, not days");
        new Pin(p).check("0000", t += Pin.MINUTE);
        ok(new Pin(p).blockedFor(t) == 2 * Pin.MINUTE, "6th wrong try blocks two minutes");
        for (int i = 0; i < 30; i++) new Pin(p).check("0000", t += Pin.MAX_BLOCK);
        ok(new Pin(p).blockedFor(t) == Pin.MAX_BLOCK, "block stops growing at an hour");
        ok(new Pin(p).check("2468", t + Pin.MAX_BLOCK) && new Pin(p).blockedFor(t) == 0, "right PIN works once the block ends");
        Prefs old = new Prefs();
        old.putString("pin", Pin.oldHash("1357"));
        ok(!new Pin(old).check("1234", t), "old-style PIN: wrong one refused");
        ok(new Pin(old).check("1357", t) && old.contains("salt"), "old-style PIN: right one opens and is upgraded");
        ok(new Pin(old).check("1357", t), "upgraded PIN still opens");
    }
}
