package sticker;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.List;

public class JavaTest {
    public static void main(String[] args) throws Exception {
        StickerEngine engine = new StickerEngine(300);

        // 1. Test transparent PNG (Untitled design/1.png)
        BufferedImage img = engine.loadImage(new File("Untitled design/1.png"));
        BufferedImage resized = engine.resizeArtwork(img, 50.0, null, 100.0);
        boolean[][] mask = engine.extractArtworkMask(resized, 10, 240, true, "auto", 0, 3);
        BufferedImage bled = engine.generateArtworkBleed(resized, mask, 1.0);
        assert bled.getWidth() == resized.getWidth();
        List<List<Point2D.Double>> contours = engine.findContours(mask, 5.0);
        List<List<Point2D.Double>> polys = engine.generateOffsetPolygons(contours, 2.0, 0.2, "round");
        assert !polys.isEmpty() : "Expected polygons";

        // 2. Test opaque photos on 12x18 multi-page layout (4 + 10 = 14 stickers)
        BufferedImage op1 = new BufferedImage(1000, 666, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g1 = op1.createGraphics(); g1.setColor(new Color(180, 60, 40)); g1.fillRect(0, 0, 1000, 666); g1.dispose();
        BufferedImage op2 = new BufferedImage(1000, 1473, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = op2.createGraphics(); g2.setColor(new Color(120, 90, 50)); g2.fillRect(0, 0, 1000, 1473); g2.dispose();

        BufferedImage r1 = engine.resizeArtwork(op1, 100.0, null, 100.0);
        BufferedImage r2 = engine.resizeArtwork(op2, 100.0, null, 100.0);
        List<List<Point2D.Double>> p1 = engine.generateOffsetPolygons(
                engine.findContours(engine.extractArtworkMask(r1, 10, 240, true, "auto", 0, 3), 5.0), 2.0, 0.2, "round");
        List<List<Point2D.Double>> p2 = engine.generateOffsetPolygons(
                engine.findContours(engine.extractArtworkMask(r2, 10, 240, true, "auto", 0, 3), 5.0), 2.0, 0.2, "round");

        List<StickerEngine.Item> items = new ArrayList<>();
        for (int i = 0; i < 4; i++) items.add(new StickerEngine.Item(r1, p1));
        for (int i = 0; i < 10; i++) items.add(new StickerEngine.Item(r2, p2));

        List<StickerEngine.SheetPage> pages = engine.buildMultiGraphicSheets(items, "12x18", null, 5.0, 10.0, true);
        int totalPlaced = pages.stream().mapToInt(pg -> pg.placedCount).sum();
        assert totalPlaced == 14 : "Expected 14 placed, got " + totalPlaced;
        assert pages.size() >= 2 : "Expected multi-page >= 2, got " + pages.size();

        double[] b0 = StickerEngine.polyBounds(Collections.singletonList(pages.get(0).sheetPolys.get(0)));
        double[] b1 = StickerEngine.polyBounds(Collections.singletonList(pages.get(0).sheetPolys.get(1)));
        double hGapMm = StickerEngine.pxToMm(b1[0] - b0[2], 300);
        assert hGapMm >= 4.5 : "Cutline gap too small: " + hGapMm;

        // 3. Test Manual placement + exports (DXF, SVG, PNG, multipage PDF)
        List<StickerEngine.Placement> man = engine.computeAutoPlacements(items.subList(0, 2), "A4", null, 5.0, 10.0);
        man.get(0).x += 50;
        man.get(0).y += 80;
        StickerEngine.SheetPage manPage = engine.composeManualSheet(man, "A4", null, 10.0, true);
        assert manPage.sheetPolys.size() == 2;

        File tmp = Files.createTempDirectory("java_sticker_test").toFile();
        File dxf = new File(tmp, "out.dxf");
        File svg = new File(tmp, "out.svg");
        File png = new File(tmp, "out.png");
        engine.exportDxf(pages.get(0).sheetPolys, pages.get(0).heightPx, dxf);
        engine.exportSvg(pages.get(0).widthPx, pages.get(0).heightPx, pages.get(0).sheetPolys, svg, pages.get(0).sheetImg);
        engine.exportPngPreview(engine.renderPreview(pages.get(0).sheetImg, pages.get(0).sheetPolys), png);
        Map<String, File> pdfs = engine.exportMultipagePdfPackage(pages, tmp, "test_sheet");
        assert dxf.length() > 0 && svg.length() > 0 && png.length() > 0;
        assert pdfs.get("combined_pdf").length() > 0 && pdfs.get("cutlines_pdf").length() > 0 && pdfs.get("artwork_pdf").length() > 0;

        // 4. Test LicenseManager key generation & verification
        String k = LicenseManager.generateKey("ALICE");
        assert LicenseManager.verifyKey(k) : "Generated key must verify";
        assert !LicenseManager.verifyKey(k.substring(0, k.length() - 1) + "Z") : "Tampered key must fail";
        assert !LicenseManager.verifyKey("INVALID-KEY") : "Invalid key must fail";

        // 5. Test Swing Desktop App
        SwingUtilities.invokeAndWait(() -> {
            StickerStudioApp app = new StickerStudioApp();
            app.addFiles(new File[]{new File("Untitled design/1.png")});
            app.clearAllPhotos();
            app.dispose();
        });

        System.out.println(String.format(Locale.US,
                "JAVA FULL SUITE PASSED! 12x18 pages=%d, totalPlaced=%d, hGap=%.2fmm",
                pages.size(), totalPlaced, hGapMm));
    }
}
