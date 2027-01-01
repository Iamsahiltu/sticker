package sticker;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;

/**
 * Pure-Java (JDK 27, zero external deps) production extras for Sticker Studio Pro:
 * - Code 39 scannable barcode sticker generator
 * - Vinyl finish preview overlays (Matte / Glossy / Holographic)
 * - Curved / circular text label renderer
 * - Watermarked client proof generator
 * - Encrypted .ssp project file save & load (AES-256-GCM)
 * - Dual-layer KissCut / DieCut SVG exporter
 * - Batch name / CSV label generator
 * - Ed25519 asymmetric key/signature helpers
 * - Printable Order / Job Summary Slip renderer
 */
public final class StudioExtras {
    private StudioExtras() {}

    // ── #1 Scannable Code 39 Barcode Sticker ─────────────────────────
    private static final Map<Character, String> CODE39 = new HashMap<>();
    static {
        String[] entries = {
                "0:nnnwwnwnn", "1:wnnwnnnnw", "2:nnwwnnnnw", "3:wnwwnnnnn", "4:nnnwwnnnw",
                "5:wnnwwnnnn", "6:nnwwwnnnn", "7:nnnwnnwnw", "8:wnnwnnwnn", "9:nnwwnnwnn",
                "A:wnnnnwnnw", "B:nnwnnwnnw", "C:wnwnnwnnn", "D:nnnnwwnnw", "E:wnnnwwnnn",
                "F:nnwnwwnnn", "G:nnnnnwwnw", "H:wnnnnwwnn", "I:nnwnnwwnn", "J:nnnnwwwnn",
                "K:wnnnnnnww", "L:nnwnnnnww", "M:wnwnnnnwn", "N:nnnnwnnww", "O:wnnnwnnwn",
                "P:nnwnwnnwn", "Q:nnnnnnwww", "R:wnnnnnwwn", "S:nnwnnnwwn", "T:nnnnwnwwn",
                "U:wwnnnnnnw", "V:nwwnnnnnw", "W:wwwnnnnnn", "X:nwnnwnnnw", "Y:wwnnwnnnn",
                "Z:nwwnwnnnn", "-:nwnnnnwnw", ".:wwnnnnwnn", " :nwwnnnwnn",
                "$:nwnwnwnnn", "/:nwnwnnnwn", "+:nwnnnwnwn", "%:nnnwnwnwn", "*:nwnnwnwnn"
        };
        for (String e : entries) CODE39.put(e.charAt(0), e.substring(2));
    }

    public static BufferedImage renderBarcodeSticker(String rawText, String label, int barHeight) {
        String clean = (rawText == null ? "STICKER" : rawText).toUpperCase(Locale.US).replaceAll("[^A-Z0-9\\-. $/+%]", "");
        if (clean.isEmpty()) clean = "STICKER";
        String encoded = "*" + clean + "*";
        // ISO/IEC 16388 compliant Code 39 dimensions: 2.5:1 wide/narrow, >=10x narrow quiet zone
        int narrow = 4, wide = 10, gap = 4;
        int quietZone = narrow * 12; // 48 px quiet zone on both left & right for reliable scanning
        int padTopBottom = 26;
        int barsW = 0;
        for (int i = 0; i < encoded.length(); i++) {
            String pat = CODE39.getOrDefault(encoded.charAt(i), CODE39.get('0'));
            for (int j = 0; j < 9; j++) barsW += (pat.charAt(j) == 'w' ? wide : narrow);
            if (i < encoded.length() - 1) barsW += gap; // No trailing gap after stop '*'
        }
        int totalW = Math.max(260, barsW + quietZone * 2);
        int startX = (totalW - barsW) / 2;
        int labelH = 44;
        int totalH = padTopBottom * 2 + barHeight + labelH;
        BufferedImage img = new BufferedImage(totalW, totalH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        StudioTheme.enableAA(g2);
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Float(0, 0, img.getWidth(), img.getHeight(), 18, 18));
        g2.setColor(new Color(220, 220, 220));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new RoundRectangle2D.Float(1, 1, img.getWidth() - 2, img.getHeight() - 2, 18, 18));

        // Disable anti-aliasing strictly for razor-sharp barcode bars
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.setColor(Color.BLACK);
        int x = startX;
        for (int i = 0; i < encoded.length(); i++) {
            String pat = CODE39.getOrDefault(encoded.charAt(i), CODE39.get('0'));
            for (int j = 0; j < 9; j++) {
                int w = pat.charAt(j) == 'w' ? wide : narrow;
                if (j % 2 == 0) g2.fillRect(x, padTopBottom, w, barHeight);
                x += w;
            }
            if (i < encoded.length() - 1) x += gap;
        }

