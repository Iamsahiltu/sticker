package sticker;

import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java importer for:
 * - Direct web image URLs (PNG, JPG, WEBP, GIF, BMP)
 * - Public Pinterest pin links (pinterest.com/pin/... and pin.it/...)
 * - System clipboard images or copied image/Pinterest URLs (Ctrl+V)
 *
 * All downloaded files are strictly validated by SecurityGuard before use.
 */
public final class WebImageImporter {
    private static final long MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L;
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) StickerStudioPro/" + AutoUpdater.CURRENT_VERSION;

    private WebImageImporter() {}

    public static final class ImportedImage {
        public final String suggestedName;
        public final File tempFile;

        public ImportedImage(String suggestedName, File tempFile) {
            this.suggestedName = suggestedName;
            this.tempFile = tempFile;
        }
    }

    /**
     * Checks whether a URL looks like a Pinterest pin or short link.
     */
    public static boolean isPinterestUrl(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.US);
        return lower.contains("pinterest.") || lower.contains("pin.it/");
    }

    /**
     * Extracts the best image URL from Pinterest pin HTML (og:image or pinimg.com).
     */
    public static String extractPinterestImageUrl(String html) {
        if (html == null || html.isBlank()) return null;

        // 1. Open Graph meta tag (both attribute orderings)
        Pattern[] ogPatterns = {
                Pattern.compile("<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE),
                Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']og:image[\"']", Pattern.CASE_INSENSITIVE),
                Pattern.compile("<meta[^>]+name=[\"']twitter:image[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE)
        };
        for (Pattern p : ogPatterns) {
            Matcher m = p.matcher(html);
            if (m.find()) {
                return decodeHtmlUrl(m.group(1));
            }
        }

        // 2. Fallback: direct pinimg.com URL inside JSON/HTML
        Pattern pinImg = Pattern.compile("https://i\\.pinimg\\.com/(?:originals|\\d+x)/[A-Za-z0-9/_.-]+\\.(?:jpg|jpeg|png|webp)", Pattern.CASE_INSENSITIVE);
        Matcher m = pinImg.matcher(html);
        if (m.find()) {
            return m.group(0);
        }
        return null;
    }

    /**
     * Downloads an image from a direct URL or resolves a public Pinterest pin link.
     * Caller should delete {@code result.tempFile} after loading it into memory.
     */
    public static ImportedImage downloadFromUrl(String rawUrl) throws IOException {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IOException("Please enter an image URL or Pinterest link.");
        }
        String url = rawUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        URI uri = URI.create(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IOException("Only http:// and https:// URLs are supported.");
        }

        String imageUrl = url;
        if (isPinterestUrl(url)) {
            String html = fetchText(url, 8000, 15000);
            String extracted = extractPinterestImageUrl(html);
            if (extracted == null || extracted.isBlank()) {
                throw new IOException("Could not find a public image inside that Pinterest link.\n"
                        + "Tip: Open the pin, right-click the image -> Copy image, then press Ctrl+V in the app.");
            }
            imageUrl = extracted;
        }

        return downloadImageBinary(imageUrl);
    }

    /**
     * Reads an image directly from the system clipboard (or null if clipboard has no image).
     */
    public static BufferedImage readClipboardImage() {
        try {
            Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
            Transferable t = cb.getContents(null);
            if (t == null || !t.isDataFlavorSupported(DataFlavor.imageFlavor)) {
                return null;
            }
            Image img = (Image) t.getTransferData(DataFlavor.imageFlavor);
            if (img == null) return null;
            if (img instanceof BufferedImage bi) return bi;
            int w = img.getWidth(null);
            int h = img.getHeight(null);
            if (w <= 0 || h <= 0) return null;
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.drawImage(img, 0, 0, null);
            g.dispose();
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Reads a copied HTTP/HTTPS URL string from the system clipboard, or null if none.
     */
    public static String readClipboardUrl() {
        try {
            Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
            Transferable t = cb.getContents(null);
            if (t == null || !t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                return null;
            }
            String s = String.valueOf(t.getTransferData(DataFlavor.stringFlavor)).trim();
            if (s.startsWith("http://") || s.startsWith("https://")) {
                return s;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static ImportedImage downloadImageBinary(String urlStr) throws IOException {
        HttpURLConnection conn = openConnection(urlStr, 8000, 25000);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new IOException("Failed to download image (HTTP " + code + ").");
        }
        String contentType = conn.getContentType();
        String ext = guessExtension(urlStr, contentType);
        File tmp = Files.createTempFile("ssp_web_", "." + ext).toFile();
        long total = 0;
        try (InputStream in = conn.getInputStream();
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                total += n;
                if (total > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("Downloaded image exceeds 50 MB safety limit.");
                }
                out.write(buf, 0, n);
            }
        } catch (IOException ex) {
            tmp.delete();
            throw ex;
        } finally {
            conn.disconnect();
        }
        SecurityGuard.validateImageFile(tmp);

        String baseName = isPinterestUrl(urlStr) || urlStr.contains("pinimg.com") ? "pinterest_image" : "web_image";
        return new ImportedImage(baseName + "." + ext, tmp);
    }

    private static String fetchText(String urlStr, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = openConnection(urlStr, connectMs, readMs);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new IOException("Could not open link (HTTP " + code + ").");
        }
        try (InputStream in = conn.getInputStream()) {
            byte[] bytes = in.readNBytes(2 * 1024 * 1024); // cap HTML read at 2 MB
            return new String(bytes, StandardCharsets.UTF_8);
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openConnection(String urlStr, int connectMs, int readMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestProperty("User-Agent", UA);
        return conn;
    }

    private static String decodeHtmlUrl(String s) {
        return s.replace("&amp;", "&").trim();
    }

    private static String guessExtension(String url, String contentType) {
        if (contentType != null) {
            String ct = contentType.toLowerCase(Locale.US);
            if (ct.contains("jpeg") || ct.contains("jpg")) return "jpg";
            if (ct.contains("webp")) return "webp";
            if (ct.contains("gif")) return "gif";
            if (ct.contains("bmp")) return "bmp";
            if (ct.contains("png")) return "png";
        }
        String path = url.toLowerCase(Locale.US);
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "jpg";
        if (path.endsWith(".webp")) return "webp";
        if (path.endsWith(".gif")) return "gif";
        if (path.endsWith(".bmp")) return "bmp";
        return "png";
    }
}
