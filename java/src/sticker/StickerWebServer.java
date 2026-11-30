package sticker;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import java.awt.Desktop;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class StickerWebServer {
    private static final int PORT = 5000;
    private static final File WORKSPACE = new File(".").getAbsoluteFile();
    private static final File TEMP_DIR = new File(WORKSPACE, "app_temp");
    private static final Map<String, SessionData> SESSIONS = new ConcurrentHashMap<>();
    private static final LicenseManager LICENSE = new LicenseManager();

    static class PageInfo {
        int pageIndex;
        String label;
        File imgFile;
        File origImgFile;
        int width;
        int height;
    }

    static class SessionData {
        File sessionDir;
        String filename;
        List<PageInfo> pages = new ArrayList<>();
        Map<String, File> results = new HashMap<>();
        Map<String, String> cache = new LinkedHashMap<>();
    }

    public static void main(String[] args) throws Exception {
        TEMP_DIR.mkdirs();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.setExecutor(Executors.newCachedThreadPool());

        server.createContext("/", StickerWebServer::handleRootOrStatic);
        server.createContext("/static/", StickerWebServer::handleStatic);
        server.createContext("/api/upload", StickerWebServer::handleUpload);
        server.createContext("/api/load_sample", StickerWebServer::handleLoadSample);
        server.createContext("/api/process", StickerWebServer::handleProcess);
        server.createContext("/api/download/", StickerWebServer::handleDownload);
        server.createContext("/api/enhance", StickerWebServer::handleEnhance);
        server.createContext("/api/remove_bg", StickerWebServer::handleRemoveBg);
        server.createContext("/api/license", StickerWebServer::handleLicense);

        server.start();
        System.out.println("=======================================================");
        System.out.println(" Sticker Studio Pro (Java Web Server) is ready!");
        System.out.println(" URL: http://127.0.0.1:" + PORT);
        System.out.println("=======================================================");

        if (args.length == 0 || !"--no-browser".equals(args[0])) {
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(new URI("http://127.0.0.1:" + PORT));
                }
            } catch (Exception ignored) {}
        }
    }

    private static void handleRootOrStatic(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendText(ex, 405, "Method Not Allowed", "text/plain");
            return;
        }
        File tpl = new File(WORKSPACE, "templates/index.html");
        if (!tpl.exists()) {
            sendText(ex, 200, "<h1>Sticker Studio Pro (Java)</h1>", "text/html");
            return;
        }
        String html = Files.readString(tpl.toPath(), StandardCharsets.UTF_8);
        List<String> samples = findSamples();
        // Replace Jinja2 {% for s in samples %}...{% endfor %} block with sample cards
        StringBuilder sampleHtml = new StringBuilder();
        for (String s : samples) {
            String esc = escapeHtml(s);
            sampleHtml.append("<div class=\"sample-card\" data-path=\"").append(esc).append("\">")
                       .append("<i class=\"fa-regular fa-image sample-icon\"></i>")
                       .append("<span>").append(esc).append("</span></div>\n");
        }
        html = html.replaceAll("(?s)\\{%\\s*for\\s+\\w+\\s+in\\s+samples\\s*%\\}.*?\\{%\\s*endfor\\s*%\\}", Matcher.quoteReplacement(sampleHtml.toString()));
        // Replace {% if not samples %}...{% endif %} block
        if (!samples.isEmpty()) {
            html = html.replaceAll("(?s)\\{%\\s*if\\s+not\\s+samples\\s*%\\}.*?\\{%\\s*endif\\s*%\\}", "");
        } else {
            html = html.replaceAll("\\{%\\s*if\\s+not\\s+samples\\s*%\\}", "").replaceAll("\\{%\\s*endif\\s*%\\}", "");
        }
        // Replace {{ url_for('static', filename='...') }} with /static/...
        html = html.replaceAll("\\{\\{\\s*url_for\\('static',\\s*filename='([^']+)'\\)\\s*\\}\\}", "/static/$1");
        sendText(ex, 200, html, "text/html; charset=utf-8");
    }

    private static void handleStatic(HttpExchange ex) throws IOException {
        String rel = ex.getRequestURI().getPath().substring("/static/".length()).replace("..", "");
        File f = new File(new File(WORKSPACE, "static"), rel);
        if (!f.exists() || !f.isFile()) {
            sendText(ex, 404, "Not found", "text/plain");
            return;
        }
        String mime = rel.endsWith(".css") ? "text/css" : rel.endsWith(".js") ? "application/javascript"
                : rel.endsWith(".png") ? "image/png" : rel.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
        byte[] data = Files.readAllBytes(f.toPath());
        ex.getResponseHeaders().set("Content-Type", mime);
        ex.sendResponseHeaders(200, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }

    private static void handleUpload(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        String ct = ex.getRequestHeaders().getFirst("Content-Type");
        if (ct == null || !ct.contains("boundary=")) {
            sendJson(ex, 400, "{\"error\":\"Missing multipart boundary\"}");
            return;
        }
        String boundary = "--" + ct.split("boundary=")[1].replaceAll("\"", "").trim();
        byte[] body = ex.getRequestBody().readAllBytes();
        List<UploadedPart> parts = parseMultipart(body, boundary.getBytes(StandardCharsets.ISO_8859_1));
        if (parts.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"No selected file(s)\"}");
            return;
        }

        String sid = UUID.randomUUID().toString();
        File sDir = new File(TEMP_DIR, sid);
        sDir.mkdirs();
        SessionData sess = new SessionData();
        sess.sessionDir = sDir;
        sess.filename = parts.get(0).filename;

        StickerEngine engine = new StickerEngine(300);
        try {
            for (UploadedPart p : parts) {
                BufferedImage img = engine.loadImage(p.data);
                File out = new File(sDir, "input_" + sess.pages.size() + ".png");
                ImageIO.write(img, "PNG", out);
                PageInfo pi = new PageInfo();
                pi.pageIndex = sess.pages.size();
                pi.label = p.filename;
                pi.imgFile = out;
                pi.origImgFile = out;
                pi.width = img.getWidth();
                pi.height = img.getHeight();
                sess.pages.add(pi);
            }
        } catch (Exception e) {
            sendJson(ex, 400, "{\"error\":" + jsonStr("Failed to load file(s): " + e.getMessage()) + "}");
            return;
        }

        SESSIONS.put(sid, sess);
        sendJson(ex, 200, buildSessionJson(sid, sess));
    }

    private static void handleLoadSample(HttpExchange ex) throws IOException {
        Map<String, String> req = parseFlatJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String rel = req.get("sample_path");
        if (rel == null || rel.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"No sample path provided\"}");
            return;
        }
        File f = new File(WORKSPACE, rel).getAbsoluteFile();
        if (!f.exists()) {
            sendJson(ex, 404, "{\"error\":\"Sample file not found\"}");
            return;
        }
        String sid = UUID.randomUUID().toString();
        File sDir = new File(TEMP_DIR, sid);
        sDir.mkdirs();
        SessionData sess = new SessionData();
        sess.sessionDir = sDir;
        sess.filename = f.getName();

        try {
            StickerEngine engine = new StickerEngine(300);
            BufferedImage img = engine.loadImage(f);
            File out = new File(sDir, "input.png");
            ImageIO.write(img, "PNG", out);
            PageInfo pi = new PageInfo();
            pi.pageIndex = 0;
            pi.label = f.getName();
            pi.imgFile = out;
            pi.origImgFile = out;
            pi.width = img.getWidth();
            pi.height = img.getHeight();
            sess.pages.add(pi);
        } catch (Exception e) {
            sendJson(ex, 400, "{\"error\":" + jsonStr("Failed to load sample: " + e.getMessage()) + "}");
            return;
        }

        SESSIONS.put(sid, sess);
        sendJson(ex, 200, buildSessionJson(sid, sess));
    }

    private static void handleProcess(HttpExchange ex) throws IOException {
        Map<String, String> data = parseFlatJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String sid = data.get("session_id");
        int pageIndex = intVal(data.get("page_index"), 0);
        SessionData sess = sid != null ? SESSIONS.get(sid) : null;
        if (sess == null || pageIndex < 0 || pageIndex >= sess.pages.size()) {
            sendJson(ex, 400, "{\"error\":\"Invalid session or page index\"}");
            return;
        }

        String cacheKey = pageIndex + ":" + md5(data.toString());
        if (sess.cache.containsKey(cacheKey)) {
            sendJson(ex, 200, sess.cache.get(cacheKey));
            return;
        }

        try {
            int dpi = intVal(data.get("dpi"), 300);
            StickerEngine engine = new StickerEngine(dpi);
            BufferedImage src = engine.loadImage(sess.pages.get(pageIndex).imgFile);

            double scalePct = dblVal(data.get("scale_percent"), 100.0);
            double bleedMm = dblVal(data.get("bleed_mm"), 0.0);
            int alphaTh = intVal(data.get("alpha_threshold"), 10);
            int bgTh = intVal(data.get("bg_threshold"), 240);
            String mode = data.getOrDefault("detection_mode", "auto");
            boolean fillHoles = boolVal(data.get("fill_holes"), true);
            double minArea = dblVal(data.get("min_area_mm2"), 5.0);
            int blurR = intVal(data.get("blur_radius"), 0);
            int morphK = intVal(data.get("morph_kernel"), 3);
            double offsetMm = dblVal(data.get("offset_mm"), 2.0);
            double smoothMm = dblVal(data.get("smooth_tolerance_mm"), 0.2);
            String joinStyle = data.getOrDefault("join_style", "round");
            String pagePreset = data.getOrDefault("page_size_name", "A4");
            String customUnit = data.getOrDefault("custom_unit", "mm");
            double cw = dblVal(data.get("custom_w_mm"), 210.0);
            double ch = dblVal(data.get("custom_h_mm"), 297.0);
            if ("in".equals(customUnit)) { cw *= 25.4; ch *= 25.4; }
            double spacingMm = dblVal(data.get("spacing_mm"), 5.0);
            double marginMm = dblVal(data.get("margin_mm"), 10.0);
            boolean regMarks = boolVal(data.get("draw_reg_marks"), true);
            int maxStk = intVal(data.get("max_stickers"), 0);
            boolean sheetMode = boolVal(data.get("sheet_mode"), true);
            int rotationDeg = intVal(data.get("rotation_deg"), 0);
            boolean flipH = boolVal(data.get("flip_h"), false);
            boolean flipV = boolVal(data.get("flip_v"), false);

            if (rotationDeg != 0) src = engine.rotateImage(src, rotationDeg);
            if (flipH || flipV) src = engine.flipImage(src, flipH, flipV);
            BufferedImage trimmed = engine.trimTransparentMargins(src, alphaTh);
            BufferedImage scaled = engine.resizeArtwork(trimmed, null, null, scalePct);
            boolean[][] mask = engine.extractArtworkMask(scaled, alphaTh, bgTh, fillHoles, mode, blurR, morphK);
            if (bleedMm > 0) scaled = engine.generateArtworkBleed(scaled, mask, bleedMm);
            List<List<Point2D.Double>> contours = engine.findContours(mask, minArea);
            List<List<Point2D.Double>> offsetPolys = engine.generateOffsetPolygons(contours, offsetMm, smoothMm, joinStyle);

            BufferedImage displayImg;
            List<List<Point2D.Double>> displayPolys;
            int pageW, pageH;
            StickerEngine.GridInfo gi = new StickerEngine.GridInfo();

            if (sheetMode) {
                double[] custom = "Custom".equals(pagePreset) ? new double[]{cw, ch} : null;
                StickerEngine.SheetPage page = engine.buildSheetLayout(scaled, offsetPolys, pagePreset, custom, spacingMm, marginMm, regMarks, maxStk > 0 ? maxStk : null, gi);
                displayImg = page.sheetImg;
                displayPolys = page.sheetPolys;
                pageW = page.widthPx;
                pageH = page.heightPx;
            } else {
                displayImg = scaled;
                displayPolys = offsetPolys;
                pageW = scaled.getWidth();
                pageH = scaled.getHeight();
            }

            BufferedImage preview = engine.renderPreview(displayImg, displayPolys);
            ByteArrayOutputStream prevBuf = new ByteArrayOutputStream();
            ImageIO.write(preview, "PNG", prevBuf);
            String b64Prev = "data:image/png;base64," + Base64.getEncoder().encodeToString(prevBuf.toByteArray());

            File outDir = new File(sess.sessionDir, "outputs");
            outDir.mkdirs();
            File dxf = new File(outDir, "sticker_cutlines.dxf");
            File svg = new File(outDir, "sticker_cutlines.svg");
            File png = new File(outDir, "sticker_preview.png");
            engine.exportDxf(displayPolys, pageH, dxf);
            engine.exportSvg(pageW, pageH, displayPolys, svg, displayImg);
            engine.exportPngPreview(preview, png);
            Map<String, File> pdfs = engine.exportMultipagePdfPackage(
                    Collections.singletonList(new StickerEngine.SheetPage(displayImg, displayPolys, pageW, pageH, gi.count)),
                    outDir, "sticker_sheet");

            File zip = new File(outDir, "sticker_cutlines_all.zip");
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zip))) {
                addZip(zos, dxf, "sticker_cutlines.dxf");
                addZip(zos, svg, "sticker_cutlines.svg");
                addZip(zos, png, "sticker_preview.png");
                addZip(zos, pdfs.get("combined_pdf"), "print_and_cut.pdf");
                addZip(zos, pdfs.get("artwork_pdf"), "artwork_only.pdf");
                addZip(zos, pdfs.get("cutlines_pdf"), "cutlines_only.pdf");
            }

            sess.results.put("dxf", dxf);
            sess.results.put("svg", svg);
            sess.results.put("png_preview", png);
            sess.results.put("pdf_combined", pdfs.get("combined_pdf"));
            sess.results.put("pdf_artwork", pdfs.get("artwork_pdf"));
            sess.results.put("pdf_cutlines", pdfs.get("cutlines_pdf"));
            sess.results.put("zip", zip);

            double wMm = Math.round(StickerEngine.pxToMm(pageW, dpi) * 10.0) / 10.0;
            double hMm = Math.round(StickerEngine.pxToMm(pageH, dpi) * 10.0) / 10.0;
            double swMm = Math.round(StickerEngine.pxToMm(scaled.getWidth(), dpi) * 10.0) / 10.0;
            double shMm = Math.round(StickerEngine.pxToMm(scaled.getHeight(), dpi) * 10.0) / 10.0;

            String json = String.format(Locale.US,
                    "{\"preview_b64\":%s,\"stats\":{\"cutline_count\":%d,\"width_mm\":%.1f,\"height_mm\":%.1f," +
                    "\"sticker_size_mm\":%s,\"grid\":{\"cols\":%d,\"rows\":%d,\"count\":%d}}}",
                    jsonStr(b64Prev), displayPolys.size(), wMm, hMm,
                    jsonStr(swMm + " x " + shMm + " mm"), gi.cols, gi.rows, gi.count);
            sess.cache.put(cacheKey, json);
            sendJson(ex, 200, json);
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(ex, 500, "{\"error\":" + jsonStr(e.getMessage()) + "}");
        }
    }

    private static void handleDownload(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length < 5) {
            sendText(ex, 400, "Invalid download path", "text/plain");
            return;
        }
        String sid = parts[3];
        String type = parts[4];
        if (!LICENSE.isLicensed() && !"png_preview".equalsIgnoreCase(type)) {
            sendJson(ex, 403, "{\"error\":\"Pro License required for commercial vector/PDF exports\"}");
            return;
        }
        SessionData sess = SESSIONS.get(sid);
        if (sess == null) {
            sendText(ex, 400, "Invalid session", "text/plain");
            return;
        }
        File f = sess.results.get(type);
        if (f == null || !f.exists()) {
            sendText(ex, 404, "File not found", "text/plain");
            return;
        }
        byte[] bytes = Files.readAllBytes(f.toPath());
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + f.getName() + "\"");
        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void handleEnhance(HttpExchange ex) throws IOException {
        if (!LICENSE.isLicensed()) {
            sendJson(ex, 403, "{\"error\":\"Pro License required for Image Enhancer\"}");
            return;
        }
        Map<String, String> data = parseFlatJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String sid = data.get("session_id");
        int pageIndex = intVal(data.get("page_index"), 0);
        SessionData sess = sid != null ? SESSIONS.get(sid) : null;
        if (sess == null || pageIndex < 0 || pageIndex >= sess.pages.size()) {
            sendJson(ex, 400, "{\"error\":\"Invalid session or page index\"}");
            return;
        }
        try {
            StickerEngine engine = new StickerEngine(300);
            PageInfo pi = sess.pages.get(pageIndex);
            BufferedImage src = engine.loadImage(pi.origImgFile);
            BufferedImage enh = engine.enhanceImage(
                    src,
                    dblVal(data.get("deblur_amount"), 1.0),
                    dblVal(data.get("denoise_amount"), 0.3),
                    dblVal(data.get("contrast_boost"), 1.2),
                    dblVal(data.get("upscale_factor"), 2.0),
                    boolVal(data.get("edge_sharpen"), true),
                    boolVal(data.get("alpha_cleanup"), true)
            );
            ByteArrayOutputStream eb = new ByteArrayOutputStream();
            ImageIO.write(enh, "PNG", eb);
            ByteArrayOutputStream ob = new ByteArrayOutputStream();
            ImageIO.write(src, "PNG", ob);

            if (boolVal(data.get("apply"), false)) {
                File ep = new File(sess.sessionDir, "enhanced_page_" + (pageIndex + 1) + ".png");
                ImageIO.write(enh, "PNG", ep);
                pi.imgFile = ep;
                pi.width = enh.getWidth();
                pi.height = enh.getHeight();
                sess.cache.clear();
            }

            String json = String.format(Locale.US,
                    "{\"success\":true,\"b64_enhanced\":%s,\"b64_orig\":%s,\"orig_width\":%d,\"orig_height\":%d,\"enhanced_width\":%d,\"enhanced_height\":%d}",
                    jsonStr("data:image/png;base64," + Base64.getEncoder().encodeToString(eb.toByteArray())),
                    jsonStr("data:image/png;base64," + Base64.getEncoder().encodeToString(ob.toByteArray())),
                    src.getWidth(), src.getHeight(), enh.getWidth(), enh.getHeight());
            sendJson(ex, 200, json);
        } catch (Exception e) {
            sendJson(ex, 500, "{\"error\":" + jsonStr(e.getMessage()) + "}");
        }
    }

    private static void handleRemoveBg(HttpExchange ex) throws IOException {
        if (!LICENSE.isLicensed()) {
            sendJson(ex, 403, "{\"error\":\"Pro License required for Background Remover\"}");
            return;
        }
        Map<String, String> data = parseFlatJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String sid = data.get("session_id");
        int pageIndex = intVal(data.get("page_index"), 0);
        int tolerance = intVal(data.get("tolerance"), 32);
        SessionData sess = sid != null ? SESSIONS.get(sid) : null;
        if (sess == null || pageIndex < 0 || pageIndex >= sess.pages.size()) {
            sendJson(ex, 400, "{\"error\":\"Invalid session or page index\"}");
            return;
        }
        try {
            StickerEngine engine = new StickerEngine(300);
            PageInfo pi = sess.pages.get(pageIndex);
            BufferedImage src = engine.loadImage(pi.imgFile);
            BufferedImage clean = engine.removeBackground(src, tolerance);
            File out = new File(sess.sessionDir, "nobg_page_" + (pageIndex + 1) + ".png");
            ImageIO.write(clean, "PNG", out);
            pi.imgFile = out;
            pi.width = clean.getWidth();
            pi.height = clean.getHeight();
            sess.cache.clear();
            sendJson(ex, 200, "{\"success\":true}");
        } catch (Exception e) {
            sendJson(ex, 500, "{\"error\":" + jsonStr(e.getMessage()) + "}");
        }
    }

    private static void handleLicense(HttpExchange ex) throws IOException {
        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            String json = String.format(Locale.US, "{\"licensed\":%s,\"licensed_to\":%s}",
                    LICENSE.isLicensed(), jsonStr(LICENSE.getLicensedTo()));
            sendJson(ex, 200, json);
            return;
        }
        Map<String, String> data = parseFlatJson(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String key = data.get("key");
        if (key != null && LICENSE.activate(key)) {
            sendJson(ex, 200, "{\"success\":true,\"licensed\":true,\"licensed_to\":" + jsonStr(LICENSE.getLicensedTo()) + "}");
        } else {
            sendJson(ex, 400, "{\"error\":\"Invalid license key\"}");
        }
    }

    private static List<String> findSamples() {
        List<String> out = new ArrayList<>();
        try {
            Files.walk(WORKSPACE.toPath(), 3)
                    .filter(Files::isRegularFile)
                    .forEach(p -> {
                        String rel = WORKSPACE.toPath().relativize(p).toString().replace("\\", "/");
                        String low = rel.toLowerCase();
                        if ((low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg"))
                                && !rel.contains("app_temp") && !rel.contains("test_output") && !rel.contains("java")) {
                            out.add(rel);
                        }
                    });
        } catch (Exception ignored) {}
        return out.subList(0, Math.min(10, out.size()));
    }

    private static String buildSessionJson(String sid, SessionData sess) {
        StringBuilder pagesJson = new StringBuilder("[");
        for (int i = 0; i < sess.pages.size(); i++) {
            PageInfo p = sess.pages.get(i);
            if (i > 0) pagesJson.append(",");
            pagesJson.append(String.format(Locale.US,
                    "{\"page_index\":%d,\"label\":%s,\"width\":%d,\"height\":%d}",
                    p.pageIndex, jsonStr(p.label), p.width, p.height));
        }
        pagesJson.append("]");
        return String.format("{\"session_id\":%s,\"filename\":%s,\"pages\":%s}",
                jsonStr(sid), jsonStr(sess.filename), pagesJson);
    }

    private static void addZip(ZipOutputStream zos, File f, String name) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        Files.copy(f.toPath(), zos);
        zos.closeEntry();
    }

    static class UploadedPart {
        String filename;
        byte[] data;
    }

    private static List<UploadedPart> parseMultipart(byte[] body, byte[] boundary) {
        List<UploadedPart> parts = new ArrayList<>();
        int pos = indexOf(body, boundary, 0);
        while (pos >= 0) {
            int headerStart = pos + boundary.length + 2; // skip \r\n
            if (headerStart >= body.length) break;
            int headerEnd = indexOf(body, "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1), headerStart);
            if (headerEnd < 0) break;
            String headers = new String(body, headerStart, headerEnd - headerStart, StandardCharsets.UTF_8);
            int nextBoundary = indexOf(body, boundary, headerEnd + 4);
            if (nextBoundary < 0) break;
            int dataStart = headerEnd + 4;
            int dataEnd = nextBoundary - 2; // strip trailing \r\n
            Matcher m = Pattern.compile("filename=\"([^\"]+)\"").matcher(headers);
            if (m.find() && dataEnd > dataStart) {
                UploadedPart up = new UploadedPart();
                up.filename = m.group(1);
                up.data = Arrays.copyOfRange(body, dataStart, dataEnd);
                parts.add(up);
            }
            pos = nextBoundary;
        }
        return parts;
    }

    private static int indexOf(byte[] haystack, byte[] needle, int from) {
        outer:
        for (int i = from; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static Map<String, String> parseFlatJson(String json) {
        Map<String, String> map = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(\"([^\"]*)\"|true|false|-?\\d+(?:\\.\\d+)?)").matcher(json);
        while (m.find()) {
            map.put(m.group(1), m.group(3) != null ? m.group(3) : m.group(2));
        }
        return map;
    }

    private static int intVal(String s, int def) {
        try { return s != null ? Integer.parseInt(s) : def; } catch (Exception e) { return def; }
    }

    private static double dblVal(String s, double def) {
        try { return s != null ? Double.parseDouble(s) : def; } catch (Exception e) { return def; }
    }

    private static boolean boolVal(String s, boolean def) {
        return s != null ? "true".equalsIgnoreCase(s) : def;
    }

    private static String md5(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.substring(0, 12);
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static String jsonStr(String s) {
        if (s == null) return "null";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void sendText(HttpExchange ex, int code, String body, String ct) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", ct);
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "SAMEORIGIN");
        ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    private static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        sendText(ex, code, json, "application/json; charset=utf-8");
    }
}
