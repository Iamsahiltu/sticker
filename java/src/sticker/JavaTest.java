package sticker;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.List;

public class JavaTest {
    public static void main(String[] args) throws Exception {
        StickerEngine engine = new StickerEngine(300);
        SheetExporter exporter = new SheetExporter(engine);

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

        // Verify every cutline leaves a gap inside the dashed safe-margin border (margin=10mm, gap>=2mm)
        double minBorderGapMm = Double.MAX_VALUE;
        for (StickerEngine.SheetPage pg : pages) {
            for (List<Point2D.Double> poly : pg.sheetPolys) {
                double[] bb = StickerEngine.polyBounds(Collections.singletonList(poly));
                double leftGap = StickerEngine.pxToMm(bb[0], 300) - 10.0;
                double topGap = StickerEngine.pxToMm(bb[1], 300) - 10.0;
                double rightGap = StickerEngine.pxToMm(pg.widthPx - bb[2], 300) - 10.0;
                double bottomGap = StickerEngine.pxToMm(pg.heightPx - bb[3], 300) - 10.0;
                minBorderGapMm = Math.min(minBorderGapMm, Math.min(Math.min(leftGap, topGap), Math.min(rightGap, bottomGap)));
            }
        }
        assert minBorderGapMm >= 2.0 : "Cutline too close to dashed border: " + minBorderGapMm + "mm";

        // 3. Test PreflightChecker (valid sheet + synthetic error cases)
        PreflightChecker.Report okReport = exporter.preflight(pages, 300, 8.0);
        assert !okReport.hasErrors() : "Expected no preflight errors on auto-packed sheet:\n" + okReport.formatSummary();
        assert okReport.totalCutlines >= 14 : "Expected >=14 cutlines in preflight report";

        List<Point2D.Double> outPoly = Arrays.asList(
                new Point2D.Double(-50, -50),
                new Point2D.Double(100, -50),
                new Point2D.Double(100, 100),
                new Point2D.Double(-50, 100)
        );
        List<Point2D.Double> overlapPoly = Arrays.asList(
                new Point2D.Double(50, 50),
                new Point2D.Double(200, 50),
                new Point2D.Double(200, 200),
                new Point2D.Double(50, 200)
        );
        StickerEngine.SheetPage badPage = new StickerEngine.SheetPage(
                new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB),
                Arrays.asList(outPoly, overlapPoly), 300, 300, 2);
        PreflightChecker.Report badReport = PreflightChecker.checkSheets(Collections.singletonList(badPage), 120, 10.0);
        assert badReport.hasErrors() : "Expected preflight errors for out-of-bounds + low DPI";
        assert badReport.warnCount >= 1 : "Expected overlap/margin warning";

        // 4. Test Manual placement + SheetExporter (DXF, SVG, PNG, multipage PDF)
        List<StickerEngine.Placement> man = engine.computeAutoPlacements(items.subList(0, 2), "A4", null, 5.0, 10.0);
        man.get(0).x += 50;
        man.get(0).y += 80;
        StickerEngine.SheetPage manPage = engine.composeManualSheet(man, "A4", null, 10.0, true);
        assert manPage.sheetPolys.size() == 2;

        File tmp = Files.createTempDirectory("java_sticker_test").toFile();
        File dxf = new File(tmp, "out.dxf");
        File svg = new File(tmp, "out.svg");
        File png = new File(tmp, "out.png");
        exporter.exportDxf(pages.get(0).sheetPolys, pages.get(0).heightPx, dxf);
        exporter.exportSvg(pages.get(0).widthPx, pages.get(0).heightPx, pages.get(0).sheetPolys, svg, pages.get(0).sheetImg);
        exporter.exportPngPreview(engine.renderPreview(pages.get(0).sheetImg, pages.get(0).sheetPolys), png);
        Map<String, File> pdfs = exporter.exportMultipagePdfPackage(pages, tmp, "test_sheet");
        assert dxf.length() > 0 && svg.length() > 0 && png.length() > 0;
        assert pdfs.get("combined_pdf").length() > 0 && pdfs.get("cutlines_pdf").length() > 0 && pdfs.get("artwork_pdf").length() > 0;

