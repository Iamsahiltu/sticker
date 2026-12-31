package sticker;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Enables "Image -> QR -> Scan Opens Image" in two zero-dependency modes:
 * 1) Instant local Wi-Fi HTTP viewer server (same network, no internet/API key)
 * 2) Online public image upload (Catbox anonymous upload, permanent short URL)
 */
public final class QrImageShare {
    private static final int DEFAULT_PORT = 8787;
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
    private static final Map<String, SharedItem> ITEMS = new ConcurrentHashMap<>();
    private static HttpServer server;
    private static int activePort = DEFAULT_PORT;

    private QrImageShare() {}

    private static final class SharedItem {
        final byte[] bytes;
        final String mime;
        final String caption;

        SharedItem(byte[] bytes, String mime, String caption) {
            this.bytes = bytes;
            this.mime = mime;
            this.caption = caption == null ? "" : caption;
        }
    }

    /**
     * Hosts {@code imageFile} and {@code caption} on the built-in local Wi-Fi HTTP server.
     * Returns a short URL like {@code http://192.168.1.10:8787/s/1} suitable for QR codes.
     */
    public static synchronized String shareOnLocalWifi(File imageFile, String caption) throws IOException {
        if (imageFile == null || !imageFile.isFile()) {
            throw new IOException("Please select a valid image file first.");
        }
        SecurityGuard.validateImageFile(imageFile);
        ensureServerStarted();

        byte[] data = Files.readAllBytes(imageFile.toPath());
        String mime = guessMime(imageFile.getName());
        String id = Integer.toString(NEXT_ID.getAndIncrement(), 36);
        ITEMS.put(id, new SharedItem(data, mime, caption));

        String ip = detectLanIp();
        return "http://" + ip + ":" + activePort + "/s/" + id;
    }

    /**
     * Stops the local Wi-Fi share server if running.
     */
    public static synchronized void stopLocalServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        ITEMS.clear();
    }

    public static synchronized boolean isServerRunning() {
        return server != null;
    }

    /**
     * Uploads an image to Catbox (free, no API key) and returns a short permanent URL
     * (~35 chars) that fits cleanly inside a standard low-density QR code.
     */
    public static String uploadOnline(File imageFile) throws IOException {
        if (imageFile == null || !imageFile.isFile()) {
            throw new IOException("Please select a valid image file first.");
        }
        SecurityGuard.validateImageFile(imageFile);

        String boundary = "----SSPBoundary" + System.currentTimeMillis();
        URL url = URI.create("https://catbox.moe/user/api.php").toURL();
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "StickerStudioPro/" + AutoUpdater.CURRENT_VERSION);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        String fileName = imageFile.getName().replaceAll("[^A-Za-z0-9._-]", "_");
        String mime = guessMime(fileName);

        try (OutputStream out = conn.getOutputStream();
             PrintWriter writer = new PrintWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), true)) {
            // reqtype=fileupload
            writer.append("--").append(boundary).append("\r\n");
            writer.append("Content-Disposition: form-data; name=\"reqtype\"\r\n\r\n");
            writer.append("fileupload\r\n");

            // fileToUpload
            writer.append("--").append(boundary).append("\r\n");
            writer.append("Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"")
                    .append(fileName).append("\"\r\n");
            writer.append("Content-Type: ").append(mime).append("\r\n\r\n");
            writer.flush();

            Files.copy(imageFile.toPath(), out);
            out.flush();

            writer.append("\r\n--").append(boundary).append("--\r\n");
            writer.flush();
        }

        int code = conn.getResponseCode();
        InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        String resp = "";
        if (in != null) {
            try (InputStream stream = in) {
                resp = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
            }
        }
        conn.disconnect();

        if (code < 200 || code >= 300 || !resp.startsWith("http")) {
            throw new IOException("Upload failed (HTTP " + code + "): " + (resp.isEmpty() ? "No response" : resp));
        }
        return resp;
    }

    /**
     * Picks the best non-loopback site-local IPv4 address for phones on the same Wi-Fi.
     */
    public static String detectLanIp() {
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics.hasMoreElements()) {
                NetworkInterface ni = nics.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress() && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    private static synchronized void ensureServerStarted() throws IOException {
        if (server != null) return;
        IOException lastEx = null;
        for (int port = DEFAULT_PORT; port < DEFAULT_PORT + 20; port++) {
            try {
                HttpServer s = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
                s.createContext("/s/", QrImageShare::handleViewPage);
                s.createContext("/i/", QrImageShare::handleImageBytes);
                s.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
                s.start();
                server = s;
                activePort = port;
                return;
            } catch (IOException ex) {
                lastEx = ex;
            }
        }
        throw lastEx != null ? lastEx : new IOException("Could not start local Wi-Fi server.");
    }

    private static void handleViewPage(HttpExchange ex) throws IOException {
        String id = ex.getRequestURI().getPath().replaceFirst("^/s/", "").trim();
        SharedItem item = ITEMS.get(id);
        if (item == null) {
            byte[] notFound = "Image not found or expired.".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, notFound.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(notFound); }
            return;
        }
        String safeCap = SecurityGuard.escapeHtml(item.caption);
        String html = "<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'/>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'/>"
                + "<title>" + (safeCap.isEmpty() ? "Sticker Studio Pro" : safeCap) + "</title>"
                + "<style>body{margin:0;min-height:100vh;background:#16171a;color:#f1f2f4;"
                + "font-family:system-ui,-apple-system,sans-serif;display:flex;flex-direction:column;"
                + "align-items:center;justify-content:center;padding:20px;text-align:center}"
                + "img{max-width:94vw;max-height:74vh;border-radius:12px;background:#fff;padding:10px;"
                + "box-shadow:0 18px 48px rgba(0,0,0,.5)}h1{font-size:20px;margin:18px 0 6px}"
                + "a{display:inline-block;margin-top:12px;padding:10px 18px;border-radius:8px;"
                + "background:#2680eb;color:#fff;text-decoration:none;font-weight:600;font-size:14px}</style>"
                + "</head><body>"
                + "<img src='/i/" + SecurityGuard.escapeHtml(id) + "' alt='Shared sticker image'/>"
                + (safeCap.isEmpty() ? "" : "<h1>" + safeCap + "</h1>")
                + "<a href='/i/" + SecurityGuard.escapeHtml(id) + "' download>Download Image</a>"
                + "</body></html>";
        byte[] out = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(200, out.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(out); }
    }

    private static void handleImageBytes(HttpExchange ex) throws IOException {
        String id = ex.getRequestURI().getPath().replaceFirst("^/i/", "").trim();
        SharedItem item = ITEMS.get(id);
        if (item == null) {
            ex.sendResponseHeaders(404, -1);
            return;
        }
        ex.getResponseHeaders().set("Content-Type", item.mime);
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(200, item.bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(item.bytes); }
    }

    private static String guessMime(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".bmp")) return "image/bmp";
        return "image/png";
    }
}
