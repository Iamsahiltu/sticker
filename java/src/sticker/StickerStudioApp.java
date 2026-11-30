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
        int rotationDeg = 0;
        boolean flipH = false;
    }

    private static final String APP_VERSION = "2.0.0";
    private final LicenseManager licenseManager = new LicenseManager();
    private final StickerEngine engine = new StickerEngine(300);
    private final List<PhotoItem> loadedPhotos = new ArrayList<>();
    private final File outputDir = new File("output");
    private final AtomicInteger processGen = new AtomicInteger(0);

    private List<StickerEngine.SheetPage> multiPages = new ArrayList<>();
    private List<StickerEngine.Item> lastTemplates = new ArrayList<>();
    private int currentPageIdx = 0;
    private List<StickerEngine.Placement> manualPlacements = new ArrayList<>();
    private BufferedImage sheetImg;
    private BufferedImage previewImg;
    private List<List<Point2D.Double>> sheetPolys = new ArrayList<>();
    private int pageW, pageH;

    // Controls
    private JPanel photosContainer;
    private JComboBox<String> cmbMode, cmbJoin, cmbPreset, cmbDpi, cmbPlacement;
    private JSpinner spnAlpha, spnBg, spnMinArea, spnOffset, spnSmooth, spnBleed, spnSpacing, spnMargin, spnCustomW, spnCustomH;
    private JCheckBox chkFillHoles, chkRegMarks, chkSheetMode, chkAutoRotate, chkFillSpace;
    private JLabel lblStatus, lblZoom, lblPageInfo;
    private JButton btnLicense, btnPrevPage, btnNextPage, btnRotateSelected, btnFlipHSelected, btnFlipVSelected;
    private CanvasPanel canvasPanel;
    private int selectedStickerIdx = -1;

    private double canvasScale = 1.0;
    private double panX = 0, panY = 0;

    public StickerStudioApp() {
        super("Sticker Studio Pro v" + APP_VERSION);
        outputDir.mkdirs();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1360, 860);
        setMinimumSize(new Dimension(1080, 700));
        try {
            File iconFile = new File("static/app_icon.png");
            if (iconFile.exists()) {
                setIconImage(javax.imageio.ImageIO.read(iconFile));
            }
        } catch (Exception ignored) {}
        getContentPane().setBackground(BG_DARK);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);
        add(buildSidebar(), BorderLayout.WEST);
        add(buildCanvasArea(), BorderLayout.CENTER);
        bindShortcuts();
        refreshLicenseUI();
        setLocationRelativeTo(null);
    }

    private void bindShortcuts() {
        JRootPane root = getRootPane();
        InputMap im = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = root.getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK), "open");
        am.put("open", new AbstractAction() { public void actionPerformed(ActionEvent e) { openFiles(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK), "savePng");
        am.put("savePng", new AbstractAction() { public void actionPerformed(ActionEvent e) { exportPng(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.CTRL_DOWN_MASK), "exportZip");
        am.put("exportZip", new AbstractAction() { public void actionPerformed(ActionEvent e) { exportZip(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK), "zoomFit");
        am.put("zoomFit", new AbstractAction() { public void actionPerformed(ActionEvent e) { zoomFit(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, 0), "rotateSelected");
        am.put("rotateSelected", new AbstractAction() { public void actionPerformed(ActionEvent e) { rotateSelectedSticker(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F, 0), "flipHSelected");
        am.put("flipHSelected", new AbstractAction() { public void actionPerformed(ActionEvent e) { flipSelectedSticker(true, false); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_V, 0), "flipVSelected");
        am.put("flipVSelected", new AbstractAction() { public void actionPerformed(ActionEvent e) { flipSelectedSticker(false, true); } });
    }

    private JPanel buildHeader() {
        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(BG_PANEL);
        hdr.setBorder(new EmptyBorder(10, 16, 10, 16));

        JLabel title = new JLabel("✂  Sticker Studio Pro  v" + APP_VERSION);
        title.setForeground(Color.WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        hdr.add(title, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JButton btnAdd = mkBtn("+ Add Photos", ACCENT, e -> openFiles());
        JButton btnBgRem = mkBtn("🪄 BG Remover (Pro)", new Color(139, 92, 246), e -> openBgRemover());
        JButton btnEnh = mkBtn("✨ Enhancer (Pro)", new Color(236, 72, 153), e -> openEnhancer());
        JButton btnOut = mkBtn("📁 Output Folder", BG_CARD, e -> openOutputFolder());
        btnLicense = mkBtn("🔑 Trial", new Color(245, 158, 11), e -> openLicenseDialog());
        JButton btnAbout = mkBtn("ℹ️ About", BG_CARD, e -> openAboutDialog());
        right.add(btnAdd);
        right.add(btnBgRem);
        right.add(btnEnh);
        right.add(btnOut);
        right.add(btnLicense);
        right.add(btnAbout);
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
        chkAutoRotate = addCheck(sb, "Auto-Rotate 90° to Fit Sheet", true);
        chkFillSpace = addCheck(sb, "Auto-Fill Empty Space Before Save", true);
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
        sp.setPreferredSize(new Dimension(405, 0));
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

        btnPrevPage = mkBtn("◀ Prev", BG_CARD, e -> showPage(currentPageIdx - 1));
        lblPageInfo = new JLabel("Page 1 / 1");
        lblPageInfo.setForeground(Color.WHITE);
        btnNextPage = mkBtn("Next ▶", BG_CARD, e -> showPage(currentPageIdx + 1));
        btnPrevPage.setEnabled(false);
        btnNextPage.setEnabled(false);
        btnRotateSelected = mkBtn("↻ Rotate (R)", new Color(14, 116, 144), e -> rotateSelectedSticker());
        btnRotateSelected.setEnabled(false);
        btnRotateSelected.setToolTipText("Click a sticker on the sheet, then click here or press R to rotate it 90°");
        btnFlipHSelected = mkBtn("↔ Flip H (F)", new Color(14, 116, 144), e -> flipSelectedSticker(true, false));
        btnFlipHSelected.setEnabled(false);
        btnFlipHSelected.setToolTipText("Mirror selected sticker horizontally (F)");
        btnFlipVSelected = mkBtn("↕ Flip V (V)", new Color(14, 116, 144), e -> flipSelectedSticker(false, true));
        btnFlipVSelected.setEnabled(false);
        btnFlipVSelected.setToolTipText("Mirror selected sticker vertically (V)");
        JButton btnAutoAlign = mkBtn("✂ Auto-Align", new Color(5, 150, 105), e -> autoAlignCurrentPage());
        btnAutoAlign.setToolTipText("Perfectly center & align all stickers and cutlines for plotter cutting");
        JButton btnFillSpace = mkBtn("🧩 Fill Space", new Color(124, 58, 237), e -> fillCurrentPageSpace());
        btnFillSpace.setToolTipText("Fill leftover paper space with copies of your stickers");
        zoomBtns.add(Box.createHorizontalStrut(12));
        zoomBtns.add(btnPrevPage);
        zoomBtns.add(lblPageInfo);
        zoomBtns.add(btnNextPage);
        zoomBtns.add(Box.createHorizontalStrut(12));
        zoomBtns.add(btnRotateSelected);
        zoomBtns.add(btnFlipHSelected);
        zoomBtns.add(btnFlipVSelected);
        zoomBtns.add(btnAutoAlign);
        zoomBtns.add(btnFillSpace);
        bar.add(zoomBtns, BorderLayout.WEST);

        lblStatus = new JLabel("Ready — Add photos to begin");
        lblStatus.setForeground(new Color(16, 185, 129));
        bar.add(lblStatus, BorderLayout.EAST);

        canvasPanel = new CanvasPanel();
        right.add(bar, BorderLayout.NORTH);
        right.add(canvasPanel, BorderLayout.CENTER);
        return right;
    }

    private boolean askPaperSizeBeforeAdd() {
        final boolean[] ok = {false};
        JDialog dlg = new JDialog(this, "Choose Paper Size", true);
        dlg.getContentPane().setBackground(BG_DARK);
        dlg.setLayout(new BorderLayout(12, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(16, 18, 16, 18));

        JLabel hdr = new JLabel("Select your print sheet size before adding stickers:");
        hdr.setForeground(Color.WHITE);
        hdr.setFont(new Font("Segoe UI", Font.BOLD, 14));
        dlg.add(hdr, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(3, 3, 8, 8));
        grid.setOpaque(false);
        String[] quickPresets = {"A4", "A3", "A3+", "Letter", "Tabloid", "12x12", "12x18", "13x19"};
        String cur = (String) cmbPreset.getSelectedItem();
        for (String pr : quickPresets) {
            JButton b = mkBtn(pr, pr.equals(cur) ? ACCENT : BG_CARD, e -> {
                cmbPreset.setSelectedItem(pr);
                ok[0] = true;
                dlg.dispose();
            });
            b.setPreferredSize(new Dimension(110, 38));
            grid.add(b);
        }
        JButton bCust = mkBtn("Custom mm…", "Custom".equals(cur) ? ACCENT : BG_PANEL, e -> {
            String wStr = JOptionPane.showInputDialog(dlg, "Custom Width (mm):", spnCustomW.getValue());
            if (wStr == null) return;
            String hStr = JOptionPane.showInputDialog(dlg, "Custom Height (mm):", spnCustomH.getValue());
            if (hStr == null) return;
            try {
                spnCustomW.setValue(Double.parseDouble(wStr.trim()));
                spnCustomH.setValue(Double.parseDouble(hStr.trim()));
                cmbPreset.setSelectedItem("Custom");
                ok[0] = true;
                dlg.dispose();
            } catch (NumberFormatException ignored) {}
        });
        bCust.setPreferredSize(new Dimension(110, 38));
        grid.add(bCust);
        dlg.add(grid, BorderLayout.CENTER);

        JButton cancel = mkBtn("Cancel", BG_CARD, e -> dlg.dispose());
        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bot.setOpaque(false);
        bot.add(cancel);
        dlg.add(bot, BorderLayout.SOUTH);

        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
        return ok[0];
    }

    private void openFiles() {
        if (loadedPhotos.isEmpty() && !askPaperSizeBeforeAdd()) return;
        FileDialog fd = new FileDialog(this, "Open File", FileDialog.LOAD);
        fd.setDirectory(new File(".").getAbsolutePath());
        fd.setMultipleMode(true);
        fd.setFile("*.png;*.jpg;*.jpeg;*.bmp;*.gif;*.webp;*.tif;*.tiff");
        fd.setVisible(true);
        File[] chosen = fd.getFiles();
        if (chosen != null && chosen.length > 0) {
            addFiles(chosen);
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
        currentPageIdx = 0;
        manualPlacements.clear();
        sheetImg = null;
        previewImg = null;
        sheetPolys.clear();
        renderPhotosList();
        updatePageNav();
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
                card.setMaximumSize(new Dimension(380, 82));

                BufferedImage thumbSource = it.rotationDeg == 0 ? it.img : engine.rotateImage(it.img, it.rotationDeg);
                if (it.flipH) thumbSource = engine.flipImage(thumbSource, true, false);
                Image scaledThumb = thumbSource.getScaledInstance(48, 48, Image.SCALE_SMOOTH);
                JLabel thumbLbl = new JLabel(new ImageIcon(scaledThumb));
                thumbLbl.setPreferredSize(new Dimension(48, 48));
                card.add(thumbLbl, BorderLayout.WEST);

                JPanel infoCol = new JPanel(new BorderLayout(4, 4));
                infoCol.setOpaque(false);

                JLabel nameLbl = new JLabel(it.name + (it.rotationDeg > 0 ? " (" + it.rotationDeg + "°)" : ""));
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

                JPanel bot = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
                bot.setOpaque(false);
                JComboBox<String> szBox = new JComboBox<>(new String[]{"30 mm", "50 mm", "75 mm", "100 mm", "Original", "Custom mm"});
                szBox.setSelectedItem(it.sizeMode);
                szBox.addActionListener(e -> {
                    String sel = (String) szBox.getSelectedItem();
                    it.sizeMode = sel;
                    if ("30 mm".equals(sel)) it.targetWMm = 30.0;
                    else if ("50 mm".equals(sel)) it.targetWMm = 50.0;
                    else if ("75 mm".equals(sel)) it.targetWMm = 75.0;
                    else if ("100 mm".equals(sel)) it.targetWMm = 100.0;
                    else if ("Custom mm".equals(sel)) {
                        String cur = it.targetWMm != null ? String.valueOf(it.targetWMm) : "50.0";
                        String ans = JOptionPane.showInputDialog(this, "Enter sticker width in mm:", cur);
                        if (ans != null && !ans.isBlank()) {
                            try {
                                double v = Double.parseDouble(ans.trim());
                                if (v > 0) it.targetWMm = v;
                            } catch (NumberFormatException ignored) {}
                        }
                    } else {
                        it.targetWMm = null;
                    }
                    manualPlacements.clear();
                    runProcessing();
                });
                JButton rotBtn = mkBtn("↻", new Color(14, 116, 144), e -> {
                    it.rotationDeg = (it.rotationDeg + 90) % 360;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });
                rotBtn.setToolTipText("Rotate 90° clockwise (Free & Pro)");
                JButton flipBtn = mkBtn("↔", it.flipH ? ACCENT : new Color(14, 116, 144), e -> {
                    it.flipH = !it.flipH;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });
                flipBtn.setToolTipText("Mirror / Reflect horizontally (Free & Pro)");
                JButton minus = mkBtn("-", BG_PANEL, e -> {
                    if (it.copies > 1) { it.copies--; manualPlacements.clear(); renderPhotosList(); runProcessing(); }
                });
                JLabel cpLbl = new JLabel("x" + it.copies);
                cpLbl.setForeground(CYAN);
                JButton plus = mkBtn("+", BG_PANEL, e -> {
                    it.copies++; manualPlacements.clear(); renderPhotosList(); runProcessing();
                });
                bot.add(szBox);
                bot.add(rotBtn);
                bot.add(flipBtn);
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
        final boolean autoRotate = chkAutoRotate.isSelected();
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
                List<StickerEngine.Item> uniqueTemplates = new ArrayList<>();
                for (PhotoItem phItem : snapshot) {
                    BufferedImage srcImg = phItem.rotationDeg == 0 ? phItem.img : engine.rotateImage(phItem.img, phItem.rotationDeg);
                    if (phItem.flipH) srcImg = engine.flipImage(srcImg, true, false);
                    BufferedImage trimmed = engine.trimTransparentMargins(srcImg, alpha);
                    BufferedImage resized = engine.resizeArtwork(trimmed, phItem.targetWMm, null, 100.0);
                    boolean[][] mask = engine.extractArtworkMask(resized, alpha, bg, fill, mode, 0, 3);
                    if (bleed > 0) resized = engine.generateArtworkBleed(resized, mask, bleed);
                    List<List<Point2D.Double>> contours = engine.findContours(mask, minArea);
                    List<List<Point2D.Double>> polys = engine.generateOffsetPolygons(contours, offset, smooth, join);
                    StickerEngine.Item tpl = new StickerEngine.Item(resized, polys);
                    uniqueTemplates.add(tpl);
                    for (int c = 0; c < phItem.copies; c++) {
                        items.add(tpl);
                    }
                }
                lastTemplates = uniqueTemplates;
                if (items.isEmpty()) return null;

                if ("Manual (Drag)".equals(placementMode) && sheetMode) {
                    if (manualPlacements.size() == items.size()) {
                        placements = new ArrayList<>();
                        for (int i = 0; i < items.size(); i++) {
                            placements.add(new StickerEngine.Placement(items.get(i).img, items.get(i).polys, manualPlacements.get(i).x, manualPlacements.get(i).y));
                        }
                    } else {
                        placements = engine.computeAutoPlacements(items, preset, custom, spacing, margin, autoRotate);
                    }
                    StickerEngine.SheetPage page = engine.composeManualSheet(placements, preset, custom, margin, regMarks);
                    pages = Collections.singletonList(page);
                    sImg = page.sheetImg; sPolys = page.sheetPolys; pw = page.widthPx; ph = page.heightPx;
                    statusText = String.format(Locale.US, "✅ %d cutline(s) | Sheet: %.1f×%.1f mm | Manual: %d sticker(s)",
                            sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi), placements.size());
                } else if (sheetMode) {
                    pages = engine.buildMultiGraphicSheets(items, preset, custom, spacing, margin, regMarks, autoRotate);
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
                currentPageIdx = 0;
                if (placements != null) manualPlacements = placements;
                sheetImg = sImg;
                sheetPolys = sPolys;
                pageW = pw;
                pageH = ph;
                previewImg = pImg;
                lblStatus.setText(statusText);
                updatePageNav();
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

    private List<StickerEngine.Placement> currentPagePlacements() {
        if ("Manual (Drag)".equals(cmbPlacement.getSelectedItem()) && !manualPlacements.isEmpty()) {
            return manualPlacements;
        }
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            return multiPages.get(currentPageIdx).placements;
        }
        return Collections.emptyList();
    }

    private void fillCurrentPageSpace() {
        if (multiPages == null || multiPages.isEmpty() || lastTemplates.isEmpty()) return;
        if (currentPageIdx < 0 || currentPageIdx >= multiPages.size()) return;
        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                : null;
        StickerEngine.SheetPage cur = multiPages.get(currentPageIdx);
        StickerEngine.SheetPage filled = engine.fillRemainingSpace(
                cur, lastTemplates, preset, custom,
                ((Number) spnSpacing.getValue()).doubleValue(),
                ((Number) spnMargin.getValue()).doubleValue(),
                chkRegMarks.isSelected(), chkAutoRotate.isSelected());
        multiPages.set(currentPageIdx, filled);
        sheetImg = filled.sheetImg;
        sheetPolys = filled.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        lblStatus.setText("✅ Filled remaining space: " + filled.placedCount + " sticker(s) on page " + (currentPageIdx + 1));
        canvasPanel.repaint();
    }

    private void autoAlignCurrentPage() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (list.isEmpty()) return;
        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                : null;
        int marginPx = (int) StickerEngine.mmToPx(((Number) spnMargin.getValue()).doubleValue(), engine.dpi);
        engine.alignPlacementsForCutting(list, pageW, pageH, marginPx);
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        lblStatus.setText("✅ Auto-aligned all cutlines symmetrically for cutting");
        canvasPanel.repaint();
    }

    private void rotateSelectedSticker() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            lblStatus.setText("ℹ️ Click any sticker on the sheet first, then press R or click Rotate Selected");
            return;
        }
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        int oldW = p.img.getWidth(), oldH = p.img.getHeight();
        int cx = p.x + oldW / 2, cy = p.y + oldH / 2;
        p.img = engine.rotateImage(p.img, 90);
        p.polys = engine.rotatePolys90CW(p.polys, oldW, oldH);
        p.x = Math.max(0, Math.min(pageW - p.img.getWidth(), cx - p.img.getWidth() / 2));
        p.y = Math.max(0, Math.min(pageH - p.img.getHeight(), cy - p.img.getHeight() / 2));

        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                : null;
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        canvasPanel.repaint();
    }

    private void flipSelectedSticker(boolean horizontal, boolean vertical) {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            lblStatus.setText("ℹ️ Click any sticker on the sheet first, then press F or V to reflect it");
            return;
        }
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        int w = p.img.getWidth(), h = p.img.getHeight();
        p.img = engine.flipImage(p.img, horizontal, vertical);
        p.polys = engine.flipPolys(p.polys, w, h, horizontal, vertical);

        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                : null;
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        canvasPanel.repaint();
    }

    private void updateZoomLabel() {
        lblZoom.setText(Math.round(canvasScale * 100) + "%");
    }

    private boolean requireProFeature(String featureName) {
        if (licenseManager.isLicensed()) return true;
        int opt = JOptionPane.showConfirmDialog(this,
                featureName + " is a Pro feature.\n\nActivate a Pro License key now?",
                "Pro License Required", JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION) openLicenseDialog();
        return licenseManager.isLicensed();
    }

    private void openBgRemover() {
        if (!requireProFeature("Background Remover")) return;
        if (loadedPhotos.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Add a photo first.");
            return;
        }
        String tolStr = JOptionPane.showInputDialog(this, "Color tolerance (10–80, default 32):", "32");
        if (tolStr == null) return;
        int tol = 32;
        try { tol = Math.max(5, Math.min(120, Integer.parseInt(tolStr.trim()))); } catch (NumberFormatException ignored) {}
        for (PhotoItem it : loadedPhotos) {
            it.img = engine.removeBackground(it.img, tol);
        }
        manualPlacements.clear();
        renderPhotosList();
        runProcessing();
        JOptionPane.showMessageDialog(this, "Background removed from " + loadedPhotos.size() + " photo(s).");
    }

    private void openEnhancer() {
        if (!requireProFeature("Image Enhancer")) return;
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

    private void updatePageNav() {
        int total = multiPages != null ? Math.max(1, multiPages.size()) : 1;
        lblPageInfo.setText("Page " + (currentPageIdx + 1) + " / " + total);
        btnPrevPage.setEnabled(currentPageIdx > 0);
        btnNextPage.setEnabled(multiPages != null && currentPageIdx + 1 < multiPages.size());
    }

    public void showPage(int idx) {
        if (multiPages == null || idx < 0 || idx >= multiPages.size()) return;
        currentPageIdx = idx;
        StickerEngine.SheetPage p = multiPages.get(idx);
        sheetImg = p.sheetImg;
        sheetPolys = p.sheetPolys;
        pageW = p.widthPx;
        pageH = p.heightPx;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        updatePageNav();
        canvasPanel.repaint();
    }

    private void refreshLicenseUI() {
        if (licenseManager.isLicensed()) {
            setTitle("Sticker Studio Pro v" + APP_VERSION + " — [PRO: " + licenseManager.getLicensedTo() + "]");
            btnLicense.setText("🔑 Pro");
            btnLicense.setBackground(new Color(16, 185, 129));
        } else {
            setTitle("Sticker Studio Pro v" + APP_VERSION + " — [TRIAL]");
            btnLicense.setText("🔑 Activate Pro");
            btnLicense.setBackground(new Color(245, 158, 11));
        }
    }

    private void openLicenseDialog() {
        if (licenseManager.isLicensed()) {
            int choice = JOptionPane.showConfirmDialog(this,
                    "Licensed to: " + licenseManager.getLicensedTo() + "\nKey: " + licenseManager.getLicenseKey() + "\n\nDeactivate this license?",
                    "Pro License Active", JOptionPane.YES_NO_OPTION);
            if (choice == JOptionPane.YES_OPTION) {
                licenseManager.deactivate();
                refreshLicenseUI();
            }
            return;
        }
        String key = JOptionPane.showInputDialog(this,
                "Enter your Sticker Studio Pro License Key (SSP-XXXX-XXXX-XXXX-XXXX):",
                "Activate Pro License", JOptionPane.PLAIN_MESSAGE);
        if (key != null && !key.isBlank()) {
            if (licenseManager.activate(key)) {
                refreshLicenseUI();
                JOptionPane.showMessageDialog(this, "Pro License activated for " + licenseManager.getLicensedTo() + "!");
            } else {
                JOptionPane.showMessageDialog(this, "Invalid license key. Please check your key and try again.", "Activation Failed", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void openAboutDialog() {
        JOptionPane.showMessageDialog(this,
                "Sticker Studio Pro v" + APP_VERSION + "\n" +
                "Die-Cut Contour & Plotter Sheet Engine\n\n" +
                "Shortcuts:\n" +
                "  Ctrl+O  Open Photos\n" +
                "  Ctrl+S  Save Preview PNG\n" +
                "  Ctrl+E  Export All (ZIP)\n" +
                "  Ctrl+0  Zoom Fit\n\n" +
                "License: " + (licenseManager.isLicensed() ? "PRO (" + licenseManager.getLicensedTo() + ")" : "Trial Mode"),
                "About Sticker Studio Pro", JOptionPane.INFORMATION_MESSAGE);
    }

    private File chooseSave(String defName, String extDesc, String ext) {
        if (sheetImg == null) { JOptionPane.showMessageDialog(this, "Load and process a photo first."); return null; }
        if (chkFillSpace.isSelected() && chkSheetMode.isSelected() && !lastTemplates.isEmpty() && multiPages != null && !multiPages.isEmpty()) {
            String preset = (String) cmbPreset.getSelectedItem();
            double[] custom = "Custom".equals(preset)
                    ? new double[]{((Number) spnCustomW.getValue()).doubleValue(), ((Number) spnCustomH.getValue()).doubleValue()}
                    : null;
            for (int i = 0; i < multiPages.size(); i++) {
                multiPages.set(i, engine.fillRemainingSpace(
                        multiPages.get(i), lastTemplates, preset, custom,
                        ((Number) spnSpacing.getValue()).doubleValue(),
                        ((Number) spnMargin.getValue()).doubleValue(),
                        chkRegMarks.isSelected(), chkAutoRotate.isSelected()));
            }
            StickerEngine.SheetPage cur = multiPages.get(currentPageIdx);
            sheetImg = cur.sheetImg;
            sheetPolys = cur.sheetPolys;
            previewImg = engine.renderPreview(sheetImg, sheetPolys);
            canvasPanel.repaint();
        }
        if (!licenseManager.isLicensed() && !"png".equalsIgnoreCase(ext)) {
            int opt = JOptionPane.showConfirmDialog(this,
                    "Commercial vector/PDF exports (DXF, SVG, PDF, ZIP) require a Pro License.\n" +
                    "Trial mode allows Preview PNG export.\n\nActivate a Pro License key now?",
                    "Pro License Required", JOptionPane.YES_NO_OPTION);
            if (opt == JOptionPane.YES_OPTION) openLicenseDialog();
            if (!licenseManager.isLicensed()) return null;
        }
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
                            if (loadedPhotos.isEmpty() && !askPaperSizeBeforeAdd()) return;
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
                    if (previewImg != null) {
                        List<StickerEngine.Placement> list = currentPagePlacements();
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        selectedStickerIdx = -1;
                        for (int i = list.size() - 1; i >= 0; i--) {
                            StickerEngine.Placement p = list.get(i);
                            if (sx >= p.x && sx <= p.x + p.img.getWidth() && sy >= p.y && sy <= p.y + p.img.getHeight()) {
                                selectedStickerIdx = i;
                                if ("Manual (Drag)".equals(cmbPlacement.getSelectedItem()) && !manualPlacements.isEmpty()) {
                                    dragIdx = i;
                                    grabDx = sx - p.x;
                                    grabDy = sy - p.y;
                                }
                                break;
                            }
                        }
                        boolean hasSel = selectedStickerIdx >= 0;
                        btnRotateSelected.setEnabled(hasSel);
                        btnFlipHSelected.setEnabled(hasSel);
                        btnFlipVSelected.setEnabled(hasSel);
                        repaint();
                        return;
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
            List<StickerEngine.Placement> list = currentPagePlacements();
            int highlightIdx = dragIdx >= 0 ? dragIdx : selectedStickerIdx;
            if (highlightIdx >= 0 && highlightIdx < list.size()) {
                StickerEngine.Placement p = list.get(highlightIdx);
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
