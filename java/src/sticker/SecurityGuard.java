package sticker;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * Security utilities for Sticker Studio Pro:
 * - AES-256-GCM authenticated encryption for local config/license storage
 * - Real magic-byte validation to block disguised executables/scripts
 * - File size limits to mitigate oversized payload / DoS attacks
 * - SHA-256 integrity hashing and constant-time comparison
 */
public final class SecurityGuard {
    private SecurityGuard() {}

    private static final String MAGIC_HEADER = "SSPENC2";
    private static final int GCM_IV_LEN = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int PBKDF2_ITERATIONS = 100_000;
    private static final int SALT_LEN = 16;
    private static final long MAX_IMAGE_BYTES = 50L * 1024L * 1024L; // 50 MB
    public static final int MAX_IMAGE_DIM = 12_000;
    public static final long MAX_IMAGE_PIXELS = 64_000_000L; // 64 MP safety cap
    private static final SecureRandom RNG = new SecureRandom();
    private static final File CONFIG_DIR = new File(System.getProperty("user.home"), ".sticker_studio_pro");
    private static final File SALT_FILE = new File(CONFIG_DIR, ".salt");

    private static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            "exe", "dll", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse",
            "jar", "msi", "scr", "com", "pif", "hta", "wsf", "reg", "sh"
    );

    private static byte[] getOrCreateSalt() throws Exception {
        CONFIG_DIR.mkdirs();
        if (SALT_FILE.isFile() && SALT_FILE.length() == SALT_LEN) {
            return Files.readAllBytes(SALT_FILE.toPath());
        }
        byte[] salt = new byte[SALT_LEN];
        RNG.nextBytes(salt);
        Files.write(SALT_FILE.toPath(), salt);
        return salt;
    }

    private static SecretKeySpec deriveKey() {
        try {
            // PBKDF2-HMAC-SHA256 with 100,000 iterations + per-install random salt
            String seed = "SSP-AES256-GCM-KEY-V2|"
                    + System.getProperty("user.name", "user") + "|"
                    + System.getProperty("user.home", "") + "|"
                    + System.getProperty("os.name", "");
            byte[] salt = getOrCreateSalt();
            PBEKeySpec spec = new PBEKeySpec(seed.toCharArray(), salt, PBKDF2_ITERATIONS, 256);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] keyBytes = skf.generateSecret(spec).getEncoded();
            spec.clearPassword();
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new RuntimeException("Failed to derive encryption key", e);
        }
    }

    /**
     * Escapes HTML special characters to prevent HTML injection in Swing JLabels.
     */
    public static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * Ensures a target save path stays strictly inside its parent directory (blocks path traversal).
     */
    public static File resolveSafeChild(File dir, String rawName) throws IOException {
        if (rawName == null || rawName.isBlank()) throw new IOException("Invalid filename");
        String cleaned = rawName.replace('\\', '_').replace('/', '_').replace("..", "_").trim();
        if (cleaned.isEmpty()) throw new IOException("Invalid filename");
        File base = dir.getCanonicalFile();
        File target = new File(base, cleaned).getCanonicalFile();
        if (!target.toPath().startsWith(base.toPath())) {
            throw new SecurityException("Blocked path traversal attempt: " + rawName);
        }
        return target;
    }

    /**
     * Recursively deletes a temporary directory and its contents.
     */
    public static void deleteTempTree(Path root) {
        if (root == null) return;
        try (var stream = Files.walk(root)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {}
    }

    /**
     * Encrypts plaintext bytes using AES-256-GCM with a fresh random 96-bit IV.
     * Output format: MAGIC_HEADER (7B) | IV (12B) | CIPHERTEXT+TAG
     */
    public static byte[] encrypt(byte[] plaintext) throws Exception {
        byte[] iv = new byte[GCM_IV_LEN];
        RNG.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] ct = cipher.doFinal(plaintext);

        byte[] magic = MAGIC_HEADER.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream bos = new ByteArrayOutputStream(magic.length + iv.length + ct.length);
        bos.write(magic);
        bos.write(iv);
        bos.write(ct);
        return bos.toByteArray();
    }

    /**
     * Decrypts and authenticates AES-256-GCM data. Throws if tampered or corrupted.
     */
    public static byte[] decrypt(byte[] blob) throws Exception {
        byte[] magic = MAGIC_HEADER.getBytes(StandardCharsets.US_ASCII);
        if (blob == null || blob.length <= magic.length + GCM_IV_LEN) {
            throw new SecurityException("Encrypted data is invalid or truncated");
        }
        byte[] head = Arrays.copyOfRange(blob, 0, magic.length);
        if (!MessageDigest.isEqual(head, magic)) {
            throw new SecurityException("Invalid encrypted file header");
        }
        byte[] iv = Arrays.copyOfRange(blob, magic.length, magic.length + GCM_IV_LEN);
        byte[] ct = Arrays.copyOfRange(blob, magic.length + GCM_IV_LEN, blob.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return cipher.doFinal(ct);
    }

    /**
     * Validates an image file by extension, max size, and real binary magic bytes
     * to block disguised executables/scripts or malformed payloads.
     */
    public static void validateImageFile(File file) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("Invalid or missing file");
        }
        String name = file.getName().toLowerCase(Locale.US);
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String ext = name.substring(dot + 1);
            if (BLOCKED_EXTENSIONS.contains(ext)) {
                throw new SecurityException("Blocked unsafe file type: ." + ext);
            }
        }
        long len = file.length();
        if (len <= 0) {
            throw new IOException("File is empty: " + file.getName());
        }
        if (len > MAX_IMAGE_BYTES) {
            throw new IOException("File exceeds 50 MB safety limit: " + file.getName());
        }
        byte[] header = new byte[12];
        int read;
        try (FileInputStream fis = new FileInputStream(file)) {
            read = fis.read(header);
        }
        if (read < 4 || !isValidImageMagic(header, read)) {
            throw new SecurityException("File is not a verified image (invalid header): " + file.getName());
        }
    }

    private static boolean isValidImageMagic(byte[] h, int len) {
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (len >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 0x50 && h[2] == 0x4E && h[3] == 0x47
                && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A) return true;
        // JPEG: FF D8 FF
        if (len >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return true;
        // GIF: GIF87a / GIF89a
        if (len >= 6 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8'
                && (h[4] == '7' || h[4] == '9') && h[5] == 'a') return true;
        // BMP: BM
        if (len >= 2 && h[0] == 'B' && h[1] == 'M') return true;
        // WEBP: RIFF....WEBP
        if (len >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return true;
        // TIFF: II*\0 or MM\0*
        if (len >= 4 && ((h[0] == 'I' && h[1] == 'I' && h[2] == 0x2A && h[3] == 0x00)
                || (h[0] == 'M' && h[1] == 'M' && h[2] == 0x00 && h[3] == 0x2A))) return true;
        return false;
    }

    /**
     * Constant-time string comparison to avoid timing side-channels.
     */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Computes uppercase SHA-256 hex hash of a file.
     */
    public static String sha256Hex(File file) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file.toPath())) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02X", b));
            return sb.toString();
        } catch (Exception e) {
            return "UNAVAILABLE";
        }
    }

    /**
     * Returns a short SHA-256 fingerprint of the currently running JAR (or "DEV MODE").
     */
    public static String currentBuildFingerprint() {
        try {
            File src = new File(SecurityGuard.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (src.isFile() && src.getName().toLowerCase(Locale.US).endsWith(".jar")) {
                String full = sha256Hex(src);
                return full.length() >= 16 ? full.substring(0, 16) + "…" : full;
            }
            return "DEV BUILD";
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }

    /**
     * Verifies a companion .sha256 file if running from a packaged JAR.
     * Returns true if valid or no companion hash file exists, false if tampered.
     */
    public static boolean verifyPackagedJarIntegrity() {
        try {
            File src = new File(SecurityGuard.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (!src.isFile() || !src.getName().toLowerCase(Locale.US).endsWith(".jar")) {
                return true;
            }
            File hashFile = new File(src.getParentFile(), src.getName() + ".sha256");
            if (!hashFile.exists()) return true;
            String expected = Files.readString(hashFile.toPath(), StandardCharsets.UTF_8).trim().toUpperCase(Locale.US);
            if (expected.contains(" ")) expected = expected.split("\\s+")[0];
            String actual = sha256Hex(src);
            return constantTimeEquals(expected, actual);
        } catch (Exception e) {
            return false;
        }
    }
}
