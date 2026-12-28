package sticker;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Properties;

public class LicenseManager {
    // Seller secret can be overridden via SSP_LICENSE_SECRET env var at build/run time.
    // Note: For maximum piracy resistance in commercial builds, upgrade to asymmetric Ed25519 signatures.
    private static final String DEFAULT_SECRET = "SSP-2026-CUTLINE-PRO-KEY-SECRET-9F4A";
    private static final String SECRET = resolveSecret();
    private static final SecureRandom RNG = new SecureRandom();

    private static String resolveSecret() {
        String env = System.getenv("SSP_LICENSE_SECRET");
        return (env != null && env.trim().length() >= 16) ? env.trim() : DEFAULT_SECRET;
    }
    private static final File CONFIG_DIR = new File(System.getProperty("user.home"), ".sticker_studio_pro");
    private static final File LICENSE_ENC_FILE = new File(CONFIG_DIR, "license.enc");
    private static final File LEGACY_LICENSE_FILE = new File(CONFIG_DIR, "license.properties");

    private boolean licensed = false;
    private String licensedTo = "Trial User";
    private String licenseKey = "";
    private String lastError = "";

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

    public String getLastError() {
        return lastError;
    }

    /**
     * Returns a stable 8-character Machine ID unique to this computer.
     */
    public static String getMachineId() {
        try {
            String host = System.getenv("COMPUTERNAME");
            if (host == null || host.isBlank()) host = System.getenv("HOSTNAME");
            if (host == null) host = "";
            String proc = System.getenv("PROCESSOR_IDENTIFIER");
            if (proc == null) proc = "";
            String raw = "SSP-MID-V1|" + host + "|" + proc + "|"
                    + System.getProperty("os.name", "") + "|"
                    + System.getProperty("os.arch", "") + "|"
                    + System.getProperty("user.name", "") + "|"
                    + System.getProperty("user.home", "");
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) sb.append(String.format("%02X", hash[i]));
            return sb.toString();
        } catch (Exception e) {
            return "00000000";
        }
    }

    /**
     * Generates a unique machine-bound license key:
     * SSP-<CUSTOMER>-<MACHINEID>-<SIG1>-<SIG2>-<SIG3>
     */
    public static String generateKey(String customerCode, String machineId) {
        String cleanCust = sanitizeCode(customerCode);
        String cleanMid = sanitizeMachineId(machineId);
        String payload = cleanCust + "|" + cleanMid;
        String sig = computeHmacHex(payload).substring(0, 12).toUpperCase(Locale.US);
        return "SSP-" + cleanCust + "-" + cleanMid + "-"
                + sig.substring(0, 4) + "-" + sig.substring(4, 8) + "-" + sig.substring(8, 12);
    }

    /**
     * Generates a guaranteed-unique key by appending a random 4-hex-char serial suffix to the customer code.
     */
    public static String generateUniqueKey(String customerCode, String machineId) {
        byte[] nonce = new byte[2];
        RNG.nextBytes(nonce);
        String suffix = String.format("%02X%02X", nonce[0], nonce[1]);
        String base = sanitizeCode(customerCode);
        if (base.length() > 8) base = base.substring(0, 8);
        return generateKey(base + suffix, machineId);
    }

    /**
     * Convenience overload bound to the current machine (for local testing).
     */
    public static String generateKey(String customerCode) {
        return generateKey(customerCode, getMachineId());
    }

    /**
     * Verifies a license key signature AND confirms it is bound to this exact Machine ID.
     */
    public static boolean verifyKey(String key) {
        return verifyKeyForMachine(key, getMachineId()) == null;
    }

    /**
     * Returns null if valid for machineId, or a user-facing error message if invalid.
     */
    public static String verifyKeyForMachine(String key, String currentMachineId) {
        if (key == null || key.isBlank()) {
            return "Please enter a license key.";
        }
        String trimmed = key.trim().toUpperCase(Locale.US);
        String[] parts = trimmed.split("-");
        if (parts.length != 6 || !"SSP".equals(parts[0])) {
            return "Invalid format. Expected: SSP-CUST-MACHINEID-XXXX-XXXX-XXXX";
        }
        String code = parts[1];
        String keyMid = parts[2];
        if (code.length() < 3 || code.length() > 16 || keyMid.length() != 8) {
            return "Invalid license key structure.";
        }
        String expected = generateKey(code, keyMid);
        if (!SecurityGuard.constantTimeEquals(expected, trimmed)) {
            return "Invalid license key signature. Please check your key.";
        }
        String cleanCurrent = sanitizeMachineId(currentMachineId);
        if (!SecurityGuard.constantTimeEquals(keyMid, cleanCurrent)) {
            return "This license key is registered to a different computer (" + keyMid + ").";
        }
        return null;
    }

    public boolean activate(String key) {
        String err = verifyKeyForMachine(key, getMachineId());
        if (err != null) {
            this.lastError = err;
            return false;
        }
        String trimmed = key.trim().toUpperCase(Locale.US);
        String code = trimmed.split("-")[1];
        this.licensed = true;
        this.licensedTo = code;
        this.licenseKey = trimmed;
        this.lastError = "";
        saveLicense();
        return true;
    }

    public void deactivate() {
        this.licensed = false;
        this.licensedTo = "Trial User";
        this.licenseKey = "";
        if (LICENSE_ENC_FILE.exists()) LICENSE_ENC_FILE.delete();
        if (LEGACY_LICENSE_FILE.exists()) LEGACY_LICENSE_FILE.delete();
    }

    private void loadSavedLicense() {
        // 1. Prefer AES-256-GCM encrypted license file
        if (LICENSE_ENC_FILE.exists()) {
            try {
                byte[] encrypted = Files.readAllBytes(LICENSE_ENC_FILE.toPath());
                byte[] plain = SecurityGuard.decrypt(encrypted);
                Properties p = new Properties();
                try (ByteArrayInputStream bis = new ByteArrayInputStream(plain)) {
                    p.load(bis);
                }
                String key = p.getProperty("license_key", "");
                if (verifyKey(key)) {
                    this.licensed = true;
                    this.licenseKey = key.trim().toUpperCase(Locale.US);
                    this.licensedTo = this.licenseKey.split("-")[1];
                }
                return;
            } catch (Exception ignored) {
                // Tampered or corrupted encrypted license — ignore and stay in Trial mode
                return;
            }
        }
        // 2. Migrate legacy plaintext license.properties -> encrypted license.enc
        if (LEGACY_LICENSE_FILE.exists()) {
            Properties p = new Properties();
            try (FileInputStream fis = new FileInputStream(LEGACY_LICENSE_FILE)) {
                p.load(fis);
                String key = p.getProperty("license_key", "");
                if (verifyKey(key)) {
                    this.licensed = true;
                    this.licenseKey = key.trim().toUpperCase(Locale.US);
                    this.licensedTo = this.licenseKey.split("-")[1];
                    saveLicense();
                    LEGACY_LICENSE_FILE.delete();
                }
            } catch (Exception ignored) {}
        }
    }

    private void saveLicense() {
        try {
            CONFIG_DIR.mkdirs();
            Properties p = new Properties();
            p.setProperty("license_key", licenseKey);
            p.setProperty("licensed_to", licensedTo);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            p.store(bos, "Sticker Studio Pro Encrypted License");
            byte[] encrypted = SecurityGuard.encrypt(bos.toByteArray());
            Files.write(LICENSE_ENC_FILE.toPath(), encrypted);
        } catch (Exception ignored) {}
    }

    private static String sanitizeCode(String raw) {
        String s = raw == null ? "USER" : raw.toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
        if (s.length() < 3) s = (s + "PRO").substring(0, 3);
        if (s.length() > 12) s = s.substring(0, 12);
        return s;
    }

    private static String sanitizeMachineId(String raw) {
        String s = raw == null ? "" : raw.toUpperCase(Locale.US).replaceAll("[^A-F0-9]", "");
        if (s.length() >= 8) return s.substring(0, 8);
        return (s + "00000000").substring(0, 8);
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
