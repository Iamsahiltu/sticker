package sticker;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.zip.DeflaterOutputStream;

public class StickerEngine {
    public static final Map<String, double[]> PAGE_PRESETS = new LinkedHashMap<>();
    static {
        PAGE_PRESETS.put("A4", new double[]{210.0, 297.0});
        PAGE_PRESETS.put("A3", new double[]{297.0, 420.0});
        PAGE_PRESETS.put("A3+", new double[]{329.0, 483.0});
        PAGE_PRESETS.put("Letter", new double[]{215.9, 279.4});
        PAGE_PRESETS.put("Tabloid", new double[]{279.4, 431.8});
        PAGE_PRESETS.put("12x12", new double[]{304.8, 304.8});
        PAGE_PRESETS.put("12x18", new double[]{304.8, 457.2});
        PAGE_PRESETS.put("13x19", new double[]{330.2, 482.6});
    }

    public int dpi;

    public StickerEngine(int dpi) {
        this.dpi = dpi;
    }

    public static double mmToPx(double mm, int dpi) {
        return (mm * dpi) / 25.4;
    }

    public static double pxToMm(double px, int dpi) {
        return (px * 25.4) / dpi;
    }

    public static class Placement {
        public BufferedImage img;
        public List<List<Point2D.Double>> polys;
        public int x;
        public int y;
        public int sourceIdx = -1;

        public Placement(BufferedImage img, List<List<Point2D.Double>> polys, int x, int y) {
            this.img = img;
            this.polys = polys;
            this.x = x;
            this.y = y;
        }

        public Placement(BufferedImage img, List<List<Point2D.Double>> polys, int x, int y, int sourceIdx) {
            this(img, polys, x, y);
            this.sourceIdx = sourceIdx;
        }
    }

    public static class SheetPage {
        public BufferedImage sheetImg;
        public List<List<Point2D.Double>> sheetPolys;
        public int widthPx;
        public int heightPx;
        public int placedCount;
        public List<Placement> placements = new ArrayList<>();

        public SheetPage(BufferedImage sheetImg, List<List<Point2D.Double>> sheetPolys, int widthPx, int heightPx, int placedCount) {
            this.sheetImg = sheetImg;
            this.sheetPolys = sheetPolys;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.placedCount = placedCount;
        }
    }

    public static class GridInfo {
        public int cols;
        public int rows;
        public int count;
        public double stickerWMm;
        public double stickerHMm;
    }

    public static class Item {
        public BufferedImage img;
        public List<List<Point2D.Double>> polys;

        public Item(BufferedImage img, List<List<Point2D.Double>> polys) {
            this.img = img;
            this.polys = polys;
        }
    }

    public BufferedImage loadImage(File file) throws IOException {
        try (javax.imageio.stream.ImageInputStream iis = ImageIO.createImageInputStream(file)) {
            return decodeImageSafely(iis, file.getName());
        }
    }

