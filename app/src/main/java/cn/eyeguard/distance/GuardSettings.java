// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class GuardSettings {
    public static final String POPUP = "popup", BLACKOUT = "blackout", LOCK = "lock";
    public static final int MIN_DISTANCE_CM = 20, MAX_DISTANCE_CM = 500;
    public static final int MAX_RECOVERY_CM = 100;
    public final SharedPreferences prefs;
    public GuardSettings(Context context) { prefs = context.getSharedPreferences("guard", Context.MODE_PRIVATE); }
    public int limit() { return Math.max(MIN_DISTANCE_CM,Math.min(MAX_DISTANCE_CM,prefs.getInt("limit", 30))); }
    public int recovery() { return prefs.getInt("recovery", 8); }
    public int delayMillis() { return prefs.getInt("delay", 1800); }
    public boolean automatic() { return prefs.getBoolean("automatic", true); }
    public boolean vibration() { return prefs.getBoolean("vibration", true); }
    public boolean rear() { return prefs.getBoolean("rear", false); }
    public boolean wanted() { return prefs.getBoolean("wanted", false); }
    public boolean bootReminder() { return prefs.getBoolean("boot_reminder", true); }
    public boolean guideSeen() { return prefs.getBoolean("guide_seen", false); }
    public long calibrationRevision() { return prefs.getLong(profileKey()+"updated_at",0); }
    public String action() { return prefs.getString("action", BLACKOUT); }
    public boolean usesDefaultPassword() { return prefs.getString("password_hash", "").isEmpty(); }
    public String passwordHint() {
        return usesDefaultPassword() ? "默认密码：0000" : "初始默认密码：0000（已修改，请输入当前密码）";
    }
    public boolean verifyPassword(String value) {
        if (value == null || !value.matches("[0-9]{4,12}")) return false;
        if (usesDefaultPassword()) return MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),"0000".getBytes(StandardCharsets.UTF_8));
        try {
            byte[] salt=Base64.decode(prefs.getString("password_salt", ""),Base64.NO_WRAP);
            byte[] expected=Base64.decode(prefs.getString("password_hash", ""),Base64.NO_WRAP);
            return salt.length>=16 && expected.length==32 && MessageDigest.isEqual(expected,passwordHash(value,salt));
        } catch (RuntimeException e) { return false; }
    }
    public boolean changePassword(String current, String replacement) {
        if (!verifyPassword(current) || replacement==null || !replacement.matches("[0-9]{4,12}")) return false;
        byte[] salt=new byte[16]; new SecureRandom().nextBytes(salt);
        return prefs.edit().putString("password_salt",Base64.encodeToString(salt,Base64.NO_WRAP))
                .putString("password_hash",Base64.encodeToString(passwordHash(replacement,salt),Base64.NO_WRAP)).commit();
    }
    private byte[] passwordHash(String password, byte[] salt) {
        PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),salt,60000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (java.security.GeneralSecurityException e) { throw new IllegalStateException("Password verification unavailable",e); }
        finally { spec.clearPassword(); }
    }
    private String profileKey() { return rear() ? "rear_" : "front_"; }
    public float referenceSpan() { return prefs.getFloat(profileKey() + "span", 0); }
    public float referenceDistance() { return prefs.getFloat(profileKey() + "cm", 40); }
    public boolean calibrated() { return referenceSpan() > 0; }
    public boolean ownerOnly() { return prefs.getBoolean("owner_only", true); }
    public float[] template() {
        String value = prefs.getString(profileKey() + "template", "");
        if (value.isEmpty()) return null;
        try {
            String[] parts = value.split(","); float[] vector = new float[parts.length];
            for (int i = 0; i < parts.length; i++) vector[i] = Float.parseFloat(parts[i]);
            return vector;
        } catch (RuntimeException e) { return null; }
    }
    public void template(float[] vector) {
        StringBuilder value = new StringBuilder();
        for (float v : vector) { if (value.length() > 0) value.append(','); value.append(v); }
        prefs.edit().putString(profileKey() + "template", value.toString()).apply();
    }
    public void clearProfile() {
        prefs.edit().remove(profileKey() + "span").remove(profileKey() + "cm").remove(profileKey() + "template").remove(profileKey()+"updated_at").apply();
    }
    public void calibrate(float span, float cm) {
        prefs.edit().putFloat(profileKey() + "span", span).putFloat(profileKey() + "cm", cm).putLong(profileKey()+"updated_at",System.currentTimeMillis()).apply();
    }
    public void put(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
    public void put(String key, int value) { prefs.edit().putInt(key, value).apply(); }
    public void put(String key, String value) { prefs.edit().putString(key, value).apply(); }
}
