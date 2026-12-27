package com.musicbox.kiosk;

import android.content.SharedPreferences;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The parent PIN: stored salted and slow-hashed. Wrong tries are saved, so restarting the phone does
 * not reset them. The 5th wrong try blocks for a minute, and each one after that doubles it, up to an hour.
 */
class Pin {
    static final long MINUTE = 60000, MAX_BLOCK = 60 * MINUTE;
    private static final int FREE_TRIES = 5, ROUNDS = 50000;
    private final SharedPreferences prefs;

    Pin(SharedPreferences p) { prefs = p; }

    boolean isSet() { return prefs.contains("pin"); }

    void set(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String s = hex(salt);
        prefs.edit().putString("pin", slowHash(pin, s)).putString("salt", s)
                .remove("wrong").remove("blockedUntil").commit();
    }

    /** Milliseconds left before another try is allowed; 0 if one is allowed now. */
    long blockedFor(long now) {
        int wrong = prefs.getInt("wrong", 0);
        if (wrong < FREE_TRIES) return 0;
        long left = prefs.getLong("blockedUntil", 0) - now;
        if (left > blockLength(wrong)) {  // the clock went backwards, so start this block again
            left = blockLength(wrong);
            prefs.edit().putLong("blockedUntil", now + left).commit();
        }
        return Math.max(0, left);
    }

    boolean check(String pin, long now) {
        if (blockedFor(now) > 0) return false;
        // Count the try before checking it, so pulling the power mid-check gains nothing.
        int wrong = Math.min(prefs.getInt("wrong", 0) + 1, 1000);
        prefs.edit().putInt("wrong", wrong)
                .putLong("blockedUntil", wrong < FREE_TRIES ? 0 : now + blockLength(wrong)).commit();
        String salt = prefs.getString("salt", null);
        String hash = salt == null ? oldHash(pin) : slowHash(pin, salt);
        if (!MessageDigest.isEqual(hash.getBytes(), prefs.getString("pin", "").getBytes())) return false;
        if (salt == null) set(pin);  // PIN chosen before version 1.6: store it the new way
        else prefs.edit().remove("wrong").remove("blockedUntil").commit();
        return true;
    }

    private static long blockLength(int wrong) {
        return Math.min(MAX_BLOCK, MINUTE << Math.min(10, wrong - FREE_TRIES));
    }

    private static String slowHash(String pin, String salt) {
        try {
            return hex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(pin.toCharArray(), salt.getBytes(), ROUNDS, 256)).getEncoded());
        } catch (GeneralSecurityException e) { throw new RuntimeException(e); }
    }

    static String oldHash(String pin) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(("musicbox:" + pin).getBytes()));
        } catch (GeneralSecurityException e) { throw new RuntimeException(e); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(java.util.Locale.ROOT, "%02x", b));
        return s.toString();
    }
}
