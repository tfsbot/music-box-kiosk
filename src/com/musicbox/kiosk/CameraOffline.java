package com.musicbox.kiosk;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;

/**
 * Cuts the camera app off from the internet. Android routes only the camera's traffic into this
 * "VPN", which goes nowhere: nothing is ever read from it or sent. Other apps are not affected.
 */
public class CameraOffline extends VpnService {
    private ParcelFileDescriptor hole;

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String cam = Home.cameraPackage(this);
        if (hole == null && cam != null) try {
            hole = new Builder().setSession("Camera kept offline")
                    .addAddress("10.111.222.1", 32).addRoute("0.0.0.0", 0)
                    .addAddress("fd00:6d62::1", 128).addRoute("::", 0)
                    .addDnsServer("10.111.222.2")
                    .addAllowedApplication(cam).establish();
        } catch (PackageManager.NameNotFoundException e) { throw new RuntimeException(e); }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { if (hole != null) hole.close(); } catch (java.io.IOException ignored) { }
        hole = null;
        super.onDestroy();
    }
}