        // 4b. Test exact-hue RGB -> CMYK conversion + DeviceCMYK & CutContour PDF export
        int[] wCmyk = StickerEngine.rgbToCmyk(255, 255, 255);
        assert Arrays.equals(wCmyk, new int[]{0, 0, 0, 0}) : "White must map to 0 ink";
        int[] bCmyk = StickerEngine.rgbToCmyk(0, 0, 0);
        assert Arrays.equals(bCmyk, new int[]{0, 0, 0, 255}) : "Black must map to pure K=255";
        int[] rCmyk = StickerEngine.rgbToCmyk(220, 40, 60);
        double backR = (255.0 - rCmyk[0]) * (255.0 - rCmyk[3]) / 255.0;
        double backG = (255.0 - rCmyk[1]) * (255.0 - rCmyk[3]) / 255.0;
        double backB = (255.0 - rCmyk[2]) * (255.0 - rCmyk[3]) / 255.0;
        assert Math.abs(backR - 220) <= 1.5 && Math.abs(backG - 40) <= 1.5 && Math.abs(backB - 60) <= 1.5 : "RGB->CMYK color mismatch";

        Map<String, File> cmykPdfs = exporter.exportMultipagePdfPackage(pages, tmp, "cmyk_sheet", true);
        String cmykRaw = Files.readString(cmykPdfs.get("combined_pdf").toPath(), StandardCharsets.ISO_8859_1);
        assert cmykRaw.contains("/ColorSpace /DeviceCMYK") : "CMYK PDF missing DeviceCMYK";
        assert cmykRaw.contains("/Separation /CutContour") : "CMYK PDF missing CutContour spot color";

        // 5. Test SheetPreset built-ins + save/load round-trip
        List<SheetPreset> builtIns = SheetPreset.builtInPresets();
        assert builtIns.size() >= 4 : "Expected built-in sheet presets";
        File presetFile = new File(tmp, "presets.properties");
        SheetPreset custom = new SheetPreset("Custom Test", "Custom", 150.0, 200.0, 600, 3.5, 6.0, 1.5, "Glossy", false);
        SheetPreset.saveUserPresets(Collections.singletonList(custom), presetFile);
        List<SheetPreset> loaded = SheetPreset.loadUserPresets(presetFile);
        assert loaded.size() == 1 && loaded.get(0).name.equals("Custom Test") && loaded.get(0).dpi == 600;

        // 6. Test SecurityGuard (encryption round-trip + safe path traversal block)
        byte[] secret = "StickerStudioPro-Secret-Payload".getBytes(StandardCharsets.UTF_8);
        byte[] enc = SecurityGuard.encrypt(secret);
        byte[] dec = SecurityGuard.decrypt(enc);
        assert Arrays.equals(secret, dec) : "AES-256-GCM round-trip failed";
        assert SecurityGuard.constantTimeEquals("ABC123", "ABC123");
        assert !SecurityGuard.constantTimeEquals("ABC123", "ABC124");
        File safeChild = SecurityGuard.resolveSafeChild(tmp, "../../etc/passwd");
        assert safeChild.toPath().startsWith(tmp.getCanonicalFile().toPath()) : "Resolved child must stay inside base dir";
        assert !safeChild.getName().contains("..") : "Traversal tokens must be sanitized";

        // 7. Test QrGenerator encoding
        boolean[][] qr = QrGenerator.encode("https://sticker-studio.local".getBytes(StandardCharsets.UTF_8));
        assert qr.length >= 21 && qr.length == qr[0].length : "QR matrix must be square >= 21x21";

        // 8. Test LicenseManager key generation & verification (legacy + machine-bound)
        String k = LicenseManager.generateKey("ALICE");
        assert LicenseManager.verifyKey(k) : "Generated key must verify";
        assert !LicenseManager.verifyKey(k.substring(0, k.length() - 1) + "Z") : "Tampered key must fail";
        assert !LicenseManager.verifyKey("INVALID-KEY") : "Invalid key must fail";
        String mid = LicenseManager.getMachineId();
        String uk = LicenseManager.generateUniqueKey("BOB", mid);
        assert LicenseManager.verifyKeyForMachine(uk, mid) == null : "Machine-bound key must verify on matching ID";

