package sticker;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.*;
import java.awt.event.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class StickerStudioApp extends JFrame {
    private static final Color BG_DARK = new Color(15, 23, 42);
    private static final Color BG_PANEL = new Color(30, 41, 59);
    private static final Color BG_CARD = new Color(51, 65, 85);
    private static final Color ACCENT = new Color(99, 102, 241);
    private static final Color CYAN = new Color(6, 182, 212);
    private static final Color TEXT_MUTED = new Color(148, 163, 184);

    static class PhotoItem {
        String name;
        BufferedImage img;
        int copies = 1;
        String sizeMode = "50 mm";
        Double targetWMm = 50.0;
    }

    private final StickerEngine engine = new StickerEngine(300);
    private final List<PhotoItem> loadedPhotos = new ArrayList<>();
    private final File outputDir = new File("output");
    private final AtomicInteger processGen = new AtomicInteger(0);

    private List<StickerEngine.SheetPage> multiPages = new ArrayList<>();
    private List<StickerEngine.Placement> manualPlacements = new ArrayList<>();
    private BufferedImage sheetImg;
    private BufferedImage previewImg;
    private List<List<Point2D.Double>> sheetPolys = new ArrayList<>();
    private int pageW, pageH;

    // Controls
    private JPanel photosContainer;
    private JComboBox<String> cmbMode, cmbJoin, cmbPreset, cmbDpi, cmbPlacement;
    private JSpinner spnAlpha, spnBg, spnMinArea, spnOffset, spnSmooth, spnBleed, spnSpacing, spnMargin, spnCustomW, spnCustomH;
    private JCheckBox chkFillHoles, chkRegMarks, chkSheetMode;
    private JLabel lblStatus, lblZoom;
    private CanvasPanel canvasPanel;

    private double canvasScale = 1.0;
    private double panX = 0, panY = 0;

    public StickerStudioApp() {
        super("Sticker Studio Pro — Java Edition");
        outputDir.mkdirs();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1360, 860);
        setMinimumSize(new Dimension(1080, 700));
        getContentPane().setBackground(BG_DARK);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);
        add(buildSidebar(), BorderLayout.WEST);
        add(buildCanvasArea(), BorderLayout.CENTER);
        setLocationRelativeTo(null);
    }

    private JPanel buildHeader() {
        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(BG_PANEL);
        hdr.setBorder(new EmptyBorder(10, 16, 10, 16));

        JLabel title = new JLabel("✂  Sticker Studio Pro  (Java)");
        title.setForeground(Color.WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        hdr.add(title, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JButton btnAdd = mkBtn("+ Add Photos", ACCENT, e -> openFiles());
        JButton btnEnh = mkBtn("✨ Image Enhancer", new Color(236, 72, 153), e -> openEnhancer());
        JButton btnOut = mkBtn("📁 Output Folder", BG_CARD, e -> openOutputFolder());
        right.add(btnAdd);
        right.add(btnEnh);
        right.add(btnOut);
        hdr.add(right, BorderLayout.EAST);
        return hdr;
    }

    private JScrollPane buildSidebar() {
        JPanel sb = new JPanel();
        sb.setLayout(new BoxLayout(sb, BoxLayout.Y_AXIS));
        sb.setBackground(BG_PANEL);
        sb.setBorder(new EmptyBorder(8, 10, 12, 10));

        sb.add(sectionHeader("🖼️ Photos & Graphics"));
        photosContainer = new JPanel();
        photosContainer.setLayout(new BoxLayout(photosContainer, BoxLayout.Y_AXIS));
        photosContainer.setOpaque(false);
        sb.add(photosContainer);

        JPanel pBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        pBtns.setOpaque(false);
        pBtns.setMaximumSize(new Dimension(360, 32));
        pBtns.add(mkBtn("+ Add More", ACCENT, e -> openFiles()));
        pBtns.add(mkBtn("Clear All", BG_CARD, e -> clearAllPhotos()));
        sb.add(pBtns);
        renderPhotosList();

        sb.add(sectionHeader("🔍 Boundary Detection"));
        cmbMode = addCombo(sb, "Detection Mode", new String[]{"auto", "alpha", "white_bg"}, "auto");
        spnAlpha = addSpinner(sb, "Alpha Threshold", 10.0, 0.0, 255.0, 5.0);
        spnBg = addSpinner(sb, "Background Cutoff", 240.0, 100.0, 255.0, 2.0);
        spnMinArea = addSpinner(sb, "Min Area (mm²)", 5.0, 0.5, 50.0, 0.5);
        chkFillHoles = addCheck(sb, "Fill internal holes", true);

        sb.add(sectionHeader("✂️ Cutline Geometry"));
        spnOffset = addSpinner(sb, "Cutline Offset (mm)", 2.0, 0.0, 15.0, 0.5);
        spnSmooth = addSpinner(sb, "Smoothing (mm)", 0.2, 0.05, 2.0, 0.05);
        spnBleed = addSpinner(sb, "Artwork Bleed (mm)", 0.0, 0.0, 5.0, 0.5);
        cmbJoin = addCombo(sb, "Corner Style", new String[]{"round", "mitre", "bevel"}, "round");

        sb.add(sectionHeader("📄 Sheet & Page Layout"));
        chkSheetMode = addCheck(sb, "Pack onto Print & Cut Sheet", true);
        cmbDpi = addCombo(sb, "Print DPI", new String[]{"300 DPI", "150 DPI", "600 DPI"}, "300 DPI");
        cmbPreset = addCombo(sb, "Page Size", new String[]{"A4", "A3", "A3+", "Letter", "Tabloid", "12x12", "12x18", "13x19", "Custom"}, "A4");
        spnCustomW = addSpinner(sb, "Custom Width (mm)", 304.8, 50.0, 2000.0, 1.0);
        spnCustomH = addSpinner(sb, "Custom Height (mm)", 457.2, 50.0, 2000.0, 1.0);
        spnSpacing = addSpinner(sb, "Sticker Spacing (mm)", 5.0, 1.0, 30.0, 0.5);
        spnMargin = addSpinner(sb, "Sheet Margin (mm)", 10.0, 2.0, 40.0, 1.0);
        chkRegMarks = addCheck(sb, "Plotter Registration Marks", true);
        cmbPlacement = addCombo(sb, "Placement Mode", new String[]{"Automatic", "Manual (Drag)"}, "Automatic");
        cmbPlacement.addActionListener(e -> {
            if ("Automatic".equals(cmbPlacement.getSelectedItem())) {
                manualPlacements.clear();
            }
            runProcessing();
        });

        sb.add(sectionHeader("💾 Export Cutlines"));
        sb.add(mkFullBtn("📐 AutoCAD DXF", ACCENT, e -> exportDxf()));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("🔷 Vector SVG", new Color(8, 145, 178), e -> exportSvg()));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("🖨 Print & Cut PDF", new Color(220, 38, 38), e -> exportPdf("combined_pdf", "print_and_cut.pdf")));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("✂ Cutlines-Only PDF", new Color(236, 72, 153), e -> exportPdf("cutlines_pdf", "cutlines_only.pdf")));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("🎨 Artwork-Only PDF", new Color(5, 150, 105), e -> exportPdf("artwork_pdf", "artwork_only.pdf")));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("🖼 Preview PNG", new Color(124, 58, 237), e -> exportPng()));
        sb.add(Box.createVerticalStrut(4));
        sb.add(mkFullBtn("📦 Download All ZIP", BG_CARD, e -> exportZip()));

        JScrollPane sp = new JScrollPane(sb);
        sp.setPreferredSize(new Dimension(380, 0));
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    private JPanel buildCanvasArea() {
        JPanel right = new JPanel(new BorderLayout());
        right.setBackground(BG_DARK);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(BG_PANEL);
        bar.setBorder(new EmptyBorder(6, 12, 6, 12));

        JPanel zoomBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        zoomBtns.setOpaque(false);
        zoomBtns.add(mkBtn("+", BG_CARD, e -> { canvasScale *= 1.25; updateZoomLabel(); canvasPanel.repaint(); }));
        zoomBtns.add(mkBtn("-", BG_CARD, e -> { canvasScale /= 1.25; updateZoomLabel(); canvasPanel.repaint(); }));
        zoomBtns.add(mkBtn("Fit", BG_CARD, e -> zoomFit()));
        lblZoom = new JLabel("100%");
        lblZoom.setForeground(TEXT_MUTED);
        zoomBtns.add(lblZoom);
        bar.add(zoomBtns, BorderLayout.WEST);

        lblStatus = new JLabel("Ready — Add photos to begin");
        lblStatus.setForeground(new Color(16, 185, 129));
        bar.add(lblStatus, BorderLayout.EAST);

        canvasPanel = new CanvasPanel();
        right.add(bar, BorderLayout.NORTH);
        right.add(canvasPanel, BorderLayout.CENTER);
        return right;
    }

    private void openFiles() {
        JFileChooser fc = new JFileChooser(new File("."));
        fc.setMultiSelectionEnabled(true);
        fc.setPreferredSize(new Dimension(780, 480));
        fc.setFileFilter(new FileNameExtensionFilter("Images (PNG, JPG, BMP)", "png", "jpg", "jpeg", "bmp"));

        JPanel previewPane = new JPanel(new BorderLayout(4, 6));
        previewPane.setPreferredSize(new Dimension(240, 260));
        previewPane.setBorder(new EmptyBorder(8, 10, 8, 10));
        previewPane.setBackground(BG_PANEL);
        JLabel prevImgLbl = new JLabel("Select an image", SwingConstants.CENTER);
        prevImgLbl.setForeground(TEXT_MUTED);
        JLabel prevInfoLbl = new JLabel("", SwingConstants.CENTER);
        prevInfoLbl.setForeground(CYAN);
        previewPane.add(prevImgLbl, BorderLayout.CENTER);
        previewPane.add(prevInfoLbl, BorderLayout.SOUTH);
        fc.setAccessory(previewPane);

        fc.addPropertyChangeListener(JFileChooser.SELECTED_FILE_CHANGED_PROPERTY, evt -> {
            File sel = (File) evt.getNewValue();
            if (sel == null || !sel.isFile()) {
                prevImgLbl.setIcon(null);
                prevImgLbl.setText("Select an image");
                prevInfoLbl.setText("");
                return;
            }
            try {
                BufferedImage img = engine.loadImage(sel);
                int maxSide = 210;
                double s = Math.min((double) maxSide / img.getWidth(), (double) maxSide / img.getHeight());
                int tw = Math.max(1, (int) Math.round(img.getWidth() * s));
                int th = Math.max(1, (int) Math.round(img.getHeight() * s));
                prevImgLbl.setText("");
                prevImgLbl.setIcon(new ImageIcon(img.getScaledInstance(tw, th, Image.SCALE_SMOOTH)));
                prevInfoLbl.setText(img.getWidth() + " × " + img.getHeight() + " px");
            } catch (Exception ex) {
                prevImgLbl.setIcon(null);
                prevImgLbl.setText("No preview");
                prevInfoLbl.setText("");
            }
        });

        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            addFiles(fc.getSelectedFiles());
        }
    }

    public void addFiles(File[] files) {
        int added = 0;
        for (File f : files) {
            try {
                BufferedImage img = engine.loadImage(f);
                PhotoItem item = new PhotoItem();
                item.name = f.getName();
                item.img = img;
                loadedPhotos.add(item);
                added++;
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Failed to load " + f.getName() + ": " + ex.getMessage());
            }
        }
        if (added > 0) {
            manualPlacements.clear();
            if (previewImg == null) {
                previewImg = loadedPhotos.get(0).img;
                zoomFit();
            }
            renderPhotosList();
            runProcessing();
        }
    }

    public void clearAllPhotos() {
        processGen.incrementAndGet();
        loadedPhotos.clear();
        multiPages.clear();
        manualPlacements.clear();
        sheetImg = null;
        previewImg = null;
        sheetPolys.clear();
        renderPhotosList();
        lblStatus.setText("Ready — Add photos to begin");
        canvasPanel.repaint();
    }

    private void renderPhotosList() {
        photosContainer.removeAll();
        if (loadedPhotos.isEmpty()) {
            JLabel empty = new JLabel("No photos added yet");
            empty.setForeground(TEXT_MUTED);
            empty.setBorder(new EmptyBorder(4, 4, 4, 4));
            photosContainer.add(empty);
        } else {
            for (int i = 0; i < loadedPhotos.size(); i++) {
                final int idx = i;
                PhotoItem it = loadedPhotos.get(i);
                JPanel card = new JPanel(new BorderLayout(8, 4));
                card.setBackground(BG_CARD);
                card.setBorder(new EmptyBorder(6, 8, 6, 8));
                card.setMaximumSize(new Dimension(350, 78));

                Image scaledThumb = it.img.getScaledInstance(48, 48, Image.SCALE_SMOOTH);
                JLabel thumbLbl = new JLabel(new ImageIcon(scaledThumb));
                thumbLbl.setPreferredSize(new Dimension(48, 48));
                card.add(thumbLbl, BorderLayout.WEST);

                JPanel infoCol = new JPanel(new BorderLayout(4, 4));
                infoCol.setOpaque(false);

                JLabel nameLbl = new JLabel(it.name);
                nameLbl.setForeground(Color.WHITE);
                JButton delBtn = mkBtn("✕", new Color(239, 68, 68), e -> {
                    loadedPhotos.remove(idx);
                    manualPlacements.clear();
                    if (loadedPhotos.isEmpty()) clearAllPhotos();
                    else { renderPhotosList(); runProcessing(); }
                });
                JPanel top = new JPanel(new BorderLayout());
                top.setOpaque(false);
                top.add(nameLbl, BorderLayout.CENTER);
                top.add(delBtn, BorderLayout.EAST);

                JPanel bot = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
                bot.setOpaque(false);
                JComboBox<String> szBox = new JComboBox<>(new String[]{"30 mm", "50 mm", "75 mm", "100 mm", "Original"});
                szBox.setSelectedItem(it.sizeMode);
                szBox.addActionListener(e -> {
                    String sel = (String) szBox.getSelectedItem();
                    it.sizeMode = sel;
                    if ("30 mm".equals(sel)) it.targetWMm = 30.0;
                    else if ("50 mm".equals(sel)) it.targetWMm = 50.0;
                    else if ("75 mm".equals(sel)) it.targetWMm = 75.0;
                    else if ("100 mm".equals(sel)) it.targetWMm = 100.0;
                    else it.targetWMm = null;
                    manualPlacements.clear();
                    runProcessing();
                });
                JButton minus = mkBtn("-", BG_PANEL, e -> {
                    if (it.copies > 1) { it.copies--; manualPlacements.clear(); renderPhotosList(); runProcessing(); }
                });
                JLabel cpLbl = new JLabel("x" + it.copies);
                cpLbl.setForeground(CYAN);
                JButton plus = mkBtn("+", BG_PANEL, e -> {
                    it.copies++; manualPlacements.clear(); renderPhotosList(); runProcessing();
                });
                bot.add(szBox);
                bot.add(minus);
                bot.add(cpLbl);
                bot.add(plus);

                infoCol.add(top, BorderLayout.NORTH);
                infoCol.add(bot, BorderLayout.SOUTH);
                card.add(infoCol, BorderLayout.CENTER);
                photosContainer.add(card);
                photosContainer.add(Box.createVerticalStrut(4));
            }
        }
        photosContainer.revalidate();
        photosContainer.repaint();
    }

    public void runProcessing() {
        if (loadedPhotos.isEmpty()) return;
        final int gen = processGen.incrementAndGet();
        final String dpiStr = (String) cmbDpi.getSelectedItem();
        final int dpi = dpiStr != null && dpiStr.contains("600") ? 600 : (dpiStr != null && dpiStr.contains("150") ? 150 : 300);
        final String mode = (String) cmbMode.getSelectedItem();
        final int alpha = ((Number) spnAlpha.getValue()).intValue();
        final int bg = ((Number) spnBg.getValue()).intValue();
        final double minArea = ((Number) spnMinArea.getValue()).doubleValue();
        final boolean fill = chkFillHoles.isSelected();
        final double offset = ((Number) spnOffset.getValue()).doubleValue();
        final double smooth = ((Number) spnSmooth.getValue()).doubleValue();
        final double bleed = ((Number) spnBleed.getValue()).doubleValue();
        final String join = (String) cmbJoin.getSelectedItem();
        final boolean sheetMode = chkSheetMode.isSelected();
        final String preset = (String) cmbPreset.getSelectedItem();
        final double[] custom = "Custom".equals(preset)
                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                : null;
        final double spacing = ((Number) spnSpacing.getValue()).doubleValue();
        final double margin = ((Number) spnMargin.getValue()).doubleValue();
        final boolean regMarks = chkRegMarks.isSelected();
        final String placementMode = (String) cmbPlacement.getSelectedItem();
        final List<PhotoItem> snapshot = new ArrayList<>(loadedPhotos);

        lblStatus.setText("⏳ Processing...");
        new SwingWorker<Void, Void>() {
            List<StickerEngine.SheetPage> pages;
            List<StickerEngine.Placement> placements;
            BufferedImage pImg, sImg;
            List<List<Point2D.Double>> sPolys;
            int pw, ph;
            String statusText;
            Throwable err;

            @Override
            protected Void doInBackground() {
                try {
                engine.dpi = dpi;
                List<StickerEngine.Item> items = new ArrayList<>();
                for (PhotoItem phItem : snapshot) {
                    BufferedImage trimmed = engine.trimTransparentMargins(phItem.img, alpha);
                    BufferedImage resized = engine.resizeArtwork(trimmed, phItem.targetWMm, null, 100.0);
                    boolean[][] mask = engine.extractArtworkMask(resized, alpha, bg, fill, mode, 0, 3);
                    if (bleed > 0) resized = engine.generateArtworkBleed(resized, mask, bleed);
                    List<List<Point2D.Double>> contours = engine.findContours(mask, minArea);
                    List<List<Point2D.Double>> polys = engine.generateOffsetPolygons(contours, offset, smooth, join);
                    for (int c = 0; c < phItem.copies; c++) {
                        items.add(new StickerEngine.Item(resized, polys));
                    }
                }
                if (items.isEmpty()) return null;

                if ("Manual (Drag)".equals(placementMode) && sheetMode) {
                    if (manualPlacements.size() == items.size()) {
                        placements = new ArrayList<>();
                        for (int i = 0; i < items.size(); i++) {
                            placements.add(new StickerEngine.Placement(items.get(i).img, items.get(i).polys, manualPlacements.get(i).x, manualPlacements.get(i).y));
                        }
                    } else {
                        placements = engine.computeAutoPlacements(items, preset, custom, spacing, margin);
                    }
                    StickerEngine.SheetPage page = engine.composeManualSheet(placements, preset, custom, margin, regMarks);
                    pages = Collections.singletonList(page);
                    sImg = page.sheetImg; sPolys = page.sheetPolys; pw = page.widthPx; ph = page.heightPx;
                    statusText = String.format(Locale.US, "✅ %d cutline(s) | Sheet: %.1f×%.1f mm | Manual: %d sticker(s)",
                            sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi), placements.size());
                } else if (sheetMode) {
                    pages = engine.buildMultiGraphicSheets(items, preset, custom, spacing, margin, regMarks);
                    StickerEngine.SheetPage p1 = pages.get(0);
                    sImg = p1.sheetImg; sPolys = p1.sheetPolys; pw = p1.widthPx; ph = p1.heightPx;
                    int totalPlaced = pages.stream().mapToInt(p -> p.placedCount).sum();
                    statusText = String.format(Locale.US, "✅ %d cutline(s) | Sheet: %.1f×%.1f mm | %d sticker(s) across %d page(s)",
                            sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi), totalPlaced, pages.size());
                } else {
                    sImg = items.get(0).img; sPolys = items.get(0).polys;
                    pw = sImg.getWidth(); ph = sImg.getHeight();
                    pages = Collections.singletonList(new StickerEngine.SheetPage(sImg, sPolys, pw, ph, 1));
                    statusText = String.format(Locale.US, "✅ %d cutline(s) | Artwork: %.1f×%.1f mm",
                            sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi));
                }
                pImg = engine.renderPreview(sImg, sPolys);
                } catch (Throwable t) {
                    err = t;
                }
                return null;
            }

            @Override
            protected void done() {
                if (gen != processGen.get()) return;
                if (err != null) {
                    lblStatus.setText("❌ Error: " + err.getMessage());
                    return;
                }
                if (pImg == null) return;
                multiPages = pages;
                if (placements != null) manualPlacements = placements;
                sheetImg = sImg;
                sheetPolys = sPolys;
                pageW = pw;
                pageH = ph;
                previewImg = pImg;
                lblStatus.setText(statusText);
                zoomFit();
            }
        }.execute();
    }

    private void zoomFit() {
        if (previewImg == null) { canvasPanel.repaint(); return; }
        int cw = Math.max(100, canvasPanel.getWidth() - 40);
        int ch = Math.max(100, canvasPanel.getHeight() - 40);
        canvasScale = Math.min((double) cw / previewImg.getWidth(), (double) ch / previewImg.getHeight());
        panX = 0; panY = 0;
        updateZoomLabel();
        canvasPanel.repaint();
    }

    private void updateZoomLabel() {
        lblZoom.setText(Math.round(canvasScale * 100) + "%");
    }

    private void openEnhancer() {
        if (loadedPhotos.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Add a photo first.");
            return;
        }
        PhotoItem first = loadedPhotos.get(0);
        first.img = engine.enhanceImage(first.img, 1.0, 0.3, 1.2, 2.0, true, true);
        renderPhotosList();
        runProcessing();
        JOptionPane.showMessageDialog(this, "Enhanced & upscaled 2x: " + first.name);
    }

    private void openOutputFolder() {
        try { Desktop.getDesktop().open(outputDir); } catch (Exception ignored) {}
    }

    private File chooseSave(String defName, String extDesc, String ext) {
        if (sheetImg == null) { JOptionPane.showMessageDialog(this, "Load and process a photo first."); return null; }
        JFileChooser fc = new JFileChooser(outputDir);
        fc.setSelectedFile(new File(outputDir, defName));
        fc.setFileFilter(new FileNameExtensionFilter(extDesc, ext));
        return fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION ? fc.getSelectedFile() : null;
    }

    private void exportDxf() {
        File f = chooseSave("sticker_cutlines.dxf", "AutoCAD DXF", "dxf");
        if (f == null) return;
        try { engine.exportDxf(sheetPolys, pageH, f); JOptionPane.showMessageDialog(this, "Saved: " + f.getName()); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Export failed: " + e.getMessage()); }
    }

    private void exportSvg() {
        File f = chooseSave("sticker_cutlines.svg", "SVG Vector", "svg");
        if (f == null) return;
        try { engine.exportSvg(pageW, pageH, sheetPolys, f, sheetImg); JOptionPane.showMessageDialog(this, "Saved: " + f.getName()); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Export failed: " + e.getMessage()); }
    }

    private void exportPdf(String key, String defName) {
        File f = chooseSave(defName, "PDF File", "pdf");
        if (f == null) return;
        try {
            Map<String, File> res = engine.exportMultipagePdfPackage(multiPages, outputDir, "export_tmp");
            Files.move(res.get(key).toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            JOptionPane.showMessageDialog(this, "Saved: " + f.getName());
        } catch (Exception e) { JOptionPane.showMessageDialog(this, "Export failed: " + e.getMessage()); }
    }

    private void exportPng() {
        File f = chooseSave("sticker_preview.png", "PNG Image", "png");
        if (f == null) return;
        try { engine.exportPngPreview(previewImg, f); JOptionPane.showMessageDialog(this, "Saved: " + f.getName()); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Export failed: " + e.getMessage()); }
    }

    private void exportZip() {
        File f = chooseSave("sticker_cutlines_all.zip", "ZIP Archive", "zip");
        if (f == null) return;
        try {
            File tmp = new File(outputDir, "_zip_tmp");
            tmp.mkdirs();
            File dxf = new File(tmp, "sticker_cutlines.dxf");
            File svg = new File(tmp, "sticker_cutlines.svg");
            File png = new File(tmp, "sticker_preview.png");
            engine.exportDxf(sheetPolys, pageH, dxf);
            engine.exportSvg(pageW, pageH, sheetPolys, svg, sheetImg);
            engine.exportPngPreview(previewImg, png);
            Map<String, File> pdfs = engine.exportMultipagePdfPackage(multiPages, tmp, "sticker_sheet");
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
                for (File pf : new File[]{dxf, svg, png, pdfs.get("combined_pdf"), pdfs.get("artwork_pdf"), pdfs.get("cutlines_pdf")}) {
                    zos.putNextEntry(new ZipEntry(pf.getName()));
                    Files.copy(pf.toPath(), zos);
                    zos.closeEntry();
                }
            }
            JOptionPane.showMessageDialog(this, "ZIP Saved: " + f.getName());
        } catch (Exception e) { JOptionPane.showMessageDialog(this, "ZIP failed: " + e.getMessage()); }
    }

    class CanvasPanel extends JPanel {
        private int dragIdx = -1;
        private double grabDx, grabDy;
        private Point panStart;

        CanvasPanel() {
            setBackground(BG_DARK);
            new DropTarget(this, new DropTargetAdapter() {
                @Override
                @SuppressWarnings("unchecked")
                public void drop(DropTargetDropEvent dtde) {
                    try {
                        dtde.acceptDrop(DnDConstants.ACTION_COPY);
                        List<File> dropped = (List<File>) dtde.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                        if (dropped != null && !dropped.isEmpty()) {
                            addFiles(dropped.toArray(new File[0]));
                        }
                    } catch (Exception ignored) {}
                }
            });
            addMouseWheelListener(e -> {
                canvasScale = Math.max(0.05, Math.min(5.0, canvasScale * (e.getWheelRotation() < 0 ? 1.15 : 0.87)));
                updateZoomLabel();
                repaint();
            });
            MouseAdapter ma = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e) || SwingUtilities.isMiddleMouseButton(e)) {
                        panStart = e.getPoint();
                        return;
                    }
                    if ("Manual (Drag)".equals(cmbPlacement.getSelectedItem()) && !manualPlacements.isEmpty() && previewImg != null) {
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        for (int i = manualPlacements.size() - 1; i >= 0; i--) {
                            StickerEngine.Placement p = manualPlacements.get(i);
                            if (sx >= p.x && sx <= p.x + p.img.getWidth() && sy >= p.y && sy <= p.y + p.img.getHeight()) {
                                dragIdx = i;
                                grabDx = sx - p.x;
                                grabDy = sy - p.y;
                                repaint();
                                return;
                            }
                        }
                    }
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (panStart != null) {
                        panX += e.getX() - panStart.x;
                        panY += e.getY() - panStart.y;
                        panStart = e.getPoint();
                        repaint();
                        return;
                    }
                    if (dragIdx >= 0) {
                        StickerEngine.Placement p = manualPlacements.get(dragIdx);
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        p.x = Math.max(0, Math.min(pageW - p.img.getWidth(), (int) Math.round(sx - grabDx)));
                        p.y = Math.max(0, Math.min(pageH - p.img.getHeight(), (int) Math.round(sy - grabDy)));
                        repaint();
                    }
                }
                @Override public void mouseReleased(MouseEvent e) {
                    panStart = null;
                    if (dragIdx >= 0) {
                        dragIdx = -1;
                        String preset = (String) cmbPreset.getSelectedItem();
                        double[] custom = "Custom".equals(preset)
                                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                                : null;
                        StickerEngine.SheetPage page = engine.composeManualSheet(manualPlacements, preset, custom,
                                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
                        multiPages = Collections.singletonList(page);
                        sheetImg = page.sheetImg;
                        sheetPolys = page.sheetPolys;
                        previewImg = engine.renderPreview(sheetImg, sheetPolys);
                        repaint();
                    }
                }
            };
            addMouseListener(ma);
            addMouseMotionListener(ma);
        }

        private double originX() { return (getWidth() - previewImg.getWidth() * canvasScale) / 2.0 + panX; }
        private double originY() { return (getHeight() - previewImg.getHeight() * canvasScale) / 2.0 + panY; }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            if (previewImg == null) {
                g2.setColor(TEXT_MUTED);
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 18));
                String msg = "Click '+ Add Photos' to begin";
                int sw = g2.getFontMetrics().stringWidth(msg);
                g2.drawString(msg, (getWidth() - sw) / 2, getHeight() / 2);
                return;
            }
            int ox = (int) Math.round(originX());
            int oy = (int) Math.round(originY());
            int dw = (int) Math.round(previewImg.getWidth() * canvasScale);
            int dh = (int) Math.round(previewImg.getHeight() * canvasScale);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(previewImg, ox, oy, dw, dh, null);
            if (dragIdx >= 0) {
                StickerEngine.Placement p = manualPlacements.get(dragIdx);
                g2.setColor(CYAN);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{6f, 4f}, 0f));
                g2.drawRect(
                        (int) Math.round(ox + p.x * canvasScale),
                        (int) Math.round(oy + p.y * canvasScale),
                        (int) Math.round(p.img.getWidth() * canvasScale),
                        (int) Math.round(p.img.getHeight() * canvasScale)
                );
            }
        }
    }

    private JPanel sectionHeader(String text) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        p.setBackground(BG_CARD);
        p.setMaximumSize(new Dimension(360, 32));
        JLabel l = new JLabel(text);
        l.setForeground(Color.WHITE);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        p.add(l);
        return p;
    }

    private JComboBox<String> addCombo(JPanel parent, String label, String[] items, String def) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(360, 28));
        JLabel l = new JLabel(label);
        l.setForeground(TEXT_MUTED);
        JComboBox<String> c = new JComboBox<>(items);
        c.setSelectedItem(def);
        c.addActionListener(e -> runProcessing());
        row.add(l, BorderLayout.WEST);
        row.add(c, BorderLayout.EAST);
        parent.add(row);
        parent.add(Box.createVerticalStrut(4));
        return c;
    }

    private JSpinner addSpinner(JPanel parent, String label, double val, double min, double max, double step) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(360, 28));
        JLabel l = new JLabel(label);
        l.setForeground(TEXT_MUTED);
        JSpinner s = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        s.setPreferredSize(new Dimension(90, 24));
        s.addChangeListener(e -> runProcessing());
        row.add(l, BorderLayout.WEST);
        row.add(s, BorderLayout.EAST);
        parent.add(row);
        parent.add(Box.createVerticalStrut(4));
        return s;
    }

    private JCheckBox addCheck(JPanel parent, String label, boolean def) {
        JCheckBox c = new JCheckBox(label, def);
        c.setOpaque(false);
        c.setForeground(Color.WHITE);
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.addActionListener(e -> runProcessing());
        parent.add(c);
        return c;
    }

    private JButton mkBtn(String text, Color bg, ActionListener al) {
        JButton b = new JButton(text);
        b.setBackground(bg);
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.addActionListener(al);
        return b;
    }

    private JButton mkFullBtn(String text, Color bg, ActionListener al) {
        JButton b = mkBtn(text, bg, al);
        b.setMaximumSize(new Dimension(360, 32));
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        return b;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new StickerStudioApp().setVisible(true));
    }
}
