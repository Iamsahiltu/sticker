package sticker;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

public class LicenseManager {
    // Seller secret used to sign/verify offline license keys (change before publishing!)
    private static final String SECRET = "SSP-2026-CUTLINE-PRO-KEY-SECRET-9F4A";
    private static final File CONFIG_DIR = new File(System.getProperty("user.home"), ".sticker_studio_pro");
    private static final File LICENSE_FILE = new File(CONFIG_DIR, "license.properties");

    private boolean licensed = false;
    private String licensedTo = "Trial User";
    private String licenseKey = "";

    public LicenseManager() {
        loadSavedLicense();
    }

    public boolean isLicensed() {
        return licensed;
    }

    public String getLicensedTo() {
        return licensedTo;
    }

    public String getLicenseKey() {
        return licenseKey;
    }

    public static String generateKey(String customerCode) {
        String clean = sanitizeCode(customerCode);
        String sig = computeHmacHex(clean).substring(0, 12).toUpperCase(Locale.US);
        return "SSP-" + clean + "-" + sig.substring(0, 4) + "-" + sig.substring(4, 8) + "-" + sig.substring(8, 12);
    }

    public static boolean verifyKey(String key) {
        if (key == null) return false;
        String trimmed = key.trim().toUpperCase(Locale.US);
        String[] parts = trimmed.split("-");
        if (parts.length != 5 || !"SSP".equals(parts[0])) return false;
        String code = parts[1];
        if (code.length() < 3 || code.length() > 16) return false;
        String expected = generateKey(code);
        return expected.equals(trimmed);
    }

    public boolean activate(String key) {
        if (!verifyKey(key)) return false;
        String trimmed = key.trim().toUpperCase(Locale.US);
        String code = trimmed.split("-")[1];
        this.licensed = true;
        this.licensedTo = code;
        this.licenseKey = trimmed;
        saveLicense();
        return true;
    }

    public void deactivate() {
        this.licensed = false;
        this.licensedTo = "Trial User";
        this.licenseKey = "";
        if (LICENSE_FILE.exists()) {
            LICENSE_FILE.delete();
        }
    }

    private void loadSavedLicense() {
        if (!LICENSE_FILE.exists()) return;
        Properties p = new Properties();
        try (FileInputStream fis = new FileInputStream(LICENSE_FILE)) {
            p.load(fis);
            String key = p.getProperty("license_key", "");
            if (verifyKey(key)) {
                this.licensed = true;
                this.licenseKey = key.trim().toUpperCase(Locale.US);
                this.licensedTo = this.licenseKey.split("-")[1];
            }
        } catch (Exception ignored) {}
    }

    private void saveLicense() {
        try {
            CONFIG_DIR.mkdirs();
            Properties p = new Properties();
            p.setProperty("license_key", licenseKey);
            p.setProperty("licensed_to", licensedTo);
            try (FileOutputStream fos = new FileOutputStream(LICENSE_FILE)) {
                p.store(fos, "Sticker Studio Pro License");
            }
        } catch (Exception ignored) {}
    }

    private static String sanitizeCode(String raw) {
        String s = raw == null ? "USER" : raw.toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
        if (s.length() < 3) s = (s + "PRO").substring(0, 3);
        if (s.length() > 12) s = s.substring(0, 12);
        return s;
    }

    private static String computeHmacHex(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : raw) sb.append(String.format("%02X", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
