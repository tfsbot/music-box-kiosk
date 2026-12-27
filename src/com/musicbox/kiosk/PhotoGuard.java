package com.musicbox.kiosk;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;
import java.util.Arrays;
import java.util.List;

/** Keeps pictures on the phone. Applies whether or not the kiosk is locked. */
class PhotoGuard {
    /** Apps that can read every picture and also use the internet: switched off entirely. */
    private static final String[] OFF = {
            "com.google.android.apps.photos", "com.google.android.apps.nbu.files",
            "com.google.android.apps.restore", "com.mediatek.ygps",
            "com.sec.android.gallery3d", "com.sec.android.app.myfiles"};  // names not on this phone are skipped
    private static final List<String> PHOTO_PERMISSIONS = Arrays.asList(
            "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
            "android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE");

    static synchronized void set(Context c, boolean on) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(c, Admin.class);
        if (!dpm.isDeviceOwnerApp(c.getPackageName())) return;
        for (String p : OFF) try {
            if (dpm.isApplicationHidden(admin, p) != on) dpm.setApplicationHidden(admin, p, on);
        } catch (RuntimeException e) { Log.w("PhotoGuard", "hide " + p, e); }

        String cam = Home.cameraPackage(c);
        int state = on ? DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED : DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
        for (PackageInfo p : c.getPackageManager().getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            if (p.requestedPermissions == null || p.packageName.equals(cam) || p.packageName.equals(c.getPackageName())) continue;
            for (String perm : p.requestedPermissions) if (PHOTO_PERMISSIONS.contains(perm)) try {
                if (dpm.getPermissionGrantState(admin, p.packageName, perm) != state)
                    dpm.setPermissionGrantState(admin, p.packageName, perm, state);
            } catch (RuntimeException e) { Log.w("PhotoGuard", p.packageName + " " + perm, e); }
        }
        try {
            String want = on ? c.getPackageName() : null;
            if (!java.util.Objects.equals(want, dpm.getAlwaysOnVpnPackage(admin))) dpm.setAlwaysOnVpnPackage(admin, want, false);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { Log.w("PhotoGuard", "camera offline", e); }
    }
}
