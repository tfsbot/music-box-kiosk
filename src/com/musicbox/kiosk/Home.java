package com.musicbox.kiosk;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** The only home screen: YouTube Music, camera, speaker status and a PIN-protected parent menu. */
public class Home extends Activity {
    private static final String YTM = "com.google.android.apps.youtube.music";
    private static final int BG = 0xFF14182B, PANEL = 0xFF222944, DIM = 0xFFB4BCD6;

    private final Handler handler = new Handler();
    private final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
    private SharedPreferences prefs;
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private BluetoothProfile a2dp;
    private boolean restartingBt;
    private volatile boolean removed;
    private int wrongPins;
    private long pinBlockedUntil;
    private TextView battery, speaker, warning;

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                int pct = 100 * i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                boolean charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                battery.setText((charging ? "Charging " : "") + pct + "%");
                battery.setTextColor(pct <= 15 && !charging ? 0xFFFF6B5E : DIM);
            } else if (restartingBt && bt.getState() == BluetoothAdapter.STATE_OFF) {
                restartingBt = false;
                bt.enable();
            }
            refresh();
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("kiosk", MODE_PRIVATE);
        dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        admin = new ComponentName(this, Admin.class);
        if (isOwner()) for (String p : new String[]{"BLUETOOTH_CONNECT", "READ_EXTERNAL_STORAGE",
                "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO"}) grant(getPackageName(), "android.permission." + p);
        buildUi();
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        registerReceiver(events, f);
        if (bt != null) bt.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int p, BluetoothProfile x) { a2dp = x; refresh(); }
            @Override public void onServiceDisconnected(int p) { a2dp = null; refresh(); }
        }, BluetoothProfile.A2DP);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(events);
        if (a2dp != null) bt.closeProfileProxy(BluetoothProfile.A2DP, a2dp);
        super.onDestroy();
    }
    @Override protected void onResume() {
        super.onResume();
        new Thread(() -> { if (!removed) PhotoGuard.set(getApplicationContext(), true); }).start();
        if (locked()) applyLock();
        refresh();
    }
    @Override public void onBackPressed() { }

    // ---- Screen ----

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setGravity(Gravity.CENTER);
        return t;
    }

    private void tile(LinearLayout root, TextView t, int color, int height, float weight, Runnable tap) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(22));
        t.setBackground(g);
        t.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height, weight);
        p.setMargins(0, dp(7), 0, dp(7));
        root.addView(t, p);
    }

    private TextView appTile(String label, String pkg) {
        TextView t = text(label, 28, Color.WHITE);
        try {
            Drawable d = getPackageManager().getApplicationIcon(pkg == null ? "" : pkg);
            d.setBounds(0, 0, dp(84), dp(84));
            t.setCompoundDrawables(null, d, null, null);
            t.setCompoundDrawablePadding(dp(10));
        } catch (PackageManager.NameNotFoundException ignored) { }
        t.setPadding(0, dp(28), 0, dp(12));
        return t;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(18), dp(14), dp(18), dp(14));
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Music Box", 26, Color.WHITE);
        title.setGravity(Gravity.START);
        title.setOnLongClickListener(v -> { askPin(); return true; });
        battery = text("", 15, DIM);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(battery);
        root.addView(top);

        warning = text("", 16, Color.WHITE);
        tile(root, warning, 0xFFB3261E, dp(56), 0, this::lockNow);
        tile(root, appTile("Music", YTM), 0xFFC4302B, 0, 1, this::openMusic);
        tile(root, appTile("Camera", cameraPackage(this)), 0xFF1C6FB5, 0, 1, this::openCamera);
        tile(root, text("My Photos", 24, Color.WHITE), 0xFF2E8B57, dp(84), 0, () -> startActivity(new Intent(this, Photos.class)));
        speaker = text("", 18, Color.WHITE);
        tile(root, speaker, PANEL, dp(72), 0, this::reconnectSpeaker);
        setContentView(root);
    }

    private boolean canUseBt() {
        return bt != null && (Build.VERSION.SDK_INT < 31
                || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED);
    }

    private void refresh() {
        warning.setVisibility(locked() && isOwner() ? View.GONE : View.VISIBLE);
        warning.setText(isOwner() ? "Not locked. Tap to lock." : "Lockdown not set up yet (needs USB)");
        if (!canUseBt()) { speaker.setText("Speaker status needs lockdown set up"); return; }
        if (restartingBt || !bt.isEnabled()) { speaker.setText("Bluetooth is off. Tap to turn on."); return; }
        List<BluetoothDevice> on = a2dp == null ? new ArrayList<>() : a2dp.getConnectedDevices();
        speaker.setText(on.isEmpty() ? "No speaker. Turn it on, then tap here."
                : "Playing on: " + (on.get(0).getName() == null ? "speaker" : on.get(0).getName()));
    }

    // ---- Kid's buttons ----

    private void openMusic() {
        Intent i = getPackageManager().getLaunchIntentForPackage(YTM);
        if (i == null) toast("YouTube Music is not installed"); else startActivity(i);
    }

    static String cameraPackage(Context c) {
        ResolveInfo r = c.getPackageManager().resolveActivity(
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), PackageManager.MATCH_SYSTEM_ONLY);
        return r == null || r.activityInfo.packageName.equals("android") ? null : r.activityInfo.packageName;
    }
    private void openCamera() {
        String pkg = cameraPackage(this);
        Intent i = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) toast("No camera app found"); else startActivity(i);
    }

    /** Restarting Bluetooth makes Android reconnect to the speaker it last used. */
    private void reconnectSpeaker() {
        // Android 13+ only lets a device owner switch Bluetooth, which this app becomes over USB.
        if (!canUseBt()) return;
        if (!bt.isEnabled()) { bt.enable(); return; }
        if (a2dp != null && !a2dp.getConnectedDevices().isEmpty()) return;
        toast("Looking for your speaker...");
        restartingBt = bt.disable();
        refresh();
    }

    // ---- Lockdown ----

    private boolean isOwner() { return dpm.isDeviceOwnerApp(getPackageName()); }
    private boolean locked() { return prefs.getBoolean("locked", false); }
    private boolean inLockTask() {
        return ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getLockTaskModeState()
                != ActivityManager.LOCK_TASK_MODE_NONE;
    }

    private void lockNow() {
        if (!isOwner()) { toast("Lockdown must be turned on over USB first"); return; }
        if (!prefs.contains("pin")) { choosePin(this::lockNow); return; }
        prefs.edit().putBoolean("locked", true).apply();
        applyLock();
        refresh();
    }

    private void applyLock() {
        if (!isOwner()) return;
        String cam = cameraPackage(this);
        List<String> ok = new ArrayList<>();
        ok.add(getPackageName()); ok.add(YTM);
        if (cam != null) ok.add(cam);
        dpm.setLockTaskPackages(admin, ok.toArray(new String[0]));
        dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_HOME
                | DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS   // power-off menu
                | DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO);    // clock, Wi-Fi, battery
        // Permission pop-ups cannot appear while locked, so answer them now.
        grant(YTM, "android.permission.POST_NOTIFICATIONS");
        if (cam != null) for (String p : new String[]{"CAMERA", "RECORD_AUDIO", "READ_EXTERNAL_STORAGE",
                "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO"}) grant(cam, "android.permission." + p);
        IntentFilter home = new IntentFilter(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addCategory(Intent.CATEGORY_DEFAULT);
        dpm.addPersistentPreferredActivity(admin, home, new ComponentName(this, Home.class));
        for (String type : new String[]{"image/*", "video/*"}) for (String action : new String[]{
                Intent.ACTION_VIEW, "com.android.camera.action.REVIEW"}) try {
            IntentFilter view = new IntentFilter(action, type);
            view.addDataScheme("content");
            view.addCategory(Intent.CATEGORY_DEFAULT);
            dpm.addPersistentPreferredActivity(admin, view, new ComponentName(this, Photos.class));
        } catch (IntentFilter.MalformedMimeTypeException e) { throw new RuntimeException(e); }
        dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
        dpm.setKeyguardDisabled(admin, true);
        if (!inLockTask()) startLockTask();
    }

    private void grant(String pkg, String permission) {
        try {
            dpm.setPermissionGrantState(admin, pkg, permission, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED);
        } catch (RuntimeException ignored) { }  // not used by this app or Android version
    }

    private void unlock() {
        prefs.edit().putBoolean("locked", false).apply();
        if (isOwner()) {
            if (inLockTask()) stopLockTask();
            dpm.clearPackagePersistentPreferredActivities(admin, getPackageName());
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
            dpm.setKeyguardDisabled(admin, false);
        }
        refresh();
    }

    // ---- Parent menu ----

    private EditText pinField() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return e;
    }

    private void choosePin(Runnable then) {
        EditText e = pinField();
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Parent: choose a PIN")
                .setMessage("At least 4 digits. To open the parent menu later, press and hold \"Music Box\" at the top.")
                .setView(e).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (e.length() < 4) { e.setError("At least 4 digits"); return; }
            prefs.edit().putString("pin", hash(e.getText().toString())).apply();
            d.dismiss();
            if (then != null) then.run();
        });
    }

    private void askPin() {
        if (!prefs.contains("pin")) { parentMenu(); return; }
        if (SystemClock.elapsedRealtime() < pinBlockedUntil) { toast("Too many tries. Wait a minute."); return; }
        EditText e = pinField();
        new AlertDialog.Builder(this).setTitle("Parent PIN").setView(e).setNegativeButton("Cancel", null)
                .setPositiveButton("OK", (d, w) -> {
                    if (hash(e.getText().toString()).equals(prefs.getString("pin", ""))) { wrongPins = 0; parentMenu(); return; }
                    toast("Wrong PIN");
                    if (++wrongPins >= 5) { wrongPins = 0; pinBlockedUntil = SystemClock.elapsedRealtime() + 60000; }
                }).show();
    }

    private void parentMenu() {
        new AlertDialog.Builder(this).setTitle(locked() ? "Parent menu: locked" : "Parent menu: not locked")
                .setItems(new String[]{"Lock now", "Pair a Bluetooth speaker", "Wi-Fi", "All Android settings",
                        "Normal home screen", "Change PIN", "Remove lockdown completely"}, (d, i) -> {
                    switch (i) {
                        case 0: lockNow(); break;
                        case 1: leave(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); break;
                        case 2: leave(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
                        case 3: leave(new Intent(Settings.ACTION_SETTINGS)); break;
                        case 4: normalHome(); break;
                        case 5: choosePin(null); break;
                        case 6: confirmRemove(); break;
                    }
                }).show();
    }

    private void leave(Intent i) {
        unlock();
        toast("Unlocked. Come back to Music Box and tap the red bar to lock.");
        // Leaving lock mode takes a moment; starting straight away can be refused.
        handler.postDelayed(() -> startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)), 600);
    }

    private void normalHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(home, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || pkg.equals("com.android.settings")) continue;
            leave(home.setClassName(pkg, r.activityInfo.name));
            return;
        }
        toast("No other home screen found");
    }

    @SuppressWarnings("deprecation")
    private void confirmRemove() {
        new AlertDialog.Builder(this).setTitle("Remove lockdown?")
                .setMessage("The phone goes back to normal, and photos can reach the internet again. Setting lockdown up again needs USB, and usually another reset.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> {
                    unlock();
                    removed = true;
                    PhotoGuard.set(getApplicationContext(), false);
                    if (isOwner()) dpm.clearDeviceOwnerApp(getPackageName());
                    refresh();
                }).show();
    }

    private static String hash(String pin) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(("musicbox:" + pin).getBytes("UTF-8")))
                s.append(String.format("%02x", b));
            return s.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
