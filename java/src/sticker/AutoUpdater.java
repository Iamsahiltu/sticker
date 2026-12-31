package sticker;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight zero-dependency GitHub Releases updater for Sticker Studio Pro.
 * Checks for newer versions, extracts a concise update description, downloads
 * and SHA-256 verifies StickerStudioPro.jar, and can hot-launch the updated
 * version in-place without manually restarting the launcher.
 */
public final class AutoUpdater {
    private static final String FALLBACK_VERSION = "2.4.0";
    public static final String CURRENT_VERSION = resolveCurrentVersion();
    private static final String RELEASES_API = "https://api.github.com/repos/Iamsahiltu/sticker/releases/latest";
    private static final String RELEASES_PAGE = "https://github.com/Iamsahiltu/sticker/releases/latest";

    private AutoUpdater() {}

    private static String resolveCurrentVersion() {
        Package pkg = AutoUpdater.class.getPackage();
        if (pkg != null) {
            String impl = pkg.getImplementationVersion();
            if (impl != null && !impl.isBlank()) return impl.trim();
        }
        return FALLBACK_VERSION;
    }

    public static final class UpdateInfo {
        public final String latestVersion;
        public final String title;
        public final String shortDescription;
        public final String jarDownloadUrl;
        public final String sha256Url;
        public final String releasePageUrl;

        public UpdateInfo(String latestVersion, String title, String shortDescription,
                          String jarDownloadUrl, String sha256Url, String releasePageUrl) {
            this.latestVersion = latestVersion;
            this.title = title;
            this.shortDescription = shortDescription;
            this.jarDownloadUrl = jarDownloadUrl;
            this.sha256Url = sha256Url;
            this.releasePageUrl = releasePageUrl;
        }
    }