        // 9. Test AutoUpdater version compare & summary extraction
        assert "2.8.0".equals(AutoUpdater.CURRENT_VERSION) : "Expected CURRENT_VERSION 2.8.0, got " + AutoUpdater.CURRENT_VERSION;
        assert !AutoUpdater.isNewerVersion("2.8.0", "2.8.0") : "Same version must not trigger update";
        assert !AutoUpdater.isNewerVersion("2.8.0", "v2.7.0") : "Older version must not trigger update";
        assert AutoUpdater.isNewerVersion("2.8.0", "2.8.1") : "Patch bump must trigger update";
        assert AutoUpdater.isNewerVersion("2.8.0", "v2.9.0") : "Minor bump must trigger update";
        String summary = AutoUpdater.summarizeBody("Release 2.5", "## What's New\n- Added **spot colors** for plotters");
        assert summary.contains("What's New") || summary.contains("spot colors") : "Unexpected summary: " + summary;

        // 9b. Test StickerEngine.removeBackground chroma-weighted skin-highlight protection
        BufferedImage portrait = new BufferedImage(80, 80, BufferedImage.TYPE_INT_ARGB);
        for (int py = 0; py < 80; py++) {
            for (int px = 0; px < 80; px++) {
                if (py >= 52 && px >= 20 && px <= 60) {
                    portrait.setRGB(px, py, new Color(28, 36, 56, 255).getRGB()); // dark suit touching bottom
                } else if (py >= 18 && py <= 51 && px >= 24 && px <= 56) {
                    portrait.setRGB(px, py, new Color(242, 224, 212, 255).getRGB()); // bright warm skin highlight
                } else {
                    portrait.setRGB(px, py, new Color(248, 248, 250, 255).getRGB()); // white studio backdrop
                }
            }
        }
        BufferedImage cutPortrait = engine.removeBackground(portrait, 22);
        assert ((cutPortrait.getRGB(0, 0) >>> 24) & 0xFF) == 0 : "Studio backdrop must be cleared";
        assert ((cutPortrait.getRGB(26, 30) >>> 24) & 0xFF) == 255 : "Warm skin highlight must stay opaque";
        assert ((cutPortrait.getRGB(40, 79) >>> 24) & 0xFF) == 255 : "Suit at bottom border must stay opaque";

        // 10. Test WebImageImporter Pinterest HTML extraction
        assert WebImageImporter.isPinterestUrl("https://www.pinterest.com/pin/123456789/");
        assert WebImageImporter.isPinterestUrl("https://pin.it/abc123");
        assert !WebImageImporter.isPinterestUrl("https://example.com/photo.png");
        String pinHtml = "<html><head><meta property=\"og:image\" content=\"https://i.pinimg.com/736x/aa/bb/cc.jpg\"/></head></html>";
        String pinImg = WebImageImporter.extractPinterestImageUrl(pinHtml);
        assert "https://i.pinimg.com/736x/aa/bb/cc.jpg".equals(pinImg) : "Unexpected Pinterest image: " + pinImg;

        // 11. Test editable generated specs (QR, Barcode, Badge, BatchLabel, Text, Shape) + SSP v2 round-trip
        StickerStudioApp.PhotoItem plainItem = new StickerStudioApp.PhotoItem();
        assert !StickerStudioApp.isEditableItem(plainItem) : "Plain image must not report editable";

        BufferedImage tinyLogo = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        StickerStudioApp.PhotoItem qrItem = new StickerStudioApp.PhotoItem();
        qrItem.name = "qr_sticker.png";
        qrItem.img = QrGenerator.renderQrSticker("https://example.com", "SCAN", Color.BLACK, Color.WHITE, 180, tinyLogo);
        qrItem.originalImg = qrItem.img;
        StickerStudioApp.QrSpec qs = new StickerStudioApp.QrSpec();
        qs.qrType = "Website URL"; qs.value = "https://example.com"; qs.caption = "SCAN";
        qs.fgColor = Color.BLACK; qs.bgColor = Color.WHITE; qs.centerLogo = tinyLogo; qs.logoLabel = "Image: logo.png";
        qrItem.qrSpec = qs;

        StickerStudioApp.PhotoItem barItem = new StickerStudioApp.PhotoItem();
        barItem.name = "barcode_SSP.png";
        barItem.img = StudioExtras.renderBarcodeSticker("SSP-99", "ASSET TAG", 110);
        barItem.originalImg = barItem.img;
        StickerStudioApp.BarcodeSpec bs = new StickerStudioApp.BarcodeSpec();
        bs.code = "SSP-99"; bs.caption = "ASSET TAG"; bs.barHeight = 110;
        barItem.barcodeSpec = bs;

