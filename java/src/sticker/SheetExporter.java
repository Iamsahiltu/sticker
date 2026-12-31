package sticker;

import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Dedicated export & preflight facade extracted from StickerEngine.
 * Keeps PDF, SVG, DXF, PNG preview, and preflight checks behind a clean
 * module boundary while remaining fully compatible with StickerStudioApp.
 */
public final class SheetExporter {
    private final StickerEngine engine;

    public SheetExporter(StickerEngine engine) {
        this.engine = engine;
    }

    public PreflightChecker.Report preflight(List<StickerEngine.SheetPage> pages, int dpi, double safeMarginMm) {
        return PreflightChecker.checkSheets(pages, dpi, safeMarginMm);
    }

    public void exportDxf(List<List<Point2D.Double>> polys, int pageHeightPx, File outFile) throws IOException {
        engine.exportDxf(polys, pageHeightPx, outFile);
    }

    public void exportSvg(int widthPx, int heightPx, List<List<Point2D.Double>> polys, File outFile, BufferedImage embedImage) throws IOException {
        engine.exportSvg(widthPx, heightPx, polys, outFile, embedImage);
    }

    public void exportPngPreview(BufferedImage preview, File outFile) throws IOException {
        engine.exportPngPreview(preview, outFile);
    }

    public Map<String, File> exportMultipagePdfPackage(List<StickerEngine.SheetPage> pages, File outputDir, String filePrefix) throws IOException {
        return engine.exportMultipagePdfPackage(pages, outputDir, filePrefix);
    }

    public Map<String, File> exportMultipagePdfPackage(
            List<StickerEngine.SheetPage> pages, File outputDir, String filePrefix, boolean cmykMode) throws IOException {
        return engine.exportMultipagePdfPackage(pages, outputDir, filePrefix, cmykMode);
    }
}