    public BufferedImage loadImage(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            throw new IOException("Empty image bytes");
        }
        try (javax.imageio.stream.ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            return decodeImageSafely(iis, "image bytes");
        }
    }

    /**
     * Checks image dimensions BEFORE decoding pixels to prevent decompression-bomb OOM crashes.
     */
    private BufferedImage decodeImageSafely(javax.imageio.stream.ImageInputStream iis, String label) throws IOException {
        if (iis == null) throw new IOException("Unsupported or unreadable image: " + label);
        Iterator<javax.imageio.ImageReader> readers = ImageIO.getImageReaders(iis);
        if (!readers.hasNext()) {
            throw new IOException("Unsupported or unreadable image: " + label);
        }
        javax.imageio.ImageReader reader = readers.next();
        try {
            reader.setInput(iis, true, true);
            int w = reader.getWidth(0);
            int h = reader.getHeight(0);
            if (w <= 0 || h <= 0) {
                throw new IOException("Invalid image dimensions: " + label);
            }
            if (w > SecurityGuard.MAX_IMAGE_DIM || h > SecurityGuard.MAX_IMAGE_DIM
                    || (long) w * h > SecurityGuard.MAX_IMAGE_PIXELS) {
                throw new SecurityException("Blocked oversized image (" + w + "x" + h + " px exceeds safety limit): " + label);
            }
            BufferedImage raw = reader.read(0);
            if (raw == null) {
                throw new IOException("Unsupported or unreadable image: " + label);
            }
            return toARGB(raw);
        } finally {
            reader.dispose();
        }
    }

    public static BufferedImage toARGB(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_ARGB) {
            return src;
        }
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    public BufferedImage trimTransparentMargins(BufferedImage img, int alphaThreshold) {
        int w = img.getWidth(), h = img.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = (img.getRGB(x, y) >>> 24) & 0xFF;
                if (a > alphaThreshold) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return img;
        if (minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) return img;
        return toARGB(img.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1));
    }

    public BufferedImage resizeArtwork(BufferedImage img, Double targetWMm, Double targetHMm, Double scalePercent) {
        int ow = img.getWidth();
        int oh = img.getHeight();
        double aspect = oh > 0 ? (double) ow / oh : 1.0;
        int nw = ow;
        int nh = oh;

        if (scalePercent != null && scalePercent > 0 && Math.abs(scalePercent - 100.0) > 0.01) {
            double f = scalePercent / 100.0;
            nw = Math.max(1, (int) Math.round(ow * f));
            nh = Math.max(1, (int) Math.round(oh * f));
        } else if (targetWMm != null && targetWMm > 0) {
            nw = Math.max(1, (int) Math.round(mmToPx(targetWMm, dpi)));
            nh = Math.max(1, (int) Math.round(nw / aspect));
        } else if (targetHMm != null && targetHMm > 0) {
            nh = Math.max(1, (int) Math.round(mmToPx(targetHMm, dpi)));
            nw = Math.max(1, (int) Math.round(nh * aspect));
        }

        if (nw == ow && nh == oh) {
            return toARGB(img);
        }
        BufferedImage resized = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = resized.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(img, 0, 0, nw, nh, null);
        g.dispose();
        return resized;
    }

    public boolean[][] extractArtworkMask(
            BufferedImage img,
            int alphaThreshold,
            int bgThreshold,
            boolean fillHoles,
            String mode,
            int blurRadius,
            int morphKernel
    ) {
        int w = img.getWidth();
        int h = img.getHeight();
        boolean[][] mask = new boolean[h][w];
        boolean hasTransparent = false;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = (img.getRGB(x, y) >>> 24) & 0xFF;
                if (a <= alphaThreshold) {
                    hasTransparent = true;
                    break;
                }
            }
            if (hasTransparent) break;
        }

        String effectiveMode = mode;
        if ("auto".equals(mode)) {
            effectiveMode = hasTransparent ? "alpha" : "white_bg";
        }

        if ("alpha".equals(effectiveMode)) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int a = (img.getRGB(x, y) >>> 24) & 0xFF;
                    mask[y][x] = a > alphaThreshold;
                }
            }
        } else {
            // white_bg: foreground is non-white or transparent-checked
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = img.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;
                    boolean isBg = (a <= alphaThreshold) || (r >= bgThreshold && g >= bgThreshold && b >= bgThreshold);
                    mask[y][x] = !isBg;
                }
            }
            // If entire image is dark/opaque (e.g. photo), ensure at least border-connected white is bg
            boolean anyTrue = false;
            for (int y = 0; y < h && !anyTrue; y++) {
                for (int x = 0; x < w; x++) {
                    if (mask[y][x]) { anyTrue = true; break; }
                }
            }
            if (!anyTrue) {
                for (int y = 0; y < h; y++) Arrays.fill(mask[y], true);
            }
        }

        if (morphKernel > 1) {
            mask = morphClose(mask, Math.min(7, morphKernel));
        }
        if (fillHoles) {
            mask = fillMaskHoles(mask);
        }
        return mask;
    }

    private boolean[][] morphClose(boolean[][] src, int k) {
        int h = src.length, w = src[0].length;
        int r = k / 2;
        boolean[][] dil = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean hit = false;
                for (int dy = -r; dy <= r && !hit; dy++) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= h) continue;
                    for (int dx = -r; dx <= r; dx++) {
                        int nx = x + dx;
                        if (nx >= 0 && nx < w && src[ny][nx]) { hit = true; break; }
                    }
                }
                dil[y][x] = hit;
            }
        }
        boolean[][] ero = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean all = true;
                for (int dy = -r; dy <= r && all; dy++) {
                    int ny = y + dy;
                    if (ny < 0 || ny >= h) { all = false; break; }
                    for (int dx = -r; dx <= r; dx++) {
                        int nx = x + dx;
                        if (nx < 0 || nx >= w || !dil[ny][nx]) { all = false; break; }
                    }
                }
                ero[y][x] = all;
            }
        }
        return ero;
    }

    private boolean[][] fillMaskHoles(boolean[][] mask) {
        int h = mask.length, w = mask[0].length;
        boolean[][] outside = new boolean[h][w];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) {
            if (!mask[0][x]) { outside[0][x] = true; q.add(new int[]{x, 0}); }
            if (!mask[h - 1][x]) { outside[h - 1][x] = true; q.add(new int[]{x, h - 1}); }
        }
        for (int y = 0; y < h; y++) {
            if (!mask[y][0] && !outside[y][0]) { outside[y][0] = true; q.add(new int[]{0, y}); }
            if (!mask[y][w - 1] && !outside[y][w - 1]) { outside[y][w - 1] = true; q.add(new int[]{w - 1, y}); }
        }
        int[] dxs = {1, -1, 0, 0}, dys = {0, 0, 1, -1};
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int d = 0; d < 4; d++) {
                int nx = p[0] + dxs[d], ny = p[1] + dys[d];
                if (nx >= 0 && nx < w && ny >= 0 && ny < h && !mask[ny][nx] && !outside[ny][nx]) {
                    outside[ny][nx] = true;
                    q.add(new int[]{nx, ny});
                }
            }
        }
        boolean[][] filled = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                filled[y][x] = !outside[y][x];
            }
        }
        return filled;
    }

    public BufferedImage generateArtworkBleed(BufferedImage img, boolean[][] mask, double bleedMm) {
        int bleedPx = (int) Math.ceil(mmToPx(bleedMm, dpi));
        if (bleedPx <= 0) return img;
        int w = img.getWidth(), h = img.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[][] nearestRgb = new int[h][w];
        int[][] dist = new int[h][w];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (mask[y][x]) {
                    dist[y][x] = 0;
                    nearestRgb[y][x] = img.getRGB(x, y);
                    q.add(new int[]{x, y});
                } else {
                    dist[y][x] = Integer.MAX_VALUE;
                }
            }
        }
        int[] dxs = {1, -1, 0, 0}, dys = {0, 0, 1, -1};
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int cd = dist[p[1]][p[0]];
            if (cd >= bleedPx) continue;
            for (int d = 0; d < 4; d++) {
                int nx = p[0] + dxs[d], ny = p[1] + dys[d];
                if (nx >= 0 && nx < w && ny >= 0 && ny < h && dist[ny][nx] > cd + 1) {
                    dist[ny][nx] = cd + 1;
                    nearestRgb[ny][nx] = nearestRgb[p[1]][p[0]] | 0xFF000000;
                    q.add(new int[]{nx, ny});
                }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, dist[y][x] <= bleedPx ? nearestRgb[y][x] : img.getRGB(x, y));
            }
        }
        return out;
    }

    public List<List<Point2D.Double>> findContours(boolean[][] mask, double minAreaMm2) {
        int h = mask.length, w = mask[0].length;
        double minAreaPx = mmToPx(Math.sqrt(Math.max(0.1, minAreaMm2)), dpi);
        minAreaPx = minAreaPx * minAreaPx;

        // Connected components on mask -> extract outer boundary polygon per component
        boolean[][] visited = new boolean[h][w];
        List<List<Point2D.Double>> contours = new ArrayList<>();
        int[] dxs = {1, -1, 0, 0}, dys = {0, 0, 1, -1};

        for (int sy = 0; sy < h; sy++) {
            for (int sx = 0; sx < w; sx++) {
                if (!mask[sy][sx] || visited[sy][sx]) continue;
                ArrayDeque<int[]> q = new ArrayDeque<>();
                q.add(new int[]{sx, sy});
                visited[sy][sx] = true;
                int count = 0;
                int minX = sx, maxX = sx, minY = sy, maxY = sy;
                List<int[]> comp = new ArrayList<>();

                while (!q.isEmpty()) {
                    int[] p = q.poll();
                    comp.add(p);
                    count++;
                    if (p[0] < minX) minX = p[0];
                    if (p[0] > maxX) maxX = p[0];
                    if (p[1] < minY) minY = p[1];
                    if (p[1] > maxY) maxY = p[1];
                    for (int d = 0; d < 4; d++) {
                        int nx = p[0] + dxs[d], ny = p[1] + dys[d];
                        if (nx >= 0 && nx < w && ny >= 0 && ny < h && mask[ny][nx] && !visited[ny][nx]) {
                            visited[ny][nx] = true;
                            q.add(new int[]{nx, ny});
                        }
                    }
                }
                if (count < minAreaPx) continue;

                // Fast check: if component fills its bounding box almost completely (>=98%), use exact rectangle
                int boxArea = (maxX - minX + 1) * (maxY - minY + 1);
                if (count >= boxArea * 0.98) {
                    List<Point2D.Double> rect = Arrays.asList(
                            new Point2D.Double(minX, minY),
                            new Point2D.Double(maxX + 1, minY),
                            new Point2D.Double(maxX + 1, maxY + 1),
                            new Point2D.Double(minX, maxY + 1)
                    );
                    contours.add(rect);
                } else {
                    List<Point2D.Double> traced = traceOuterBoundary(mask, comp, w, h);
                    if (traced.size() >= 3) {
                        contours.add(traced);
                    }
                }
            }
        }
        return contours;
    }

    private List<Point2D.Double> traceOuterBoundary(boolean[][] mask, List<int[]> comp, int w, int h) {
        // Exact pixel-grid half-edge boundary tracing: guaranteed simple, closed, outer-only
        Map<Long, List<Long>> adj = new HashMap<>();
        for (int[] p : comp) {
            int x = p[0], y = p[1];
            if (y == 0 || !mask[y - 1][x]) addEdge(adj, key(x, y), key(x + 1, y));
            if (x + 1 >= w || !mask[y][x + 1]) addEdge(adj, key(x + 1, y), key(x + 1, y + 1));
            if (y + 1 >= h || !mask[y + 1][x]) addEdge(adj, key(x + 1, y + 1), key(x, y + 1));
            if (x == 0 || !mask[y][x - 1]) addEdge(adj, key(x, y + 1), key(x, y));
        }

        List<Point2D.Double> bestLoop = Collections.emptyList();
        double bestArea = 0;
        while (!adj.isEmpty()) {
            long start = adj.keySet().iterator().next();
            List<Long> nexts = adj.get(start);
            long cur = nexts.remove(nexts.size() - 1);
            if (nexts.isEmpty()) adj.remove(start);

            List<Point2D.Double> loop = new ArrayList<>();
            loop.add(new Point2D.Double((int) (start >>> 32), (int) start));
            long prev = start;
            int guard = adj.size() + comp.size() * 4 + 16;
            while (cur != start && guard-- > 0) {
                int cx = (int) (cur >>> 32), cy = (int) cur;
                loop.add(new Point2D.Double(cx, cy));
                List<Long> opts = adj.get(cur);
                if (opts == null || opts.isEmpty()) break;
                int px = (int) (prev >>> 32), py = (int) prev;
                int inDx = cx - px, inDy = cy - py;
                // Pick the tightest right-hand turn to stay on the outer perimeter
                int bestIdx = 0;
                if (opts.size() > 1) {
                    double bestScore = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < opts.size(); i++) {
                        long cand = opts.get(i);
                        int nx = (int) (cand >>> 32) - cx;
                        int ny = (int) cand - cy;
                        // Right turn in Y-down coords: cross = inDx*ny - inDy*nx < 0, score by angle
                        double angle = Math.atan2(inDx * ny - inDy * nx, inDx * nx + inDy * ny);
                        double score = -angle;
                        if (score > bestScore) { bestScore = score; bestIdx = i; }
                    }
                }
                long next = opts.remove(bestIdx);
                if (opts.isEmpty()) adj.remove(cur);
                prev = cur;
                cur = next;
            }
            if (loop.size() >= 3) {
                double area = signedArea(loop);
                if (area > bestArea) {
                    bestArea = area;
                    bestLoop = loop;
                }
            }
        }
        return bestLoop;
    }

    private static long key(int x, int y) {
        return (((long) x) << 32) | (y & 0xFFFFFFFFL);
    }

    private static void addEdge(Map<Long, List<Long>> adj, long u, long v) {
        adj.computeIfAbsent(u, k -> new ArrayList<>(2)).add(v);
    }

    private static double signedArea(List<Point2D.Double> pts) {
        double a = 0;
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            Point2D.Double p1 = pts.get(i);
            Point2D.Double p2 = pts.get((i + 1) % n);
            a += (p1.x * p2.y - p2.x * p1.y);
        }
        return 0.5 * a;
    }

    private List<Point2D.Double> simplifyClosedRing(List<Point2D.Double> pts, double eps) {
        if (pts.size() <= 4) return pts;
        int farIdx = 0;
        double maxD = -1;
        Point2D.Double p0 = pts.get(0);
        for (int i = 1; i < pts.size(); i++) {
            double d = p0.distanceSq(pts.get(i));
            if (d > maxD) { maxD = d; farIdx = i; }
        }
        if (farIdx <= 0 || farIdx >= pts.size() - 1) return pts;
        List<Point2D.Double> h1 = simplifyDouglasPeucker(pts.subList(0, farIdx + 1), eps);
        List<Point2D.Double> h2List = new ArrayList<>(pts.subList(farIdx, pts.size()));
        h2List.add(p0);
        List<Point2D.Double> h2 = simplifyDouglasPeucker(h2List, eps);
        List<Point2D.Double> out = new ArrayList<>(h1.subList(0, Math.max(0, h1.size() - 1)));
        if (h2.size() > 1) out.addAll(h2.subList(0, h2.size() - 1));
        return out.size() >= 3 ? out : pts;
    }

    public List<List<Point2D.Double>> generateOffsetPolygons(
            List<List<Point2D.Double>> contours,
            double offsetMm,
            double smoothTolMm,
            String joinStyle
    ) {
        if (contours == null || contours.isEmpty()) return Collections.emptyList();
        double offsetPx = Math.max(0.0, mmToPx(offsetMm, dpi));
        double tolPx = Math.max(0.5, mmToPx(smoothTolMm, dpi));

        // If no offset requested, just return simplified outer contours cleanly
        if (offsetPx < 0.5) {
            List<List<Point2D.Double>> simple = new ArrayList<>();
            for (List<Point2D.Double> c : contours) {
                if (c.size() >= 3) {
                    List<Point2D.Double> s = simplifyClosedRing(c, tolPx);
                    if (s.size() >= 3 && Math.abs(signedArea(s)) > 1.0) simple.add(s);
                }
            }
            return simple;
        }

        // Rasterize contours + stroke onto a clean binary mask (avoids Java's buggy Area.add horizontal scanline glitches!)
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (List<Point2D.Double> c : contours) {
            for (Point2D.Double pt : c) {
                if (pt.x < minX) minX = pt.x;
                if (pt.y < minY) minY = pt.y;
                if (pt.x > maxX) maxX = pt.x;
                if (pt.y > maxY) maxY = pt.y;
            }
        }
        int pad = (int) Math.ceil(offsetPx) + 4;
        int ox = (int) Math.floor(minX) - pad;
        int oy = (int) Math.floor(minY) - pad;
        int bw = Math.max(4, (int) Math.ceil(maxX - minX) + pad * 2 + 2);
        int bh = Math.max(4, (int) Math.ceil(maxY - minY) + pad * 2 + 2);

        int join = BasicStroke.JOIN_ROUND;
        if ("mitre".equals(joinStyle)) join = BasicStroke.JOIN_MITER;
        else if ("bevel".equals(joinStyle)) join = BasicStroke.JOIN_BEVEL;

        BufferedImage maskImg = new BufferedImage(bw, bh, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = maskImg.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, bw, bh);
        g.setColor(Color.WHITE);
        g.translate(-ox, -oy);
        BasicStroke stroke = new BasicStroke((float) (offsetPx * 2.0), BasicStroke.CAP_ROUND, join, 10.0f);
        for (List<Point2D.Double> c : contours) {
            if (c.size() < 3) continue;
            Path2D.Double p = toPath(simplifyClosedRing(c, Math.max(0.5, tolPx * 0.6)));
            g.fill(p);
            g.setStroke(stroke);
            g.draw(p);
        }
        g.dispose();

        // Extract clean binary mask & fill any internal holes so only pure outer sticker cutlines remain
        boolean[][] dilated = new boolean[bh][bw];
        for (int y = 0; y < bh; y++) {
            for (int x = 0; x < bw; x++) {
                dilated[y][x] = (maskImg.getRaster().getSample(x, y, 0) > 127);
            }
        }
        fillInternalHoles(dilated, bw, bh);

        // Trace guaranteed-simple outer boundary per connected component and shift back to original coords
        boolean[][] visited = new boolean[bh][bw];
        List<List<Point2D.Double>> outerOnly = new ArrayList<>();
        int[] dxs = { 1, -1, 0, 0 }, dys = { 0, 0, 1, -1 };
        for (int sy = 0; sy < bh; sy++) {
            for (int sx = 0; sx < bw; sx++) {
                if (!dilated[sy][sx] || visited[sy][sx]) continue;
                ArrayDeque<int[]> q = new ArrayDeque<>();
                q.add(new int[] { sx, sy });
                visited[sy][sx] = true;
                List<int[]> comp = new ArrayList<>();
                while (!q.isEmpty()) {
                    int[] pt = q.poll();
                    comp.add(pt);
                    for (int d = 0; d < 4; d++) {
                        int nx = pt[0] + dxs[d], ny = pt[1] + dys[d];
                        if (nx >= 0 && nx < bw && ny >= 0 && ny < bh && dilated[ny][nx] && !visited[ny][nx]) {
                            visited[ny][nx] = true;
                            q.add(new int[] { nx, ny });
                        }
                    }
                }
                if (comp.size() < 16) continue;
                List<Point2D.Double> loop = traceOuterBoundary(dilated, comp, bw, bh);
                if (loop.size() >= 3) {
                    List<Point2D.Double> simp = simplifyClosedRing(loop, Math.max(0.5, tolPx * 0.5));
                    if (simp.size() >= 3 && Math.abs(signedArea(simp)) > 4.0) {
                        List<Point2D.Double> shifted = new ArrayList<>(simp.size());
                        for (Point2D.Double pt : simp) shifted.add(new Point2D.Double(pt.x + ox, pt.y + oy));
                        outerOnly.add(shifted);
                    }
                }
            }
        }
        return outerOnly;
    }

    /**
     * Flood-fills background from image borders and closes any enclosed internal holes.
     */
    private static void fillInternalHoles(boolean[][] mask, int w, int h) {
        boolean[][] bg = new boolean[h][w];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) {
            if (!mask[0][x] && !bg[0][x]) { bg[0][x] = true; q.add(new int[] { x, 0 }); }
            if (!mask[h - 1][x] && !bg[h - 1][x]) { bg[h - 1][x] = true; q.add(new int[] { x, h - 1 }); }
        }
        for (int y = 0; y < h; y++) {
            if (!mask[y][0] && !bg[y][0]) { bg[y][0] = true; q.add(new int[] { 0, y }); }
            if (!mask[y][w - 1] && !bg[y][w - 1]) { bg[y][w - 1] = true; q.add(new int[] { w - 1, y }); }
        }
        int[] dxs = { 1, -1, 0, 0 }, dys = { 0, 0, 1, -1 };
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int d = 0; d < 4; d++) {
                int nx = p[0] + dxs[d], ny = p[1] + dys[d];
                if (nx >= 0 && nx < w && ny >= 0 && ny < h && !mask[ny][nx] && !bg[ny][nx]) {
                    bg[ny][nx] = true;
                    q.add(new int[] { nx, ny });
                }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!bg[y][x]) mask[y][x] = true;
            }
        }
    }

    private List<Point2D.Double> simplifyDouglasPeucker(List<Point2D.Double> pts, double eps) {
        if (pts.size() <= 4) return pts;
        double maxDist = 0;
        int index = 0;
        Point2D.Double a = pts.get(0);
        Point2D.Double b = pts.get(pts.size() - 1);
        for (int i = 1; i < pts.size() - 1; i++) {
            double d = pointLineDist(pts.get(i), a, b);
            if (d > maxDist) {
                maxDist = d;
                index = i;
            }
        }
        if (maxDist > eps) {
            List<Point2D.Double> left = simplifyDouglasPeucker(pts.subList(0, index + 1), eps);
            List<Point2D.Double> right = simplifyDouglasPeucker(pts.subList(index, pts.size()), eps);
            List<Point2D.Double> merged = new ArrayList<>(left.subList(0, left.size() - 1));
            merged.addAll(right);
            return merged;
        }
        return Arrays.asList(a, b);
    }

    private double pointLineDist(Point2D.Double p, Point2D.Double a, Point2D.Double b) {
        double dx = b.x - a.x, dy = b.y - a.y;
        double lenSq = dx * dx + dy * dy;
        if (lenSq < 1e-9) return p.distance(a);
        double t = Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq));
        double projX = a.x + t * dx, projY = a.y + t * dy;
        return Math.hypot(p.x - projX, p.y - projY);
    }

    public static Path2D.Double toPath(List<Point2D.Double> pts) {
        Path2D.Double p = new Path2D.Double();
        if (pts.isEmpty()) return p;
        p.moveTo(pts.get(0).x, pts.get(0).y);
        for (int i = 1; i < pts.size(); i++) {
            p.lineTo(pts.get(i).x, pts.get(i).y);
        }
        p.closePath();
        return p;
    }

    public static double[] polyBounds(List<List<Point2D.Double>> polys) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (List<Point2D.Double> poly : polys) {
            for (Point2D.Double p : poly) {
                if (p.x < minX) minX = p.x;
                if (p.y < minY) minY = p.y;
                if (p.x > maxX) maxX = p.x;
                if (p.y > maxY) maxY = p.y;
            }
        }
        if (!Double.isFinite(minX)) return new double[]{0, 0, 0, 0};
        return new double[]{minX, minY, maxX, maxY};
    }

    /**
     * Extra clearance inside the drawn dashed print-safe margin guide so sticker
     * cutlines always leave a visible gap and never touch or merge with the border.
     */
    public int safeBorderGapPx(double spacingMm) {
        return Math.max(1, (int) Math.ceil(mmToPx(Math.max(2.0, spacingMm * 0.5), dpi)));
    }

    private int effectivePackMarginPx(int sheetW, int sheetH, int marginPx, double spacingMm) {
        int maxAllowed = Math.max(0, Math.min(sheetW, sheetH) / 4);
        return Math.min(maxAllowed, marginPx + safeBorderGapPx(spacingMm));
    }

    private int[] itemBounds(int w, int h, List<List<Point2D.Double>> polys) {
        double minX = 0, minY = 0, maxX = w, maxY = h;
        for (List<Point2D.Double> poly : polys) {
            for (Point2D.Double p : poly) {
                if (p.x < minX) minX = p.x;
                if (p.y < minY) minY = p.y;
                if (p.x > maxX) maxX = p.x;
                if (p.y > maxY) maxY = p.y;
            }
        }
        int padL = (int) Math.round(Math.max(0.0, -minX));
        int padT = (int) Math.round(Math.max(0.0, -minY));
        int effW = Math.max(1, (int) Math.ceil(maxX - minX));
        int effH = Math.max(1, (int) Math.ceil(maxY - minY));
        return new int[]{padL, padT, effW, effH};
    }

    private List<List<Point2D.Double>> scalePolys(List<List<Point2D.Double>> polys, double scale) {
        List<List<Point2D.Double>> out = new ArrayList<>();
        for (List<Point2D.Double> poly : polys) {
            List<Point2D.Double> np = new ArrayList<>();
            for (Point2D.Double p : poly) {
                np.add(new Point2D.Double(p.x * scale, p.y * scale));
            }
            out.add(np);
        }
        return out;
    }

    private List<List<Point2D.Double>> translatePolys(List<List<Point2D.Double>> polys, double dx, double dy) {
        List<List<Point2D.Double>> out = new ArrayList<>();
        for (List<Point2D.Double> poly : polys) {
            List<Point2D.Double> np = new ArrayList<>();
            for (Point2D.Double p : poly) {
                np.add(new Point2D.Double(p.x + dx, p.y + dy));
            }
            out.add(np);
        }
        return out;
    }

    private double[] resolvePageSizeMm(String pageSizeName, double[] customSizeMm) {
        if (customSizeMm != null && customSizeMm.length == 2 && customSizeMm[0] > 0 && customSizeMm[1] > 0) {
            return customSizeMm;
        }
        return PAGE_PRESETS.getOrDefault(pageSizeName, new double[]{210.0, 297.0});
    }

    public SheetPage buildSheetLayout(
            BufferedImage img,
            List<List<Point2D.Double>> offsetPolys,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm,
            boolean drawRegMarks,
            Integer maxStickers,
            GridInfo gridOut
    ) {
        double[] sizeMm = resolvePageSizeMm(pageSizeName, customSizeMm);
        int sheetW = (int) mmToPx(sizeMm[0], dpi);
        int sheetH = (int) mmToPx(sizeMm[1], dpi);
        int spacingPx = (int) mmToPx(spacingMm, dpi);
        int marginPx = (int) mmToPx(marginMm, dpi);
        int packMarginPx = effectivePackMarginPx(sheetW, sheetH, marginPx, spacingMm);

        int stkW = img.getWidth(), stkH = img.getHeight();
        int[] b = itemBounds(stkW, stkH, offsetPolys);
        int padL = b[0], padT = b[1], effW = b[2], effH = b[3];

        int availW = Math.max(10, sheetW - 2 * packMarginPx);
        int availH = Math.max(10, sheetH - 2 * packMarginPx);
        if (effW > availW || effH > availH) {
            double ratio = Math.min((double) availW / effW, (double) availH / effH);
            stkW = Math.max(1, (int) (stkW * ratio));
            stkH = Math.max(1, (int) (stkH * ratio));
            img = resizeArtwork(img, pxToMm(stkW, dpi), null, null);
            offsetPolys = scalePolys(offsetPolys, ratio);
            b = itemBounds(stkW, stkH, offsetPolys);
            padL = b[0]; padT = b[1]; effW = b[2]; effH = b[3];
        }

        int cols = Math.max(1, (availW + spacingPx) / (effW + spacingPx));
        int rows = Math.max(1, (availH + spacingPx) / (effH + spacingPx));
        int totalFit = cols * rows;
        if (maxStickers != null && maxStickers > 0) {
            totalFit = Math.min(totalFit, maxStickers);
        }

        List<Placement> placements = new ArrayList<>();
        int count = 0;
        for (int r = 0; r < rows && count < totalFit; r++) {
            for (int c = 0; c < cols && count < totalFit; c++) {
                int xPos = packMarginPx + c * (effW + spacingPx) + padL;
                int yPos = packMarginPx + r * (effH + spacingPx) + padT;
                placements.add(new Placement(img, offsetPolys, xPos, yPos));
                count++;
            }
        }

        if (gridOut != null) {
            gridOut.cols = cols;
            gridOut.rows = rows;
            gridOut.count = count;
            gridOut.stickerWMm = Math.round(pxToMm(stkW, dpi) * 10.0) / 10.0;
            gridOut.stickerHMm = Math.round(pxToMm(stkH, dpi) * 10.0) / 10.0;
        }
        return composeManualSheet(placements, pageSizeName, customSizeMm, marginMm, drawRegMarks);
    }

    public List<Placement> computeAutoPlacements(
            List<Item> items,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm
    ) {
        return computeAutoPlacements(items, pageSizeName, customSizeMm, spacingMm, marginMm, true);
    }

    /**
     * 2D MaxRects bin-packing placement with optional 90-degree auto-rotation to eliminate wasted sheet gaps.
     */
    public List<Placement> computeAutoPlacements(
            List<Item> items,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm,
            boolean autoRotate
    ) {
        double[] sizeMm = resolvePageSizeMm(pageSizeName, customSizeMm);
        int sheetW = (int) mmToPx(sizeMm[0], dpi);
        int sheetH = (int) mmToPx(sizeMm[1], dpi);
        int spacingPx = (int) mmToPx(spacingMm, dpi);
        int marginPx = (int) mmToPx(marginMm, dpi);
        int packMarginPx = effectivePackMarginPx(sheetW, sheetH, marginPx, spacingMm);

        int maxW = Math.max(10, sheetW - 2 * packMarginPx);
        int maxH = Math.max(10, sheetH - 2 * packMarginPx);

        List<int[]> freeRects = new ArrayList<>();
        freeRects.add(new int[]{packMarginPx, packMarginPx, maxW, maxH});
        List<Placement> placements = new ArrayList<>();

        for (int idx = 0; idx < items.size(); idx++) {
            Item item = items.get(idx);
            BufferedImage img0 = item.img;
            List<List<Point2D.Double>> polys0 = item.polys;
            int[] b0 = itemBounds(img0.getWidth(), img0.getHeight(), polys0);
            int padL0 = b0[0], padT0 = b0[1], effW0 = b0[2], effH0 = b0[3];

            if (effW0 > maxW || effH0 > maxH) {
                double ratio = Math.min((double) maxW / effW0, (double) maxH / effH0);
                int nw = Math.max(1, (int) (img0.getWidth() * ratio));
                img0 = resizeArtwork(img0, pxToMm(nw, dpi), null, null);
                polys0 = scalePolys(polys0, ratio);
                b0 = itemBounds(img0.getWidth(), img0.getHeight(), polys0);
                padL0 = b0[0]; padT0 = b0[1]; effW0 = b0[2]; effH0 = b0[3];
            }

            BufferedImage img90 = null;
            List<List<Point2D.Double>> polys90 = null;
            int padL90 = 0, padT90 = 0, effW90 = 0, effH90 = 0;
            if (autoRotate && effW0 != effH0) {
                img90 = rotateImage(img0, 90);
                polys90 = rotatePolys90CW(polys0, img0.getWidth(), img0.getHeight());
                int[] b90 = itemBounds(img90.getWidth(), img90.getHeight(), polys90);
                padL90 = b90[0]; padT90 = b90[1]; effW90 = b90[2]; effH90 = b90[3];
            }

            int[] bestRect = null;
            boolean bestRot = false;
            long bestScore = Long.MAX_VALUE;

            for (int[] fr : freeRects) {
                if (effW0 <= fr[2] && effH0 <= fr[3]) {
                    long score = ((long) fr[1] << 20) + fr[0];
                    if (score < bestScore) {
                        bestScore = score;
                        bestRect = fr;
                        bestRot = false;
                    }
                }
                if (img90 != null && effW90 <= fr[2] && effH90 <= fr[3]) {
                    long score = ((long) fr[1] << 20) + fr[0] + 1L;
                    if (score < bestScore) {
                        bestScore = score;
                        bestRect = fr;
                        bestRot = true;
                    }
                }
            }

            if (bestRect == null) {
                // Keep scanning remaining items in case a smaller or rotated sticker fits remaining gaps
                continue;
            }

            BufferedImage chosenImg = bestRot ? img90 : img0;
            List<List<Point2D.Double>> chosenPolys = bestRot ? polys90 : polys0;
            int padL = bestRot ? padL90 : padL0;
            int padT = bestRot ? padT90 : padT0;
            int effW = bestRot ? effW90 : effW0;
            int effH = bestRot ? effH90 : effH0;

            int px = bestRect[0];
            int py = bestRect[1];
            placements.add(new Placement(chosenImg, chosenPolys, px + padL, py + padT, idx));

            // Split intersecting free rectangles with spacing margin
            int usedR = px + effW + spacingPx;
            int usedB = py + effH + spacingPx;
            List<int[]> nextRects = new ArrayList<>();
            for (int[] fr : freeRects) {
                int frR = fr[0] + fr[2];
                int frB = fr[1] + fr[3];
                if (px >= frR || usedR <= fr[0] || py >= frB || usedB <= fr[1]) {
                    nextRects.add(fr);
                    continue;
                }
                if (px - spacingPx > fr[0]) {
                    int nw = (px - spacingPx) - fr[0];
                    if (nw > 0) nextRects.add(new int[]{fr[0], fr[1], nw, fr[3]});
                }
                if (usedR < frR) {
                    int nw = frR - usedR;
                    if (nw > 0) nextRects.add(new int[]{usedR, fr[1], nw, fr[3]});
                }
                if (py - spacingPx > fr[1]) {
                    int nh = (py - spacingPx) - fr[1];
                    if (nh > 0) nextRects.add(new int[]{fr[0], fr[1], fr[2], nh});
                }
                if (usedB < frB) {
                    int nh = frB - usedB;
                    if (nh > 0) nextRects.add(new int[]{fr[0], usedB, fr[2], nh});
                }
            }

            // Prune redundant rectangles contained inside another free rectangle
            freeRects = pruneFreeRects(nextRects);
        }
        alignPlacementsForCutting(placements, sheetW, sheetH, packMarginPx);
        return placements;
    }

    /**
     * Centers the packed sticker & cutline block symmetrically within the printable area
     * so cutlines align cleanly with plotter optical registration marks.
     */
    public void alignPlacementsForCutting(List<Placement> placements, int sheetW, int sheetH, int marginPx) {
        if (placements == null || placements.isEmpty()) return;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (Placement p : placements) {
            int[] b = itemBounds(p.img.getWidth(), p.img.getHeight(), p.polys);
            int lx = p.x - b[0];
            int ty = p.y - b[1];
            int rx = lx + b[2];
            int by = ty + b[3];
            if (lx < minX) minX = lx;
            if (ty < minY) minY = ty;
            if (rx > maxX) maxX = rx;
            if (by > maxY) maxY = by;
        }
        int contentW = maxX - minX;
        int printableW = sheetW - 2 * marginPx;
        int targetStartX = marginPx + Math.max(0, (printableW - contentW) / 2);
        int dx = targetStartX - minX;

        int contentH = maxY - minY;
        int printableH = sheetH - 2 * marginPx;
        int targetStartY = marginPx + Math.max(0, (printableH - contentH) / 2);
        int dy = targetStartY - minY;

        for (Placement p : placements) {
            p.x += dx;
            p.y += dy;
        }
    }

    /**
     * Fills any leftover empty space on a SheetPage using copies of the provided sticker templates.
     */
    public SheetPage fillRemainingSpace(
            SheetPage page,
            List<Item> templates,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm,
            boolean drawRegMarks,
            boolean autoRotate
    ) {
        if (page == null || templates == null || templates.isEmpty()) return page;
        double[] sizeMm = resolvePageSizeMm(pageSizeName, customSizeMm);
        int sheetW = (int) mmToPx(sizeMm[0], dpi);
        int sheetH = (int) mmToPx(sizeMm[1], dpi);
        int spacingPx = (int) mmToPx(spacingMm, dpi);
        int marginPx = (int) mmToPx(marginMm, dpi);
        int packMarginPx = effectivePackMarginPx(sheetW, sheetH, marginPx, spacingMm);
        int maxW = Math.max(10, sheetW - 2 * packMarginPx);
        int maxH = Math.max(10, sheetH - 2 * packMarginPx);

        List<Placement> current = new ArrayList<>(page.placements);
        List<int[]> freeRects = new ArrayList<>();
        freeRects.add(new int[]{packMarginPx, packMarginPx, maxW, maxH});

        // Subtract already-placed stickers from freeRects
        for (Placement p : current) {
            int[] b = itemBounds(p.img.getWidth(), p.img.getHeight(), p.polys);
            int px = p.x - b[0];
            int py = p.y - b[1];
            int usedR = px + b[2] + spacingPx;
            int usedB = py + b[3] + spacingPx;
            freeRects = subtractUsedRect(freeRects, px, py, usedR, usedB, spacingPx);
        }

        // Repeatedly pack copies of templates into remaining freeRects
        boolean placedAny = true;
        int safety = 0;
        while (placedAny && safety++ < 200) {
            placedAny = false;
            for (Item tpl : templates) {
                BufferedImage img0 = tpl.img;
                List<List<Point2D.Double>> polys0 = tpl.polys;
                int[] b0 = itemBounds(img0.getWidth(), img0.getHeight(), polys0);
                int padL0 = b0[0], padT0 = b0[1], effW0 = b0[2], effH0 = b0[3];

                BufferedImage img90 = null;
                List<List<Point2D.Double>> polys90 = null;
                int padL90 = 0, padT90 = 0, effW90 = 0, effH90 = 0;
                if (autoRotate && effW0 != effH0) {
                    img90 = rotateImage(img0, 90);
                    polys90 = rotatePolys90CW(polys0, img0.getWidth(), img0.getHeight());
                    int[] b90 = itemBounds(img90.getWidth(), img90.getHeight(), polys90);
                    padL90 = b90[0]; padT90 = b90[1]; effW90 = b90[2]; effH90 = b90[3];
                }

                int[] bestRect = null;
                boolean bestRot = false;
                long bestScore = Long.MAX_VALUE;
                for (int[] fr : freeRects) {
                    if (effW0 <= fr[2] && effH0 <= fr[3]) {
                        long score = ((long) fr[1] << 20) + fr[0];
                        if (score < bestScore) { bestScore = score; bestRect = fr; bestRot = false; }
                    }
                    if (img90 != null && effW90 <= fr[2] && effH90 <= fr[3]) {
                        long score = ((long) fr[1] << 20) + fr[0] + 1L;
                        if (score < bestScore) { bestScore = score; bestRect = fr; bestRot = true; }
                    }
                }
                if (bestRect != null) {
                    BufferedImage chosenImg = bestRot ? img90 : img0;
                    List<List<Point2D.Double>> chosenPolys = bestRot ? polys90 : polys0;
                    int padL = bestRot ? padL90 : padL0;
                    int padT = bestRot ? padT90 : padT0;
                    int effW = bestRot ? effW90 : effW0;
                    int effH = bestRot ? effH90 : effH0;
                    int px = bestRect[0], py = bestRect[1];
                    current.add(new Placement(chosenImg, chosenPolys, px + padL, py + padT));
                    freeRects = subtractUsedRect(freeRects, px, py, px + effW + spacingPx, py + effH + spacingPx, spacingPx);
                    placedAny = true;
                }
            }
        }
        alignPlacementsForCutting(current, sheetW, sheetH, packMarginPx);
        return composeManualSheet(current, pageSizeName, customSizeMm, marginMm, drawRegMarks);
    }

    private List<int[]> subtractUsedRect(List<int[]> freeRects, int px, int py, int usedR, int usedB, int spacingPx) {
        List<int[]> nextRects = new ArrayList<>();
        for (int[] fr : freeRects) {
            int frR = fr[0] + fr[2];
            int frB = fr[1] + fr[3];
            if (px >= frR || usedR <= fr[0] || py >= frB || usedB <= fr[1]) {
                nextRects.add(fr);
                continue;
            }
            if (px - spacingPx > fr[0]) {
                int nw = (px - spacingPx) - fr[0];
                if (nw > 0) nextRects.add(new int[]{fr[0], fr[1], nw, fr[3]});
            }
            if (usedR < frR) {
                int nw = frR - usedR;
                if (nw > 0) nextRects.add(new int[]{usedR, fr[1], nw, fr[3]});
            }
            if (py - spacingPx > fr[1]) {
                int nh = (py - spacingPx) - fr[1];
                if (nh > 0) nextRects.add(new int[]{fr[0], fr[1], fr[2], nh});
            }
            if (usedB < frB) {
                int nh = frB - usedB;
                if (nh > 0) nextRects.add(new int[]{fr[0], usedB, fr[2], nh});
            }
        }
        return pruneFreeRects(nextRects);
    }

    private List<int[]> pruneFreeRects(List<int[]> rects) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < rects.size(); i++) {
            int[] a = rects.get(i);
            boolean contained = false;
            for (int j = 0; j < rects.size(); j++) {
                if (i == j) continue;
                int[] b = rects.get(j);
                if (a[0] >= b[0] && a[1] >= b[1] && a[0] + a[2] <= b[0] + b[2] && a[1] + a[3] <= b[1] + b[3]) {
                    if (a[2] < b[2] || a[3] < b[3] || j < i) {
                        contained = true;
                        break;
                    }
                }
            }
            if (!contained) out.add(a);
        }
        return out;
    }

    public SheetPage composeManualSheet(
            List<Placement> placements,
            String pageSizeName,
            double[] customSizeMm,
            double marginMm,
            boolean drawRegMarks
    ) {
        double[] sizeMm = resolvePageSizeMm(pageSizeName, customSizeMm);
        int sheetW = (int) mmToPx(sizeMm[0], dpi);
        int sheetH = (int) mmToPx(sizeMm[1], dpi);
        int marginPx = (int) mmToPx(marginMm, dpi);

        BufferedImage sheetImg = new BufferedImage(sheetW, sheetH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheetImg.createGraphics();
        List<List<Point2D.Double>> sheetPolys = new ArrayList<>();

        for (Placement p : placements) {
            g.drawImage(p.img, p.x, p.y, null);
            sheetPolys.addAll(translatePolys(p.polys, p.x, p.y));
        }

        if (drawRegMarks) {
            int armLen = (int) mmToPx(10, dpi);
            int thick = Math.max(2, (int) mmToPx(1, dpi));
            int off = marginPx / 2;
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(thick));
            int[][] corners = {{off, off}, {sheetW - off, off}, {off, sheetH - off}, {sheetW - off, sheetH - off}};
            for (int[] c : corners) {
                int dx = c[0] < sheetW / 2 ? 1 : -1;
                int dy = c[1] < sheetH / 2 ? 1 : -1;
                g.drawLine(c[0], c[1], c[0] + dx * armLen, c[1]);
                g.drawLine(c[0], c[1], c[0], c[1] + dy * armLen);
            }
        }
        g.dispose();
        SheetPage sp = new SheetPage(sheetImg, sheetPolys, sheetW, sheetH, placements.size());
        sp.placements = new ArrayList<>(placements);
        return sp;
    }

    public List<SheetPage> buildMultiGraphicSheets(
            List<Item> items,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm,
            boolean drawRegMarks
    ) {
        return buildMultiGraphicSheets(items, pageSizeName, customSizeMm, spacingMm, marginMm, drawRegMarks, true);
    }

    public List<SheetPage> buildMultiGraphicSheets(
            List<Item> items,
            String pageSizeName,
            double[] customSizeMm,
            double spacingMm,
            double marginMm,
            boolean drawRegMarks,
            boolean autoRotate
    ) {
        List<SheetPage> pages = new ArrayList<>();
        List<Item> remaining = new ArrayList<>(items);
        while (!remaining.isEmpty()) {
            List<Placement> placements = computeAutoPlacements(remaining, pageSizeName, customSizeMm, spacingMm, marginMm, autoRotate);
            SheetPage page = composeManualSheet(placements, pageSizeName, customSizeMm, marginMm, drawRegMarks);
            pages.add(page);
            if (placements.isEmpty()) break;
            boolean[] used = new boolean[remaining.size()];
            for (Placement p : placements) {
                if (p.sourceIdx >= 0 && p.sourceIdx < used.length) used[p.sourceIdx] = true;
            }
            List<Item> nextRemaining = new ArrayList<>();
            for (int i = 0; i < remaining.size(); i++) {
                if (!used[i]) nextRemaining.add(remaining.get(i));
            }
            if (nextRemaining.size() == remaining.size()) break;
            remaining = nextRemaining;
        }
        return pages;
    }

    public BufferedImage renderPreview(BufferedImage sheetImg, List<List<Point2D.Double>> polys) {
        int w = sheetImg.getWidth(), h = sheetImg.getHeight();
        BufferedImage preview = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = preview.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.drawImage(sheetImg, 0, 0, null);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(236, 72, 153));
        g.setStroke(new BasicStroke(Math.max(2.0f, (float) mmToPx(0.35, dpi))));
        for (List<Point2D.Double> poly : polys) {
            g.draw(toPath(poly));
        }
        g.dispose();
        return preview;
    }

    /**
     * Rotates an ARGB image by 90, 180, or 270 degrees clockwise.
     */
    public BufferedImage rotateImage(BufferedImage src, int degrees) {
        int deg = ((degrees % 360) + 360) % 360;
        if (deg == 0) return src;
        int w = src.getWidth(), h = src.getHeight();
        int nw = (deg == 90 || deg == 270) ? h : w;
        int nh = (deg == 90 || deg == 270) ? w : h;
        BufferedImage dst = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = src.getRGB(x, y);
                int nx, ny;
                if (deg == 90) {
                    nx = h - 1 - y;
                    ny = x;
                } else if (deg == 180) {
                    nx = w - 1 - x;
                    ny = h - 1 - y;
                } else {
                    nx = y;
                    ny = w - 1 - x;
                }
                dst.setRGB(nx, ny, argb);
            }
        }
        return dst;
    }

    public List<List<Point2D.Double>> rotatePolys90CW(List<List<Point2D.Double>> polys, int imgW, int imgH) {
        List<List<Point2D.Double>> out = new ArrayList<>();
        for (List<Point2D.Double> poly : polys) {
            List<Point2D.Double> np = new ArrayList<>(poly.size());
            for (Point2D.Double p : poly) {
                np.add(new Point2D.Double(imgH - p.y, p.x));
            }
            out.add(np);
        }
        return out;
    }

    /**
     * Mirrors (reflects) an ARGB image horizontally or vertically.
     */
    public BufferedImage flipImage(BufferedImage src, boolean horizontal, boolean vertical) {
        if (!horizontal && !vertical) return src;
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            int ny = vertical ? (h - 1 - y) : y;
            for (int x = 0; x < w; x++) {
                int nx = horizontal ? (w - 1 - x) : x;
                dst.setRGB(nx, ny, src.getRGB(x, y));
            }
        }
        return dst;
    }

    public List<List<Point2D.Double>> flipPolys(List<List<Point2D.Double>> polys, int imgW, int imgH, boolean horizontal, boolean vertical) {
        if (!horizontal && !vertical) return polys;
        List<List<Point2D.Double>> out = new ArrayList<>();
        for (List<Point2D.Double> poly : polys) {
            List<Point2D.Double> np = new ArrayList<>(poly.size());
            for (Point2D.Double p : poly) {
                double nx = horizontal ? (imgW - p.x) : p.x;
                double ny = vertical ? (imgH - p.y) : p.y;
                np.add(new Point2D.Double(nx, ny));
            }
            out.add(np);
        }
        return out;
    }

    /**
     * Pro Background Remover: Edge-connected flood-fill from image borders with
     * upper-border median sampling and chroma-weighted protection so warm skin
     * highlights and enclosed interior whites are preserved on portraits/stickers.
     */
    public BufferedImage removeBackground(BufferedImage src, int tolerance) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = src.getRGB(0, 0, w, h, null, 0, w);

        // Estimate background color via median of top edge & upper 75% left/right edges
        // so dark clothing/torsos touching the bottom border never skew backdrop color.
        int[] bgRgb = estimateBorderBackground(pixels, w, h);
        int bgR = bgRgb[0], bgG = bgRgb[1], bgB = bgRgb[2];

        boolean[] visited = new boolean[w * h];
        boolean[] isBg = new boolean[w * h];
        int[] queue = new int[w * h];
        int head = 0, tail = 0;

        int tolSq = tolerance * tolerance * 3;
        for (int x = 0; x < w; x++) {
            queue[tail++] = x;
            visited[x] = true;
            if (h > 1) {
                int b = (h - 1) * w + x;
                queue[tail++] = b;
                visited[b] = true;
            }
        }
        for (int y = 1; y < h - 1; y++) {
            int l = y * w;
            queue[tail++] = l;
            visited[l] = true;
            if (w > 1) {
                int r = y * w + (w - 1);
                queue[tail++] = r;
                visited[r] = true;
            }
        }

        while (head < tail) {
            int idx = queue[head++];
            int argb = pixels[idx];
            int a = (argb >>> 24) & 0xFF;
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;

            if (a < 20 || isBgMatch(r, g, b, bgR, bgG, bgB, tolSq)) {
                isBg[idx] = true;
                int x = idx % w, y = idx / w;
                if (x > 0 && !visited[idx - 1]) { visited[idx - 1] = true; queue[tail++] = idx - 1; }
                if (x + 1 < w && !visited[idx + 1]) { visited[idx + 1] = true; queue[tail++] = idx + 1; }
                if (y > 0 && !visited[idx - w]) { visited[idx - w] = true; queue[tail++] = idx - w; }
                if (y + 1 < h && !visited[idx + w]) { visited[idx + w] = true; queue[tail++] = idx + w; }
            }
        }

        // Write pixels, zeroing background and feathering 1px boundary
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int idx = y * w + x;
                if (isBg[idx]) {
                    pixels[idx] = 0x00000000;
                } else {
                    int bgNeighbors = 0;
                    if (x > 0 && isBg[idx - 1]) bgNeighbors++;
                    if (x + 1 < w && isBg[idx + 1]) bgNeighbors++;
                    if (y > 0 && isBg[idx - w]) bgNeighbors++;
                    if (y + 1 < h && isBg[idx + w]) bgNeighbors++;
                    if (bgNeighbors > 0) {
                        int argb = pixels[idx];
                        int a = (argb >>> 24) & 0xFF;
                        int newA = Math.max(0, (int) Math.round(a * (1.0 - bgNeighbors * 0.20)));
                        pixels[idx] = (newA << 24) | (argb & 0x00FFFFFF);
                    }
                }
            }
        }
        out.setRGB(0, 0, w, h, pixels, 0, w);
        return out;
    }

    private static int[] estimateBorderBackground(int[] pixels, int w, int h) {
        int stepX = Math.max(1, w / 16);
        int stepY = Math.max(1, h / 16);
        int maxSideY = Math.max(1, (int) Math.floor(h * 0.75));
        int cap = (w / stepX) + 4 + 2 * (maxSideY / stepY + 2);
        int[] rs = new int[cap], gs = new int[cap], bs = new int[cap];
        int n = 0;
        for (int x = 0; x < w && n < cap; x += stepX) {
            int argb = pixels[x];
            if (((argb >>> 24) & 0xFF) > 20) {
                rs[n] = (argb >>> 16) & 0xFF;
                gs[n] = (argb >>> 8) & 0xFF;
                bs[n] = argb & 0xFF;
                n++;
            }
        }
        if (w > 0 && n < cap) {
            int argb = pixels[w - 1];
            if (((argb >>> 24) & 0xFF) > 20) {
                rs[n] = (argb >>> 16) & 0xFF;
                gs[n] = (argb >>> 8) & 0xFF;
                bs[n] = argb & 0xFF;
                n++;
            }
        }
        for (int y = stepY; y < maxSideY && n + 1 < cap; y += stepY) {
            int l = pixels[y * w];
            if (((l >>> 24) & 0xFF) > 20) {
                rs[n] = (l >>> 16) & 0xFF;
                gs[n] = (l >>> 8) & 0xFF;
                bs[n] = l & 0xFF;
                n++;
            }
            if (w > 1) {
                int r = pixels[y * w + (w - 1)];
                if (((r >>> 24) & 0xFF) > 20) {
                    rs[n] = (r >>> 16) & 0xFF;
                    gs[n] = (r >>> 8) & 0xFF;
                    bs[n] = r & 0xFF;
                    n++;
                }
            }
        }
        if (n == 0) return new int[]{255, 255, 255};
        java.util.Arrays.sort(rs, 0, n);
        java.util.Arrays.sort(gs, 0, n);
        java.util.Arrays.sort(bs, 0, n);
        int mid = n >>> 1;
        return new int[]{rs[mid], gs[mid], bs[mid]};
    }

    private static boolean isBgMatch(int r, int g, int b, int bgR, int bgG, int bgB, int tolSq) {
        double dr = r - bgR, dg = g - bgG, db = b - bgB;
        double meanD = (dr + dg + db) / 3.0;
        double cdR = dr - meanD, cdG = dg - meanD, cdB = db - meanD;
        double chromaSq = cdR * cdR + cdG * cdG + cdB * cdB;
        // Weight chromaticity shift so warm skin highlights never bleed into neutral white/gray studio backdrops
        return (dr * dr + dg * dg + db * db + chromaSq * 6.0) <= tolSq;
    }

    public BufferedImage enhanceImage(
            BufferedImage src,
            double deblurAmount,
            double denoiseAmount,
            double contrastBoost,
            double upscaleFactor,
            boolean edgeSharpen,
            boolean alphaCleanup
    ) {
        return applyEffects(src, upscaleFactor, 0, contrastBoost, 1.0,
                Math.min(100, (int) Math.round((Math.max(0.0, deblurAmount) * 35.0) + (edgeSharpen ? 25.0 : 0.0))),
                0, alphaCleanup, 0, false, false);
    }

    /**
     * Full production image effects pipeline: upscale, brightness, contrast,
     * saturation, warmth, RGB unsharp mask, alpha cleanup, sticker outline & shadow.
     */
    public BufferedImage applyEffects(
            BufferedImage src,
            double upscaleFactor,
            int brightness,
            double contrast,
            double saturation,
            int sharpness,
            int warmth,
            boolean alphaCleanup,
            int whiteOutlinePx,
            boolean dropShadow,
            boolean invertColors
    ) {
        return applyEffects(src, upscaleFactor, brightness, contrast, saturation, sharpness,
                warmth, alphaCleanup, whiteOutlinePx, Color.WHITE, dropShadow, invertColors);
    }

    /**
     * Full production image effects pipeline with custom sticker border color.
     */
    public BufferedImage applyEffects(
            BufferedImage src,
            double upscaleFactor,
            int brightness,
            double contrast,
            double saturation,
            int sharpness,
            int warmth,
            boolean alphaCleanup,
            int whiteOutlinePx,
            Color outlineColor,
            boolean dropShadow,
            boolean invertColors
    ) {
        int nw = Math.max(1, (int) Math.round(src.getWidth() * Math.max(1.0, upscaleFactor)));
        int nh = Math.max(1, (int) Math.round(src.getHeight() * Math.max(1.0, upscaleFactor)));
        BufferedImage up = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = up.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();

        int[] srcPx = up.getRGB(0, 0, nw, nh, null, 0, nw);
        int[] outPx = new int[srcPx.length];
        double sharpAmt = Math.max(0.0, sharpness / 100.0) * 1.1;

        for (int y = 0; y < nh; y++) {
            int row = y * nw;
            for (int x = 0; x < nw; x++) {
                int argb = srcPx[row + x];
                int a = (argb >>> 24) & 0xFF;
                if (alphaCleanup) {
                    a = a < 24 ? 0 : (a > 230 ? 255 : a);
                }
                if (a == 0) {
                    outPx[row + x] = 0;
                    continue;
                }
                double r = (argb >>> 16) & 0xFF;
                double gr = (argb >>> 8) & 0xFF;
                double b = argb & 0xFF;

                // RGB unsharp mask
                if (sharpAmt > 0.01 && x > 0 && y > 0 && x < nw - 1 && y < nh - 1) {
                    int pL = srcPx[row + x - 1], pR = srcPx[row + x + 1];
                    int pU = srcPx[row - nw + x], pD = srcPx[row + nw + x];
                    double avgR = (((pL >>> 16) & 0xFF) + ((pR >>> 16) & 0xFF) + ((pU >>> 16) & 0xFF) + ((pD >>> 16) & 0xFF)) * 0.25;
                    double avgG = (((pL >>> 8) & 0xFF) + ((pR >>> 8) & 0xFF) + ((pU >>> 8) & 0xFF) + ((pD >>> 8) & 0xFF)) * 0.25;
                    double avgB = ((pL & 0xFF) + (pR & 0xFF) + (pU & 0xFF) + (pD & 0xFF)) * 0.25;
                    r += (r - avgR) * sharpAmt;
                    gr += (gr - avgG) * sharpAmt;
                    b += (b - avgB) * sharpAmt;
                }

                // Brightness & contrast
                r = (r - 128.0) * contrast + 128.0 + brightness;
                gr = (gr - 128.0) * contrast + 128.0 + brightness;
                b = (b - 128.0) * contrast + 128.0 + brightness;

                // Warmth
                if (warmth != 0) {
                    r += warmth * 0.85;
                    gr += warmth * 0.15;
                    b -= warmth * 0.85;
                }

                // Saturation
                if (Math.abs(saturation - 1.0) > 0.01) {
                    double luma = 0.2126 * r + 0.7152 * gr + 0.0722 * b;
                    r = luma + (r - luma) * saturation;
                    gr = luma + (gr - luma) * saturation;
                    b = luma + (b - luma) * saturation;
                }

                if (invertColors) {
                    r = 255.0 - r;
                    gr = 255.0 - gr;
                    b = 255.0 - b;
                }

                outPx[row + x] = (a << 24) | (clamp255((int) Math.round(r)) << 16)
                        | (clamp255((int) Math.round(gr)) << 8) | clamp255((int) Math.round(b));
            }
        }

        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, nw, nh, outPx, 0, nw);

        if (whiteOutlinePx > 0 || dropShadow) {
            int pad = Math.max(whiteOutlinePx, dropShadow ? 10 : 0) + 4;
            int cw = nw + pad * 2, ch = nh + pad * 2;
            BufferedImage fx = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            Graphics2D fg = fx.createGraphics();
            fg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            if (dropShadow) {
                BufferedImage sh = tintAlphaMask(out, new Color(0, 0, 0, 95));
                fg.drawImage(sh, pad + 3, pad + 5, null);
                fg.drawImage(sh, pad + 1, pad + 3, null);
            }
            if (whiteOutlinePx > 0) {
                BufferedImage outlineMask = tintAlphaMask(out, outlineColor != null ? outlineColor : Color.WHITE);
                int r = whiteOutlinePx;
                int steps = Math.max(8, r * 3);
                for (int i = 0; i < steps; i++) {
                    double ang = (2.0 * Math.PI * i) / steps;
                    int dx = (int) Math.round(Math.cos(ang) * r);
                    int dy = (int) Math.round(Math.sin(ang) * r);
                    fg.drawImage(outlineMask, pad + dx, pad + dy, null);
                }
            }
            fg.drawImage(out, pad, pad, null);
            fg.dispose();
            return fx;
        }
        return out;
    }

    /**
     * Softens edge alpha by a small feather radius (0-4 px) for clean cutouts.
     */
    public BufferedImage featherAlphaEdges(BufferedImage src, int radius) {
        if (radius <= 0) return src;
        int w = src.getWidth(), h = src.getHeight();
        int[] px = src.getRGB(0, 0, w, h, null, 0, w);
        int[] out = Arrays.copyOf(px, px.length);
        for (int y = radius; y < h - radius; y++) {
            int row = y * w;
            for (int x = radius; x < w - radius; x++) {
                int argb = px[row + x];
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) continue;
                int sum = 0, cnt = 0;
                for (int dy = -radius; dy <= radius; dy++) {
                    int r2 = (y + dy) * w;
                    for (int dx = -radius; dx <= radius; dx++) {
                        sum += (px[r2 + x + dx] >>> 24) & 0xFF;
                        cnt++;
                    }
                }
                int avg = sum / cnt;
                int na = Math.min(a, avg);
                if (na != a) {
                    out[row + x] = (na << 24) | (argb & 0x00FFFFFF);
                }
            }
        }
        BufferedImage res = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        res.setRGB(0, 0, w, h, out, 0, w);
        return res;
    }

    private BufferedImage tintAlphaMask(BufferedImage src, Color color) {
        int w = src.getWidth(), h = src.getHeight();
        BufferedImage mask = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int rgb = color.getRGB() & 0x00FFFFFF;
        int baseA = color.getAlpha();
        int[] px = src.getRGB(0, 0, w, h, null, 0, w);
        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            int a = (px[i] >>> 24) & 0xFF;
            if (a > 0) {
                int na = (a * baseA) / 255;
                out[i] = (na << 24) | rgb;
            }
        }
        mask.setRGB(0, 0, w, h, out, 0, w);
        return mask;
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    public void exportDxf(List<List<Point2D.Double>> polys, int pageHeightPx, File outFile) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("0\nSECTION\n2\nHEADER\n9\n$INSUNITS\n70\n4\n0\nENDSEC\n");
        sb.append("0\nSECTION\n2\nENTITIES\n");
        for (List<Point2D.Double> poly : polys) {
            if (poly.size() < 2) continue;
            sb.append("0\nLWPOLYLINE\n8\nCUTLINE\n90\n").append(poly.size()).append("\n70\n1\n");
            for (Point2D.Double p : poly) {
                double xMm = pxToMm(p.x, dpi);
                double yMm = pxToMm(pageHeightPx - p.y, dpi);
                sb.append("10\n").append(String.format(Locale.US, "%.4f", xMm)).append("\n");
                sb.append("20\n").append(String.format(Locale.US, "%.4f", yMm)).append("\n");
            }
        }
        sb.append("0\nENDSEC\n0\nEOF\n");
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(sb.toString().getBytes(StandardCharsets.US_ASCII));
        }
    }

    public void exportSvg(int widthPx, int heightPx, List<List<Point2D.Double>> polys, File outFile, BufferedImage embedImage) throws IOException {
        double wMm = pxToMm(widthPx, dpi);
        double hMm = pxToMm(heightPx, dpi);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US,
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" " +
                "width=\"%.2fmm\" height=\"%.2fmm\" viewBox=\"0 0 %.2f %.2f\">\n",
                wMm, hMm, wMm, hMm));
        if (embedImage != null) {
            ByteArrayOutputStream pngBuf = new ByteArrayOutputStream();
            ImageIO.write(embedImage, "PNG", pngBuf);
            String b64 = Base64.getEncoder().encodeToString(pngBuf.toByteArray());
            sb.append(String.format(Locale.US,
                    "  <image x=\"0\" y=\"0\" width=\"%.2f\" height=\"%.2f\" xlink:href=\"data:image/png;base64,%s\"/>\n",
                    wMm, hMm, b64));
        }
        for (List<Point2D.Double> poly : polys) {
            sb.append("  <polygon fill=\"none\" stroke=\"#ff0080\" stroke-width=\"0.25\" points=\"");
            for (int i = 0; i < poly.size(); i++) {
                if (i > 0) sb.append(" ");
                sb.append(String.format(Locale.US, "%.3f,%.3f", pxToMm(poly.get(i).x, dpi), pxToMm(poly.get(i).y, dpi)));
            }
            sb.append("\"/>\n");
        }
        sb.append("</svg>\n");
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    public void exportPngPreview(BufferedImage preview, File outFile) throws IOException {
        ImageIO.write(preview, "PNG", outFile);
    }

    /**
     * Converts sRGB (0..255) to 8-bit DeviceCMYK (0..255 per channel) using
     * exact GCR separation so PDF viewers & RIPs reproduce the original RGB hue
     * cleanly with pure K blacks and zero ink on white.
     */
    public static int[] rgbToCmyk(int r, int g, int b) {
        int max = Math.max(r, Math.max(g, b));
        if (max <= 0) {
            return new int[]{0, 0, 0, 255};
        }
        int k = 255 - max;
        int c = ((max - r) * 255 + (max / 2)) / max;
        int m = ((max - g) * 255 + (max / 2)) / max;
        int y = ((max - b) * 255 + (max / 2)) / max;
        return new int[]{
                Math.max(0, Math.min(255, c)),
                Math.max(0, Math.min(255, m)),
                Math.max(0, Math.min(255, y)),
                Math.max(0, Math.min(255, k))
        };
    }

    public Map<String, File> exportMultipagePdfPackage(List<SheetPage> pages, File outputDir, String filePrefix) throws IOException {
        return exportMultipagePdfPackage(pages, outputDir, filePrefix, false);
    }

    public Map<String, File> exportMultipagePdfPackage(
            List<SheetPage> pages, File outputDir, String filePrefix, boolean cmykMode) throws IOException {
        File combined = new File(outputDir, filePrefix + "_print_and_cut.pdf");
        File artwork  = new File(outputDir, filePrefix + "_artwork_only.pdf");
        File cutlines = new File(outputDir, filePrefix + "_cutlines_only.pdf");

        writePdf(pages, artwork, true, false, cmykMode);
        writePdf(pages, cutlines, false, true, cmykMode);
        writePdf(pages, combined, true, true, cmykMode);

        Map<String, File> res = new LinkedHashMap<>();
        res.put("combined_pdf", combined);
        res.put("artwork_pdf", artwork);
        res.put("cutlines_pdf", cutlines);
        return res;
    }

    private void writePdf(
            List<SheetPage> pages, File outFile, boolean includeArt, boolean includeCuts, boolean cmykMode) throws IOException {
        // Minimal, standards-compliant PDF 1.4 writer with FlateDecode RGB/DeviceCMYK XObjects & CutContour spot cutlines
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        pdf.write("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n".getBytes(StandardCharsets.ISO_8859_1));

        int objNum = 1;
        int catalogId = objNum++;
        int pagesId = objNum++;
        List<Integer> pageIds = new ArrayList<>();
        List<byte[]> extraObjects = new ArrayList<>();

        for (SheetPage page : pages) {
            double wPt = pxToMm(page.widthPx, dpi) * 72.0 / 25.4;
            double hPt = pxToMm(page.heightPx, dpi) * 72.0 / 25.4;
            StringBuilder content = new StringBuilder();
            String imgRes = "";
            String csRes = "";

            if (includeArt) {
                int imgId = objNum++;
                int iw = page.sheetImg.getWidth(), ih = page.sheetImg.getHeight();
                ByteArrayOutputStream rawPixels = new ByteArrayOutputStream(iw * ih * (cmykMode ? 4 : 3));
                for (int y = 0; y < ih; y++) {
                    for (int x = 0; x < iw; x++) {
                        int argb = page.sheetImg.getRGB(x, y);
                        int a = (argb >>> 24) & 0xFF;
                        int r = (argb >>> 16) & 0xFF;
                        int gr = (argb >>> 8) & 0xFF;
                        int b = argb & 0xFF;
                        // Composite over white
                        r = (r * a + 255 * (255 - a)) / 255;
                        gr = (gr * a + 255 * (255 - a)) / 255;
                        b = (b * a + 255 * (255 - a)) / 255;
                        if (cmykMode) {
                            int[] cmyk = rgbToCmyk(r, gr, b);
                            rawPixels.write(cmyk[0]);
                            rawPixels.write(cmyk[1]);
                            rawPixels.write(cmyk[2]);
                            rawPixels.write(cmyk[3]);
                        } else {
                            rawPixels.write(r);
                            rawPixels.write(gr);
                            rawPixels.write(b);
                        }
                    }
                }
                ByteArrayOutputStream compressed = new ByteArrayOutputStream();
                try (DeflaterOutputStream dos = new DeflaterOutputStream(compressed)) {
                    dos.write(rawPixels.toByteArray());
                }
                byte[] compBytes = compressed.toByteArray();
                ByteArrayOutputStream imgObj = new ByteArrayOutputStream();
                String csName = cmykMode ? "/DeviceCMYK" : "/DeviceRGB";
                String hdr = String.format(Locale.US,
                        "%d 0 obj\n<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace %s /BitsPerComponent 8 /Filter /FlateDecode /Length %d >>\nstream\n",
                        imgId, iw, ih, csName, compBytes.length);
                imgObj.write(hdr.getBytes(StandardCharsets.ISO_8859_1));
                imgObj.write(compBytes);
                imgObj.write("\nendstream\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));
                extraObjects.add(imgObj.toByteArray());
                imgRes = String.format(Locale.US, "/XObject << /Im0 %d 0 R >>", imgId);
                content.append(String.format(Locale.US, "q %.3f 0 0 %.3f 0 0 cm /Im0 Do Q\n", wPt, hPt));
            }

            if (includeCuts) {
                if (cmykMode) {
                    csRes = " /ColorSpace << /CutCS [/Separation /CutContour /DeviceCMYK << /FunctionType 2 /Domain [0 1] /C0 [0 0 0 0] /C1 [0 1 0 0] /N 1 >>] >>";
                    content.append("/CutCS CS 1 SCN 0.75 w\n");
                } else {
                    content.append("1.0 0.0 0.5 RG 0.75 w\n");
                }
                for (List<Point2D.Double> poly : page.sheetPolys) {
                    if (poly.size() < 2) continue;
                    for (int i = 0; i < poly.size(); i++) {
                        double xPt = pxToMm(poly.get(i).x, dpi) * 72.0 / 25.4;
                        double yPt = hPt - (pxToMm(poly.get(i).y, dpi) * 72.0 / 25.4);
                        content.append(String.format(Locale.US, "%.3f %.3f %s\n", xPt, yPt, i == 0 ? "m" : "l"));
                    }
                    content.append("h S\n");
                }
            }

            byte[] contentBytes = content.toString().getBytes(StandardCharsets.ISO_8859_1);
            int contentId = objNum++;
            String cObj = String.format(Locale.US,
                    "%d 0 obj\n<< /Length %d >>\nstream\n%s\nendstream\nendobj\n",
                    contentId, contentBytes.length, content.toString());
            extraObjects.add(cObj.getBytes(StandardCharsets.ISO_8859_1));

            int pageId = objNum++;
            pageIds.add(pageId);
            String pObj = String.format(Locale.US,
                    "%d 0 obj\n<< /Type /Page /Parent %d 0 R /MediaBox [0 0 %.3f %.3f] /Resources << %s%s >> /Contents %d 0 R >>\nendobj\n",
                    pageId, pagesId, wPt, hPt, imgRes, csRes, contentId);
            extraObjects.add(pObj.getBytes(StandardCharsets.ISO_8859_1));
        }

        StringBuilder kids = new StringBuilder();
        for (int pid : pageIds) kids.append(pid).append(" 0 R ");

        List<byte[]> allObjs = new ArrayList<>();
        allObjs.add(String.format(Locale.US, "%d 0 obj\n<< /Type /Catalog /Pages %d 0 R >>\nendobj\n", catalogId, pagesId).getBytes(StandardCharsets.ISO_8859_1));
        allObjs.add(String.format(Locale.US, "%d 0 obj\n<< /Type /Pages /Kids [%s] /Count %d >>\nendobj\n", pagesId, kids.toString().trim(), pageIds.size()).getBytes(StandardCharsets.ISO_8859_1));
        allObjs.addAll(extraObjects);

        // Sort objects by their object number so xref table matches 1..N
        allObjs.sort(Comparator.comparingInt(b -> {
            String s = new String(b, 0, Math.min(20, b.length), StandardCharsets.ISO_8859_1);
            return Integer.parseInt(s.split(" ")[0]);
        }));

        for (byte[] obj : allObjs) {
            offsets.add(pdf.size());
            pdf.write(obj);
        }

        int xrefPos = pdf.size();
        StringBuilder xref = new StringBuilder();
        xref.append(String.format(Locale.US, "xref\n0 %d\n0000000000 65535 f \n", allObjs.size() + 1));
        for (int off : offsets) {
            xref.append(String.format(Locale.US, "%010d 00000 n \n", off));
        }
        xref.append(String.format(Locale.US, "trailer\n<< /Size %d /Root %d 0 R >>\nstartxref\n%d\n%%%%EOF\n",
                allObjs.size() + 1, catalogId, xrefPos));
        pdf.write(xref.toString().getBytes(StandardCharsets.ISO_8859_1));

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(pdf.toByteArray());
        }
    }
}