        StickerStudioApp.PhotoItem badgeItem = new StickerStudioApp.PhotoItem();
        badgeItem.name = "custom_logo_badge.png";
        badgeItem.img = StudioExtras.renderCurvedText("TOP ARC", "BOT ARC", "Segoe UI", 240, Color.WHITE, Color.BLUE, Color.WHITE, 8, tinyLogo, 0.9);
        badgeItem.originalImg = badgeItem.img;
        StickerStudioApp.BadgeSpec bgs = new StickerStudioApp.BadgeSpec();
        bgs.topText = "TOP ARC"; bgs.bottomText = "BOT ARC"; bgs.fontFamily = "Segoe UI";
        bgs.textColor = Color.WHITE; bgs.badgeColor = Color.BLUE; bgs.borderColor = Color.WHITE;
        bgs.logoImg = tinyLogo; bgs.logoName = "logo.png"; bgs.logoScalePct = 90;
        badgeItem.badgeSpec = bgs;

        StickerStudioApp.PhotoItem pillItem = new StickerStudioApp.PhotoItem();
        pillItem.name = "Alice.png";
        pillItem.img = StudioExtras.renderLabelSticker("Alice", "Segoe UI", Color.WHITE, Color.BLACK, 48);
        pillItem.originalImg = pillItem.img;
        StickerStudioApp.BatchLabelSpec pls = new StickerStudioApp.BatchLabelSpec();
        pls.text = "Alice"; pls.fontFamily = "Segoe UI"; pls.bgColor = Color.WHITE; pls.fgColor = Color.BLACK; pls.fontSize = 48;
        pillItem.batchLabelSpec = pls;

        StickerStudioApp.PhotoItem shapeItem = new StickerStudioApp.PhotoItem();
        shapeItem.name = "shape_star.png";
        shapeItem.img = new BufferedImage(120, 120, BufferedImage.TYPE_INT_ARGB);
        shapeItem.originalImg = shapeItem.img;
        StickerStudioApp.ShapeSpec shs = new StickerStudioApp.ShapeSpec();
        shs.shapeKind = "Star"; shs.fillModeIdx = 0; shs.borderPx = 8; shs.zoomPct = 100;
        shs.wPct = 100; shs.hPct = 100; shs.cornerPct = 12; shs.sides = 5; shs.rotDeg = 0;
        shs.fillColor = Color.MAGENTA; shs.borderColor = Color.WHITE;
        shs.text = "SALE\n50%"; shs.textFont = "Segoe UI";
        shs.textColor = Color.WHITE; shs.textOutlineColor = Color.BLACK;
        shs.textSize = 48; shs.textOutlinePx = 4; shs.textOffsetYPct = -5;
        shapeItem.shapeSpec = shs;

        assert StickerStudioApp.isEditableItem(qrItem) && "Edit QR Sticker…".equals(StickerStudioApp.editLabelFor(qrItem));
        assert StickerStudioApp.isEditableItem(barItem) && "Edit Barcode…".equals(StickerStudioApp.editLabelFor(barItem));
        assert StickerStudioApp.isEditableItem(badgeItem) && "Edit Logo Badge…".equals(StickerStudioApp.editLabelFor(badgeItem));
        assert StickerStudioApp.isEditableItem(pillItem) && "Edit Pill Label…".equals(StickerStudioApp.editLabelFor(pillItem));
        assert StickerStudioApp.isEditableItem(shapeItem) && "Edit Custom Shape…".equals(StickerStudioApp.editLabelFor(shapeItem));

        StickerStudioApp.PhotoItem qrCopy = qrItem.copy();
        qrCopy.qrSpec.value = "https://changed.example";
        assert "https://example.com".equals(qrItem.qrSpec.value) : "PhotoItem.copy() must deep-copy QrSpec";
        StickerStudioApp.PhotoItem shapeCopy = shapeItem.copy();
        shapeCopy.shapeSpec.text = "OTHER";
        assert "SALE\n50%".equals(shapeItem.shapeSpec.text) : "PhotoItem.copy() must deep-copy ShapeSpec text";

