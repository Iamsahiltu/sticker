package sticker;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;

/**
 * Pure-Java ISO/IEC 18004 QR Code generator (Byte mode, Error Correction Level M, Versions 1-4).
 * Zero external dependencies — produces genuinely phone-scannable QR codes.
 */
public final class QrGenerator {
    private QrGenerator() {}

    // Version 1..4 capacities (EC Level M): {totalDataCodewords, ecCodewordsPerBlock, alignmentCenter}
    private static final int[][] VER_INFO = {
            null,
            { 16, 10, -1 }, // v1: 21x21, max 14 bytes
            { 28, 16, 18 }, // v2: 25x25, max 26 bytes
            { 44, 26, 22 }, // v3: 29x29, max 42 bytes
            { 64, 18, 26 }  // v4: 33x33, 2 blocks of 32 data + 18 EC, max 62 bytes
    };

    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];
    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
    }

    public static BufferedImage renderQrSticker(String content, String caption, Color fg, Color bg, int sizePx) {
        return renderQrSticker(content, caption, fg, bg, sizePx, null);
    }

    public static BufferedImage renderQrSticker(
            String content, String caption, Color fg, Color bg, int sizePx, BufferedImage centerLogo) {
        String text = (content == null || content.isBlank()) ? "https://example.com" : content.trim();
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        if (data.length > 62) {
            byte[] trunc = new byte[62];
            System.arraycopy(data, 0, trunc, 0, 62);
            data = trunc;
        }

        boolean[][] modules = encode(data);
        int n = modules.length;
        int quiet = 4;
        int totalMods = n + quiet * 2;
        int scale = Math.max(4, sizePx / totalMods);
        int qrPx = totalMods * scale;
        int capH = (caption != null && !caption.isBlank()) ? Math.max(38, scale * 5) : 0;
        int pad = Math.max(18, scale * 2);

        BufferedImage img = new BufferedImage(qrPx + pad * 2, qrPx + pad * 2 + capH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        StudioTheme.enableAA(g2);
        Color back = bg != null ? bg : Color.WHITE;
        Color fore = fg != null ? fg : Color.BLACK;
        g2.setColor(back);
        g2.fill(new RoundRectangle2D.Float(0, 0, img.getWidth(), img.getHeight(), 26, 26));
        g2.setColor(new Color(210, 210, 210));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new RoundRectangle2D.Float(1, 1, img.getWidth() - 2, img.getHeight() - 2, 26, 26));

        // Pixel-sharp QR modules (no anti-aliasing)
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g2.setColor(fore);
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (modules[r][c]) {
                    g2.fillRect(pad + (c + quiet) * scale, pad + (r + quiet) * scale, scale, scale);
                }
            }
        }

        // Optional center logo/image (<=21% of QR grid width so Level M EC still scans cleanly)
        StudioTheme.enableAA(g2);
        if (centerLogo != null) {
            BufferedImage trimmed = trimLogoAlpha(centerLogo);
            int codeAreaPx = n * scale;
            int box = Math.max(24, (int) Math.round(codeAreaPx * 0.21));
            int cx = pad + qrPx / 2;
            int cy = pad + qrPx / 2;
            int bx = cx - box / 2;
            int by = cy - box / 2;
            int inset = Math.max(4, box / 10);
            g2.setColor(back);
            g2.fill(new RoundRectangle2D.Float(bx, by, box, box, 12, 12));
            g2.setColor(new Color(fore.getRed(), fore.getGreen(), fore.getBlue(), 40));
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new RoundRectangle2D.Float(bx, by, box, box, 12, 12));

            int avail = Math.max(10, box - inset * 2);
            double fit = Math.min((double) avail / Math.max(1, trimmed.getWidth()),
                    (double) avail / Math.max(1, trimmed.getHeight()));
            int dw = Math.max(1, (int) Math.round(trimmed.getWidth() * fit));
            int dh = Math.max(1, (int) Math.round(trimmed.getHeight() * fit));
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.drawImage(trimmed, cx - dw / 2, cy - dh / 2, dw, dh, null);
        }

        if (capH > 0) {
            g2.setColor(fore);
            g2.setFont(new Font("Segoe UI", Font.BOLD, Math.max(18, capH * 55 / 100)));
            int tw = g2.getFontMetrics().stringWidth(caption);
            g2.drawString(caption, (img.getWidth() - tw) / 2, pad + qrPx + capH - capH / 4);
        }
        g2.dispose();
        return img;
    }

    private static BufferedImage trimLogoAlpha(BufferedImage src) {
        if (src == null || !src.getColorModel().hasAlpha()) return src;
        int w = src.getWidth(), h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (((src.getRGB(x, y) >>> 24) & 0xFF) > 12) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return src;
        int cw = maxX - minX + 1, ch = maxY - minY + 1;
        return (cw == w && ch == h) ? src : src.getSubimage(minX, minY, cw, ch);
    }

    public static boolean[][] encode(byte[] data) {
        int ver = 1;
        while (ver <= 4 && data.length + 2 > VER_INFO[ver][0]) ver++;
        if (ver > 4) throw new IllegalArgumentException("QR data too long (max 62 bytes)");

        int dataCap = VER_INFO[ver][0];
        int ecLen = VER_INFO[ver][1];
        int size = 17 + 4 * ver;

        // Build bitstream (Byte mode 0100 + 8-bit length + bytes + terminator + pad)
        boolean[] bits = new boolean[dataCap * 8];
        int pos = 0;
        pos = writeBits(bits, pos, 0b0100, 4);
        pos = writeBits(bits, pos, data.length, 8);
        for (byte b : data) pos = writeBits(bits, pos, b & 0xFF, 8);
        pos = Math.min(bits.length, pos + 4);
        while (pos % 8 != 0) pos++;
        int[] dataBytes = new int[dataCap];
        for (int i = 0; i < dataCap; i++) {
            int v = 0;
            for (int b = 0; b < 8; b++) v = (v << 1) | (bits[i * 8 + b] ? 1 : 0);
            dataBytes[i] = v;
        }
        int padIdx = pos / 8;
        int[] pads = { 0xEC, 0x11 };
        for (int i = padIdx; i < dataCap; i++) dataBytes[i] = pads[(i - padIdx) % 2];

        // Reed-Solomon EC (v4 splits into 2 blocks of 32 data + 18 EC)
        int[] codewords;
        if (ver == 4) {
            int[] b1 = new int[32], b2 = new int[32];
            System.arraycopy(dataBytes, 0, b1, 0, 32);
            System.arraycopy(dataBytes, 32, b2, 0, 32);
            int[] e1 = rsCompute(b1, ecLen);
            int[] e2 = rsCompute(b2, ecLen);
            codewords = new int[64 + 36];
            int k = 0;
            for (int i = 0; i < 32; i++) { codewords[k++] = b1[i]; codewords[k++] = b2[i]; }
            for (int i = 0; i < ecLen; i++) { codewords[k++] = e1[i]; codewords[k++] = e2[i]; }
        } else {
            int[] ec = rsCompute(dataBytes, ecLen);
            codewords = new int[dataCap + ecLen];
            System.arraycopy(dataBytes, 0, codewords, 0, dataCap);
            System.arraycopy(ec, 0, codewords, dataCap, ecLen);
        }

        boolean[][] mat = new boolean[size][size];
        boolean[][] func = new boolean[size][size];

        drawFinder(mat, func, 0, 0);
        drawFinder(mat, func, size - 7, 0);
        drawFinder(mat, func, 0, size - 7);
        drawTiming(mat, func, size);
        int align = VER_INFO[ver][2];
        if (align > 0) drawAlignment(mat, func, align, align);
        // Dark module
        mat[size - 8][8] = true;
        func[size - 8][8] = true;
        // Reserve format areas
        reserveFormat(func, size);

        // Place data bits in zig-zag columns
        int bitIdx = 0;
        int totalBits = codewords.length * 8;
        boolean up = true;
        for (int col = size - 1; col >= 1; col -= 2) {
            if (col == 6) col--;
            for (int step = 0; step < size; step++) {
                int r = up ? (size - 1 - step) : step;
                for (int d = 0; d < 2; d++) {
                    int c = col - d;
                    if (!func[r][c]) {
                        boolean bit = false;
                        if (bitIdx < totalBits) {
                            bit = ((codewords[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) != 0;
                            bitIdx++;
                        }
                        // Mask pattern 0: (r + c) % 2 == 0
                        if ((r + c) % 2 == 0) bit = !bit;
                        mat[r][c] = bit;
                    }
                }
            }
            up = !up;
        }

        // Write format info for EC level M (00) + mask 0 (000) -> 0x5412 masked BCH
        int fmt = computeFormatBits(0, 0); // EC M = 0, mask = 0
        writeFormat(mat, size, fmt);
        return mat;
    }

    private static int writeBits(boolean[] bits, int pos, int val, int len) {
        for (int i = len - 1; i >= 0; i--) bits[pos++] = ((val >>> i) & 1) != 0;
        return pos;
    }

    private static void drawFinder(boolean[][] m, boolean[][] f, int r0, int c0) {
        for (int r = -1; r <= 7; r++) {
            for (int c = -1; c <= 7; c++) {
                int rr = r0 + r, cc = c0 + c;
                if (rr < 0 || cc < 0 || rr >= m.length || cc >= m.length) continue;
                boolean on = (r >= 0 && r <= 6 && c >= 0 && c <= 6) &&
                        (r == 0 || r == 6 || c == 0 || c == 6 || (r >= 2 && r <= 4 && c >= 2 && c <= 4));
                m[rr][cc] = on;
                f[rr][cc] = true;
            }
        }
    }

    private static void drawAlignment(boolean[][] m, boolean[][] f, int cr, int cc) {
        for (int r = -2; r <= 2; r++) {
            for (int c = -2; c <= 2; c++) {
                m[cr + r][cc + c] = Math.max(Math.abs(r), Math.abs(c)) != 1;
                f[cr + r][cc + c] = true;
            }
        }
    }

    private static void drawTiming(boolean[][] m, boolean[][] f, int size) {
        for (int i = 8; i < size - 8; i++) {
            m[6][i] = (i % 2 == 0); f[6][i] = true;
            m[i][6] = (i % 2 == 0); f[i][6] = true;
        }
    }

    private static void reserveFormat(boolean[][] f, int size) {
        for (int i = 0; i < 9; i++) {
            f[8][i] = true;
            f[i][8] = true;
        }
        for (int i = 0; i < 8; i++) {
            f[8][size - 1 - i] = true;
            f[size - 1 - i][8] = true;
        }
    }

    private static int computeFormatBits(int ecBits, int mask) {
        int data = (ecBits << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ (((rem >>> 9) & 1) * 0x537);
        return ((data << 10) | rem) ^ 0x5412;
    }

    private static void writeFormat(boolean[][] m, int size, int bits) {
        // ISO/IEC 18004 format info placement using m[row][col] = m[y][x]
        // Copy 1 (around top-left finder): LSB at (x=8, y=0) -> MSB at (x=0, y=8)
        for (int i = 0; i < 6; i++) m[i][8] = ((bits >>> i) & 1) != 0;
        m[7][8] = ((bits >>> 6) & 1) != 0;
        m[8][8] = ((bits >>> 7) & 1) != 0;
        m[8][7] = ((bits >>> 8) & 1) != 0;
        for (int i = 9; i < 15; i++) m[8][14 - i] = ((bits >>> i) & 1) != 0;

        // Copy 2 (top-right + bottom-left): LSB at (x=size-1, y=8) -> MSB at (x=8, y=size-1)
        for (int i = 0; i < 8; i++) m[8][size - 1 - i] = ((bits >>> i) & 1) != 0;
        for (int i = 8; i < 15; i++) m[size - 15 + i][8] = ((bits >>> i) & 1) != 0;
    }

    private static int[] rsCompute(int[] data, int ecLen) {
        int[] gen = new int[ecLen];
        gen[ecLen - 1] = 1;
        int root = 1;
        for (int i = 0; i < ecLen; i++) {
            for (int j = 0; j < ecLen; j++) {
                gen[j] = gfMul(gen[j], root);
                if (j + 1 < ecLen) gen[j] ^= gen[j + 1];
            }
            root = gfMul(root, 2);
        }
        int[] rem = new int[ecLen];
        for (int b : data) {
            int factor = b ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            for (int i = 0; i < ecLen; i++) rem[i] ^= gfMul(gen[i], factor);
        }
        return rem;
    }

    private static int gfMul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }
}