    /**
     * Checks GitHub Releases for a newer version. Returns UpdateInfo if a newer
     * release is available, or null if already up to date (or offline).
     */
    public static UpdateInfo checkForUpdates() {
        try {
            String json = httpGetText(RELEASES_API, 4000, 6000);
            if (json == null || json.isBlank()) return null;

            String tag = extractJsonString(json, "tag_name");
            if (tag == null || tag.isBlank()) return null;
            if (!isNewerVersion(CURRENT_VERSION, tag)) return null;

            String name = extractJsonString(json, "name");
            String body = extractJsonString(json, "body");
            String htmlUrl = extractJsonString(json, "html_url");
            String jarUrl = findAssetUrl(json, "StickerStudioPro.jar");
            String shaUrl = findAssetUrl(json, "StickerStudioPro.jar.sha256");

            String shortDesc = summarizeBody(name, body);
            return new UpdateInfo(
                    tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag,
                    (name != null && !name.isBlank()) ? name : ("Sticker Studio Pro " + tag),
                    shortDesc,
                    jarUrl,
                    shaUrl,
                    (htmlUrl != null && !htmlUrl.isBlank()) ? htmlUrl : RELEASES_PAGE
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Returns true if {@code latest} is strictly newer than {@code current}.
     */
    public static boolean isNewerVersion(String current, String latest) {
        if (current == null || latest == null) return false;
        int[] c = parseSemver(current);
        int[] l = parseSemver(latest);
        int n = Math.max(c.length, l.length);
        for (int i = 0; i < n; i++) {
            int cv = i < c.length ? c[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (lv != cv) return lv > cv;
        }
        return false;
    }

    private static int[] parseSemver(String raw) {
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash >= 0) s = s.substring(0, dash);
        String[] parts = s.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    /**
     * Produces a crisp single-line summary from release title / markdown body.
     */
    public static String summarizeBody(String title, String body) {
        if (body != null && !body.isBlank()) {
            String unesc = body.replace("\\r\\n", "\n").replace("\\n", "\n").replace("\\t", " ");
            for (String line : unesc.split("\n")) {
                String t = line.trim()
                        .replaceAll("^[#*\\->\\s]+", "")
                        .replaceAll("[*_`]+", "")
                        .trim();
                if (t.length() >= 8) {
                    return t.length() > 110 ? t.substring(0, 107) + "…" : t;
                }
            }
        }
        if (title != null && !title.isBlank()) return title.trim();
        return "Bug fixes and performance improvements.";
    }

    /**
     * Downloads the release JAR into {@code updatesDir}, verifies SHA-256 when
     * published, and returns the verified staged JAR file.
     */
    public static File downloadAndVerify(UpdateInfo info, File updatesDir, Consumer<String> status) throws Exception {
        if (info == null || info.jarDownloadUrl == null || info.jarDownloadUrl.isBlank()) {
            throw new IOException("This release does not include a downloadable StickerStudioPro.jar asset.");
        }
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            throw new IOException("Cannot create updates folder: " + updatesDir.getAbsolutePath());
        }
        if (status != null) status.accept("Downloading v" + info.latestVersion + "…");
        File tmpJar = new File(updatesDir, "StickerStudioPro-v" + info.latestVersion + ".tmp");
        File finalJar = new File(updatesDir, "StickerStudioPro-v" + info.latestVersion + ".jar");
        httpDownloadFile(info.jarDownloadUrl, tmpJar);

        if (info.sha256Url != null && !info.sha256Url.isBlank()) {
            if (status != null) status.accept("Verifying SHA-256 checksum…");
            String expected = httpGetText(info.sha256Url, 4000, 6000);
            if (expected != null && !expected.isBlank()) {
                String cleanExpected = expected.trim().split("\\s+")[0].toUpperCase(Locale.US);
                String actual = SecurityGuard.sha256Hex(tmpJar);
                if (actual == null || !SecurityGuard.constantTimeEquals(cleanExpected, actual.toUpperCase(Locale.US))) {
                    tmpJar.delete();
                    throw new SecurityException("Update checksum verification failed. Download aborted.");
                }
            }
        }

        Files.move(tmpJar.toPath(), finalJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (status != null) status.accept("Verified v" + info.latestVersion + " ready.");
        return finalJar;
    }

    /**
     * Hot-loads and opens the updated StickerStudioApp from {@code stagedJar}
     * inside a fresh URLClassLoader in the current JVM process (no manual restart).
     * Returns true if the in-place launch succeeded.
     */
    public static boolean hotLaunchInPlace(File stagedJar) {
        try {
            URL[] urls = new URL[]{stagedJar.toURI().toURL()};
            URLClassLoader cl = new URLClassLoader(urls, AutoUpdater.class.getClassLoader().getParent());
            Class<?> appClass = Class.forName("sticker.StickerStudioApp", true, cl);
            var mainMethod = appClass.getMethod("main", String[].class);
            Thread t = new Thread(() -> {
                try {
                    mainMethod.invoke(null, (Object) new String[0]);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }, "ssp-hot-update");
            t.setDaemon(false);
            t.start();
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String httpGetText(String urlStr, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = openConn(urlStr, connectMs, readMs);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) return null;
        try (InputStream in = conn.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }

    private static void httpDownloadFile(String urlStr, File dest) throws IOException {
        HttpURLConnection conn = openConn(urlStr, 6000, 30000);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new IOException("HTTP " + code + " downloading update");
        }
        try (InputStream in = conn.getInputStream();
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openConn(String urlStr, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestProperty("User-Agent", "StickerStudioPro/" + CURRENT_VERSION);
        return conn;
    }

    private static String extractJsonString(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher m = p.matcher(json);
        if (!m.find()) return null;
        return m.group(1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\/", "/");
    }

    private static String findAssetUrl(String json, String filename) {
        Pattern p = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]*" + Pattern.quote(filename) + ")\"");
        Matcher m = p.matcher(json);
        return m.find() ? m.group(1) : null;
    }
}