        File sspFile = new File(tmp, "test_specs.ssp");
        StudioExtras.saveEncryptedProject(sspFile, java.util.List.of(qrItem, barItem, badgeItem, pillItem, shapeItem), new Properties());
        Map<String, Object> loadedProj = StudioExtras.loadEncryptedProject(sspFile);
        @SuppressWarnings("unchecked")
        List<StudioExtras.SavedPhoto> loadedList = (List<StudioExtras.SavedPhoto>) loadedProj.get("photos");
        assert loadedList.size() == 5 : "Expected 5 loaded SSP items";
        StickerStudioApp.PhotoItem rQr = new StickerStudioApp.PhotoItem();
        StickerStudioApp.decodeItemSpecs(rQr, loadedList.get(0).specProps, engine.loadImage(loadedList.get(0).auxPngBytes));
        assert rQr.qrSpec != null && "https://example.com".equals(rQr.qrSpec.value) && rQr.qrSpec.centerLogo != null;
        StickerStudioApp.PhotoItem rBar = new StickerStudioApp.PhotoItem();
        StickerStudioApp.decodeItemSpecs(rBar, loadedList.get(1).specProps, null);
        assert rBar.barcodeSpec != null && "SSP-99".equals(rBar.barcodeSpec.code) && rBar.barcodeSpec.barHeight == 110;
        StickerStudioApp.PhotoItem rBadge = new StickerStudioApp.PhotoItem();
        StickerStudioApp.decodeItemSpecs(rBadge, loadedList.get(2).specProps, engine.loadImage(loadedList.get(2).auxPngBytes));
        assert rBadge.badgeSpec != null && "TOP ARC".equals(rBadge.badgeSpec.topText) && "BOT ARC".equals(rBadge.badgeSpec.bottomText) && rBadge.badgeSpec.logoImg != null;
        StickerStudioApp.PhotoItem rPill = new StickerStudioApp.PhotoItem();
        StickerStudioApp.decodeItemSpecs(rPill, loadedList.get(3).specProps, null);
        assert rPill.batchLabelSpec != null && "Alice".equals(rPill.batchLabelSpec.text) && rPill.batchLabelSpec.fontSize == 48;
        StickerStudioApp.PhotoItem rShape = new StickerStudioApp.PhotoItem();
        StickerStudioApp.decodeItemSpecs(rShape, loadedList.get(4).specProps, null);
        assert rShape.shapeSpec != null && "SALE\n50%".equals(rShape.shapeSpec.text) && rShape.shapeSpec.textSize == 48 && rShape.shapeSpec.textOffsetYPct == -5;

        // 12. Test Swing Desktop App smoke test
        SwingUtilities.invokeAndWait(() -> {
            StickerStudioApp app = new StickerStudioApp();
            app.addFiles(new File[]{new File("Untitled design/1.png")});
            app.clearAllPhotos();
            app.dispose();
        });

        SecurityGuard.deleteTempTree(tmp.toPath());

        System.out.println("  [PASS] Contour extraction & offset polygons");
        System.out.println("  [PASS] 12x18 multi-page packing (pages=" + pages.size() + ", placed=" + totalPlaced + ", hGap=" + String.format(Locale.US, "%.2f", hGapMm) + "mm)");
        System.out.println("  [PASS] Dashed safe-margin border clearance (>=2.0mm)");
        System.out.println("  [PASS] PreflightChecker (valid + error cases, cutlines=" + okReport.totalCutlines + ")");
        System.out.println("  [PASS] SheetExporter (DXF, SVG, PNG, RGB & CMYK+CutContour PDF)");
        System.out.println("  [PASS] SheetPreset (" + builtIns.size() + " built-in + custom round-trip)");
        System.out.println("  [PASS] SecurityGuard (AES-256-GCM + traversal sanitization)");
        System.out.println("  [PASS] QrGenerator matrix encoding");
        System.out.println("  [PASS] LicenseManager (legacy + machine-bound keys)");
        System.out.println("  [PASS] AutoUpdater (v" + AutoUpdater.CURRENT_VERSION + " semver & summary)");
        System.out.println("  [PASS] Re-editable QR/Barcode/Badge/Pill specs & SSP v2 round-trip");
        System.out.println("  [PASS] StickerStudioApp Swing smoke test");
        System.out.println(String.format(Locale.US,
                "JAVA FULL SUITE PASSED! 12x18 pages=%d, totalPlaced=%d, hGap=%.2fmm, preflightCutlines=%d, presets=%d",
                pages.size(), totalPlaced, hGapMm, okReport.totalCutlines, builtIns.size()));
    }
}