        // Re-enable anti-aliasing for crisp human-readable text
        StudioTheme.enableAA(g2);
        g2.setColor(Color.BLACK);
        g2.setFont(new Font("Consolas", Font.BOLD, 22));
        String caption = (label != null && !label.isBlank()) ? label : clean;
        int tw = g2.getFontMetrics().stringWidth(caption);
        g2.drawString(caption, (img.getWidth() - tw) / 2, padTopBottom + barHeight + 30);
        g2.dispose();
        return img;
    }

    // ── #2 Vinyl Finish Preview Overlay ──────────────────────────────
    public static void paintFinishOverlay(Graphics2D g2, int ox, int oy, int dw, int dh, String finish) {
        if (finish == null || "Normal".equals(finish)) return;
        Graphics2D g = (Graphics2D) g2.create();
        g.setClip(ox, oy, dw, dh);
        if ("Matte".equals(finish)) {
            g.setColor(new Color(240, 240, 245, 22));
            g.fillRect(ox, oy, dw, dh);
        } else if ("Glossy".equals(finish)) {
            GradientPaint gp = new GradientPaint(
                    ox, oy, new Color(255, 255, 255, 62),
                    ox + dw * 0.65f, oy + dh * 0.65f, new Color(255, 255, 255, 0));
            g.setPaint(gp);
            Path2D sheen = new Path2D.Float();
            sheen.moveTo(ox, oy);
            sheen.lineTo(ox + dw * 0.58f, oy);
            sheen.lineTo(ox + dw * 0.16f, oy + dh);
            sheen.lineTo(ox, oy + dh);
            sheen.closePath();
            g.fill(sheen);
        } else if ("Holographic".equals(finish)) {
            float[] dist = { 0f, 0.25f, 0.5f, 0.75f, 1f };
            Color[] cols = {
                    new Color(255, 80, 180, 38),
                    new Color(255, 230, 80, 32),
                    new Color(80, 255, 200, 38),
                    new Color(90, 150, 255, 38),
                    new Color(210, 90, 255, 38)
            };
            LinearGradientPaint lgp = new LinearGradientPaint(ox, oy, ox + dw, oy + dh, dist, cols);
            g.setPaint(lgp);
            g.fillRect(ox, oy, dw, dh);
        }
        g.dispose();
    }

    // ── #3 Curved / Circular Text Label ──────────────────────────────
    public static BufferedImage renderCurvedText(
            String text, int diameter, Color textColor, Color bgColor, Color borderColor, int borderPx) {
        return renderCurvedText(text, "Segoe UI", diameter, textColor, bgColor, borderColor, borderPx);
    }

    public static BufferedImage renderCurvedText(
            String text, String fontFamily, int diameter, Color textColor, Color bgColor, Color borderColor, int borderPx) {
        return renderCurvedText(text, "", fontFamily, diameter, textColor, bgColor, borderColor, borderPx, null, 0.95);
    }

    public static BufferedImage renderCurvedText(
            String topText, String bottomText, String fontFamily, int diameter,
            Color textColor, Color bgColor, Color borderColor, int borderPx,
            BufferedImage centerLogo, double logoScale) {
        String cleanTop = (topText == null) ? "" : topText.trim().toUpperCase(Locale.US);
        String cleanBot = (bottomText == null) ? "" : bottomText.trim().toUpperCase(Locale.US);
        if (cleanTop.isEmpty() && cleanBot.isEmpty() && centerLogo == null) {
            cleanTop = "CIRCULAR STICKER";
        }
        int size = Math.max(240, diameter);
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        StudioTheme.enableAA(g2);

        double cx = size / 2.0, cy = size / 2.0;
        double pad = borderPx + 6.0;
        double d = size - pad * 2.0;
        Ellipse2D circle = new Ellipse2D.Double(pad, pad, d, d);
        if (bgColor != null) {
            g2.setColor(bgColor);
            g2.fill(circle);
        }

        // Optional center logo / image clipped to the inner circle (auto-trimmed of transparent padding)
        double ir = d * 0.34;
        Ellipse2D innerCircle = new Ellipse2D.Double(cx - ir, cy - ir, ir * 2, ir * 2);
        if (centerLogo != null) {
            BufferedImage trimmed = trimTransparentPadding(centerLogo);
            Shape oldClip = g2.getClip();
            g2.setClip(innerCircle);
            double scaleFactor = Math.max(0.4, Math.min(2.4, logoScale));
            double innerD = ir * 2.0 * scaleFactor;
            double lw = trimmed.getWidth();
            double lh = trimmed.getHeight();
            double fit = Math.min(innerD / Math.max(1.0, lw), innerD / Math.max(1.0, lh));
            double dw = lw * fit;
            double dh = lh * fit;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.drawImage(trimmed,
                    (int) Math.round(cx - dw / 2.0),
                    (int) Math.round(cy - dh / 2.0),
                    (int) Math.round(dw),
                    (int) Math.round(dh),
                    null);
            g2.setClip(oldClip);
        }

        if (borderColor != null && borderPx > 0) {
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(borderPx));
            g2.draw(circle);
        }
        // Inner decorative ring
        g2.setColor(new Color(textColor.getRed(), textColor.getGreen(), textColor.getBlue(), 125));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(innerCircle);

        Font fnt = new Font(fontFamily != null ? fontFamily : "Segoe UI", Font.BOLD, Math.max(18, size / 12));
        g2.setFont(fnt);
        g2.setColor(textColor);
        double textR = (d * 0.5 - borderPx * 0.5 + ir) * 0.5;

        // Upper arc text (reads left-to-right clockwise across the top, centered in ring band)
        if (!cleanTop.isEmpty()) {
            double totalArc = Math.min(Math.PI * 1.35, Math.max(0.45, cleanTop.length() * 0.145));
            double startAngle = -Math.PI / 2.0 - totalArc / 2.0;
            double step = cleanTop.length() <= 1 ? 0 : totalArc / (cleanTop.length() - 1);
            for (int i = 0; i < cleanTop.length(); i++) {
                double ang = startAngle + i * step;
                double gx = cx + textR * Math.cos(ang);
                double gy = cy + textR * Math.sin(ang);
                String ch = String.valueOf(cleanTop.charAt(i));
                GlyphVector gv = fnt.createGlyphVector(g2.getFontRenderContext(), ch);
                Rectangle2D gb = gv.getVisualBounds();
                AffineTransform old = g2.getTransform();
                g2.translate(gx, gy);
                g2.rotate(ang + Math.PI / 2.0);
                g2.drawGlyphVector(gv, (float) -gb.getCenterX(), (float) -gb.getCenterY());
                g2.setTransform(old);
            }
        }

        // Bottom arc text (reads upright left-to-right counter-clockwise, centered in ring band)
        if (!cleanBot.isEmpty()) {
            double totalArc = Math.min(Math.PI * 1.15, Math.max(0.45, cleanBot.length() * 0.145));
            double startAngle = Math.PI / 2.0 + totalArc / 2.0;
            double step = cleanBot.length() <= 1 ? 0 : totalArc / (cleanBot.length() - 1);
            for (int i = 0; i < cleanBot.length(); i++) {
                double ang = startAngle - i * step;
                double gx = cx + textR * Math.cos(ang);
                double gy = cy + textR * Math.sin(ang);
                String ch = String.valueOf(cleanBot.charAt(i));
                GlyphVector gv = fnt.createGlyphVector(g2.getFontRenderContext(), ch);
                Rectangle2D gb = gv.getVisualBounds();
                AffineTransform old = g2.getTransform();
                g2.translate(gx, gy);
                g2.rotate(ang - Math.PI / 2.0);
                g2.drawGlyphVector(gv, (float) -gb.getCenterX(), (float) -gb.getCenterY());
                g2.setTransform(old);
            }
        }
        g2.dispose();
        return img;
    }

    private static BufferedImage trimTransparentPadding(BufferedImage src) {
        if (src == null || !src.getColorModel().hasAlpha()) return src;
        int w = src.getWidth(), h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = (src.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha > 12) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return src;
        int cw = maxX - minX + 1;
        int ch = maxY - minY + 1;
        if (cw == w && ch == h) return src;
        return src.getSubimage(minX, minY, cw, ch);
    }

    // ── #4 Watermarked Client Proof ──────────────────────────────────
    public static BufferedImage renderWatermarkedProof(BufferedImage src, String watermark) {
        String wm = (watermark == null || watermark.isBlank()) ? "SAMPLE PROOF" : watermark.trim().toUpperCase(Locale.US);
        int maxW = 1200;
        double s = src.getWidth() > maxW ? (double) maxW / src.getWidth() : 1.0;
        int w = Math.max(1, (int) Math.round(src.getWidth() * s));
        int h = Math.max(1, (int) Math.round(src.getHeight() * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = out.createGraphics();
        StudioTheme.enableAA(g2);
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, w, h);
        g2.drawImage(src, 0, 0, w, h, null);

        g2.setColor(new Color(220, 38, 38, 52));
        g2.setFont(new Font("Segoe UI", Font.BOLD, Math.max(26, w / 20)));
        AffineTransform old = g2.getTransform();
        g2.rotate(Math.toRadians(-32), w / 2.0, h / 2.0);
        int stepX = Math.max(220, g2.getFontMetrics().stringWidth(wm) + 80);
        int stepY = Math.max(130, h / 6);
        for (int y = -h; y < h * 2; y += stepY) {
            for (int x = -w; x < w * 2; x += stepX) {
                g2.drawString(wm, x, y);
            }
        }
        g2.setTransform(old);
        g2.dispose();
        return out;
    }

    // ── #5 Encrypted .ssp Project File Save / Load ───────────────────
    public static class SavedPhoto {
        public String name;
        public byte[] pngBytes;
        public int copies;
        public String sizeMode;
        public Double targetWMm;
        public int rotationDeg;
        public boolean flipH;
        public boolean flipV;
        public Properties specProps;
        public byte[] auxPngBytes;
    }

    public static void saveEncryptedProject(File outFile, List<StickerStudioApp.PhotoItem> photos, Properties settings) throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(raw)) {
            dos.writeUTF("SSP_PROJECT_V2");
            // Settings
            ByteArrayOutputStream sb = new ByteArrayOutputStream();
            settings.store(sb, "SSP Settings");
            byte[] sBytes = sb.toByteArray();
            dos.writeInt(sBytes.length);
            dos.write(sBytes);
            // Photos
            dos.writeInt(photos.size());
            for (StickerStudioApp.PhotoItem it : photos) {
                dos.writeUTF(it.name != null ? it.name : "sticker.png");
                dos.writeInt(it.copies);
                dos.writeUTF(it.sizeMode != null ? it.sizeMode : "50 mm");
                dos.writeBoolean(it.targetWMm != null);
                if (it.targetWMm != null) dos.writeDouble(it.targetWMm);
                dos.writeInt(it.rotationDeg);
                dos.writeBoolean(it.flipH);
                dos.writeBoolean(it.flipV);
                ByteArrayOutputStream ib = new ByteArrayOutputStream();
                ImageIO.write(it.img, "png", ib);
                byte[] iBytes = ib.toByteArray();
                dos.writeInt(iBytes.length);
                dos.write(iBytes);

                Properties spProps = StickerStudioApp.encodeItemSpecs(it);
                dos.writeBoolean(spProps != null);
                if (spProps != null) {
                    ByteArrayOutputStream psb = new ByteArrayOutputStream();
                    spProps.store(psb, "Spec");
                    byte[] pBytes = psb.toByteArray();
                    dos.writeInt(pBytes.length);
                    dos.write(pBytes);
                }
                BufferedImage aux = StickerStudioApp.auxImageForItem(it);
                dos.writeBoolean(aux != null);
                if (aux != null) {
                    ByteArrayOutputStream ab = new ByteArrayOutputStream();
                    ImageIO.write(aux, "png", ab);
                    byte[] aBytes = ab.toByteArray();
                    dos.writeInt(aBytes.length);
                    dos.write(aBytes);
                }
            }
        }
        Files.write(outFile.toPath(), SecurityGuard.encrypt(raw.toByteArray()));
    }

    public static Map<String, Object> loadEncryptedProject(File inFile) throws Exception {
        byte[] dec = SecurityGuard.decrypt(Files.readAllBytes(inFile.toPath()));
        Map<String, Object> result = new HashMap<>();
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(dec))) {
            String magic = dis.readUTF();
            boolean isV2 = "SSP_PROJECT_V2".equals(magic);
            if (!"SSP_PROJECT_V1".equals(magic) && !isV2) {
                throw new IOException("Unsupported project file format");
            }
            int sLen = dis.readInt();
            byte[] sBytes = dis.readNBytes(sLen);
            Properties settings = new Properties();
            settings.load(new ByteArrayInputStream(sBytes));
            result.put("settings", settings);

            int count = dis.readInt();
            if (count < 0 || count > 500) throw new SecurityException("Invalid project photo count");
            List<SavedPhoto> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                SavedPhoto sp = new SavedPhoto();
                sp.name = dis.readUTF();
                sp.copies = Math.max(1, dis.readInt());
                sp.sizeMode = dis.readUTF();
                boolean hasW = dis.readBoolean();
                sp.targetWMm = hasW ? dis.readDouble() : null;
                sp.rotationDeg = dis.readInt();
                sp.flipH = dis.readBoolean();
                sp.flipV = dis.readBoolean();
                int iLen = dis.readInt();
                if (iLen <= 0 || iLen > 50_000_000) throw new SecurityException("Invalid embedded image size");
                sp.pngBytes = dis.readNBytes(iLen);
                if (isV2) {
                    if (dis.readBoolean()) {
                        int pLen = dis.readInt();
                        if (pLen < 0 || pLen > 512_000) throw new SecurityException("Invalid sticker spec size");
                        Properties p = new Properties();
                        p.load(new ByteArrayInputStream(dis.readNBytes(pLen)));
                        sp.specProps = p;
                    }
                    if (dis.readBoolean()) {
                        int aLen = dis.readInt();
                        if (aLen <= 0 || aLen > 50_000_000) throw new SecurityException("Invalid embedded aux image size");
                        sp.auxPngBytes = dis.readNBytes(aLen);
                    }
                }
                list.add(sp);
            }
            result.put("photos", list);
        }
        return result;
    }

    // ── #6 Dual-Layer Kiss-Cut (Red) + Die-Cut (Blue) SVG ────────────
    public static void exportDualLayerSvg(
            int widthPx, int heightPx, int dpi, List<List<Point2D.Double>> kissPolys, double extraDieMm, File outFile) throws IOException {
        double mmW = StickerEngine.pxToMm(widthPx, dpi);
        double mmH = StickerEngine.pxToMm(heightPx, dpi);
        double extraPx = StickerEngine.mmToPx(Math.max(1.0, extraDieMm), dpi);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US,
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%.2fmm\" height=\"%.2fmm\" viewBox=\"0 0 %d %d\">\n",
                mmW, mmH, widthPx, heightPx));

        // KissCut Layer (Red)
        sb.append("  <g id=\"KissCut\" fill=\"none\" stroke=\"#E11D48\" stroke-width=\"1.5\">\n");
        for (List<Point2D.Double> poly : kissPolys) {
            if (poly.size() < 3) continue;
            sb.append("    <polygon points=\"");
            for (Point2D.Double p : poly) sb.append(String.format(Locale.US, "%.1f,%.1f ", p.x, p.y));
            sb.append("\"/>\n");
        }
        sb.append("  </g>\n");

        // DieCut Layer (Blue outer expanded from centroid)
        sb.append("  <g id=\"DieCut\" fill=\"none\" stroke=\"#2563EB\" stroke-width=\"1.8\">\n");
        for (List<Point2D.Double> poly : kissPolys) {
            if (poly.size() < 3) continue;
            double cx = 0, cy = 0;
            for (Point2D.Double p : poly) { cx += p.x; cy += p.y; }
            cx /= poly.size(); cy /= poly.size();
            sb.append("    <polygon points=\"");
            for (Point2D.Double p : poly) {
                double dx = p.x - cx, dy = p.y - cy;
                double d = Math.hypot(dx, dy);
                double ox = d > 1e-3 ? p.x + (dx / d) * extraPx : p.x;
                double oy = d > 1e-3 ? p.y + (dy / d) * extraPx : p.y;
                sb.append(String.format(Locale.US, "%.1f,%.1f ", ox, oy));
            }
            sb.append("\"/>\n");
        }
        sb.append("  </g>\n</svg>\n");
        Files.writeString(outFile.toPath(), sb.toString(), StandardCharsets.UTF_8);
    }

    // ── #7 Batch Name / CSV Label Renderer ───────────────────────────
    public static BufferedImage renderLabelSticker(String name, Color bg, Color fg, int fontSize) {
        return renderLabelSticker(name, "Segoe UI", bg, fg, fontSize);
    }

    public static BufferedImage renderLabelSticker(String name, String fontFamily, Color bg, Color fg, int fontSize) {
        String txt = (name == null || name.isBlank()) ? "LABEL" : name.trim();
        Font fnt = new Font(fontFamily != null ? fontFamily : "Segoe UI", Font.BOLD, Math.max(24, fontSize));
        BufferedImage probe = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        pg.setFont(fnt);
        FontMetrics fm = pg.getFontMetrics();
        int tw = Math.max(120, fm.stringWidth(txt));
        int th = Math.max(40, fm.getAscent() + fm.getDescent());
        pg.dispose();
        int padX = 42, padY = 26;
        int w = tw + padX * 2, h = th + padY * 2;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        StudioTheme.enableAA(g2);
        g2.setColor(bg != null ? bg : Color.WHITE);
        g2.fill(new RoundRectangle2D.Float(4, 4, w - 8, h - 8, h * 0.45f, h * 0.45f));
        g2.setColor(new Color(0, 0, 0, 45));
        g2.setStroke(new BasicStroke(3f));
        g2.draw(new RoundRectangle2D.Float(4, 4, w - 8, h - 8, h * 0.45f, h * 0.45f));
        g2.setColor(fg != null ? fg : Color.BLACK);
        g2.setFont(fnt);
        g2.drawString(txt, (w - fm.stringWidth(txt)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
        g2.dispose();
        return img;
    }

    // ── #9 Asymmetric Ed25519 License Signature Helpers ──────────────
    public static KeyPair generateEd25519KeyPair() throws GeneralSecurityException {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    public static String signEd25519(String payload, byte[] privateKeyPkcs8) throws GeneralSecurityException {
        PrivateKey pk = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(privateKeyPkcs8));
        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(pk);
        sig.update(payload.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign());
    }

    public static boolean verifyEd25519(String payload, String signatureB64, byte[] publicKeyX509) {
        try {
            PublicKey pub = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(publicKeyX509));
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(pub);
            sig.update(payload.getBytes(StandardCharsets.UTF_8));
            return sig.verify(Base64.getUrlDecoder().decode(signatureB64));
        } catch (Exception e) {
            return false;
        }
    }

    // ── #10 Printable Order / Job Summary Slip ───────────────────────
    public static BufferedImage renderJobSlip(
            String customer, String preset, double wMm, double hMm, int dpi,
            int totalPages, int totalStickers, double offsetMm, double marginMm, double spacingMm) {
        int w = 900, h = 620;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        StudioTheme.enableAA(g2);
        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, w, h);

        g2.setColor(new Color(30, 30, 30));
        g2.fillRect(0, 0, w, 92);
        g2.setColor(Color.WHITE);
        g2.setFont(new Font("Segoe UI", Font.BOLD, 28));
        g2.drawString("STICKER STUDIO PRO — JOB TICKET", 40, 56);

        String date = new SimpleDateFormat("yyyy-MM-dd  HH:mm").format(new Date());
        g2.setColor(new Color(190, 190, 190));
        g2.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        g2.drawString("Generated: " + date, w - 260, 54);

        String[][] rows = {
                { "Customer / Order", (customer == null || customer.isBlank()) ? "Walk-in / Unassigned" : customer.trim() },
                { "Sheet Preset", preset + String.format(Locale.US, "  (%.1f × %.1f mm)", wMm, hMm) },
                { "Print Resolution", dpi + " DPI" },
                { "Total Sheet Pages", String.valueOf(totalPages) },
                { "Total Stickers", totalStickers + " pcs" },
                { "Cutline Offset", String.format(Locale.US, "%.2f mm", offsetMm) },
                { "Sticker Spacing", String.format(Locale.US, "%.1f mm", spacingMm) },
                { "Sheet Margin", String.format(Locale.US, "%.1f mm", marginMm) }
        };

        int y = 148;
        for (String[] r : rows) {
            g2.setColor(new Color(110, 110, 110));
            g2.setFont(new Font("Segoe UI", Font.BOLD, 17));
            g2.drawString(r[0], 48, y);
            g2.setColor(new Color(20, 20, 20));
            g2.setFont(new Font("Segoe UI", Font.PLAIN, 18));
            g2.drawString(r[1], 320, y);
            g2.setColor(new Color(228, 228, 228));
            g2.drawLine(48, y + 16, w - 48, y + 16);
            y += 50;
        }
        g2.setColor(new Color(140, 140, 140));
        g2.setFont(new Font("Segoe UI", Font.ITALIC, 13));
        g2.drawString("Prepared by Sticker Studio Pro v2.0  ·  Die-Cut Contour & Plotter Engine", 48, h - 32);
        g2.dispose();
        return img;
    }
}
